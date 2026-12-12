package com.kreader.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Where something lives in a book, independently of how the book is currently paginated.
 *
 * Follows the W3C Web Annotation selectors: a *position* ([chapter], [startOffset], [endOffset])
 * that is fast to use, plus a *quote* ([quote] with [prefix]/[suffix]) that can find the passage
 * again if the offsets ever stop matching (see `TextAnchors.resolve`).
 *
 *  - EPUB: [chapter] is the spine index and offsets index the chapter's plain text, so they don't
 *    change with font size, margins or screen. [chapterRef] is the spine path of that chapter.
 *  - PDF: [chapter] is the page index and offsets index the text extracted from that page.
 *    [rects] keeps the passage's boxes in PDF points so it can be drawn without parsing the PDF.
 *
 * [pageHint] is the page number at creation time. It is only a label for screens that have no
 * pagination at hand (the library); it is never used to find the passage in an EPUB.
 * An empty [quote] means the anchor points to a page rather than to a passage.
 */
data class TextAnchorColumns(
    val chapter: Int,
    @ColumnInfo(defaultValue = "") val chapterRef: String = "",
    @ColumnInfo(defaultValue = "") val section: String = "",
    val startOffset: Int,
    val endOffset: Int,
    @ColumnInfo(defaultValue = "") val quote: String = "",
    @ColumnInfo(defaultValue = "") val prefix: String = "",
    @ColumnInfo(defaultValue = "") val suffix: String = "",
    val pageHint: Int,
    @ColumnInfo(defaultValue = "") val rects: String = "",
)

/** What a row of [HighlightEntity] represents. */
object MarkKind {
    /** A passage painted with a marker color. */
    const val HIGHLIGHT = "highlight"

    /** A point of interest: a passage saved without painting it (dotted underline). */
    const val POINT = "point"
}

/** A highlighted passage or a saved point (see [MarkKind]). */
@Entity(
    tableName = "highlights",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId"), Index("bookId", "chapter")],
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    @Embedded val anchor: TextAnchorColumns,
    @ColumnInfo(defaultValue = MarkKind.HIGHLIGHT) val kind: String = MarkKind.HIGHLIGHT,
    /** Key of a palette color; stored as text so the palette can change without a migration. */
    val color: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * A note about a passage or a page. It carries its own copy of the anchor and only a weak link
 * to a highlight: removing the highlight keeps the note (and removing the note keeps the highlight).
 */
@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = HighlightEntity::class,
            parentColumns = ["id"],
            childColumns = ["highlightId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("bookId"), Index("highlightId")],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    @Embedded val anchor: TextAnchorColumns,
    val highlightId: Long? = null,
    @ColumnInfo(defaultValue = "") val title: String = "",
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
)
