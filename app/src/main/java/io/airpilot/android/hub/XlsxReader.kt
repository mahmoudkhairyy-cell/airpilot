// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Tiny dependency-free .xlsx reader: sheet names, cell values and search.
 * Runs entirely on the device with no network. Values are reported as stored
 * in the file; a formula cell shows its cached value when one was saved.
 */
object XlsxReader {
    data class Sheet(val name: String, val rows: List<List<String>>)
    data class Match(val rowNumber: Int, val cells: List<String>)

    private const val QUOTE = "\u0022"

    fun read(input: InputStream, maxRowsPerSheet: Int = 5000): List<Sheet> {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val bytes = zip.readBytes()
                    if (bytes.size <= 8 * 1024 * 1024) entries[entry.name] = bytes
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val shared = parseSharedStrings(entries["xl/sharedStrings.xml"])
        val rels = parseRels(entries["xl/_rels/workbook.xml.rels"])
        val sheets = parseWorkbook(entries["xl/workbook.xml"])
        val out = mutableListOf<Sheet>()
        for ((name, rid) in sheets) {
            val target = rels[rid] ?: continue
            val path = if (target.startsWith("/")) target.trimStart('/') else "xl/" + target.trimStart('/')
            val xml = entries[path] ?: continue
            out += Sheet(name, parseSheet(xml, shared, maxRowsPerSheet))
        }
        if (out.isEmpty()) {
            entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sorted()
                .forEach { path ->
                    val xml = entries[path] ?: return@forEach
                    out += Sheet(
                        path.substringAfterLast('/').removeSuffix(".xml"),
                        parseSheet(xml, shared, maxRowsPerSheet),
                    )
                }
        }
        return out
    }

    fun search(sheet: Sheet, term: String, limit: Int = 20): List<Match> {
        val needle = term.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val out = mutableListOf<Match>()
        for ((index, row) in sheet.rows.withIndex()) {
            if (row.any { it.lowercase().contains(needle) }) {
                out += Match(index + 1, row)
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun formatMatches(sheet: Sheet, term: String, limit: Int = 8): String {
        val hits = search(sheet, term, limit)
        if (hits.isEmpty()) return "No row contains the term in sheet " + sheet.name
        val sb = StringBuilder()
        sb.appendLine("Found " + hits.size + " rows in sheet " + sheet.name + ":")
        for (hit in hits) {
            val cells = hit.cells.filter { it.isNotBlank() }.take(6).joinToString(" | ")
            sb.appendLine("- row " + hit.rowNumber + ": " + cells)
        }
        return sb.toString().trim()
    }

    private fun parseSharedStrings(xml: ByteArray?): List<String> {
        if (xml == null) return emptyList()
        val text = String(xml, Charsets.UTF_8)
        val out = mutableListOf<String>()
        for (si in Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
            val parts = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                .findAll(si.groupValues[1])
                .map { unescape(it.groupValues[1]) }
                .toList()
            out += parts.joinToString("")
        }
        return out
    }

    private fun parseRels(xml: ByteArray?): Map<String, String> {
        if (xml == null) return emptyMap()
        val text = String(xml, Charsets.UTF_8)
        val map = HashMap<String, String>()
        for (m in Regex("<Relationship[^>]*>").findAll(text)) {
            val tag = m.value
            val id = attr(tag, "Id") ?: continue
            val target = attr(tag, "Target") ?: continue
            map[id] = target
        }
        return map
    }

    private fun parseWorkbook(xml: ByteArray?): List<Pair<String, String>> {
        if (xml == null) return emptyList()
        val text = String(xml, Charsets.UTF_8)
        val out = mutableListOf<Pair<String, String>>()
        for (m in Regex("<sheet[^>]*>").findAll(text)) {
            val tag = m.value
            val name = attr(tag, "name") ?: continue
            val rid = attr(tag, "r:id").orEmpty()
            out += unescape(name) to rid
        }
        return out
    }

    private fun parseSheet(xml: ByteArray, shared: List<String>, maxRows: Int): List<List<String>> {
        val text = String(xml, Charsets.UTF_8)
        val rows = mutableListOf<List<String>>()
        for (rowMatch in Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
            if (rows.size >= maxRows) break
            val cells = mutableListOf<String>()
            val rowBody = rowMatch.groupValues[1]
            for (cell in Regex("<c[^>]*?(?:/>|>.*?</c>)", RegexOption.DOT_MATCHES_ALL).findAll(rowBody)) {
                val tag = cell.value
                val type = attr(tag, "t").orEmpty()
                val value = Regex("<v[^>]*>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
                    .find(tag)?.groupValues?.get(1)
                val inline = Regex("<is>.*?<t[^>]*>(.*?)</t>.*?</is>", RegexOption.DOT_MATCHES_ALL)
                    .find(tag)?.groupValues?.get(1)
                val cellText = when {
                    inline != null -> unescape(inline)
                    value == null -> ""
                    type == "s" -> shared.getOrNull(value.trim().toIntOrNull() ?: -1).orEmpty()
                    else -> unescape(value)
                }
                cells += cellText
            }
            rows += cells
        }
        return rows
    }

    private fun attr(tag: String, key: String): String? {
        val marker = key + "=" + QUOTE
        val start = tag.indexOf(marker)
        if (start < 0) return null
        val from = start + marker.length
        val end = tag.indexOf(QUOTE, from)
        if (end < 0) return null
        return tag.substring(from, end)
    }

    private fun unescape(raw: String): String = raw
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", QUOTE)
        .replace("&apos;", "\u0027")
        .replace("&amp;", "&")
}
