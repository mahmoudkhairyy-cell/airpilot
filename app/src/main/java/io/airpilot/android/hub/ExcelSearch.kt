// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android.hub

import android.content.Context
import java.io.File

/**
 * Local spreadsheet search for the Hub: finds the newest .xlsx (or .csv) file
 * already on the phone, opens the requested sheet and reports matching rows.
 * Works with no network at all.
 */
class ExcelSearch(private val context: Context) {

    data class Found(val file: File, val modifiedMs: Long)

    fun newestWorkbook(): Found? {
        val roots = buildList {
            runCatching { add(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)) }
            runCatching { add(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS)) }
            runCatching { add(File(android.os.Environment.getExternalStorageDirectory(), "BlueMail")) }
        }
        val cutoff = System.currentTimeMillis() - 30L * 24 * 3600_000
        val files = mutableListOf<File>()
        for (root in roots) {
            if (root == null || !root.exists()) continue
            runCatching {
                root.walkTopDown().maxDepth(3).forEach { f ->
                    val name = f.name.lowercase()
                    if (f.isFile && (name.endsWith(".xlsx") || name.endsWith(".csv")) && f.lastModified() >= cutoff) {
                        files += f
                    }
                }
            }
        }
        val best = files.maxByOrNull { it.lastModified() } ?: return null
        return Found(best, best.lastModified())
    }

    fun search(term: String, sheetName: String = ""): String {
        val found = newestWorkbook() ?: return "مفيش ملف إكسل أو CSV في التنزيلات آخر ٣٠ يوم."
        val name = found.file.name
        if (name.lowercase().endsWith(".csv")) {
            val rows = readCsv(found.file)
            if (rows.isEmpty()) return "الملف $name فاضي أو مش مقروء."
            val sheet = XlsxReader.Sheet("CSV", rows)
            return "الملف: $name\n" + XlsxReader.formatMatches(sheet, term)
        }
        val sheets = runCatching { found.file.inputStream().use { XlsxReader.read(it) } }.getOrElse {
            return "مش قادر أقرا الملف $name."
        }
        if (sheets.isEmpty()) return "الملف $name مفيهوش أوراق مقروءة."
        val target = sheets.firstOrNull { it.name.equals(sheetName, ignoreCase = true) }
            ?: sheets.firstOrNull { XlsxReader.search(it, term, 1).isNotEmpty() }
            ?: sheets.first()
        val header = "الملف: $name - ورقة: " + target.name + "\n"
        return header + XlsxReader.formatMatches(target, term)
    }

    private fun readCsv(file: File): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        runCatching {
            file.bufferedReader().useLines { lines ->
                lines.take(5000).forEach { line ->
                    if (line.isNotBlank()) rows += splitCsvLine(line)
                }
            }
        }
        return rows
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    out += current.toString().trim()
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        out += current.toString().trim()
        return out
    }
}
