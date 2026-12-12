package com.kreader.epub

import java.io.Closeable
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

/** Read access to the files inside an EPUB (a zip archive). Thread-safe. */
class EpubArchive(file: File) : Closeable {
    private val zip = ZipFile(file)

    @Synchronized
    fun read(path: String): ByteArray? {
        val entry = zip.getEntry(path) ?: findCaseInsensitive(path) ?: return null
        return zip.getInputStream(entry).use { it.readBytes() }
    }

    fun readText(path: String): String? = read(path)?.toString(Charsets.UTF_8)

    private fun findCaseInsensitive(path: String) =
        zip.entries().asSequence().firstOrNull { it.name.equals(path, ignoreCase = true) }

    @Synchronized
    override fun close() = zip.close()

    companion object {
        /** Directory part of a zip path ("OEBPS/Text/ch1.xhtml" → "OEBPS/Text/"). */
        fun dirOf(path: String): String = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

        /** Resolves a (possibly relative, percent-encoded) href against [baseDir]; drops the #fragment. */
        fun resolve(baseDir: String, href: String): String {
            val clean = decode(href.substringBefore('#'))
            if (clean.isEmpty()) return ""
            val combined = if (clean.startsWith("/")) clean.drop(1) else baseDir + clean
            val out = ArrayDeque<String>()
            for (seg in combined.split('/')) {
                when (seg) {
                    "", "." -> Unit
                    ".." -> if (out.isNotEmpty()) out.removeLast()
                    else -> out.addLast(seg)
                }
            }
            return out.joinToString("/")
        }

        fun fragmentOf(href: String): String? = href.substringAfter('#', "").takeIf { it.isNotEmpty() }

        private fun decode(s: String): String =
            if (s.contains('%')) runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s) else s
    }
}
