package com.kreader.reader

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kreader.AppContainer
import com.kreader.data.db.BookEntity
import com.kreader.data.db.BookFormat
import com.kreader.data.db.BookmarkEntity
import com.kreader.data.db.HighlightEntity
import com.kreader.data.db.MarkKind
import com.kreader.data.db.NoteEntity
import com.kreader.data.db.TextAnchorColumns
import com.kreader.epub.EpubDocument
import com.kreader.epub.EpubLayoutSpec
import com.kreader.epub.EpubPageTextModel
import com.kreader.epub.EpubPagination
import com.kreader.knowledge.PageTextModel
import com.kreader.knowledge.QuoteSelector
import com.kreader.knowledge.TextAnchors
import com.kreader.knowledge.TextBox
import com.kreader.render.PageCache
import com.kreader.render.PdfDocumentRenderer
import com.kreader.render.RenderedPage
import com.kreader.search.PdfTextGeometry
import com.kreader.search.PdfTextIndex
import com.kreader.search.TextSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What is currently loaded in the reader. */
sealed interface ReaderContent {
    data object Loading : ReaderContent
    data class Error(val message: String) : ReaderContent
    class Pdf(val renderer: PdfDocumentRenderer) : ReaderContent
    /** [pagination] is null until the first layout pass for the current screen/typography. */
    class Epub(val document: EpubDocument, val pagination: EpubPagination?) : ReaderContent
}

data class TocItem(val title: String, val page: Int, val depth: Int)

data class SearchState(
    val query: String = "",
    val running: Boolean = false,
    /** 0..1 while the PDF text layer is being extracted for the first time. */
    val indexProgress: Float? = null,
    val results: List<SearchResult> = emptyList(),
    val searched: Boolean = false,
    val noTextLayer: Boolean = false,
)

data class SearchResult(val page: Int, val snippet: String, val matchStart: Int, val matchEnd: Int)

data class ReaderState(
    val book: BookEntity? = null,
    val content: ReaderContent = ReaderContent.Loading,
    val pageCount: Int = 0,
    /** Page the pager should start on; changes together with [paginationVersion]. */
    val initialPage: Int = 0,
    val paginationVersion: Int = 0,
    val currentPage: Int = 0,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    /** null = not loaded yet. */
    val toc: List<TocItem>? = null,
    val paginating: Boolean = false,
    val marks: List<LocatedMark> = emptyList(),
    val notes: List<LocatedNote> = emptyList(),
)

/** A highlight or point, with where it currently is in the text. [orphan] = passage not found. */
data class LocatedMark(val entity: HighlightEntity, val start: Int, val end: Int, val orphan: Boolean)

/** A note, with where it currently is in the text. */
data class LocatedNote(val entity: NoteEntity, val start: Int, val end: Int, val orphan: Boolean)

/** A painted passage on a page, with boxes in that page's content coordinates. */
class PageMark(val id: Long, val color: String, val kind: String, val boxes: List<TextBox>)

/** A note indicator; [y] is the height of its passage, or null for a note about the whole page. */
class PageNoteIcon(val noteId: Long, val y: Float?)

/** Everything drawn around the text of one page. */
class PageAnnotations(val marks: List<PageMark>, val noteIcons: List<PageNoteIcon>, val favorite: Boolean) {
    companion object {
        val Empty = PageAnnotations(emptyList(), emptyList(), false)
    }
}

/** Where an anchor is under the current pagination. */
class ReadingLocation(val page: Int, val boxes: List<TextBox>)

