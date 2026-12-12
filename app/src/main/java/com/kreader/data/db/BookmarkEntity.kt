package com.kreader.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A favorite page. For PDFs [page] is authoritative; for EPUBs ([chapter], [offset]) is, and [page]
 * only records the page number at the time the favorite was created.
 */
@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId")],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val page: Int,
    val chapter: Int = 0,
    val offset: Int = 0,
    val snippet: String = "",
    val createdAt: Long,
    /** The reader's own description of why this page matters. */
    @ColumnInfo(defaultValue = "") val comment: String = "",
    /** Chapter/section title at creation time, for grouping. */
    @ColumnInfo(defaultValue = "") val section: String = "",
)
