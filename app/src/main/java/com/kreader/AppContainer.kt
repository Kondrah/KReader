package com.kreader

import android.content.Context
import android.net.Uri
import com.kreader.data.db.AppDatabase
import com.kreader.data.db.TextAnchorColumns
import com.kreader.data.settings.SettingsRepository
import com.kreader.knowledge.KnowledgeRepository
import com.kreader.library.BookImporter
import com.kreader.library.BookStorage
import com.kreader.library.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Hardware page-turn key events (volume keys) forwarded from the Activity to the reader. */
enum class PageKey { NEXT, PREVIOUS }

/** A request to open a book at a given place. */
data class BookJump(val bookId: String, val anchor: TextAnchorColumns)

/** Manual dependency container (small app: no DI framework needed). */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val density: Float = context.resources.displayMetrics.density
    private val appContext = context.applicationContext

    /** Single page-turn sound player, created on first use. */
    val pageSound by lazy { com.kreader.reader.PageSound(appContext) }

    private val database = AppDatabase.create(context)
    val settings = SettingsRepository(context)
    private val storage = BookStorage(context)
    private val importer = BookImporter(context, database.bookDao(), settings, storage)
    val library = LibraryRepository(database.bookDao(), importer, storage)
    val knowledge = KnowledgeRepository(database.highlightDao(), database.noteDao(), database.bookmarkDao())

    /** Documents received via "Abrir com", waiting to be imported by the UI. */
    val pendingOpen = MutableStateFlow<Uri?>(null)

    /** Where the reader should go when it opens (chosen in the book's knowledge center). */
    val pendingJump = MutableStateFlow<BookJump?>(null)

    /** True while the reader screen is visible (volume keys are only intercepted then). */
    val readerActive = MutableStateFlow(false)
    val pageKeys = MutableSharedFlow<PageKey>(extraBufferCapacity = 8)
}
