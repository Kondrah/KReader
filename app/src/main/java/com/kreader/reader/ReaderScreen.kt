package com.kreader.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kreader.AppContainer
import com.kreader.BookJump
import com.kreader.PageKey
import com.kreader.data.db.BookEntity
import com.kreader.data.db.MarkKind
import com.kreader.data.settings.AppSettings
import com.kreader.epub.EpubLayoutSpec
import com.kreader.knowledge.KnowledgeItem
import com.kreader.knowledge.TextAnchors
import com.kreader.knowledge.ui.AnnotationEditorSheet
import com.kreader.knowledge.ui.EditorRequest
import com.kreader.knowledge.ui.KnowledgePanel
import com.kreader.knowledge.ui.KnowledgeViewModel
import com.kreader.knowledge.ui.PanelPageActions
import com.kreader.knowledge.ui.copyText
import com.kreader.knowledge.ui.shareText
import com.kreader.ui.theme.HighlightColor
import com.kreader.ui.theme.LocalReaderColors
import com.kreader.ui.theme.PageNumberStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MarginsDp = listOf(16, 28, 44)
private const val BASE_TEXT_SP = 18f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    container: AppContainer,
    bookId: String,
    settings: AppSettings,
    isDark: Boolean,
    onBack: () -> Unit,
) {
    val vm: ReaderViewModel = viewModel(factory = ReaderViewModel.factory(container, bookId))
    val state by vm.state.collectAsStateWithLifecycle()
    val searchState by vm.search.collectAsStateWithLifecycle()
    val colors = LocalReaderColors.current
    val scope = rememberCoroutineScope()

    var menuVisible by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<ReaderSheet?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var zoomed by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<EditorRequest?>(null) }
    var hint by remember { mutableStateOf<ReaderHint?>(null) }

    val content = state.content
    val ready = content is ReaderContent.Pdf || (content is ReaderContent.Epub && content.pagination != null)
    val turnState = rememberPageTurnState(state.initialPage, state.pageCount)
    var synced by remember { mutableStateOf(false) }

    val marker = remember(vm, turnState) { MarkerController(vm, turnState, scope) }
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val currentNotes by rememberUpdatedState(state.notes)
    val currentMarkerColor = settings.markerColor
    LaunchedEffect(currentMarkerColor) { marker.color = HighlightColor.fromKey(currentMarkerColor) }
    marker.markerMode = settings.markerMode
    marker.enabled = !menuVisible && sheet == null && editor == null
    marker.haptic = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    marker.onHint = { hint = ReaderHint(it) }
    marker.onColorUsed = { c -> scope.launch { container.settings.setMarkerColor(c.key) } }
    marker.onOpenNote = { id ->
        currentNotes.firstOrNull { it.entity.id == id }?.let { editor = EditorRequest.EditNote(it.entity) }
    }

    // Position the pager on the saved page once loaded, and again after every re-pagination.
    LaunchedEffect(state.paginationVersion, ready) {
        if (ready) {
            turnState.jumpTo(state.initialPage)
            synced = true
            marker.dismiss()
        }
    }
    // A place chosen in the book's knowledge center (from the library or from the panel).
    val pendingJump by container.pendingJump.collectAsStateWithLifecycle()
    LaunchedEffect(pendingJump, ready) {
        val jump = pendingJump
        if (ready && jump != null && jump.bookId == bookId) {
            container.pendingJump.value = null
            val location = vm.locate(jump.anchor)
            turnState.jumpTo(location.page)
            sheet = null
            menuVisible = false
            marker.flash(location.page, location.boxes)
        }
    }
    LaunchedEffect(state.marks) { marker.onMarksChanged(state.marks) }
    LaunchedEffect(turnState.page, ready) {
        if (ready) {
            marker.onPageChanged()
            vm.loadPageText(turnState.page)
        }
    }
    // The options of a highlight step aside by themselves if they aren't used.
    val activeMark = marker.activeMarkId
    val activeColor = state.marks.firstOrNull { it.entity.id == activeMark }?.entity?.color
    LaunchedEffect(activeMark, activeColor, editor) {
        if (activeMark != null && editor == null) {
            delay(MARK_OPTIONS_TIMEOUT_MS)
            marker.dismiss()
        }
    }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(if (hint?.action != null) HINT_WITH_ACTION_MS else HINT_MS)
            hint = null
        }
    }
    // Derived, because the range changes at every character during a stroke and these don't.
    val hasTransientUi by remember(marker) { derivedStateOf { marker.hasTransientUi } }
    val selecting by remember(marker) {
        derivedStateOf { marker.selection?.mode == SelectionMode.SELECTED && !marker.tracking }
    }
    BackHandler(enabled = hasTransientUi) { marker.dismiss() }
    // Persist the reading position on every page change.
    LaunchedEffect(turnState) {
        snapshotFlow { turnState.page }.collect { page -> if (synced) vm.onPageChanged(page) }
    }
    // Volume keys (when enabled in settings; intercepted by MainActivity).
    LaunchedEffect(turnState) {
        container.pageKeys.collect { key -> turnState.turn(if (key == PageKey.NEXT) 1 else -1) }
    }
    // Page sound: played once per decided turn (see PageTurnState.onTurn).
    val soundOn = settings.pageSound
    DisposableEffect(turnState, soundOn) {
        if (soundOn) container.pageSound // load ahead of the first turn
        turnState.onTurn = if (soundOn) { _ -> container.pageSound.play() } else null
        onDispose { turnState.onTurn = null }
    }
    DisposableEffect(Unit) {
        container.readerActive.value = true
        onDispose { container.readerActive.value = false }
    }
    // The menu fades away after a few seconds without interaction.
    LaunchedEffect(menuVisible, sheet, interaction) {
        if (menuVisible && sheet == null) {
            delay(6000)
            menuVisible = false
        }
    }

    ReaderSystemUi(
        showSystemBars = menuVisible || sheet != null || !ready,
        brightness = settings.brightness,
        keepScreenOn = settings.keepScreenOn,
        orientation = settings.orientation,
    )

    val book = state.book
    val page = turnState.page
    val bookmarked = remember(state.bookmarks, page, state.paginationVersion, ready) { ready && vm.bookmarkAt(page) != null }
    val sectionTitle = remember(state.toc, page) { state.toc?.lastOrNull { it.page <= page }?.title }
    val annotatedPages = remember(state.marks, state.notes, state.bookmarks, state.paginationVersion, ready, menuVisible) {
        if (ready && menuVisible) vm.annotatedPages() else emptySet()
    }

    fun jump(target: Int) {
        turnState.jumpTo(target)
        sheet = null
        menuVisible = false
    }

    fun toggleFavorite() {
        val adding = vm.bookmarkAt(page) == null
        vm.toggleBookmark(page)
        hint = if (adding) {
            ReaderHint("Página favoritada", "Comentar") {
                vm.bookmarkAt(turnState.page)?.let { editor = EditorRequest.FavoriteComment(it) }
            }
        } else {
            ReaderHint("Removida dos favoritos")
        }
    }

    fun newPageNote() {
        val anchor = vm.pageAnchor(page) ?: return
        editor = EditorRequest.NewNote(bookId, anchor)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        when (content) {
            ReaderContent.Loading -> CenterMessage("Abrindo…")
            is ReaderContent.Error -> ErrorView(content.message, onBack)
            is ReaderContent.Pdf, is ReaderContent.Epub -> {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout),
                ) {
                    val density = LocalDensity.current
                    val fullW = constraints.maxWidth
                    val fullH = constraints.maxHeight
                    val footerPx = with(density) { (if (settings.showPageNumber) 30.dp else 8.dp).roundToPx() }

                    // EPUB: page box after margins, re-paginated whenever it or the typography changes.
                    val epubBox = if (content is ReaderContent.Epub && book != null) {
                        val marginX = with(density) { MarginsDp[book.marginLevel.coerceIn(0, 2)].dp.toPx() }
                        val marginTop = with(density) { 34.dp.toPx() }
                        val marginBottom = with(density) { 14.dp.toPx() } + footerPx
                        val spec = EpubLayoutSpec(
                            pageWidth = (fullW - 2 * marginX).toInt().coerceAtLeast(100),
                            pageHeight = (fullH - marginTop - marginBottom).toInt().coerceAtLeast(100),
                            textSizePx = with(density) { BASE_TEXT_SP.sp.toPx() } * book.fontScale,
                            lineSpacing = book.lineSpacing,
                            serif = book.serifFont,
                            density = density.density,
                        )
                        LaunchedEffect(spec) { vm.onEpubLayout(spec) }
                        Triple(spec, marginX, marginTop)
                    } else {
                        null
                    }

                    val pdfViewport = IntSize(fullW, (fullH - footerPx).coerceAtLeast(1))

                    if (!ready) {
                        CenterMessage("Paginando…")
                    } else {
                        PageTurner(
                            state = turnState,
                            animation = settings.pageAnimation,
                            durationMs = settings.animationSpeedMs,
                            swipeEnabled = !zoomed,
                            paperColor = colors.paper,
                            darkPaper = colors.isDark,
                            onTap = { pos, size ->
                                interaction++
                                when {
                                    menuVisible -> menuVisible = false
                                    marker.handleTap(pos, density.density) -> Unit
                                    settings.tapToTurn && pos.x < size.width * 0.3f -> turnState.turn(-1, pos.y / size.height)
                                    settings.tapToTurn && pos.x > size.width * 0.7f -> turnState.turn(+1, pos.y / size.height)
                                    else -> menuVisible = true
                                }
                            },
                            modifier = Modifier
                                .semantics {
                                    customActions = listOf(
                                        CustomAccessibilityAction("Próxima página") { turnState.turn(1); true },
                                        CustomAccessibilityAction("Página anterior") { turnState.turn(-1); true },
                                        CustomAccessibilityAction("Mostrar menu") { menuVisible = true; true },
                                        CustomAccessibilityAction("Favoritar página") { toggleFavorite(); true },
                                        CustomAccessibilityAction("Nova anotação nesta página") { newPageNote(); true },
                                    )
                                }
                                .magnifier(
                                    sourceCenter = { marker.fingerPosition },
                                    zoom = 1.4f,
                                    size = DpSize(150.dp, 44.dp),
                                    cornerRadius = 10.dp,
                                )
                                .then(marker.gestureModifier()),
                        ) { p, isCurrent ->
                            val label = "Página ${p + 1} de ${state.pageCount}"
                            val annotations = remember(state.marks, state.notes, state.bookmarks, state.paginationVersion, p) {
                                vm.annotationsFor(p)
                            }
                            when (content) {
                                is ReaderContent.Pdf -> Box(Modifier.fillMaxWidth().height(with(density) { pdfViewport.height.toDp() })) {
                                    PdfPageView(
                                        vm = vm,
                                        page = p,
                                        isCurrent = isCurrent,
                                        viewport = pdfViewport,
                                        crop = book?.cropMargins == true,
                                        highContrast = settings.highContrast,
                                        ink = colors.ink,
                                        paper = colors.paper,
                                        pageLabel = label,
                                        annotations = annotations,
                                        marker = marker,
                                        onZoomChanged = { if (isCurrent) zoomed = it },
                                    )
                                }
                                is ReaderContent.Epub -> {
                                    val pagination = content.pagination
                                    if (pagination != null && epubBox != null) {
                                        EpubPageView(
                                            vm = vm,
                                            document = content.document,
                                            pagination = pagination,
                                            page = p,
                                            isCurrent = isCurrent,
                                            annotations = annotations,
                                            marker = marker,
                                            ink = colors.ink,
                                            inverted = colors.isDark,
                                            marginLeftPx = epubBox.second,
                                            marginTopPx = epubBox.third,
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        }

                        if (settings.showPageNumber) {
                            Footer(
                                left = if (content is ReaderContent.Epub) sectionTitle else null,
                                right = "${page + 1} / ${state.pageCount}",
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(
                                        horizontal = with(density) { (epubBox?.second?.toDp()) ?: 16.dp },
                                    )
                                    .padding(bottom = 8.dp),
                            )
                        }

                        // Handles and the floating bar live above the page but take no touches
                        // themselves, except for the bar's own buttons.
                        if (selecting) SelectionHandles(marker.handlePositions())
                        if (selecting || activeMark != null) {
                            val targets = marker.targetRects()
                            val markEntity = state.marks.firstOrNull { it.entity.id == activeMark }?.entity
                            if (targets.isNotEmpty() && (selecting || markEntity != null)) {
                                SelectionToolbar(
                                    targets = targets,
                                    selectedColor = markEntity
                                        ?.takeIf { it.kind == MarkKind.HIGHLIGHT }
                                        ?.let { HighlightColor.fromKey(it.color) },
                                    onColor = { c ->
                                        when {
                                            selecting -> marker.commitSelection(c)
                                            markEntity != null -> {
                                                marker.color = c
                                                marker.onColorUsed(c)
                                                if (markEntity.kind == MarkKind.HIGHLIGHT) {
                                                    vm.setMarkColor(markEntity.id, c.key)
                                                } else {
                                                    // Painting a saved point turns it into a highlight.
                                                    val a = markEntity.anchor
                                                    vm.deleteMark(markEntity.id)
                                                    vm.saveHighlight(a.chapter, a.startOffset, a.endOffset, c.key) {}
                                                    marker.dismiss()
                                                }
                                            }
                                        }
                                    },
                                    actions = toolbarActions(
                                        selecting = selecting,
                                        note = {
                                            if (selecting) {
                                                val s = marker.selection
                                                val anchor = s?.let { vm.anchorFor(it.scope, it.start, it.end) }
                                                if (s != null && anchor != null) {
                                                    // A note on a passage also highlights it, as the passage is what it's about.
                                                    val c = marker.color
                                                    marker.commitSelection(c) { id ->
                                                        editor = EditorRequest.NewNote(bookId, anchor, id, c.swatch(colors.isDark))
                                                    }
                                                }
                                            } else if (markEntity != null) {
                                                val linked = state.notes.firstOrNull { it.entity.highlightId == markEntity.id }
                                                val bar = HighlightColor.fromKey(markEntity.color).swatch(colors.isDark)
                                                editor = if (linked != null) {
                                                    EditorRequest.EditNote(linked.entity, bar)
                                                } else {
                                                    EditorRequest.NewNote(bookId, markEntity.anchor, markEntity.id, bar)
                                                }
                                            }
                                        },
                                        copy = {
                                            val text = marker.selectedText() ?: markEntity?.anchor?.quote
                                            if (text != null) copyText(context, TextAnchors.displayText(text))
                                            marker.dismiss()
                                        },
                                        share = {
                                            val text = marker.selectedText() ?: markEntity?.anchor?.quote
                                            if (text != null && book != null) shareText(context, shareBody(text, book))
                                            marker.dismiss()
                                        },
                                        point = { marker.commitPoint() },
                                        delete = {
                                            markEntity?.let { vm.deleteMark(it.id) }
                                            marker.dismiss()
                                            hint = ReaderHint("Grifo removido")
                                        },
                                    ),
                                    containerSize = IntSize(fullW, fullH),
                                )
                            }
                        }

                    }
                }
            }
        }

        if (book != null && ready) {
            ReaderMenu(
                visible = menuVisible,
                title = book.title,
                subtitle = book.author,
                page = page,
                pageCount = state.pageCount,
                sectionTitle = sectionTitle,
                bookmarked = bookmarked,
                markerMode = settings.markerMode,
                annotatedPages = annotatedPages,
                onBack = onBack,
                onToggleBookmark = { interaction++; toggleFavorite() },
                onToggleMarkerMode = {
                    interaction++
                    val on = !settings.markerMode
                    scope.launch { container.settings.setMarkerMode(on) }
                    hint = ReaderHint(if (on) "Modo marca-texto: arraste sobre o texto para grifar" else "Modo marca-texto desligado")
                },
                onNewNote = { newPageNote() },
                onSearch = { sheet = ReaderSheet.SEARCH },
                onContents = { vm.ensureToc(); sheet = ReaderSheet.CONTENTS },
                onKnowledge = { sheet = ReaderSheet.KNOWLEDGE },
                onAppearance = { sheet = ReaderSheet.APPEARANCE },
                onSeek = { target -> interaction++; turnState.jumpTo(target) },
                onInteraction = { interaction++ },
            )
        }

        val openSheet = sheet
        if (openSheet != null && book != null) {
            val sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = openSheet != ReaderSheet.CONTENTS,
            )
            ModalBottomSheet(
                onDismissRequest = { sheet = null },
                sheetState = sheetState,
                containerColor = colors.raised,
                contentColor = colors.ink,
                scrimColor = Color.Black.copy(alpha = 0.28f),
                dragHandle = { BottomSheetDefaults.DragHandle(color = colors.hairline) },
            ) {
                when (openSheet) {
                    ReaderSheet.CONTENTS -> ContentsSheet(state.toc, page, onSelect = ::jump)
                    ReaderSheet.KNOWLEDGE -> {
                        val knowledgeVm: KnowledgeViewModel = viewModel(factory = KnowledgeViewModel.factory(container, bookId))
                        val knowledgeState by knowledgeVm.state.collectAsStateWithLifecycle()
                        KnowledgePanel(
                            state = knowledgeState,
                            vm = knowledgeVm,
                            pageNumber = vm::pageOf,
                            isOrphan = { item ->
                                when (item) {
                                    is KnowledgeItem.Highlight -> state.marks.any { it.entity.id == item.entity.id && it.orphan }
                                    is KnowledgeItem.Note -> state.notes.any { it.entity.id == item.entity.id && it.orphan }
                                    is KnowledgeItem.Favorite -> false
                                }
                            },
                            onOpen = { item -> container.pendingJump.value = BookJump(bookId, item.anchor) },
                            pageActions = PanelPageActions(
                                page = page,
                                favorited = bookmarked,
                                onToggleFavorite = { toggleFavorite() },
                                onNewNote = { newPageNote() },
                            ),
                            modifier = Modifier.fillMaxHeight(0.9f),
                        )
                    }
                    ReaderSheet.SEARCH -> SearchSheet(searchState, onSearch = vm::search, onSelect = ::jump)
                    ReaderSheet.APPEARANCE -> AppearanceSheet(
                        book = book,
                        isEpub = content is ReaderContent.Epub,
                        isDark = isDark,
                        settings = settings,
                        actions = remember {
                            AppearanceActions(
                                setTheme = { scope.launch { container.settings.setTheme(it) } },
                                setHighContrast = { scope.launch { container.settings.setHighContrast(it) } },
                                setBrightness = { scope.launch { container.settings.setBrightness(it) } },
                                setAnimation = { scope.launch { container.settings.setPageAnimation(it) } },
                                setAnimationSpeed = { scope.launch { container.settings.setAnimationSpeed(it) } },
                                setPageSound = { scope.launch { container.settings.setPageSound(it) } },
                            )
                        },
                        onBookChange = vm::updateBookSettings,
                    )
                }
            }
        }

        // Above the menu, which covers the bottom of the page while it's open.
        hint?.let { current ->
            HintPill(
                current,
                onAction = {
                    current.action?.invoke()
                    hint = null
                },
                modifier = if (menuVisible) {
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp)
                } else {
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 44.dp)
                },
            )
        }

        editor?.let { request ->
            AnnotationEditorSheet(
                request = request,
                knowledge = vm.knowledge,
                scope = container.appScope,
                pageNumber = vm::pageOf,
                onDismiss = {
                    editor = null
                    marker.dismiss()
                },
            )
        }
    }
}

