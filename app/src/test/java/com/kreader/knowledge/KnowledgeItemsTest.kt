package com.kreader.knowledge

import com.kreader.data.db.BookmarkEntity
import com.kreader.data.db.HighlightEntity
import com.kreader.data.db.MarkKind
import com.kreader.data.db.NoteEntity
import com.kreader.data.db.TextAnchorColumns
import org.junit.Assert.assertEquals
import org.junit.Test

class KnowledgeItemsTest {
    private fun anchor(chapter: Int, start: Int, quote: String = "", section: String = "") =
        TextAnchorColumns(chapter = chapter, section = section, startOffset = start, endOffset = start + quote.length, quote = quote, pageHint = chapter)

    private val highlights = listOf(
        HighlightEntity(1, "b", anchor(2, 50, "A virtude é o caminho", "Livro II"), color = "amber", createdAt = 100, updatedAt = 100),
        HighlightEntity(2, "b", anchor(1, 10, "Sócrates responde", "Livro I"), color = "blue", createdAt = 300, updatedAt = 300),
        HighlightEntity(3, "b", anchor(3, 5, "Um ponto salvo"), kind = MarkKind.POINT, color = "", createdAt = 50, updatedAt = 50),
    )
    private val notes = listOf(
        NoteEntity(10, "b", anchor(2, 50, "A virtude é o caminho"), highlightId = 1, title = "Tese central", body = "Comparar com Aristóteles", createdAt = 200, updatedAt = 200),
        NoteEntity(11, "b", anchor(0, 0), title = "", body = "Página para reler", createdAt = 400, updatedAt = 400),
    )
    private val favorites = listOf(
        BookmarkEntity(20, "b", page = 9, chapter = 4, offset = 30, snippet = "Trecho da página", createdAt = 150, comment = "Importante"),
    )
    private val all = KnowledgeItems.combine(highlights, notes, favorites, isPdf = false)

    private fun keys(filter: KnowledgeFilter) = KnowledgeItems.filter(all, filter).map { it.key }

    @Test
    fun eachKindIsClassified() {
        assertEquals(listOf("h2", "h1"), keys(KnowledgeFilter(type = KnowledgeType.HIGHLIGHT)))
        assertEquals(listOf("h3"), keys(KnowledgeFilter(type = KnowledgeType.POINT)))
        assertEquals(listOf("n11", "n10"), keys(KnowledgeFilter(type = KnowledgeType.NOTE)))
        assertEquals(listOf("f20"), keys(KnowledgeFilter(type = KnowledgeType.FAVORITE)))
    }

    @Test
    fun defaultOrderFollowsTheBook() {
        assertEquals(listOf("n11", "h2", "h1", "h3", "f20"), keys(KnowledgeFilter()))
    }

    @Test
    fun aLinkedNoteIsNotRepeatedInTheFullListButIsListedAmongNotes() {
        assertEquals(false, keys(KnowledgeFilter()).contains("n10"))
        assertEquals(true, keys(KnowledgeFilter(type = KnowledgeType.NOTE)).contains("n10"))
    }

    @Test
    fun canSortByMostRecent() {
        assertEquals("n11", keys(KnowledgeFilter(sort = KnowledgeSort.RECENT)).first())
        assertEquals("h3", keys(KnowledgeFilter(sort = KnowledgeSort.RECENT)).last())
    }

    @Test
    fun colorFilterKeepsOnlyHighlightsOfThatColor() {
        assertEquals(listOf("h2"), keys(KnowledgeFilter(color = "blue")))
    }

    @Test
    fun searchIgnoresAccentsAndCaseAndLooksEverywhere() {
        assertEquals(listOf("h2"), keys(KnowledgeFilter(query = "socrates")))
        // A note's text also finds the highlight it's attached to.
        assertEquals(listOf("h1"), keys(KnowledgeFilter(query = "ARISTOTELES")))
        assertEquals(listOf("n10"), keys(KnowledgeFilter(query = "ARISTOTELES", type = KnowledgeType.NOTE)))
        assertEquals(listOf("f20"), keys(KnowledgeFilter(query = "importante")))
        assertEquals(emptyList<String>(), keys(KnowledgeFilter(query = "nada disso")))
    }

    @Test
    fun aFavoriteInAPdfIsPlacedByItsPage() {
        val pdf = BookmarkEntity(21, "b", page = 12, createdAt = 1)
        assertEquals(12, pdf.toAnchor(isPdf = true).chapter)
        val epub = BookmarkEntity(22, "b", page = 12, chapter = 3, offset = 77, createdAt = 1)
        assertEquals(3, epub.toAnchor(isPdf = false).chapter)
        assertEquals(77, epub.toAnchor(isPdf = false).startOffset)
    }
}
