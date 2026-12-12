package com.kreader.library

import android.content.Context
import com.kreader.data.db.BookFormat
import java.io.File

/** Locations of everything the app stores per book inside its private files directory. */
class BookStorage(context: Context) {
    private val root = context.filesDir
    private val booksDir = File(root, "books").apply { mkdirs() }
    private val coversDir = File(root, "covers").apply { mkdirs() }
    private val textDir = File(root, "text").apply { mkdirs() }

    fun bookFile(id: String, format: BookFormat): File =
        File(booksDir, "$id.${format.name.lowercase()}")

    fun coverFile(id: String): File = File(coversDir, "$id.png")

    /** Cached extracted text (PDF search index). */
    fun textIndexFile(id: String): File = File(textDir, "$id.txt")

    fun deleteAll(id: String) {
        BookFormat.entries.forEach { bookFile(id, it).delete() }
        coverFile(id).delete()
        textIndexFile(id).delete()
    }
}
