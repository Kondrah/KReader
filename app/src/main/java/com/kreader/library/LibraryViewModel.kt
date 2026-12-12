package com.kreader.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kreader.AppContainer
import com.kreader.data.db.BookEntity
import com.kreader.data.settings.LibrarySort
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryState(
    val loaded: Boolean = false,
    val books: List<BookEntity> = emptyList(),
    /** Most recently read book that isn't finished. */
    val continueReading: BookEntity? = null,
    /** Reading history (most recent first), excluding [continueReading]. */
    val recent: List<BookEntity> = emptyList(),
    val sort: LibrarySort = LibrarySort.RECENT,
    val grid: Boolean = true,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    private val library = container.library
    private val settings = container.settings

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    val state: StateFlow<LibraryState> = combine(library.books, settings.settings) { books, s ->
        val opened = books.filter { it.lastOpenedAt != null }.sortedByDescending { it.lastOpenedAt }
        val continueBook = opened.firstOrNull { it.progress < 0.995f } ?: opened.firstOrNull()
        LibraryState(
            loaded = true,
            books = sort(books, s.librarySort),
            continueReading = continueBook,
            recent = opened.filter { it.id != continueBook?.id }.take(10),
            sort = s.librarySort,
            grid = s.libraryGrid,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryState())

    private fun sort(books: List<BookEntity>, sort: LibrarySort): List<BookEntity> = when (sort) {
        LibrarySort.RECENT -> books.sortedWith(
            compareByDescending<BookEntity> { it.lastOpenedAt ?: 0L }.thenByDescending { it.addedAt },
        )
        LibrarySort.TITLE -> books.sortedBy { it.title.lowercase() }
        LibrarySort.ADDED -> books.sortedByDescending { it.addedAt }
        LibrarySort.PROGRESS -> books.sortedByDescending { it.progress }
    }

    fun import(uris: List<Uri>, onSingleImported: (String) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            var ok = 0
            var lastId: String? = null
            for (uri in uris) {
                try {
                    lastId = library.import(uri).id
                    ok++
                } catch (e: ImportException) {
                    _messages.emit(e.message ?: "Falha ao importar.")
                } catch (e: Exception) {
                    _messages.emit("Falha ao importar: ${e.message}")
                }
            }
            _importing.value = false
            when {
                ok == 1 && uris.size == 1 -> _messages.emit("Livro adicionado à biblioteca.")
                ok > 1 -> _messages.emit("$ok livros adicionados à biblioteca.")
            }
            if (ok == 1 && uris.size == 1) lastId?.let(onSingleImported)
        }
    }

    fun remove(book: BookEntity) {
        viewModelScope.launch {
            library.remove(book.id)
            _messages.emit("\"${book.title}\" removido da biblioteca.")
        }
    }

    fun setSort(sort: LibrarySort) {
        viewModelScope.launch { settings.setLibrarySort(sort) }
    }

    fun setGrid(grid: Boolean) {
        viewModelScope.launch { settings.setLibraryGrid(grid) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { LibraryViewModel(container) }
        }
    }
}
