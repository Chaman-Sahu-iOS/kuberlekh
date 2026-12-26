package com.chamansahu.kuberlekh.statement

import android.util.Xml
import com.chamansahu.kuberlekh.core.statement.StatementReader
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Turns a statement file into rows of cells. CSV as text; Excel .xlsx by reading its first sheet's
 * XML straight from the zip (no library, nothing written to disk). Old .xls and PDF aren't read:
 * the app says so and asks for CSV or .xlsx, which every bank's net banking can download.
 * The bytes stay in memory only while being read.
 */
object StatementFile {
    sealed interface Result {
        data class Rows(val rows: List<List<String>>) : Result
        data class Unsupported(val why: String) : Result
    }

    private const val MAX_BYTES = 10 * 1024 * 1024
    private const val MAX_ROWS = 20_000

    fun rows(bytes: ByteArray, name: String?): Result {
        if (bytes.size > MAX_BYTES) return Result.Unsupported("This file is too large for a statement (over 10 MB).")
        val n = name.orEmpty().lowercase()
        return when {
            bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> xlsx(bytes)
            n.endsWith(".pdf") || (bytes.size > 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "%PDF") ->
                Result.Unsupported("PDF statements can't be read yet. In net banking, download the statement as Excel (.xlsx) or CSV instead.")
            n.endsWith(".xls") || (bytes.size > 8 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte()) ->
                Result.Unsupported("Old Excel (.xls) files can't be read. Open it and save as .xlsx or CSV, or download CSV from net banking.")
            else -> Result.Rows(StatementReader.csv(String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")).take(MAX_ROWS))
        }
    }

    private fun xlsx(bytes: ByteArray): Result {
        var shared: ByteArray? = null; var sheet: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    "xl/sharedStrings.xml" -> shared = z.readBytes()
                    "xl/worksheets/sheet1.xml" -> sheet = z.readBytes()
                }
                if (shared != null && sheet != null) break
            }
        }
        val s = sheet ?: return Result.Unsupported("This Excel file has no sheet the app can read.")
        val strings = shared?.let(::sharedStrings) ?: emptyList()
        return Result.Rows(sheetRows(s, strings))
    }

    private fun parser(b: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(ByteArrayInputStream(b), "UTF-8")
    }

    private fun sharedStrings(b: ByteArray): List<String> {
        val out = ArrayList<String>(); val p = parser(b); val cur = StringBuilder(); var inSi = false; var inT = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) { "si" -> { inSi = true; cur.clear() }; "t" -> inT = inSi }
                XmlPullParser.TEXT -> if (inT) cur.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) { "t" -> inT = false; "si" -> { out += cur.toString(); inSi = false } }
            }
        }
        return out
    }

    /** Cells by column letter, so empty cells keep their place. Excel dates arrive as day numbers. */
    private fun sheetRows(b: ByteArray, strings: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>(); val p = parser(b)
        var row: MutableMap<Int, String>? = null; var col = 0; var type: String? = null; var style: String? = null
        val v = StringBuilder(); var inV = false
        while (p.next() != XmlPullParser.END_DOCUMENT && rows.size < MAX_ROWS) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> row = HashMap()
                    "c" -> { col = colIndex(p.getAttributeValue(null, "r")) ?: (row?.size ?: 0); type = p.getAttributeValue(null, "t"); style = p.getAttributeValue(null, "s"); v.clear() }
                    "v", "t" -> { inV = true }
                }
                XmlPullParser.TEXT -> if (inV) v.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inV = false
                    "c" -> row?.put(col, cellText(v.toString(), type, style, strings))
                    "row" -> row?.let { r -> val max = r.keys.maxOrNull() ?: -1; rows += (0..max).map { r[it].orEmpty() } }.also { row = null }
                }
            }
        }
        return rows
    }

    private fun cellText(raw: String, type: String?, @Suppress("UNUSED_PARAMETER") style: String?, strings: List<String>): String = when (type) {
        "s" -> raw.toIntOrNull()?.let { strings.getOrNull(it) }.orEmpty()
        else -> raw   // numbers stay numbers; the reader turns Excel day numbers into dates only in the date column
    }

    private fun colIndex(ref: String?): Int? {
        val letters = ref?.takeWhile { it.isLetter() } ?: return null
        if (letters.isEmpty()) return null
        return letters.fold(0) { a, ch -> a * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
    }
}
