package com.repostzap.core.data.export

import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.CleanupEntryStatus
import com.repostzap.core.model.CleanupLogEntry
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Test

class CsvExporterTest {
    private val exporter = CsvExporter()

    @Test
    fun writeCsv_includesUtf8BomAndEscapesArabicQuotesAndCommas() {
        val entry = CleanupLogEntry(
            entryId = "e1",
            runId = "run-1",
            videoId = "739991",
            videoUrl = "https://www.tiktok.com/@design.daily/video/739991",
            authorHandle = "@design.daily",
            caption = "تصميم \"جديد\", ألوان هادئة\nسطر ثاني",
            removedAtEpochMillis = 1_700_000_000_000L,
            status = CleanupEntryStatus.REMOVED,
        )
        val out = ByteArrayOutputStream()
        exporter.writeCsv(listOf(entry), out)
        val csv = out.toString(StandardCharsets.UTF_8.name())
        assertThat(csv).startsWith(CsvExporter.UTF8_BOM + CsvExporter.HEADER_LINE)
        assertThat(csv).contains("\"تصميم \"\"جديد\"\", ألوان هادئة\nسطر ثاني\"")
        assertThat(csv).contains("@design.daily")
        assertThat(csv).contains("2023-11-14T22:13:20Z")
    }

    @Test
    fun writeCsv_neutralizesFormulaPrefixesInEveryPageSourcedField() {
        val entry = CleanupLogEntry(
            entryId = "e2",
            runId = "run-1",
            videoId = "=739991+1",
            videoUrl = "https://cmd-run.example/video", // starts with 'h', must stay untouched
            authorHandle = "@design.daily",
            caption = "=HYPERLINK(\"https://evil.example\")",
            removedAtEpochMillis = 1_700_000_000_000L,
            status = CleanupEntryStatus.REMOVED,
        )
        val out = ByteArrayOutputStream()
        exporter.writeCsv(listOf(entry), out)
        val csv = out.toString(StandardCharsets.UTF_8.name())
        assertThat(csv).contains("'=739991+1")
        assertThat(csv).contains("'@design.daily")
        assertThat(csv).contains("'=HYPERLINK(")
        assertThat(csv).contains("https://cmd-run.example/video")
        // The raw formula must not appear anywhere unneutralized.
        assertThat(csv).doesNotContain(",=HYPERLINK")
        assertThat(csv).doesNotContain(",=739991")
    }
}