class ReaderViewModel(
    private val container: AppContainer,
    private val bookId: String,
) : ViewModel() {

    private val library = container.library
    val knowledge = container.knowledge
    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private val pageCache = PageCache()
    private var pdf: PdfDocumentRenderer? = null
    private var epub: EpubDocument? = null
    private var textIndex: PdfTextIndex? = null
    private var pdfGeometry: PdfTextGeometry? = null

    private var rawHighlights: List<HighlightEntity> = emptyList()
    private var rawNotes: List<NoteEntity> = emptyList()
    private var epubModels = HashMap<Int, EpubPageTextModel>()
    private var epubModelsFor: EpubPagination? = null

    private var pageTextJob: Job? = null
    private var paginationJob: Job? = null
    private var searchJob: Job? = null
    private var preloadJob: Job? = null
    private var tocJob: Job? = null
    private var currentSpec: EpubLayoutSpec? = null

    init {
        viewModelScope.launch { open() }
        viewModelScope.launch {
            knowledge.favorites(bookId).collect { list -> _state.update { it.copy(bookmarks = list) } }
        }
        viewModelScope.launch {
            knowledge.highlights(bookId).collect { list ->
                rawHighlights = list
                relocateAnnotations()
            }
        }
        viewModelScope.launch {
            knowledge.notes(bookId).collect { list ->
                rawNotes = list
                relocateAnnotations()
            }
        }
        viewModelScope.launch {
            // Keep per-book settings (typography, crop) in sync with the database.
            library.observeBook(bookId).collect { b -> if (b != null) _state.update { it.copy(book = b) } }
        }
    }

    private suspend fun open() {
        val book = library.getBook(bookId)
        if (book == null) {
            _state.update { it.copy(content = ReaderContent.Error("Livro não encontrado na biblioteca.")) }
            return
        }
        _state.update { it.copy(book = book) }
        container.settings.setLastReadingBook(bookId)
        library.markOpened(bookId)

        val file = File(book.filePath)
        if (!file.exists()) {
            _state.update { it.copy(content = ReaderContent.Error("O arquivo deste livro não está mais disponível.")) }
            return
        }
        try {
            when (book.format) {
                BookFormat.PDF -> {
                    val renderer = withContext(Dispatchers.IO) { PdfDocumentRenderer.open(file) }
                    pdf = renderer
                    textIndex = PdfTextIndex(file, library.textIndexFile(bookId))
                    pdfGeometry = PdfTextGeometry(file)
                    val start = book.currentPage.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                    _state.update {
                        it.copy(
                            content = ReaderContent.Pdf(renderer),
                            pageCount = renderer.pageCount,
                            initialPage = start,
                            currentPage = start,
                        )
                    }
                    if (book.pageCount != renderer.pageCount) {
                        library.savePosition(bookId, start, renderer.pageCount)
                    }
                    // The outline needs a full parse of the PDF; do it after the first page is up.
                    tocJob = viewModelScope.launch {
                        delay(1500)
                        loadPdfOutline()
                    }
                }
                BookFormat.EPUB -> {
                    val density = container.density
                    val doc = withContext(Dispatchers.Default) { EpubDocument.open(file, indentPx = (22 * density).toInt()) }
                    epub = doc
                    relocateAnnotations()
                    _state.update { it.copy(content = ReaderContent.Epub(doc, null), paginating = true) }
                    currentSpec?.let { spec ->
                        currentSpec = null
                        onEpubLayout(spec)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            _state.update { it.copy(content = ReaderContent.Error("Este PDF é protegido por senha.")) }
        } catch (e: Throwable) {
            _state.update { it.copy(content = ReaderContent.Error(e.message ?: "Não foi possível abrir este arquivo.")) }
        }
    }

    // ---------------------------------------------------------------- Page changes

    fun onPageChanged(page: Int) {
        val s = _state.value
        if (page == s.currentPage && s.book?.currentPage == page) return
        _state.update { it.copy(currentPage = page) }
        viewModelScope.launch {
            when {
                pdf != null -> library.savePosition(bookId, page, s.pageCount)
                epub != null -> {
                    val pagination = (s.content as? ReaderContent.Epub)?.pagination ?: return@launch
                    val p = pagination.pages.getOrNull(page) ?: return@launch
                    library.savePosition(bookId, page, pagination.pages.size, p.chapter, p.startOffset)
                }
            }
        }
    }

    // ---------------------------------------------------------------- PDF rendering

    fun pdfKey(page: Int, w: Int, h: Int, crop: Boolean, highContrast: Boolean): PageCache.Key =
        PageCache.Key(page, w, h, crop, highContrast)

    fun cachedPdfPage(key: PageCache.Key): RenderedPage? = pageCache[key]

    suspend fun renderPdfPage(key: PageCache.Key): RenderedPage? {
        pageCache[key]?.let { return it }
        val r = pdf ?: return null
        return try {
            r.render(key.page, key.width, key.height, key.crop, key.highContrast).also { pageCache.put(key, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
    }

    /** Renders the neighbours of [center] in the background (next pages first). */
    fun preloadAround(center: Int, w: Int, h: Int, crop: Boolean, highContrast: Boolean) {
        val r = pdf ?: return
        preloadJob?.cancel()
        preloadJob = viewModelScope.launch {
            for (p in listOf(center + 1, center - 1, center + 2)) {
                if (p !in 0 until r.pageCount) continue
                val key = pdfKey(p, w, h, crop, highContrast)
                if (pageCache[key] == null) renderPdfPage(key)
            }
        }
    }

    suspend fun renderPdfRegion(page: Int, w: Int, h: Int, matrix: Matrix, highContrast: Boolean): Bitmap? {
        val r = pdf ?: return null
        return try {
            r.renderRegion(page, w, h, matrix, highContrast)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------- EPUB layout

    /** Called by the UI whenever the available page size or typography changes. */
    fun onEpubLayout(spec: EpubLayoutSpec) {
        if (spec == currentSpec) return
        currentSpec = spec
        val doc = epub ?: return // will be applied once the document is open
        val content = _state.value.content as? ReaderContent.Epub ?: return

        // Anchor: the start of the page currently shown, or the saved position.
        val anchor = content.pagination?.pages?.getOrNull(_state.value.currentPage)
            ?.let { it.chapter to it.startOffset }
            ?: _state.value.book?.let { it.epubChapter to it.epubOffset }
            ?: (0 to 0)

        paginationJob?.cancel()
        _state.update { it.copy(paginating = true) }
        paginationJob = viewModelScope.launch {
            val pagination = withContext(Dispatchers.Default) {
                val job = coroutineContext[Job]
                doc.paginate(spec) { job?.isActive == false }
            }
            if (!isActive) return@launch
            val page = pagination.pageFor(anchor.first, anchor.second)
            val toc = doc.toc.map { TocItem(it.title, pagination.pageFor(it.chapter, it.offset), it.depth) }
            _state.update {
                it.copy(
                    content = ReaderContent.Epub(doc, pagination),
                    pageCount = pagination.pages.size,
                    initialPage = page,
                    currentPage = page,
                    paginationVersion = it.paginationVersion + 1,
                    toc = toc,
                    paginating = false,
                )
            }
            library.savePosition(bookId, page, pagination.pages.size, anchor.first, anchor.second)
        }
    }

    // ---------------------------------------------------------------- Page text

    /** Text geometry of [page], or null if it isn't available right now (see [loadPageText]). */
    fun pageModel(page: Int): PageTextModel? = when (val c = _state.value.content) {
        is ReaderContent.Epub -> {
            val pagination = c.pagination
            val p = pagination?.pages?.getOrNull(page)
            if (pagination == null || p == null) {
                null
            } else {
                if (epubModelsFor !== pagination) {
                    epubModels = HashMap()
                    epubModelsFor = pagination
                }
                if (epubModels.size > MAX_CACHED_MODELS) epubModels.clear()
                epubModels.getOrPut(page) { EpubPageTextModel(pagination.layouts[p.chapter], p) }
            }
        }
        is ReaderContent.Pdf -> pdfGeometry?.peek(page)
        else -> null
    }

    /** Whether this book's pages can only be read after their text is extracted. */
    val needsTextExtraction: Boolean get() = _state.value.book?.format == BookFormat.PDF

    /** Gets the PDF text of [page] and its neighbors ready, so a press finds it there. */
    fun loadPageText(page: Int) {
        val geometry = pdfGeometry ?: return
        pageTextJob?.cancel()
        pageTextJob = viewModelScope.launch {
            delay(PAGE_TEXT_DELAY_MS) // not while flipping quickly through pages
            for (p in listOf(page, page + 1, page - 1)) {
                if (p !in 0 until _state.value.pageCount) continue
                runCatching { geometry.load(p) }.onFailure { if (it is CancellationException) throw it }
            }
        }
    }

    // ---------------------------------------------------------------- Highlights and notes

    /** Finds every annotation in the current text, repairing offsets that no longer match. */
    private suspend fun relocateAnnotations() {
        val highlights = rawHighlights
        val notes = rawNotes
        val marks = withContext(Dispatchers.Default) {
            highlights.map { h ->
                val (range, orphan) = locateRange(h.anchor)
                LocatedMark(h, range.first, range.second, orphan)
            }
        }
        val locatedNotes = withContext(Dispatchers.Default) {
            notes.map { n ->
                val (range, orphan) = locateRange(n.anchor)
                LocatedNote(n, range.first, range.second, orphan)
            }
        }
        _state.update { it.copy(marks = marks, notes = locatedNotes) }
        marks.filter { !it.orphan && (it.start != it.entity.anchor.startOffset || it.end != it.entity.anchor.endOffset) }
            .forEach { knowledge.repairHighlight(it.entity.id, it.start, it.end) }
        locatedNotes.filter { !it.orphan && (it.start != it.entity.anchor.startOffset || it.end != it.entity.anchor.endOffset) }
            .forEach { knowledge.repairNote(it.entity.id, it.start, it.end) }
    }

    /** Current range of [anchor]. A PDF page can't change, so its offsets are always right. */
    private fun locateRange(anchor: TextAnchorColumns): Pair<Pair<Int, Int>, Boolean> {
        val stored = anchor.startOffset to anchor.endOffset
        val doc = epub ?: return stored to false
        if (anchor.quote.isEmpty()) return stored to false
        val text = doc.plainText.getOrNull(anchor.chapter) ?: return stored to true
        val found = TextAnchors.resolve(
            text,
            anchor.startOffset,
            anchor.endOffset,
            QuoteSelector(anchor.quote, anchor.prefix, anchor.suffix),
        )
        return if (found != null) (found.start to found.end) to false else stored to true
    }

    /** What to draw on [page]. */
    fun annotationsFor(page: Int): PageAnnotations {
        val s = _state.value
        val favorite = bookmarkAt(page) != null
        return when (val c = s.content) {
            is ReaderContent.Epub -> {
                val p = c.pagination?.pages?.getOrNull(page) ?: return PageAnnotations.Empty
                val model = pageModel(page) ?: return PageAnnotations.Empty
                val pageEnd = p.endOffset.coerceAtLeast(p.startOffset + 1)
                val marks = s.marks.filter { it.entity.anchor.chapter == p.chapter && !it.orphan && it.start < pageEnd && it.end > p.startOffset }
                    .map { PageMark(it.entity.id, it.entity.color, it.entity.kind, model.boxes(it.start, it.end)) }
                val icons = s.notes.filter { it.entity.anchor.chapter == p.chapter && !it.orphan && it.start >= p.startOffset && it.start < pageEnd }
                    .map { n ->
                        val y = if (n.entity.anchor.quote.isEmpty()) null else model.boxes(n.start, n.end).firstOrNull()?.top
                        PageNoteIcon(n.entity.id, y)
                    }
                PageAnnotations(marks, icons, favorite)
            }
            is ReaderContent.Pdf -> {
                val marks = s.marks.filter { it.entity.anchor.chapter == page }
                    .map { PageMark(it.entity.id, it.entity.color, it.entity.kind, TextAnchors.decodeBoxes(it.entity.anchor.rects)) }
                val icons = s.notes.filter { it.entity.anchor.chapter == page }
                    .map { n -> PageNoteIcon(n.entity.id, TextAnchors.decodeBoxes(n.entity.anchor.rects).firstOrNull()?.top) }
                PageAnnotations(marks, icons, favorite)
            }
            else -> PageAnnotations.Empty
        }
    }

    /** Page and boxes of [anchor] under the current pagination. */
    fun locate(anchor: TextAnchorColumns): ReadingLocation {
        val page = pageOf(anchor)
        val boxes = when (_state.value.content) {
            is ReaderContent.Epub -> {
                val (range, orphan) = locateRange(anchor)
                if (orphan) emptyList() else pageModel(page)?.boxes(range.first, range.second).orEmpty()
            }
            else -> TextAnchors.decodeBoxes(anchor.rects)
        }
        return ReadingLocation(page, boxes)
    }

    fun pageOf(anchor: TextAnchorColumns): Int = when (val c = _state.value.content) {
        is ReaderContent.Epub -> {
            val (range, orphan) = locateRange(anchor)
            when {
                c.pagination == null -> anchor.pageHint
                orphan -> anchor.pageHint.coerceIn(0, (c.pagination.pages.size - 1).coerceAtLeast(0))
                else -> c.pagination.pageFor(anchor.chapter, range.first)
            }
        }
        is ReaderContent.Pdf -> anchor.chapter
        else -> anchor.pageHint
    }

    /** Pages with anything saved on them (for the indicators on the position slider). */
    fun annotatedPages(): Set<Int> {
        val s = _state.value
        val pages = HashSet<Int>()
        s.marks.forEach { if (!it.orphan) pages += pageOf(it.entity.anchor) }
        s.notes.forEach { if (!it.orphan) pages += pageOf(it.entity.anchor) }
        s.bookmarks.forEach { pages += pageOf(it) }
        return pages
    }

    private fun sectionOf(page: Int): String =
        _state.value.toc?.lastOrNull { it.page <= page }?.title.orEmpty()

    private fun scopeText(scope: Int): String? = epub?.plainText?.getOrNull(scope) ?: pdfGeometry?.peek(scope)?.text

    /** Anchor for a passage of the text, or null if the text isn't available. */
    fun anchorFor(scope: Int, start: Int, end: Int): TextAnchorColumns? {
        val text = scopeText(scope) ?: return null
        val quote = TextAnchors.capture(text, start, end)
        val isPdf = pdfGeometry != null
        val pagination = (_state.value.content as? ReaderContent.Epub)?.pagination
        val page = if (isPdf) scope else pagination?.pageFor(scope, start) ?: return null
        return TextAnchorColumns(
            chapter = scope,
            chapterRef = epub?.chapterPaths?.getOrNull(scope).orEmpty(),
            section = sectionOf(page),
            startOffset = start,
            endOffset = end,
            quote = quote.exact,
            prefix = quote.prefix,
            suffix = quote.suffix,
            pageHint = page,
            rects = if (isPdf) TextAnchors.encodeBoxes(pdfGeometry?.peek(scope)?.boxes(start, end).orEmpty()) else "",
        )
    }

    /** Anchor for a page as a whole. */
    fun pageAnchor(page: Int): TextAnchorColumns? = when (val c = _state.value.content) {
        is ReaderContent.Epub -> c.pagination?.pages?.getOrNull(page)?.let { p ->
            TextAnchorColumns(
                chapter = p.chapter,
                chapterRef = c.document.chapterPaths.getOrNull(p.chapter).orEmpty(),
                section = sectionOf(page),
                startOffset = p.startOffset,
                endOffset = p.startOffset,
                pageHint = page,
            )
        }
        is ReaderContent.Pdf -> TextAnchorColumns(
            chapter = page,
            section = sectionOf(page),
            startOffset = 0,
            endOffset = 0,
            pageHint = page,
        )
        else -> null
    }

    /**
     * Saves a highlight. Any highlight it overlaps is absorbed, so painting over a passage extends
     * or recolors it instead of stacking layers; the notes attached to those highlights follow.
     */
    fun saveHighlight(scope: Int, start: Int, end: Int, color: String, onSaved: (Long) -> Unit) {
        val overlapping = _state.value.marks.filter {
            it.entity.kind == MarkKind.HIGHLIGHT && !it.orphan && it.entity.anchor.chapter == scope && it.start < end && it.end > start
        }
        val unionStart = minOf(start, overlapping.minOfOrNull { it.start } ?: start)
        val unionEnd = maxOf(end, overlapping.maxOfOrNull { it.end } ?: end)
        val anchor = anchorFor(scope, unionStart, unionEnd) ?: return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val id = knowledge.saveHighlight(
                HighlightEntity(bookId = bookId, anchor = anchor, color = color, createdAt = overlapping.minOfOrNull { it.entity.createdAt } ?: now, updatedAt = now),
                overlapping.map { it.entity.id },
            )
            onSaved(id)
        }
    }

    /** Saves a point of interest; the same passage is never saved twice. */
    fun savePoint(scope: Int, start: Int, end: Int, onSaved: (Long) -> Unit) {
        val existing = _state.value.marks.firstOrNull {
            it.entity.kind == MarkKind.POINT && it.entity.anchor.chapter == scope && it.start == start && it.end == end
        }
        if (existing != null) {
            onSaved(existing.entity.id)
            return
        }
        val anchor = anchorFor(scope, start, end) ?: return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            onSaved(knowledge.saveHighlight(HighlightEntity(bookId = bookId, anchor = anchor, kind = MarkKind.POINT, color = "", createdAt = now, updatedAt = now), emptyList()))
        }
    }

    fun setMarkColor(id: Long, color: String) {
        viewModelScope.launch { knowledge.setHighlightColor(id, color) }
    }

    fun deleteMark(id: Long) {
        viewModelScope.launch { knowledge.deleteHighlight(id) }
    }

    // ---------------------------------------------------------------- Favorites

    fun bookmarkAt(page: Int): BookmarkEntity? {
        val s = _state.value
        return when (val c = s.content) {
            is ReaderContent.Epub -> {
                val p = c.pagination?.pages?.getOrNull(page) ?: return null
                s.bookmarks.firstOrNull { b ->
                    b.chapter == p.chapter && b.offset >= p.startOffset && b.offset < p.endOffset.coerceAtLeast(p.startOffset + 1)
                }
            }
            else -> s.bookmarks.firstOrNull { it.page == page }
        }
    }

    /** Page a bookmark points to under the current pagination. */
    fun pageOf(bookmark: BookmarkEntity): Int = when (val c = _state.value.content) {
        is ReaderContent.Epub -> c.pagination?.pageFor(bookmark.chapter, bookmark.offset) ?: bookmark.page
        else -> bookmark.page
    }

    fun toggleBookmark(page: Int) {
        val existing = bookmarkAt(page)
        viewModelScope.launch {
            if (existing != null) {
                knowledge.deleteFavorite(existing.id)
            } else {
                val (chapter, offset, snippet) = when (val c = _state.value.content) {
                    is ReaderContent.Epub -> {
                        val pagination = c.pagination ?: return@launch
                        val p = pagination.pages.getOrNull(page) ?: return@launch
                        Triple(p.chapter, p.startOffset, c.document.pageText(pagination, page))
                    }
                    else -> Triple(0, 0, pdfPageTextOrEmpty(page))
                }
                knowledge.addFavorite(
                    BookmarkEntity(
                        bookId = bookId,
                        page = page,
                        chapter = chapter,
                        offset = offset,
                        snippet = snippet.replace(Regex("\\s+"), " ").trim().take(140),
                        section = sectionOf(page),
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    private fun pdfPageTextOrEmpty(page: Int): String {
        pdfGeometry?.peek(page)?.let { return it.text }
        val file = library.textIndexFile(bookId)
        if (!file.exists()) return ""
        return runCatching { file.readText().split('\u000C').getOrNull(page).orEmpty() }.getOrDefault("")
    }

    // ---------------------------------------------------------------- Search

    fun search(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.isEmpty()) {
            _search.value = SearchState(query = query)
            return
        }
        _search.value = _search.value.copy(query = query, running = true, results = emptyList(), searched = false)
        searchJob = viewModelScope.launch {
            val results: List<SearchResult>
            var noText = false
            when (val c = _state.value.content) {
                is ReaderContent.Epub -> {
                    val pagination = c.pagination ?: return@launch
                    val texts = c.document.plainText
                    results = withContext(Dispatchers.Default) {
                        TextSearch.search(texts.asSequence().mapIndexed { i, t -> i to t }, q).map {
                            SearchResult(pagination.pageFor(it.chapter, it.offset), it.snippet, it.matchStart, it.matchEnd)
                        }
                    }
                }
                is ReaderContent.Pdf -> {
                    val index = textIndex ?: return@launch
                    val pages = try {
                        index.load { done, total ->
                            _search.update { s -> s.copy(indexProgress = done.toFloat() / total) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        emptyList()
                    }
                    noText = pages.all { it.isBlank() }
                    results = withContext(Dispatchers.Default) {
                        TextSearch.search(pages.asSequence().mapIndexed { i, t -> i to t }, q).map {
                            SearchResult(it.chapter, it.snippet, it.matchStart, it.matchEnd)
                        }
                    }
                }
                else -> return@launch
            }
            _search.value = SearchState(
                query = query,
                running = false,
                indexProgress = null,
                results = results,
                searched = true,
                noTextLayer = noText,
            )
        }
    }

    // ---------------------------------------------------------------- Table of contents

    fun ensureToc() {
        if (_state.value.toc != null) return
        if (pdf != null && tocJob?.isActive != true) {
            tocJob = viewModelScope.launch { loadPdfOutline() }
        }
    }

    private suspend fun loadPdfOutline() {
        val index = textIndex ?: return
        val outline = index.outline()
        _state.update { s -> s.copy(toc = outline.map { TocItem(it.title, it.page, it.depth) }) }
    }

    // ---------------------------------------------------------------- Per-book settings

    fun updateBookSettings(transform: (BookEntity) -> BookEntity) {
        val book = _state.value.book ?: return
        val updated = transform(book)
        if (updated == book) return
        _state.update { it.copy(book = updated) }
        if (updated.cropMargins != book.cropMargins) pageCache.clear()
        viewModelScope.launch { library.saveReadingSettings(updated) }
    }

    override fun onCleared() {
        super.onCleared()
        val p = pdf
        val e = epub
        val g = pdfGeometry
        pdf = null
        epub = null
        pdfGeometry = null
        pageCache.clear()
        // The user left the reader on purpose: don't reopen this book on next launch.
        container.appScope.launch(Dispatchers.IO) {
            if (container.settings.settings.first().lastReadingBookId == bookId) {
                container.settings.setLastReadingBook(null)
            }
            runCatching { p?.close() }
            runCatching { e?.close() }
            runCatching { g?.close() }
        }
    }

    companion object {
        private const val MAX_CACHED_MODELS = 8
        private const val PAGE_TEXT_DELAY_MS = 250L

        fun factory(container: AppContainer, bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer { ReaderViewModel(container, bookId) }
        }
    }
}
