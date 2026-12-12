package com.kreader.knowledge

import com.kreader.data.db.BookmarkEntity
import com.kreader.data.db.HighlightEntity
import com.kreader.data.db.MarkKind
import com.kreader.data.db.NoteEntity
import com.kreader.data.db.TextAnchorColumns
import com.kreader.search.TextSearch

/** The kinds of things a reader can keep from a book. */
enum class KnowledgeType { HIGHLIGHT, NOTE, FAVORITE, POINT }

/** One row of the book's knowledge center, whatever it came from. */
sealed interface KnowledgeItem {
    val key: String
    val type: KnowledgeType
    val anchor: TextAnchorColumns
    val createdAt: Long

    /** All the text a search looks at. */
    val searchable: String

    data class Highlight(val entity: HighlightEntity, val linkedNotes: List<NoteEntity>) : KnowledgeItem {
        override val key get() = "h${entity.id}"
        override val type get() = if (entity.kind == MarkKind.POINT) KnowledgeType.POINT else KnowledgeType.HIGHLIGHT
        override val anchor get() = entity.anchor
        override val createdAt get() = entity.createdAt
        override val searchable
            get() = entity.anchor.quote + " " + entity.anchor.section + " " +
                linkedNotes.joinToString(" ") { it.title + " " + it.body }
    }

    data class Note(val entity: NoteEntity) : KnowledgeItem {
        override val key get() = "n${entity.id}"
        override val type get() = KnowledgeType.NOTE
        override val anchor get() = entity.anchor
        override val createdAt get() = entity.createdAt
        override val searchable
            get() = entity.title + " " + entity.body + " " + entity.anchor.quote + " " + entity.anchor.section
    }

    data class Favorite(val entity: BookmarkEntity, override val anchor: TextAnchorColumns) : KnowledgeItem {
        override val key get() = "f${entity.id}"
        override val type get() = KnowledgeType.FAVORITE
        override val createdAt get() = entity.createdAt
        override val searchable get() = entity.comment + " " + entity.snippet + " " + entity.section
    }
}

/** Anchor of a favorite. For PDFs the position is the page; for EPUBs, the chapter and offset. */
fun BookmarkEntity.toAnchor(isPdf: Boolean): TextAnchorColumns = TextAnchorColumns(
    chapter = if (isPdf) page else chapter,
    section = section,
    startOffset = if (isPdf) 0 else offset,
    endOffset = if (isPdf) 0 else offset,
    pageHint = page,
)

enum class KnowledgeSort { POSITION, RECENT }

data class KnowledgeFilter(
    /** null = all kinds. */
    val type: KnowledgeType? = null,
    /** Palette key; only applies to highlights. */
    val color: String? = null,
    val query: String = "",
    val sort: KnowledgeSort = KnowledgeSort.POSITION,
)

object KnowledgeItems {

    /** Merges the three stores into one list. A note linked to a highlight also shows inside it. */
    fun combine(
        highlights: List<HighlightEntity>,
        notes: List<NoteEntity>,
        favorites: List<BookmarkEntity>,
        isPdf: Boolean,
    ): List<KnowledgeItem> {
        val notesByHighlight = notes.filter { it.highlightId != null }.groupBy { it.highlightId }
        return buildList {
            highlights.forEach { add(KnowledgeItem.Highlight(it, notesByHighlight[it.id].orEmpty())) }
            notes.forEach { add(KnowledgeItem.Note(it)) }
            favorites.forEach { add(KnowledgeItem.Favorite(it, it.toAnchor(isPdf))) }
        }
    }

    /**
     * A note attached to a highlight already shows inside that highlight's row, so a list of
     * everything doesn't repeat it. It still has its own row when listing only notes.
     */
    fun isShownInsideHighlight(item: KnowledgeItem): Boolean =
        item is KnowledgeItem.Note && item.entity.highlightId != null

    fun filter(items: List<KnowledgeItem>, filter: KnowledgeFilter): List<KnowledgeItem> {
        val query = TextSearch.fold(filter.query.trim())
        val kept = items.filter { item ->
            (if (filter.type == null) !isShownInsideHighlight(item) else item.type == filter.type) &&
                (filter.color == null || (item is KnowledgeItem.Highlight && item.type == KnowledgeType.HIGHLIGHT && item.entity.color == filter.color)) &&
                (query.isEmpty() || TextSearch.fold(item.searchable).contains(query))
        }
        return when (filter.sort) {
            KnowledgeSort.POSITION -> kept.sortedWith(
                compareBy<KnowledgeItem> { it.anchor.chapter }.thenBy { it.anchor.startOffset }.thenBy { it.createdAt },
            )
            KnowledgeSort.RECENT -> kept.sortedByDescending { it.createdAt }
        }
    }
}
