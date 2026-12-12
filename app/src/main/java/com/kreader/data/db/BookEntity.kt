package com.kreader.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class BookFormat { PDF, EPUB }

/**
 * A book imported into the library. The file itself is copied into app-private storage
 * ([filePath]) so it stays readable offline even if the original is moved or deleted.
 *
 * Reading position:
 *  - PDF uses [currentPage] directly.
 *  - EPUB pages depend on font/margins, so the stable anchor is ([epubChapter], [epubOffset]);
 *    [currentPage]/[pageCount] hold the last computed pagination for display purposes.
 *
 * The last block of columns are per-book reading settings ("lembrar configurações de cada livro").
 */
@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val filePath: String,
    val fileName: String,
    val fileSize: Long,
    val coverPath: String?,
    val pageCount: Int,
    val currentPage: Int = 0,
    val progress: Float = 0f,
    val epubChapter: Int = 0,
    val epubOffset: Int = 0,
    val addedAt: Long,
    val lastOpenedAt: Long? = null,
    // Per-book reading settings
    val fontScale: Float,
    val lineSpacing: Float,
    val marginLevel: Int,
    val serifFont: Boolean,
    val cropMargins: Boolean,
) {
    val hasStarted: Boolean get() = lastOpenedAt != null
    val progressPercent: Int get() = (progress * 100f).toInt().coerceIn(0, 100)
}
