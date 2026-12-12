package com.kreader.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kreader.data.db.BookEntity
import com.kreader.data.settings.AppSettings
import com.kreader.data.settings.PageAnimation
import com.kreader.data.settings.ThemeMode
import com.kreader.ui.components.Hairline
import com.kreader.ui.components.SectionLabel
import com.kreader.ui.components.Segmented
import com.kreader.ui.components.SettingSlider
import com.kreader.ui.components.SwitchRow
import com.kreader.ui.theme.LocalReaderColors
import kotlin.math.roundToInt

enum class ReaderSheet { CONTENTS, KNOWLEDGE, SEARCH, APPEARANCE }

@Composable
private fun SheetTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
    )
}

// ------------------------------------------------------------------ Contents

@Composable
fun ContentsSheet(toc: List<TocItem>?, currentPage: Int, onSelect: (Int) -> Unit) {
    val colors = LocalReaderColors.current
    Column(Modifier.fillMaxWidth()) {
        SheetTitle("Sumário")
        when {
            toc == null -> Text(
                "Carregando sumário…",
                color = colors.secondaryInk,
                modifier = Modifier.padding(24.dp),
            )
            toc.isEmpty() -> Text(
                "Este documento não possui sumário.",
                color = colors.secondaryInk,
                modifier = Modifier.padding(24.dp),
            )
            else -> {
                val currentIndex = toc.indexOfLast { it.page <= currentPage }
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                    items(toc.size) { i ->
                        val item = toc[i]
                        val isCurrent = i == currentIndex
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(onClickLabel = "Ir para ${item.title}") { onSelect(item.page) }
                                .padding(start = (24 + item.depth.coerceAtMost(4) * 16).dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${item.page + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.secondaryInk,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ------------------------------------------------------------------ Search

@Composable
fun SearchSheet(
    state: SearchState,
    onSearch: (String) -> Unit,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalReaderColors.current
    var query by rememberSaveable { mutableStateOf(state.query) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (state.results.isEmpty()) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxWidth()) {
        SheetTitle("Pesquisar no livro")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Palavra ou frase") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = ""; onSearch("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Limpar pesquisa")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                onSearch(query)
                keyboard?.hide()
                focusManager.clearFocus()
            }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.ink,
                unfocusedBorderColor = colors.secondaryInk,
                cursorColor = colors.ink,
            ),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .focusRequester(focus),
        )

        val status = when {
            state.indexProgress != null && state.running ->
                "Preparando o texto do documento… ${(state.indexProgress * 100).roundToInt()}%"
            state.running -> "Pesquisando…"
            state.searched && state.noTextLayer ->
                "Este PDF não possui camada de texto (provavelmente é digitalizado), por isso não pode ser pesquisado."
            state.searched && state.results.isEmpty() -> "Nenhum resultado para \"${state.query.trim()}\"."
            state.searched -> {
                val n = state.results.size
                val more = if (n >= com.kreader.search.TextSearch.MAX_HITS) "+" else ""
                if (n == 1) "1 resultado" else "$n$more resultados"
            }
            else -> null
        }
        if (state.running && state.indexProgress != null) {
            LinearProgressIndicator(
                progress = { state.indexProgress },
                color = colors.ink,
                trackColor = colors.hairline,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp).fillMaxWidth(),
            )
        }
        if (status != null) {
            Text(
                status,
                style = MaterialTheme.typography.labelLarge,
                color = colors.secondaryInk,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        LazyColumn(Modifier.fillMaxWidth()) {
            items(state.results.size) { i ->
                val r = state.results[i]
                val text = remember(r) {
                    buildAnnotatedString {
                        append(r.snippet.substring(0, r.matchStart))
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) {
                            append(r.snippet.substring(r.matchStart, r.matchEnd))
                        }
                        append(r.snippet.substring(r.matchEnd))
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Ir para a página ${r.page + 1}") { onSelect(r.page) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text("Página ${r.page + 1}", style = MaterialTheme.typography.labelLarge, color = colors.secondaryInk)
                    Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Hairline(Modifier.padding(horizontal = 24.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ------------------------------------------------------------------ Appearance

/** Actions on global preferences, implemented by the caller (DataStore). */
class AppearanceActions(
    val setTheme: (ThemeMode) -> Unit,
    val setHighContrast: (Boolean) -> Unit,
    val setBrightness: (Float) -> Unit,
    val setAnimation: (PageAnimation) -> Unit,
    val setAnimationSpeed: (Int) -> Unit,
    val setPageSound: (Boolean) -> Unit,
)

@Composable
fun AppearanceSheet(
    book: BookEntity,
    isEpub: Boolean,
    isDark: Boolean,
    settings: AppSettings,
    actions: AppearanceActions,
    onBookChange: ((BookEntity) -> BookEntity) -> Unit,
) {
    val colors = LocalReaderColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Text("Aparência", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 4.dp))

        SectionLabel("Tema")
        Segmented(
            options = listOf(false to "Claro", true to "Escuro"),
            selected = isDark,
            onSelect = { actions.setTheme(if (it) ThemeMode.DARK else ThemeMode.LIGHT) },
        )
        SwitchRow(
            label = "Contraste alto",
            description = "Texto mais escuro e fundo mais limpo",
            checked = settings.highContrast,
            onCheckedChange = actions.setHighContrast,
        )
        SwitchRow(
            label = "Brilho do sistema",
            checked = settings.brightness < 0f,
            onCheckedChange = { useSystem -> actions.setBrightness(if (useSystem) -1f else 0.6f) },
        )
        if (settings.brightness >= 0f) {
            SettingSlider(
                label = "Brilho",
                value = settings.brightness,
                valueRange = 0.02f..1f,
                valueLabel = { "${(it * 100).roundToInt()}%" },
                onValueChangeFinished = actions.setBrightness,
            )
        }

        if (isEpub) {
            SectionLabel("Texto")
            Segmented(
                options = listOf(true to "Serifada", false to "Sem serifa"),
                selected = book.serifFont,
                onSelect = { serif -> onBookChange { it.copy(serifFont = serif) } },
            )
            SettingSlider(
                label = "Tamanho da fonte",
                value = book.fontScale,
                valueRange = 0.7f..2.2f,
                steps = 14,
                valueLabel = { "${(it * 100).roundToInt()}%" },
                startLabel = "A−",
                endLabel = "A+",
                onValueChangeFinished = { v -> onBookChange { it.copy(fontScale = (v * 10).roundToInt() / 10f) } },
            )
            SettingSlider(
                label = "Espaçamento entre linhas",
                value = book.lineSpacing,
                valueRange = 1.0f..2.0f,
                steps = 9,
                valueLabel = { "%.1f".format(it) },
                onValueChangeFinished = { v -> onBookChange { it.copy(lineSpacing = (v * 10).roundToInt() / 10f) } },
            )
            Text("Margens", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            Segmented(
                options = listOf(0 to "Estreitas", 1 to "Médias", 2 to "Largas"),
                selected = book.marginLevel,
                onSelect = { level -> onBookChange { it.copy(marginLevel = level) } },
            )
        } else {
            SectionLabel("Página")
            SwitchRow(
                label = "Recortar margens brancas",
                description = "Amplia o texto removendo as bordas vazias da página",
                checked = book.cropMargins,
                onCheckedChange = { crop -> onBookChange { it.copy(cropMargins = crop) } },
            )
            Text(
                "Em PDFs o texto faz parte da página. Use o gesto de pinça para ampliar.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryInk,
            )
        }

        SectionLabel("Virar páginas")
        Segmented(
            options = listOf(PageAnimation.COVER to "Folha", PageAnimation.SLIDE to "Deslizar", PageAnimation.NONE to "Nenhuma"),
            selected = settings.pageAnimation,
            onSelect = actions.setAnimation,
        )
        if (settings.pageAnimation != PageAnimation.NONE) {
            SettingSlider(
                label = "Velocidade da animação",
                value = settings.animationSpeedMs.toFloat(),
                valueRange = 120f..700f,
                valueLabel = { "${it.roundToInt()} ms" },
                startLabel = "Rápida",
                endLabel = "Lenta",
                onValueChangeFinished = { actions.setAnimationSpeed(it.roundToInt()) },
            )
        }
        SwitchRow(
            label = "Som ao virar a página",
            checked = settings.pageSound,
            onCheckedChange = actions.setPageSound,
        )
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                if (isEpub) "Fonte, espaçamento e margens são salvos para este livro." else "Recorte salvo para este livro.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

