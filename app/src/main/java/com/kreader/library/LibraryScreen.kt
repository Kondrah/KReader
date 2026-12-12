package com.kreader.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kreader.AppContainer
import com.kreader.data.db.BookEntity
import com.kreader.data.settings.LibrarySort
import com.kreader.ui.components.BookCover
import com.kreader.ui.components.ReadingProgressBar
import com.kreader.ui.components.relativeTime
import com.kreader.ui.theme.LocalReaderColors

private val ImportMimeTypes = arrayOf(
    "application/pdf",
    "application/epub+zip",
    // Many file managers report EPUBs as a generic binary; the importer validates the extension.
    "application/octet-stream",
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    container: AppContainer,
    onOpenBook: (String) -> Unit,
    onOpenKnowledge: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: LibraryViewModel = viewModel(factory = LibraryViewModel.factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val colors = LocalReaderColors.current
    var pendingRemoval by remember { mutableStateOf<BookEntity?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.import(uris)
    }
    val openPicker = { picker.launch(ImportMimeTypes) }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        containerColor = colors.paper,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            SnackbarHost(snackbar, Modifier.navigationBarsPadding()) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.ink,
                    contentColor = colors.paper,
                    shape = RoundedCornerShape(8.dp),
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            LazyVerticalGrid(
                columns = if (state.grid) GridCells.Adaptive(118.dp) else GridCells.Adaptive(420.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(if (state.grid) 22.dp else 0.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Header(
                        count = state.books.size,
                        sort = state.sort,
                        grid = state.grid,
                        onSort = vm::setSort,
                        onToggleGrid = { vm.setGrid(!state.grid) },
                        onSettings = onOpenSettings,
                        onAdd = openPicker,
                        importing = importing,
                    )
                }

                val cont = state.continueReading
                if (cont != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            SectionTitle("Continuar lendo")
                            ContinueCard(cont, onClick = { onOpenBook(cont.id) })
                        }
                    }
                }
                if (state.recent.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            SectionTitle("Lidos recentemente")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(state.recent, key = { it.id }) { b ->
                                    Column(
                                        Modifier
                                            .width(84.dp)
                                            .combinedClickable(
                                                onClickLabel = "Abrir ${b.title}",
                                                onClick = { onOpenBook(b.id) },
                                            ),
                                    ) {
                                        BookCover(b, Modifier.fillMaxWidth())
                                        Spacer(Modifier.height(6.dp))
                                        ReadingProgressBar(b.progress)
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.loaded && state.books.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { EmptyLibrary(onAdd = openPicker) }
                } else if (state.books.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Todos os livros") }
                    items(state.books, key = { it.id }) { book ->
                        if (state.grid) {
                            GridBook(book, onOpen = { onOpenBook(book.id) }, onKnowledge = { onOpenKnowledge(book.id) }, onRemove = { pendingRemoval = book })
                        } else {
                            ListBook(book, onOpen = { onOpenBook(book.id) }, onKnowledge = { onOpenKnowledge(book.id) }, onRemove = { pendingRemoval = book })
                        }
                    }
                }
            }
        }
    }

    pendingRemoval?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            containerColor = colors.raised,
            titleContentColor = colors.ink,
            textContentColor = colors.secondaryInk,
            title = { Text("Remover da biblioteca?") },
            text = { Text("\"${book.title}\" será removido junto com o progresso, os grifos, as anotações e os favoritos. O arquivo original no seu aparelho não é afetado.") },
            confirmButton = {
                TextButton(onClick = { vm.remove(book); pendingRemoval = null }) { Text("Remover", color = colors.ink) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) { Text("Cancelar", color = colors.secondaryInk) }
            },
        )
    }
}

@Composable
private fun Header(
    count: Int,
    sort: LibrarySort,
    grid: Boolean,
    onSort: (LibrarySort) -> Unit,
    onToggleGrid: () -> Unit,
    onSettings: () -> Unit,
    onAdd: () -> Unit,
    importing: Boolean,
) {
    val colors = LocalReaderColors.current
    var sortMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Biblioteca", style = MaterialTheme.typography.headlineLarge)
                Text(
                    when (count) { 0 -> "Nenhum livro"; 1 -> "1 livro"; else -> "$count livros" },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk,
                )
            }
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Ordenar livros")
                }
                DropdownMenu(
                    expanded = sortMenu,
                    onDismissRequest = { sortMenu = false },
                    containerColor = colors.raised,
                ) {
                    listOf(
                        LibrarySort.RECENT to "Lidos recentemente",
                        LibrarySort.TITLE to "Título",
                        LibrarySort.ADDED to "Adicionados recentemente",
                        LibrarySort.PROGRESS to "Progresso",
                    ).forEach { (s, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { onSort(s); sortMenu = false },
                            trailingIcon = { if (s == sort) Icon(Icons.Outlined.Check, contentDescription = "Selecionado") },
                        )
                    }
                }
            }
            IconButton(onClick = onToggleGrid) {
                Icon(
                    if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                    contentDescription = if (grid) "Mostrar como lista" else "Mostrar como grade",
                )
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = "Configurações")
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = onAdd,
            enabled = !importing,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (importing) "Importando…" else "Adicionar livro", style = MaterialTheme.typography.labelLarge)
        }
        if (importing) {
            LinearProgressIndicator(
                color = colors.ink,
                trackColor = colors.hairline,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = LocalReaderColors.current.secondaryInk,
        modifier = Modifier.padding(top = 28.dp, bottom = 12.dp),
    )
}

