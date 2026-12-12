package com.kreader.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Marker colors: the only hue in the app, because they are the reader's own ink rather than part
 * of the interface. They are soft enough not to fight the page, and they are painted *under* the
 * text, so the text keeps its full contrast. [GRAPHITE] keeps a book fully monochrome if wanted.
 *
 * [key] is what gets stored; never change it. Unknown keys fall back to the default color.
 */
enum class HighlightColor(val key: String, val label: String, private val light: Color, private val dark: Color) {
    AMBER("amber", "Âmbar", Color(0xFFFFD54F), Color(0xFFB58900)),
    GREEN("green", "Verde", Color(0xFFA5D6A7), Color(0xFF3F7D46)),
    BLUE("blue", "Azul", Color(0xFF9CCBF2), Color(0xFF2F6EA3)),
    ROSE("rose", "Rosa", Color(0xFFF4A9C0), Color(0xFF9E4468)),
    GRAPHITE("graphite", "Grafite", Color(0xFFBDBDBD), Color(0xFF6B6B6B));

    /** Solid color, for swatches. */
    fun swatch(dark: Boolean): Color = if (dark) this.dark else light

    /** Translucent marker fill, painted between the paper and the ink. */
    fun fill(dark: Boolean): Color = if (dark) this.dark.copy(alpha = 0.62f) else light.copy(alpha = 0.62f)

    /** Faint edge that gives the marker some body without looking like a drawn box. */
    fun edge(dark: Boolean): Color = if (dark) this.dark.copy(alpha = 0.55f) else light.copy(alpha = 0.9f)

    companion object {
        val Default = AMBER
        fun fromKey(key: String?): HighlightColor = entries.firstOrNull { it.key == key } ?: Default
    }
}
