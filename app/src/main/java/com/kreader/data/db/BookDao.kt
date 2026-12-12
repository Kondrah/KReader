package com.kreader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observe(id: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: String): BookEntity?

    @Query("SELECT * FROM books WHERE fileName = :fileName AND fileSize = :fileSize LIMIT 1")
    suspend fun findDuplicate(fileName: String, fileSize: Long): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(book: BookEntity)

    @Query(
        """UPDATE books SET currentPage = :page, pageCount = :pageCount, progress = :progress,
           epubChapter = :chapter, epubOffset = :offset, lastOpenedAt = :time WHERE id = :id""",
    )
    suspend fun updatePosition(
        id: String,
        page: Int,
        pageCount: Int,
        progress: Float,
        chapter: Int,
        offset: Int,
        time: Long,
    )

    @Query("UPDATE books SET lastOpenedAt = :time WHERE id = :id")
    suspend fun markOpened(id: String, time: Long)

    @Query(
        """UPDATE books SET fontScale = :fontScale, lineSpacing = :lineSpacing,
           marginLevel = :marginLevel, serifFont = :serifFont, cropMargins = :cropMargins WHERE id = :id""",
    )
    suspend fun updateReadingSettings(
        id: String,
        fontScale: Float,
        lineSpacing: Float,
        marginLevel: Int,
        serifFont: Boolean,
        cropMargins: Boolean,
    )

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: String)
}
