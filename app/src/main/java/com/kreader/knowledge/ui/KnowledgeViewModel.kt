package com.kreader.knowledge.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kreader.AppContainer
import com.kreader.data.db.BookEntity
import com.kreader.data.db.BookFormat
import com.kreader.knowledge.KnowledgeFilter
import com.kreader.knowledge.KnowledgeItem
import com.kreader.knowledge.KnowledgeItems
import com.kreader.knowledge.KnowledgeRepository
import com.kreader.knowledge.KnowledgeSort
import com.kreader.knowledge.KnowledgeType
import com.kreader.ui.theme.HighlightColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KnowledgeState(
    val book: BookEntity? = null,
    val all: List<KnowledgeItem> = emptyList(),
    val visible: List<KnowledgeItem> = emptyList(),
    val filter: KnowledgeFilter = KnowledgeFilter(),
    val loaded: Boolean = false,
) {
    fun count(type: KnowledgeType): Int = all.count { it.type == type }

    /** How many rows the unfiltered list has. */
    val total: Int get() = all.count { !KnowledgeItems.isShownInsideHighlight(it) }
}

/** State of one book's knowledge center; the same panel shows in the reader and from the library. */
class KnowledgeViewModel(container: AppContainer, private val bookId: String) : ViewModel() {
    val knowledge: KnowledgeRepository = container.knowledge

    private val filter = MutableStateFlow(KnowledgeFilter())
    private val items = combine(
        knowledge.highlights(bookId),
        knowledge.notes(bookId),
        knowledge.favorites(bookId),
        container.library.observeBook(bookId),
    ) { highlights, notes, favorites, book ->
        book to KnowledgeItems.combine(highlights, notes, favorites, isPdf = book?.format == BookFormat.PDF)
    }

    val state: StateFlow<KnowledgeState> = combine(items, filter) { (book, all), f ->
        KnowledgeState(book, all, KnowledgeItems.filter(all, f), f, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KnowledgeState())

    fun setType(type: KnowledgeType?) = filter.update {
        it.copy(type = type, color = if (type == KnowledgeType.HIGHLIGHT) it.color else null)
    }

    fun setColor(color: String?) = filter.update { it.copy(color = color) }
    fun setQuery(query: String) = filter.update { it.copy(query = query) }
    fun setSort(sort: KnowledgeSort) = filter.update { it.copy(sort = sort) }

    fun recolor(item: KnowledgeItem.Highlight, color: HighlightColor) {
        viewModelScope.launch { knowledge.setHighlightColor(item.entity.id, color.key) }
    }

    fun delete(item: KnowledgeItem) {
        viewModelScope.launch {
            when (item) {
                is KnowledgeItem.Highlight -> knowledge.deleteHighlight(item.entity.id)
                is KnowledgeItem.Note -> knowledge.deleteNote(item.entity.id)
                is KnowledgeItem.Favorite -> knowledge.deleteFavorite(item.entity.id)
            }
        }
    }

    companion object {
        fun factory(container: AppContainer, bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer { KnowledgeViewModel(container, bookId) }
        }
    }
}
