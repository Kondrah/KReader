package com.kreader.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** Raw table-of-contents entry: [href] is a zip path, optionally with a #fragment. */
data class RawTocEntry(val title: String, val path: String, val fragment: String?, val depth: Int)

/**
 * The structure of an EPUB as described by its OPF package document:
 * metadata, reading order (spine), cover and table of contents.
 */
class EpubPackage(
    val title: String?,
    val author: String?,
    val language: String?,
    /** Zip paths of the XHTML documents in reading order. */
    val spine: List<String>,
    val coverImagePath: String?,
    val toc: List<RawTocEntry>,
) {
    companion object {

        fun read(archive: EpubArchive): EpubPackage {
            val container = archive.readText("META-INF/container.xml")
                ?: error("EPUB inválido: META-INF/container.xml ausente")
            val opfPath = xml(container).byLocalName("rootfile").firstOrNull()?.attr("full-path")
                ?.takeIf { it.isNotBlank() }
                ?: error("EPUB inválido: pacote OPF não encontrado")
            val opf = xml(archive.readText(opfPath) ?: error("EPUB inválido: OPF ilegível"))
            val baseDir = EpubArchive.dirOf(opfPath)

            val title = opf.byLocalName("title").firstOrNull()?.text()?.trim()?.takeIf { it.isNotEmpty() }
            val author = opf.byLocalName("creator").firstOrNull()?.text()?.trim()?.takeIf { it.isNotEmpty() }
            val language = opf.byLocalName("language").firstOrNull()?.text()?.trim()?.takeIf { it.isNotEmpty() }

            data class Item(val id: String, val path: String, val mediaType: String, val properties: String)

            val items = opf.byLocalName("item").map {
                Item(
                    id = it.attr("id"),
                    path = EpubArchive.resolve(baseDir, it.attr("href")),
                    mediaType = it.attr("media-type"),
                    properties = it.attr("properties"),
                )
            }
            val byId = items.associateBy { it.id }

            val spineEl = opf.byLocalName("spine").firstOrNull()
            val spine = opf.byLocalName("itemref")
                .mapNotNull { byId[it.attr("idref")] }
                .filter { it.mediaType.contains("html") || it.path.endsWith(".xhtml") || it.path.endsWith(".html") || it.path.endsWith(".htm") }
                .map { it.path }
                .distinct()

            // Cover: EPUB3 "cover-image" property, EPUB2 <meta name="cover">, or a cover-like image name.
            val coverId = opf.byLocalName("meta").firstOrNull { it.attr("name") == "cover" }?.attr("content")
            val cover = items.firstOrNull { it.properties.split(' ').contains("cover-image") }
                ?: coverId?.let { byId[it] }?.takeIf { it.mediaType.startsWith("image") }
                ?: items.firstOrNull { it.mediaType.startsWith("image") && (it.id.contains("cover", true) || it.path.contains("cover", true)) }

            // Table of contents: EPUB3 nav document first, then EPUB2 NCX.
            val navItem = items.firstOrNull { it.properties.split(' ').contains("nav") }
            val ncxItem = spineEl?.attr("toc")?.let { byId[it] }
                ?: items.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
            val toc = navItem?.let { runCatching { parseNav(archive, it.path) }.getOrNull() }?.takeIf { it.isNotEmpty() }
                ?: ncxItem?.let { runCatching { parseNcx(archive, it.path) }.getOrNull() }
                ?: emptyList()

            return EpubPackage(title, author, language, spine, cover?.path, toc)
        }

        private fun parseNav(archive: EpubArchive, path: String): List<RawTocEntry> {
            val html = archive.readText(path) ?: return emptyList()
            val doc = Jsoup.parse(html)
            val nav = doc.select("nav").firstOrNull { it.attr("epub:type") == "toc" || it.attr("role") == "doc-toc" }
                ?: doc.select("nav").firstOrNull()
                ?: return emptyList()
            val base = EpubArchive.dirOf(path)
            val out = mutableListOf<RawTocEntry>()
            fun walk(list: Element, depth: Int) {
                for (li in list.children().filter { it.tagName() == "li" }) {
                    val a = li.children().firstOrNull { it.tagName() == "a" || it.tagName() == "span" }
                    val href = a?.attr("href").orEmpty()
                    val title = a?.text()?.trim().orEmpty()
                    if (title.isNotEmpty() && href.isNotEmpty()) {
                        out += RawTocEntry(title, EpubArchive.resolve(base, href), EpubArchive.fragmentOf(href), depth)
                    }
                    li.children().filter { it.tagName() == "ol" || it.tagName() == "ul" }.forEach { walk(it, depth + 1) }
                }
            }
            nav.children().filter { it.tagName() == "ol" || it.tagName() == "ul" }.forEach { walk(it, 0) }
            return out
        }

        private fun parseNcx(archive: EpubArchive, path: String): List<RawTocEntry> {
            val doc = xml(archive.readText(path) ?: return emptyList())
            val base = EpubArchive.dirOf(path)
            val out = mutableListOf<RawTocEntry>()
            fun walk(parent: Element, depth: Int) {
                for (np in parent.children().filter { it.localName().equals("navPoint", true) }) {
                    val label = np.children().firstOrNull { it.localName().equals("navLabel", true) }
                        ?.text()?.trim().orEmpty()
                    val src = np.children().firstOrNull { it.localName().equals("content", true) }?.attr("src").orEmpty()
                    if (label.isNotEmpty() && src.isNotEmpty()) {
                        out += RawTocEntry(label, EpubArchive.resolve(base, src), EpubArchive.fragmentOf(src), depth)
                    }
                    walk(np, depth + 1)
                }
            }
            doc.byLocalName("navMap").firstOrNull()?.let { walk(it, 0) }
            return out
        }

        private fun xml(text: String): Document = Jsoup.parse(text, "", Parser.xmlParser())

        private fun Element.localName(): String = tagName().substringAfter(':')

        /** Namespace-agnostic lookup: matches "item", "opf:item", "dc:title"… */
        private fun Element.byLocalName(name: String): List<Element> =
            getAllElements().filter { it.localName().equals(name, ignoreCase = true) }
    }
}
