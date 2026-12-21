package eu.clearsubs.app.core

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExportTest {
    private val today = LocalDate.of(2027, 3, 10)
    private val reminder = ExportReminder(true, 7)
    private fun sub(name: String, note: String? = null) = ExportSub(
        id = 1, name = name, categoryId = 5, interval = ExportSpan(1, "MONTHS"), chargeAnchor = "2027-01-15",
        prices = listOf(ExportPrice("9.90", "2026-01-01"), ExportPrice("12.50", "2027-02-01")),
        renewalPeriod = ExportSpan(1, "MONTHS"), note = note, noticePeriod = ExportSpan(7, "DAYS"),
        cancelReminder = reminder, chargeReminder = reminder, trialReminder = reminder,
    )

    private fun build(subs: List<ExportSub>, locale: Locale = Locale.US) =
        CsvExport.build(subs, "EUR", today, locale, { "Cat$it" })

    @Test fun `starts with a BOM and a quoted header`() {
        val text = build(emptyList())
        assertTrue(text.startsWith("\uFEFF\"Name\",\"Category\""))
    }

    @Test fun `delimiter follows the decimal separator`() {
        assertEquals(';', CsvExport.delimiter(Locale.GERMANY))
        assertEquals(',', CsvExport.delimiter(Locale.US))
        assertTrue(build(emptyList(), Locale.GERMANY).contains("\"Name\";\"Category\""))
    }

    @Test fun `quotes are doubled and delimiters stay inside the field`() {
        val line = build(listOf(sub("He said \"hi\", ok", note = "a;b\nc")), Locale.GERMANY).lines()[1]
        assertTrue(line, line.startsWith("\"He said \"\"hi\"\", ok\";\"Cat5\";"))
    }

    @Test fun `one row per Sub with the current price, next charge and last cancellation day`() {
        val rows = build(listOf(sub("A"), sub("B"))).trimEnd().split("\r\n")
        assertEquals(3, rows.size)
        // Price valid on 2027-03-10 is 12.50; next charge 2027-03-15; ends 03-14, minus 7 days = 03-07 is past,
        // so the following Charge's day 2027-04-07 counts.
        assertEquals(
            "\"A\",\"Cat5\",\"12.50\",\"EUR\",\"1 months\",\"2027-03-15\",\"2027-04-07\",\"\",\"\",\"\",\"\",\"\",\"\"",
            rows[1],
        )
    }
}