private fun positionLabel(book: BookEntity): String = when {
    book.pageCount > 0 && book.hasStarted -> "Página ${book.currentPage + 1} de ${book.pageCount}"
    book.pageCount > 0 -> "${book.pageCount} páginas"
    else -> "Não iniciado"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueCard(book: BookEntity, onClick: () -> Unit) {
    val colors = LocalReaderColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .border(1.dp, colors.hairline, shape)
            .combinedClickable(onClickLabel = "Continuar lendo ${book.title}", onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(book, Modifier.width(76.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(book.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            book.author?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.secondaryInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(12.dp))
            ReadingProgressBar(book.progress)
            Spacer(Modifier.height(6.dp))
            Row {
                Text(positionLabel(book), style = MaterialTheme.typography.labelMedium, color = colors.secondaryInk, modifier = Modifier.weight(1f))
                Text("${book.progressPercent}%", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(10.dp))
            Text("Continuar leitura  →", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridBook(book: BookEntity, onOpen: () -> Unit, onKnowledge: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalReaderColors.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .combinedClickable(
                    onClickLabel = "Abrir",
                    onLongClickLabel = "Opções",
                    onClick = onOpen,
                    onLongClick = { menu = true },
                )
                .semantics { contentDescription = "${book.title}, ${book.format.name}, ${book.progressPercent}% lido" },
        ) {
            BookCover(book, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(book.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)) {
                FormatTag(book.format.name)
                Spacer(Modifier.weight(1f))
                Text(
                    if (book.hasStarted) "${book.progressPercent}%" else "Novo",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondaryInk,
                )
            }
            ReadingProgressBar(book.progress)
        }
        BookMenu(menu, onDismiss = { menu = false }, onOpen = onOpen, onKnowledge = onKnowledge, onRemove = onRemove)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListBook(book: BookEntity, onOpen: () -> Unit, onKnowledge: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalReaderColors.current
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = "Abrir",
                    onLongClickLabel = "Opções",
                    onClick = onOpen,
                    onLongClick = { menu = true },
                )
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(book, Modifier.width(54.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    FormatTag(book.format.name)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        book.lastOpenedAt?.let { "Lido " + relativeTime(it) } ?: "Ainda não aberto",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        maxLines = 1,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ReadingProgressBar(book.progress, Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    Text("${book.progressPercent}%", style = MaterialTheme.typography.labelMedium)
                }
                Text(positionLabel(book), style = MaterialTheme.typography.labelSmall, color = colors.secondaryInk, modifier = Modifier.padding(top = 2.dp))
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Opções de ${book.title}")
                }
                BookMenu(menu, onDismiss = { menu = false }, onOpen = onOpen, onKnowledge = onKnowledge, onRemove = onRemove)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
    }
}

@Composable
private fun BookMenu(expanded: Boolean, onDismiss: () -> Unit, onOpen: () -> Unit, onKnowledge: () -> Unit, onRemove: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = LocalReaderColors.current.raised) {
        DropdownMenuItem(text = { Text("Abrir") }, onClick = { onDismiss(); onOpen() })
        DropdownMenuItem(text = { Text("Grifos e anotações") }, onClick = { onDismiss(); onKnowledge() })
        DropdownMenuItem(text = { Text("Remover da biblioteca") }, onClick = { onDismiss(); onRemove() })
    }
}

@Composable
private fun FormatTag(label: String) {
    val colors = LocalReaderColors.current
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = colors.ink,
        modifier = Modifier
            .border(1.dp, colors.secondaryInk, RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    val colors = LocalReaderColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 64.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // A simple drawn "book" as illustration.
        Box(
            Modifier
                .width(72.dp)
                .height(100.dp)
                .border(1.5.dp, colors.ink, RoundedCornerShape(4.dp))
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { i ->
                    Box(Modifier.fillMaxWidth(if (i == 3) 0.6f else 1f).height(2.dp).background(colors.secondaryInk))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Sua biblioteca está vazia", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Importe PDFs ou EPUBs do seu aparelho. Tudo fica salvo localmente e funciona offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryInk,
            modifier = Modifier.padding(horizontal = 24.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onAdd, shape = RoundedCornerShape(10.dp)) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Adicionar livro")
        }
    }
}
