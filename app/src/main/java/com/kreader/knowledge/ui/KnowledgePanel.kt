package com.kreader.knowledge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kreader.data.db.TextAnchorColumns
import com.kreader.knowledge.KnowledgeItem
import com.kreader.knowledge.KnowledgeSort
import com.kreader.knowledge.KnowledgeType
import com.kreader.knowledge.TextAnchors
import com.kreader.ui.components.Hairline
import com.kreader.ui.components.relativeTime
import com.kreader.ui.theme.HighlightColor
import com.kreader.ui.theme.LocalReaderColors

/** Shortcuts on the current page, offered when the panel opens from inside the reader. */
class PanelPageActions(
    val page: Int,
    val favorited: Boolean,
    val onToggleFavorite: () -> Unit,
    val onNewNote: () -> Unit,
)

private fun typeLabel(type: KnowledgeType?): String = when (type) {
    null -> "Tudo"
    KnowledgeType.HIGHLIGHT -> "Grifos"
    KnowledgeType.NOTE -> "Anotações"
    KnowledgeType.FAVORITE -> "Favoritos"
    KnowledgeType.POINT -> "Marcações"
}

/**
 * Everything saved from one book: filter by kind and color, search all the text, sort by place or
 * date, and go back to the exact spot. Works without the book being open.
 */
