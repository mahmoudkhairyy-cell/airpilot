// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 AirPilot Contributors

package io.airpilot.android

import io.airpilot.android.hub.XlsxReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxReaderTest {

    private fun buildXlsx(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry(
                "xl/workbook.xml",
                "<workbook><sheets><sheet name=\"Survey\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            )
            entry(
                "xl/_rels/workbook.xml.rels",
                "<Relationships><Relationship Id=\"rId1\" Type=\"worksheet\" " +
                    "Target=\"worksheets/sheet1.xml\"/></Relationships>",
            )
            entry(
                "xl/sharedStrings.xml",
                "<sst><si><t>Branch</t></si><si><t>Rating</t></si><si><t>Smouha</t></si>" +
                    "<si><t>Sidi Gaber</t></si><si><t>Bad</t></si></sst>",
            )
            entry(
                "xl/worksheets/sheet1.xml",
                "<worksheet><sheetData>" +
                    "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row>" +
                    "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>2</v></c><c r=\"B2\" t=\"s\"><v>4</v></c></row>" +
                    "<row r=\"3\"><c r=\"A3\" t=\"s\"><v>3</v></c><c r=\"B3\"><v>5</v></c></row>" +
                    "</sheetData></worksheet>",
            )
        }
        return out.toByteArray()
    }

    @Test
    fun readsSheetsRowsAndSharedStrings() {
        val sheets = XlsxReader.read(buildXlsx().inputStream())
        assertEquals(1, sheets.size)
        assertEquals("Survey", sheets[0].name)
        assertEquals(listOf("Branch", "Rating"), sheets[0].rows[0])
        assertEquals(listOf("Smouha", "Bad"), sheets[0].rows[1])
        assertEquals("5", sheets[0].rows[2][1])
    }

    @Test
    fun searchFindsRowsCaseInsensitively() {
        val sheet = XlsxReader.read(buildXlsx().inputStream()).first()
        val hits = XlsxReader.search(sheet, "smouha")
        assertEquals(1, hits.size)
        assertEquals(2, hits.first().rowNumber)
        assertTrue(XlsxReader.search(sheet, "nothing-here").isEmpty())
    }

    @Test
    fun searchMatchesNumbers() {
        val sheet = XlsxReader.read(buildXlsx().inputStream()).first()
        assertEquals(1, XlsxReader.search(sheet, "5").size)
    }
}
