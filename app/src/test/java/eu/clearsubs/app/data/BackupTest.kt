package eu.clearsubs.app.data

import eu.clearsubs.app.core.DecodeResult
import eu.clearsubs.app.core.ExportFile
import eu.clearsubs.app.core.ExportSettings
import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.decodeExport
import eu.clearsubs.app.core.encodeExport
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupTest {
    private val d = LocalDate.of(2027, 1, 15)
    private val settings = ExportSettings("CHF", "07:30", true)
    private val categories = listOf(
        Category(1, "streaming", null, false),
        Category(2, "other", null, true),
        Category(13, null, "Pets", false),
    )
    private val full = Sub(
        id = 3, name = "Phone \"Ü\"", categoryId = 13, interval = Span(1, SpanUnit.MONTHS), chargeAnchor = d,
        prices = listOf(PricePoint(BigDecimal("29.90"), d.minusYears(1)), PricePoint(BigDecimal("31.99"), d)),
        start = d.minusYears(2), term = Span(24, SpanUnit.MONTHS), noticePeriod = Span(1, SpanUnit.MONTHS),
        renewalPeriod = Span(3, SpanUnit.MONTHS), trialEnd = d, trialOutcome = TrialOutcome.ENDS,
        share = Share.Amount(BigDecimal("4.50")), paymentMethod = "Direct debit", customerNumber = "4711",
        contractNumber = "0815", plan = "Giga M", link = "https://example.org", note = "n\nl2",
        cancelReminder = ReminderSetting(false, 10), chargeReminder = ReminderSetting(true, 1),
        trialReminder = ReminderSetting(false, 5), cancelledOn = d, endsOn = d.plusDays(30),
        confirmedOn = d.plusDays(2), archivedAt = d.plusDays(31),
    )
    private val minimal = Sub(
        id = 4, name = "Gym", categoryId = 1, interval = Span(1, SpanUnit.YEARS), chargeAnchor = null,
        prices = listOf(PricePoint(BigDecimal("0.10"), d)), share = Share.SplitBy(3),
    )

    private fun roundTrip(file: ExportFile) = (decodeExport(encodeExport(file)) as DecodeResult.Ok).file

    @Test fun `domain to json to domain is lossless`() {
        val export = roundTrip(buildExport(listOf(full, minimal), categories, settings))
        assertEquals(listOf(full, minimal), export.subs.map { it.toDomain() })
        assertEquals(categories, export.categories.map { it.toDomain() })
        assertEquals(settings, export.settings)
    }

    @Test fun `ids are kept so references stay intact`() {
        val export = roundTrip(buildExport(listOf(full), categories, settings))
        assertEquals(13L, export.subs.single().toDomain().categoryId)
        assertTrue(export.categories.any { it.id == 13L && it.name == "Pets" })
    }

    private class FakeSink : BackupSink {
        var calls = 0
        var received: ExportFile? = null
        override suspend fun replaceAll(file: ExportFile) { calls++; received = file }
    }

    @Test fun `a broken or too new file never reaches the sink`() = runBlocking {
        val sink = FakeSink()
        assertTrue(importBackup("{ nope", sink, d) is ImportResult.Malformed)
        assertEquals(ImportResult.UnsupportedVersion(9), importBackup("""{"formatVersion": 9}""", sink, d))
        val duplicatePrice = encodeExport(buildExport(listOf(minimal), categories, settings))
            .replace("\"validFrom\": \"2027-01-15\"", "\"validFrom\": \"2027-01-15\"},{\"amount\": \"1\", \"validFrom\": \"2027-01-15\"")
        assertTrue(importBackup(duplicatePrice, sink, d) is ImportResult.Malformed)
        assertEquals(0, sink.calls)
    }

    @Test fun `a good file is handed over once and reports its Sub count`() = runBlocking {
        val sink = FakeSink()
        val text = encodeExport(buildExport(listOf(full, minimal), categories, settings))
        assertEquals(ImportResult.Imported(2), importBackup(text, sink, d))
        assertEquals(1, sink.calls)
        assertEquals(2, sink.received!!.subs.size)
    }

    @Test fun `import archives Subs that have already ended`() = runBlocking {
        val running = full.copy(trialEnd = null, trialOutcome = null, archivedAt = null)
        val subs = listOf(
            running.copy(id = 1, endsOn = d.minusDays(1)),
            running.copy(id = 2, endsOn = d),
            running.copy(id = 3, endsOn = d.minusDays(9), archivedAt = d.minusDays(8)),
            minimal.copy(id = 4, trialEnd = d.minusDays(1), trialOutcome = TrialOutcome.ENDS),
            minimal.copy(id = 5),
        )
        val sink = FakeSink()
        importBackup(encodeExport(buildExport(subs, categories, settings)), sink, d)
        assertEquals(
            listOf(d, null, d.minusDays(8), d, null),
            sink.received!!.subs.map { it.toDomain().archivedAt },
        )
    }

    @Test fun `file names carry the date`() {
        assertEquals("clearsubs-2026-12-21.json", backupFileName(LocalDate.of(2026, 12, 21)))
        assertEquals("clearsubs-2026-12-21.csv", csvFileName(LocalDate.of(2026, 12, 21)))
    }

    @get:Rule val folder = TemporaryFolder()

    private fun safetyCopy(file: File = File(folder.root, "before-import.json")) =
        SafetyCopy(file) { Instant.parse("2027-01-15T10:00:00Z") }

    private fun goodText() = encodeExport(buildExport(listOf(minimal), categories, settings))

    @Test fun `the current data is copied before an import replaces it`() = runBlocking {
        val copy = safetyCopy()
        val sink = FakeSink()
        assertEquals(ImportResult.Imported(1), importSafely(goodText(), { "current" }, copy, sink, d))
        assertEquals("current", copy.read())
        assertEquals(1, sink.calls)
    }

    @Test fun `without a copy nothing is replaced`() {
        // The folder the copy would go into is a file, so it cannot be written.
        val unwritable = safetyCopy(File(folder.newFile("taken"), "before-import.json"))
        val sink = FakeSink()
        assertThrows(IOException::class.java) {
            runBlocking { importSafely(goodText(), { "current" }, unwritable, sink, d) }
        }
        assertEquals(0, sink.calls)
    }

    @Test fun `a broken file leaves the earlier copy alone`() = runBlocking {
        val copy = safetyCopy()
        copy.save("earlier")
        assertTrue(importSafely("{ nope", { "current" }, copy, FakeSink(), d) is ImportResult.Malformed)
        assertEquals("earlier", copy.read())
    }
}