/** A short message over the page, with an optional action. */
private class ReaderHint(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

private const val HINT_MS = 2200L
private const val HINT_WITH_ACTION_MS = 4000L
private const val MARK_OPTIONS_TIMEOUT_MS = 6000L

@Composable
private fun HintPill(hint: ReaderHint, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalReaderColors.current
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(colors.ink)
            .padding(start = 16.dp, end = if (hint.action != null) 6.dp else 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(hint.text, style = MaterialTheme.typography.labelMedium, color = colors.paper, modifier = Modifier.padding(vertical = 4.dp))
        if (hint.action != null && hint.actionLabel != null) {
            Text(
                hint.actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = colors.paper,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

private fun toolbarActions(
    selecting: Boolean,
    note: () -> Unit,
    copy: () -> Unit,
    share: () -> Unit,
    point: () -> Unit,
    delete: () -> Unit,
): List<ToolbarAction> = buildList {
    add(ToolbarAction(Icons.AutoMirrored.Outlined.NoteAdd, "Anotar", note))
    add(ToolbarAction(Icons.Outlined.ContentCopy, "Copiar", copy))
    add(ToolbarAction(Icons.Outlined.Share, "Enviar", share))
    if (selecting) {
        add(ToolbarAction(Icons.Outlined.PushPin, "Marcar", point))
    } else {
        add(ToolbarAction(Icons.Outlined.DeleteOutline, "Remover", delete))
    }
}

private fun shareBody(text: String, book: BookEntity): String {
    val credit = listOfNotNull(book.title, book.author).joinToString(", ")
    return "“${TextAnchors.displayText(text)}”\n\n$credit"
}

@Composable
private fun Footer(left: String?, right: String, modifier: Modifier = Modifier) {
    val colors = LocalReaderColors.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            left.orEmpty(),
            style = PageNumberStyle,
            color = colors.secondaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 16.dp),
        )
        Text(right, style = PageNumberStyle, color = colors.secondaryInk)
    }
}

@Composable
private fun CenterMessage(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = LocalReaderColors.current.secondaryInk,
        )
    }
}

@Composable
private fun ErrorView(message: String, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text("Não foi possível abrir", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, color = LocalReaderColors.current.secondaryInk, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onBack) { Text("Voltar à biblioteca") }
    }
}