@Composable
fun KnowledgePanel(
    state: KnowledgeState,
    vm: KnowledgeViewModel,
    pageNumber: (TextAnchorColumns) -> Int,
    isOrphan: (KnowledgeItem) -> Boolean,
    onOpen: (KnowledgeItem) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = "Central do livro",
    pageActions: PanelPageActions? = null,
) {
    val colors = LocalReaderColors.current
    val scope = rememberCoroutineScope()
    var editor by remember { mutableStateOf<EditorRequest?>(null) }
    var pendingDelete by remember { mutableStateOf<KnowledgeItem?>(null) }
    val filter = state.filter

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (title != null) Text(title, style = MaterialTheme.typography.headlineSmall)
                Text(
                    summary(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk,
                )
            }
            SortMenu(filter.sort, vm::setSort)
        }

        if (pageActions != null) {
            Row(
                Modifier.padding(horizontal = 24.dp).padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = pageActions.onToggleFavorite, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(
                        if (pageActions.favorited) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (pageActions.favorited) "Favoritada" else "Favoritar", maxLines = 1)
                }
                OutlinedButton(onClick = pageActions.onNewNote, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Anotar", maxLines = 1)
                }
            }
            Text(
                "Na página ${pageActions.page + 1}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
                modifier = Modifier.padding(start = 24.dp, top = 4.dp),
            )
        }

        OutlinedTextField(
            value = filter.query,
            onValueChange = vm::setQuery,
            singleLine = true,
            placeholder = { Text("Pesquisar nas anotações", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { vm.setQuery("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Limpar pesquisa")
                    }
                }
            },
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.ink,
                unfocusedBorderColor = colors.hairline,
                cursorColor = colors.ink,
            ),
            modifier = Modifier.padding(horizontal = 24.dp).padding(top = 12.dp).fillMaxWidth(),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            val types = listOf(null, KnowledgeType.HIGHLIGHT, KnowledgeType.NOTE, KnowledgeType.FAVORITE, KnowledgeType.POINT)
            items(types) { t ->
                val count = if (t == null) state.total else state.count(t)
                FilterPill("${typeLabel(t)} $count", selected = filter.type == t, onClick = { vm.setType(t) })
            }
        }

        if (filter.type == KnowledgeType.HIGHLIGHT) {
            Row(
                Modifier.padding(horizontal = 24.dp).padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HighlightColor.entries.forEach { c ->
                    val selected = filter.color == c.key
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .then(if (selected) Modifier.border(2.dp, colors.ink, CircleShape) else Modifier)
                            .clickable(role = Role.RadioButton, onClickLabel = "Filtrar por ${c.label}") {
                                vm.setColor(if (selected) null else c.key)
                            }
                            .semantics { this.selected = selected }
                            .padding(5.dp)
                            .background(c.swatch(colors.isDark), CircleShape),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Hairline()

        if (state.visible.isEmpty() && state.loaded) {
            Text(
                emptyMessage(state),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryInk,
                modifier = Modifier.padding(24.dp),
            )
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                var lastSection: String? = null
                state.visible.forEach { item ->
                    val section = item.anchor.section
                    if (filter.sort == KnowledgeSort.POSITION && section.isNotBlank() && section != lastSection) {
                        item(key = "section-$section-${item.key}") {
                            Text(
                                section.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 2.dp),
                            )
                        }
                    }
                    if (section.isNotBlank()) lastSection = section
                    item(key = item.key) {
                        KnowledgeRow(
                            item = item,
                            page = pageNumber(item.anchor),
                            orphan = isOrphan(item),
                            onOpen = { onOpen(item) },
                            onEdit = { editor = editRequest(item, state.book?.id, colors.isDark) },
                            onSetColor = { c -> (item as? KnowledgeItem.Highlight)?.let { h -> vm.recolor(h, c) } },
                            onDelete = {
                                val keepsWriting = item is KnowledgeItem.Note ||
                                    (item is KnowledgeItem.Favorite && item.entity.comment.isNotBlank())
                                if (keepsWriting) pendingDelete = item else vm.delete(item)
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    editor?.let { request ->
        AnnotationEditorSheet(
            request = request,
            knowledge = vm.knowledge,
            scope = scope,
            pageNumber = pageNumber,
            onDismiss = { editor = null },
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = colors.raised,
            titleContentColor = colors.ink,
            textContentColor = colors.secondaryInk,
            title = { Text(if (item is KnowledgeItem.Note) "Excluir esta anotação?" else "Remover este favorito?") },
            text = { Text(if (item is KnowledgeItem.Note) "O grifo do trecho, se houver, continua no livro." else "O comentário escrito será perdido.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(item); pendingDelete = null }) { Text("Excluir", color = colors.ink) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancelar", color = colors.secondaryInk) }
            },
        )
    }
}

private fun summary(state: KnowledgeState): String {
    val shown = state.visible.size
    val total = state.total
    return when {
        total == 0 -> "Nada salvo ainda"
        shown == total -> if (total == 1) "1 item" else "$total itens"
        else -> "$shown de $total itens"
    }
}

private fun emptyMessage(state: KnowledgeState): String = when {
    state.all.isEmpty() -> "Durante a leitura, pressione o texto e arraste o dedo para grifar. Tudo o que você salvar aparece aqui."
    state.filter.query.isNotBlank() -> "Nada encontrado para \"${state.filter.query.trim()}\"."
    else -> "Nada aqui com este filtro."
}

private fun editRequest(item: KnowledgeItem, bookId: String?, dark: Boolean): EditorRequest? = when (item) {
    is KnowledgeItem.Note -> EditorRequest.EditNote(item.entity)
    is KnowledgeItem.Favorite -> EditorRequest.FavoriteComment(item.entity)
    is KnowledgeItem.Highlight -> {
        val existing = item.linkedNotes.firstOrNull()
        val bar = HighlightColor.fromKey(item.entity.color).swatch(dark)
        when {
            existing != null -> EditorRequest.EditNote(existing, bar)
            bookId != null -> EditorRequest.NewNote(bookId, item.anchor, item.entity.id, bar)
            else -> null
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalReaderColors.current
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .then(if (selected) Modifier.background(colors.ink) else Modifier.border(1.dp, colors.hairline, shape))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 34.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) colors.paper else colors.ink)
    }
}

@Composable
private fun SortMenu(sort: KnowledgeSort, onSort: (KnowledgeSort) -> Unit) {
    val colors = LocalReaderColors.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Ordenar")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.raised) {
            listOf(KnowledgeSort.POSITION to "Ordem do livro", KnowledgeSort.RECENT to "Mais recentes").forEach { (s, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { onSort(s); open = false },
                    trailingIcon = { if (s == sort) Icon(Icons.Outlined.Check, contentDescription = "Selecionado") },
                )
            }
        }
    }
}

@Composable
private fun KnowledgeRow(
    item: KnowledgeItem,
    page: Int,
    orphan: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onSetColor: (HighlightColor) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalReaderColors.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClickLabel = "Ir para a página ${page + 1}", onClick = onOpen)
            .padding(start = 24.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Leading(item)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            when (item) {
                is KnowledgeItem.Highlight -> {
                    Text(
                        TextAnchors.displayText(item.entity.anchor.quote),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                    item.linkedNotes.firstOrNull()?.let { note ->
                        Text(
                            note.title.ifBlank { note.body },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                is KnowledgeItem.Note -> {
                    if (item.entity.title.isNotBlank()) {
                        Text(item.entity.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (item.entity.body.isNotBlank()) {
                        Text(item.entity.body, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    val quote = TextAnchors.displayText(item.entity.anchor.quote)
                    if (quote.isNotEmpty()) {
                        Text(
                            quote,
                            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                            color = colors.secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                is KnowledgeItem.Favorite -> {
                    Text("Página ${page + 1}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    if (item.entity.comment.isNotBlank()) {
                        Text(item.entity.comment, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    if (item.entity.snippet.isNotBlank()) {
                        Text(
                            item.entity.snippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            val place = if (orphan) "Trecho não localizado" else "p. ${page + 1}"
            Text(
                "$place · ${relativeTime(item.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "Opções", tint = colors.secondaryInk)
            }
            RowMenu(item, menu, onDismiss = { menu = false }, onEdit, onSetColor, onDelete)
        }
    }
    Hairline(Modifier.padding(horizontal = 24.dp))
}

@Composable
private fun Leading(item: KnowledgeItem) {
    val colors = LocalReaderColors.current
    when (item) {
        is KnowledgeItem.Highlight -> if (item.type == KnowledgeType.POINT) {
            Icon(Icons.Outlined.PushPin, contentDescription = "Marcação", tint = colors.secondaryInk, modifier = Modifier.size(18.dp))
        } else {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(HighlightColor.fromKey(item.entity.color).swatch(colors.isDark)),
            )
        }
        is KnowledgeItem.Note -> Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = "Anotação", tint = colors.secondaryInk, modifier = Modifier.size(18.dp))
        is KnowledgeItem.Favorite -> Icon(Icons.Outlined.Bookmark, contentDescription = "Favorito", tint = colors.secondaryInk, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun RowMenu(
    item: KnowledgeItem,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onSetColor: (HighlightColor) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalReaderColors.current
    val context = LocalContext.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = colors.raised) {
        val editLabel = when (item) {
            is KnowledgeItem.Note -> "Editar"
            is KnowledgeItem.Favorite -> if (item.entity.comment.isBlank()) "Adicionar comentário" else "Editar comentário"
            is KnowledgeItem.Highlight -> if (item.linkedNotes.isEmpty()) "Anotar" else "Editar anotação"
        }
        DropdownMenuItem(text = { Text(editLabel) }, onClick = { onDismiss(); onEdit() })
        val text = when (item) {
            is KnowledgeItem.Highlight -> TextAnchors.displayText(item.anchor.quote)
            is KnowledgeItem.Note -> item.entity.body
            is KnowledgeItem.Favorite -> item.entity.comment.ifBlank { item.entity.snippet }
        }
        if (text.isNotBlank()) {
            DropdownMenuItem(text = { Text("Copiar") }, onClick = { onDismiss(); copyText(context, text) })
        }
        if (item is KnowledgeItem.Highlight && item.type == KnowledgeType.HIGHLIGHT) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                HighlightColor.entries.forEach { c ->
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Mudar para ${c.label}") { onDismiss(); onSetColor(c) }
                            .then(if (c.key == item.entity.color) Modifier.border(2.dp, colors.ink, CircleShape) else Modifier)
                            .padding(7.dp)
                            .background(c.swatch(colors.isDark), CircleShape),
                    )
                }
            }
        }
        DropdownMenuItem(text = { Text("Excluir") }, onClick = { onDismiss(); onDelete() })
    }
}
