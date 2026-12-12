package com.kreader.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kreader.ui.theme.LocalReaderColors
import kotlin.math.roundToInt

/**
 * The discreet reading menu shown when the center of the page is tapped: a top bar with the
 * way back to the library, the title and quick actions, and a bottom panel with the page
 * position, a seek slider and the main tools.
 */
@Composable
fun ReaderMenu(
    visible: Boolean,
    title: String,
    subtitle: String?,
    page: Int,
    pageCount: Int,
    sectionTitle: String?,
    bookmarked: Boolean,
    markerMode: Boolean,
    annotatedPages: Set<Int>,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleMarkerMode: () -> Unit,
    onNewNote: () -> Unit,
    onSearch: () -> Unit,
    onContents: () -> Unit,
    onKnowledge: () -> Unit,
    onAppearance: () -> Unit,
    onSeek: (Int) -> Unit,
    onInteraction: () -> Unit,
) {
    val colors = LocalReaderColors.current
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { -it / 3 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(color = colors.paper, contentColor = colors.ink) {
                Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar à biblioteca")
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconToggleButton(checked = markerMode, onCheckedChange = { onToggleMarkerMode() }) {
                            Icon(
                                if (markerMode) Icons.Filled.BorderColor else Icons.Outlined.BorderColor,
                                contentDescription = if (markerMode) "Desligar modo marca-texto" else "Ligar modo marca-texto",
                            )
                        }
                        IconButton(onClick = onNewNote) {
                            Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = "Nova anotação nesta página")
                        }
                        IconButton(onClick = onToggleBookmark) {
                            Icon(
                                if (bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (bookmarked) "Remover esta página dos favoritos" else "Favoritar esta página",
                            )
                        }
                    }
                    HorizontalDivider(color = colors.hairline)
                }
            }
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 3 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(color = colors.paper, contentColor = colors.ink) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = colors.hairline)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        var dragging by remember { mutableStateOf(false) }
                        var sliderValue by remember(page) { mutableFloatStateOf(page.toFloat()) }
                        val shownPage = if (dragging) sliderValue.roundToInt() else page
                        val percent = if (pageCount > 0) ((shownPage + 1) * 100f / pageCount).roundToInt() else 0

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Página ${shownPage + 1} de $pageCount",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Text("$percent%", style = MaterialTheme.typography.labelLarge, color = colors.secondaryInk)
                        }
                        if (!sectionTitle.isNullOrBlank()) {
                            Text(
                                sectionTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        if (pageCount > 1) {
                            Slider(
                                value = sliderValue,
                                onValueChange = {
                                    dragging = true
                                    sliderValue = it
                                    onInteraction()
                                },
                                onValueChangeFinished = {
                                    dragging = false
                                    onSeek(sliderValue.roundToInt())
                                },
                                valueRange = 0f..(pageCount - 1).toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.ink,
                                    activeTrackColor = colors.ink,
                                    inactiveTrackColor = colors.hairline,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (annotatedPages.isNotEmpty()) {
                                PageIndicators(annotatedPages, pageCount, colors.secondaryInk)
                            }
                        } else {
                            Spacer(Modifier.height(12.dp))
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            MenuAction(Icons.AutoMirrored.Outlined.List, "Sumário", onContents)
                            MenuAction(Icons.Outlined.Bookmarks, "Anotações", onKnowledge)
                            MenuAction(Icons.Outlined.Search, "Pesquisar", onSearch)
                            MenuAction(Icons.Outlined.FormatSize, "Aparência", onAppearance)
                        }
                    }
                }
            }
        }
    }
}

/** Small ticks under the slider where the book has something saved. */
@Composable
private fun PageIndicators(pages: Set<Int>, pageCount: Int, color: Color) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .padding(horizontal = 10.dp),
    ) {
        val last = (pageCount - 1).coerceAtLeast(1)
        pages.forEach { p ->
            val x = size.width * p / last
            drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5f * density)
        }
    }
}

@Composable
private fun MenuAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalReaderColors.current
    Column(
        Modifier
            .widthIn(min = 72.dp)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.secondaryInk,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
