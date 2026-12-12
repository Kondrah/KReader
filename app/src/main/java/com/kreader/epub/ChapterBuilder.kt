package com.kreader.epub

import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** A chapter converted to styled text, plus the char offsets of its HTML ids (for TOC links). */
class BuiltChapter(val text: Spanned, val anchors: Map<String, Int>)

/**
 * Converts one XHTML chapter into an Android [Spanned] suitable for [android.text.StaticLayout].
 *
 * Supported: paragraphs (with first-line indent), headings, bold/italic, sub/superscript, lists,
 * block quotes, preformatted/code text, horizontal rules, inline `text-align: center`, and images
 * (rendered in grayscale). CSS stylesheets are intentionally ignored so the reader's own
 * typography (font, size, spacing, margins) always applies.
 */
class ChapterBuilder(
    private val chapterPath: String,
    private val images: EpubImageProvider,
    private val indentPx: Int,
) {
    private val sb = SpannableStringBuilder()
    private val anchors = HashMap<String, Int>()
    private val listStack = ArrayDeque<ListCtx>()

    private class ListCtx(val ordered: Boolean, var counter: Int = 0)

    fun build(html: String): BuiltChapter {
        val doc = Jsoup.parse(html)
        doc.body()?.let { walkChildren(it) }
        // Trim trailing newlines (but keep the one after a final image so its line gets full spacing).
        while (sb.length >= 2 && sb[sb.length - 1] == '\n' && sb[sb.length - 2] != '￼') sb.delete(sb.length - 1, sb.length)
        return BuiltChapter(sb, anchors)
    }

    private fun walkChildren(el: Element) {
        for (child in el.childNodes()) walk(child)
    }

    private fun walk(node: Node) {
        when (node) {
            is TextNode -> appendText(node.text())
            is Element -> walkElement(node)
        }
    }

    private fun walkElement(el: Element) {
        val tag = el.normalName().substringAfter(':')
        val id = el.id()
        if (id.isNotEmpty()) anchors.putIfAbsent(id, sb.length)
        // Older EPUBs use <a name="..."> anchors.
        if (tag == "a") el.attr("name").takeIf { it.isNotEmpty() }?.let { anchors.putIfAbsent(it, sb.length) }

        when (tag) {
            "script", "style", "head", "title", "noscript" -> return
            "br" -> { sb.append('\n'); return }
            "img" -> { appendImage(el.attr("src")); return }
            "image" -> { appendImage(el.attr("xlink:href").ifEmpty { el.attr("href") }); return }
            "hr" -> { appendRule(); return }
        }

        val centered = el.attr("style").replace(" ", "").contains("text-align:center", ignoreCase = true) ||
            el.attr("align").equals("center", ignoreCase = true)

        when (tag) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> block {
                val start = sb.length
                walkChildren(el)
                val end = sb.length
                val size = when (tag) { "h1" -> 1.5f; "h2" -> 1.35f; "h3" -> 1.2f; else -> 1.1f }
                span(RelativeSizeSpan(size), start, end)
                span(StyleSpan(Typeface.BOLD), start, end)
                paragraph(start, ParagraphSpacingSpan(beforeEm = 0.9f, afterEm = 0.6f))
                if (tag != "h4" && tag != "h5" && tag != "h6") paragraph(start, AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER))
            }
            "p" -> block {
                val start = sb.length
                walkChildren(el)
                if (centered) {
                    paragraph(start, AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER))
                } else {
                    paragraph(start, LeadingMarginSpan.Standard(indentPx, 0))
                }
                paragraph(start, ParagraphSpacingSpan(0f, 0.25f))
            }
            "blockquote" -> block {
                val start = sb.length
                walkChildren(el)
                paragraph(start, LeadingMarginSpan.Standard(indentPx * 2, indentPx * 2))
                span(StyleSpan(Typeface.ITALIC), start, sb.length)
                paragraph(start, ParagraphSpacingSpan(0.3f, 0.3f))
            }
            "pre" -> block {
                val start = sb.length
                sb.append(el.wholeText())
                span(TypefaceSpan("monospace"), start, sb.length)
                span(RelativeSizeSpan(0.85f), start, sb.length)
            }
            "ul", "ol" -> {
                listStack.addLast(ListCtx(ordered = tag == "ol"))
                block { walkChildren(el) }
                listStack.removeLastOrNull()
            }
            "li" -> block {
                val start = sb.length
                val ctx = listStack.lastOrNull()
                val bullet = if (ctx?.ordered == true) "${++ctx.counter}. " else "• "
                sb.append(bullet)
                walkChildren(el)
                val depth = listStack.size.coerceAtLeast(1)
                paragraph(start, LeadingMarginSpan.Standard(indentPx * depth, indentPx * depth))
                paragraph(start, ParagraphSpacingSpan(0f, 0.15f))
            }
            "div", "section", "article", "header", "footer", "aside", "nav", "figure", "figcaption",
            "table", "tr", "dl", "dt", "dd", "main", "body", "center",
            -> block {
                val start = sb.length
                walkChildren(el)
                if (centered || tag == "center" || tag == "figcaption") {
                    paragraph(start, AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER))
                }
            }
            "td", "th" -> {
                walkChildren(el)
                appendText(" ")
            }
            "b", "strong" -> styled(el, StyleSpan(Typeface.BOLD))
            "i", "em", "cite", "dfn", "var" -> styled(el, StyleSpan(Typeface.ITALIC))
            "sup" -> styledMany(el, SuperscriptSpan(), RelativeSizeSpan(0.7f))
            "sub" -> styledMany(el, SubscriptSpan(), RelativeSizeSpan(0.7f))
            "small" -> styled(el, RelativeSizeSpan(0.85f))
            "code", "tt", "kbd", "samp" -> styled(el, TypefaceSpan("monospace"))
            else -> walkChildren(el)
        }
    }

    private inline fun block(content: () -> Unit) {
        ensureNewline()
        content()
        ensureNewline()
    }

    private fun styled(el: Element, what: Any) {
        val start = sb.length
        walkChildren(el)
        span(what, start, sb.length)
    }

    private fun styledMany(el: Element, vararg what: Any) {
        val start = sb.length
        walkChildren(el)
        what.forEach { span(it, start, sb.length) }
    }

    private fun span(what: Any, start: Int, end: Int) {
        if (end > start) sb.setSpan(what, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** Applies a paragraph-level span from [start] through the end of the current paragraph. */
    private fun paragraph(start: Int, what: Any) {
        if (sb.length <= start) return
        // Include the paragraph's terminating newline when it is already there.
        sb.setSpan(what, start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun ensureNewline() {
        // Remove trailing spaces before the break.
        while (sb.isNotEmpty() && sb[sb.length - 1] == ' ') sb.delete(sb.length - 1, sb.length)
        if (sb.isNotEmpty() && sb[sb.length - 1] != '\n') sb.append('\n')
    }

    private fun appendText(raw: String) {
        if (raw.isEmpty()) return
        var text = raw
        // Collapse whitespace across node boundaries the way a browser would.
        val atLineStart = sb.isEmpty() || sb[sb.length - 1] == '\n'
        val afterSpace = sb.isNotEmpty() && sb[sb.length - 1] == ' '
        if (atLineStart || afterSpace) text = text.trimStart()
        if (text.isEmpty()) return
        sb.append(text)
    }

    private fun appendImage(src: String) {
        if (src.isBlank()) return
        val path = EpubArchive.resolve(EpubArchive.dirOf(chapterPath), src)
        val size = images.bounds(path) ?: return
        // Skip tiny decorative images (spacers, ornaments).
        if (size.first < 8 || size.second < 8) return
        ensureNewline()
        val start = sb.length
        sb.append('￼')
        sb.setSpan(EpubImageSpan(path, size.first, size.second, images), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append('\n')
        sb.setSpan(AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun appendRule() {
        ensureNewline()
        val start = sb.length
        sb.append("*   *   *\n")
        sb.setSpan(AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ParagraphSpacingSpan(0.5f, 0.5f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
