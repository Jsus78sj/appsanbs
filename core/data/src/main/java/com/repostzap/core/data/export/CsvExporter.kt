package com.repostzap.core.data.export

import com.repostzap.core.model.CleanupLogEntry
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CsvExporter @Inject constructor() {

    fun buildCsvContent(entries: List<CleanupLogEntry>): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val sb = StringBuilder()
        sb.append(UTF8_BOM)
        sb.append(HEADER_LINE).append(CRLF)

        for (entry in entries) {
            sb.append(escapeField(entry.runId)).append(',')
            sb.append(escapeField(formatter.format(Date(entry.removedAtEpochMillis)))).append(',')
            sb.append(escapeField(entry.status.name)).append(',')
            // Everything that came from the page (not just the caption) can start with = + - @
            // or a tab and so must be neutralized before a spreadsheet app interprets it as a formula.
            sb.append(escapeField(neutralizeFormula(entry.authorHandle))).append(',')
            sb.append(escapeField(neutralizeFormula(entry.videoId))).append(',')
            sb.append(escapeField(neutralizeFormula(entry.videoUrl))).append(',')
            sb.append(escapeField(neutralizeFormula(entry.caption)))
            sb.append(CRLF)
        }
        return sb.toString()
    }

    fun writeCsv(entries: List<CleanupLogEntry>, outputStream: OutputStream) {
        val content = buildCsvContent(entries)
        outputStream.write(content.toByteArray(StandardCharsets.UTF_8))
        outputStream.flush()
    }

    internal fun neutralizeFormula(raw: String): String =
        if (raw.isNotEmpty() && raw[0] in FORMULA_PREFIXES) "'" + raw else raw

    internal fun escapeField(raw: String): String {
        val needsQuotes = raw.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuotes) return raw
        val doubledQuotes = raw.replace("\"", "\"\"")
        return "\"$doubledQuotes\""
    }

    companion object {
        const val UTF8_BOM = "\uFEFF"
        const val HEADER_LINE = "run_id,removed_at_utc,status,author_handle,video_id,video_url,caption"
        private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')
        private const val CRLF = "\r\n"
    }
}
