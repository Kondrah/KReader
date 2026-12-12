package com.kreader.knowledge

import com.kreader.data.db.BookmarkDao
import com.kreader.data.db.BookmarkEntity
import com.kreader.data.db.HighlightDao
import com.kreader.data.db.HighlightEntity
import com.kreader.data.db.NoteDao
import com.kreader.data.db.NoteEntity
import kotlinx.coroutines.flow.Flow

/**
 * Single entry point for what the reader builds around a book: highlights, saved points, notes and
 * favorite pages. Everything is keyed by book, so books can't interfere with each other, and
 * deleting a book cascades to all of it.
 */
class KnowledgeRepository(
    private val highlightDao: HighlightDao,
    private val noteDao: NoteDao,
    private val bookmarkDao: BookmarkDao,
) {
    fun highlights(bookId: String): Flow<List<HighlightEntity>> = highlightDao.observeForBook(bookId)
    fun notes(bookId: String): Flow<List<NoteEntity>> = noteDao.observeForBook(bookId)
    fun favorites(bookId: String): Flow<List<BookmarkEntity>> = bookmarkDao.observeForBook(bookId)

    /** Saves [highlight] in place of the highlights it overlaps, whose notes move over to it. */
    suspend fun saveHighlight(highlight: HighlightEntity, replacing: List<Long>): Long =
        highlightDao.insertReplacing(highlight, replacing)

    suspend fun setHighlightColor(id: Long, color: String) =
        highlightDao.updateColor(id, color, System.currentTimeMillis())

    suspend fun repairHighlight(id: Long, start: Int, end: Int) = highlightDao.updateOffsets(id, start, end)

    /** The notes that referenced it stay, with their own anchor, thanks to ON DELETE SET NULL. */
    suspend fun deleteHighlight(id: Long) = highlightDao.delete(id)

    suspend fun addNote(note: NoteEntity): Long = noteDao.insert(note)
    suspend fun updateNote(note: NoteEntity) = noteDao.update(note)
    suspend fun repairNote(id: Long, start: Int, end: Int) = noteDao.updateOffsets(id, start, end)
    suspend fun deleteNote(id: Long) = noteDao.delete(id)

    suspend fun addFavorite(bookmark: BookmarkEntity): Long = bookmarkDao.insert(bookmark)
    suspend fun setFavoriteComment(id: Long, comment: String) = bookmarkDao.updateComment(id, comment)
    suspend fun deleteFavorite(id: Long) = bookmarkDao.delete(id)
}
