package com.kreader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapter, startOffset")
    fun observeForBook(bookId: String): Flow<List<HighlightEntity>>

    @Insert
    suspend fun insert(highlight: HighlightEntity): Long

    @Query("UPDATE highlights SET color = :color, updatedAt = :now WHERE id = :id")
    suspend fun updateColor(id: Long, color: String, now: Long)

    @Query("UPDATE highlights SET startOffset = :start, endOffset = :end WHERE id = :id")
    suspend fun updateOffsets(id: Long, start: Int, end: Int)

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM highlights WHERE id IN (:ids)")
    suspend fun deleteAll(ids: List<Long>)

    /** Keeps the notes of the highlights being merged attached to the highlight that replaces them. */
    @Query("UPDATE notes SET highlightId = :target WHERE highlightId IN (:sources)")
    suspend fun repointNotes(sources: List<Long>, target: Long)

    /** Atomically replaces [replaced] with [merged], which is how overlapping highlights combine. */
    @Transaction
    suspend fun insertReplacing(merged: HighlightEntity, replaced: List<Long>): Long {
        val id = insert(merged)
        if (replaced.isNotEmpty()) {
            repointNotes(replaced, id)
            deleteAll(replaced)
        }
        return id
    }
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE bookId = :bookId ORDER BY chapter, startOffset, createdAt")
    fun observeForBook(bookId: String): Flow<List<NoteEntity>>

    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Query("UPDATE notes SET startOffset = :start, endOffset = :end WHERE id = :id")
    suspend fun updateOffsets(id: Long, start: Int, end: Int)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: Long)
}
