package com.kreader.knowledge.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kreader.data.db.BookmarkEntity
import com.kreader.data.db.NoteEntity
import com.kreader.data.db.TextAnchorColumns
import com.kreader.knowledge.KnowledgeRepository
import com.kreader.knowledge.TextAnchors
import com.kreader.ui.theme.LocalReaderColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the editor sheet is writing. */
sealed interface EditorRequest {
    /** A new note about a passage or (with an empty quote) a page. */
    data class NewNote(val bookId: String, val anchor: TextAnchorColumns, val highlightId: Long? = null, val barColor: Color? = null) : EditorRequest
    data class EditNote(val note: NoteEntity, val barColor: Color? = null) : EditorRequest
    data class FavoriteComment(val favorite: BookmarkEntity) : EditorRequest
}

/**
 * A sheet that is comfortable for one line or many paragraphs. Writing is never lost: closing the
 * sheet in any way saves what's there, and an empty new note simply isn't created.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationEditorSheet(
    request: EditorRequest,
    knowledge: KnowledgeRepository,
    scope: CoroutineScope,
    pageNumber: (TextAnchorColumns) -> Int,
    onDismiss: () -> Unit,
) {
    val colors = LocalReaderColors.current
    val isFavorite = request is EditorRequest.FavoriteComment
    var title by remember(request) { mutableStateOf((request as? EditorRequest.EditNote)?.note?.title.orEmpty()) }
    var body by remember(request) {
        mutableStateOf(
            when (request) {
                is EditorRequest.EditNote -> request.note.body
                is EditorRequest.FavoriteComment -> request.favorite.comment
                is EditorRequest.NewNote -> ""
            },
        )
    }
    var deleted by remember(request) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saved by remember(request) { mutableStateOf(false) }

    val anchor = when (request) {
        is EditorRequest.NewNote -> request.anchor
        is EditorRequest.EditNote -> request.note.anchor
        is EditorRequest.FavoriteComment -> null
    }
    val barColor = when (request) {
        is EditorRequest.NewNote -> request.barColor
        is EditorRequest.EditNote -> request.barColor
        is EditorRequest.FavoriteComment -> null
    }

    fun saveAndClose() {
        if (saved) return
        saved = true
        val t = title.trim()
        val b = body.trim()
        val now = System.currentTimeMillis()
        if (!deleted) {
            scope.launch {
                when (request) {
                    is EditorRequest.NewNote -> if (t.isNotEmpty() || b.isNotEmpty()) {
                        knowledge.addNote(
                            NoteEntity(
                                bookId = request.bookId,
                                anchor = request.anchor,
                                highlightId = request.highlightId,
                                title = t,
                                body = b,
                                createdAt = now,
                                updatedAt = now,
                            ),
                        )
                    }
                    is EditorRequest.EditNote -> if (t != request.note.title || b != request.note.body) {
                        knowledge.updateNote(request.note.copy(title = t, body = b, updatedAt = now))
                    }
                    is EditorRequest.FavoriteComment -> if (b != request.favorite.comment) {
                        knowledge.setFavoriteComment(request.favorite.id, b)
                    }
                }
            }
        }
        onDismiss()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = ::saveAndClose,
        sheetState = sheetState,
        containerColor = colors.raised,
        contentColor = colors.ink,
        scrimColor = Color.Black.copy(alpha = 0.28f),
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.hairline) },
    ) {
        BackHandler(onBack = ::saveAndClose)
        val bodyFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (body.isEmpty()) runCatching { bodyFocus.requestFocus() } }
        val canDelete = request is EditorRequest.EditNote

        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .imePadding(),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isFavorite) "Comentário do favorito" else if (request is EditorRequest.NewNote) "Nova anotação" else "Anotação",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.secondaryInk,
                    modifier = Modifier.weight(1f),
                )
                if (canDelete) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Excluir anotação")
                    }
                }
                TextButton(onClick = ::saveAndClose) { Text("Concluir", color = colors.ink) }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
            ) {
                if (anchor != null) {
                    QuoteHeader(anchor, barColor, pageNumber(anchor))
                }
                if (request is EditorRequest.FavoriteComment) {
                    FavoriteHeader(request.favorite)
                }
                if (!isFavorite) {
                    PlainField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = "Título (opcional)",
                        style = MaterialTheme.typography.titleLarge.copy(color = colors.ink, fontWeight = FontWeight.SemiBold),
                        placeholderColor = colors.secondaryInk,
                        singleLine = true,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
                PlainField(
                    value = body,
                    onValueChange = { body = it },
                    placeholder = if (isFavorite) "Por que esta página é importante?" else "Escreva sua anotação…",
                    style = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    placeholderColor = colors.secondaryInk,
                    singleLine = false,
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 24.dp)
                        .heightIn(min = 160.dp)
                        .focusRequester(bodyFocus),
                )
            }
        }
    }

    if (confirmDelete && request is EditorRequest.EditNote) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.raised,
            titleContentColor = colors.ink,
            textContentColor = colors.secondaryInk,
            title = { Text("Excluir esta anotação?") },
            text = { Text("O grifo do trecho, se houver, continua no livro.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    deleted = true
                    scope.launch { knowledge.deleteNote(request.note.id) }
                    saveAndClose()
                }) { Text("Excluir", color = colors.ink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", color = colors.secondaryInk) }
            },
        )
    }
}

@Composable
private fun QuoteHeader(anchor: TextAnchorColumns, barColor: Color?, page: Int) {
    val colors = LocalReaderColors.current
    val quote = TextAnchors.displayText(anchor.quote)
    Column(Modifier.padding(top = 4.dp)) {
        if (quote.isNotEmpty()) {
            Row(Modifier.padding(bottom = 6.dp).height(IntrinsicSize.Min)) {
                Box(
                    Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(barColor ?: colors.hairline),
                )
                Text(
                    quote,
                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    color = colors.secondaryInk,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
        Text(locationLabel(anchor.section, page), style = MaterialTheme.typography.labelSmall, color = colors.secondaryInk)
    }
}

@Composable
private fun FavoriteHeader(favorite: BookmarkEntity) {
    val colors = LocalReaderColors.current
    Column(Modifier.padding(top = 4.dp)) {
        Text(
            locationLabel(favorite.section, favorite.page),
            style = MaterialTheme.typography.titleMedium,
        )
        if (favorite.snippet.isNotBlank()) {
            Text(
                favorite.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** "Capítulo · p. 12", with whichever parts are known. */
fun locationLabel(section: String, page: Int): String =
    listOfNotNull(section.takeIf { it.isNotBlank() }, "p. ${page + 1}").joinToString(" · ")

@Composable
private fun PlainField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    style: TextStyle,
    placeholderColor: Color,
    singleLine: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalReaderColors.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = style,
        singleLine = singleLine,
        cursorBrush = SolidColor(colors.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, style = style.copy(color = placeholderColor, fontFamily = style.fontFamily ?: FontFamily.Default, fontWeight = FontWeight.Normal))
                inner()
            }
        },
    )
}
