package com.kreader.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kreader.ui.theme.HighlightColor
import com.kreader.ui.theme.LocalReaderColors
import kotlin.math.roundToInt

class ToolbarAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * The small floating bar next to a selection or highlight: marker colors on top and actions below.
 * It goes above the passage if there's room, and below it otherwise, without covering the text.
 */
@Composable
fun SelectionToolbar(
    targets: List<Rect>,
    selectedColor: HighlightColor?,
    onColor: (HighlightColor) -> Unit,
    actions: List<ToolbarAction>,
    containerSize: IntSize,
) {
    val colors = LocalReaderColors.current
    val density = LocalDensity.current
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val gap = with(density) { 14.dp.toPx() }
    val edge = with(density) { 8.dp.toPx() }
    val top = targets.minOfOrNull { it.top } ?: return
    val bottom = targets.maxOf { it.bottom }
    val centerX = (targets.minOf { it.left } + targets.maxOf { it.right }) / 2f

    val y = when {
        top - barSize.height - gap >= edge -> top - barSize.height - gap
        bottom + gap * 1.8f + barSize.height <= containerSize.height - edge -> bottom + gap * 1.8f
        else -> edge
    }
    val x = (centerX - barSize.width / 2f).coerceIn(edge, (containerSize.width - barSize.width - edge).coerceAtLeast(edge))

    Box(Modifier.fillMaxSize()) {
        Surface(
            color = colors.raised,
            contentColor = colors.ink,
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, colors.hairline),
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .onSizeChanged { barSize = it },
        ) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    HighlightColor.entries.forEach { c ->
                        ColorSwatch(c, selected = c == selectedColor, onClick = { onColor(c) })
                    }
                }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                    actions.forEach { ToolbarButton(it) }
                }
            }
        }
    }
}

@Composable
fun ColorSwatch(color: HighlightColor, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalReaderColors.current
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClickLabel = "Usar ${color.label}", onClick = onClick)
            .semantics {
                contentDescription = color.label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(if (selected) 28.dp else 24.dp)
                .then(if (selected) Modifier.border(2.dp, colors.ink, CircleShape).padding(3.dp) else Modifier)
                .background(color.swatch(colors.isDark), CircleShape),
        )
    }
}

@Composable
private fun ToolbarButton(action: ToolbarAction) {
    val colors = LocalReaderColors.current
    Column(
        Modifier
            .widthIn(min = 54.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = action.onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(action.icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            action.label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondaryInk,
            modifier = Modifier.padding(top = 2.dp),
            maxLines = 1,
        )
    }
}

/** The two handles of a selection: a thin stem under each end, with a small knob to grab. */
@Composable
fun SelectionHandles(positions: Pair<Offset?, Offset?>) {
    val ink = LocalReaderColors.current.ink
    Canvas(Modifier.fillMaxSize()) {
        val stem = 15f * density
        listOfNotNull(positions.first, positions.second).forEach { p ->
            drawLine(ink, Offset(p.x, p.y - stem), Offset(p.x, p.y + 3f * density), strokeWidth = 1.5f * density)
            drawCircle(ink, radius = 5f * density, center = Offset(p.x, p.y + 6f * density))
        }
    }
}
