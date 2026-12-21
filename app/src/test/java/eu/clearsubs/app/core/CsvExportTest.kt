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

    private fun build(subs: List<ExportSub>, locale: Locale = Locale.US, currency: String = "EUR") =
        CsvExport.build(subs, currency, today, locale, { "Cat$it" })

    /** The fields of data row [index] (1 = first Sub), quotes removed; no field here holds the delimiter. */
    private fun fields(text: String, index: Int, sep: Char = ','): List<String> =
        text.trimEnd().split("\r\n")[index].split(sep).map { it.removeSurrounding("\"") }

    private val header = CsvExport.defaultHeader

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
            "\"A\",\"Cat5\",\"12.50\",\"12.50\",\"EUR\",\"1 months\",\"2027-03-15\",\"2027-04-07\",\"\",\"\",\"\",\"\",\"\",\"\"",
            rows[1],
        )
    }

    @Test fun `prices have the currency's digits and the locale's decimal separator`() {
        val whole = sub("A").copy(prices = listOf(ExportPrice("25", "2026-01-01")))
        assertEquals("25,00", fields(build(listOf(whole), Locale.GERMANY), 1, ';')[header.indexOf("Price")])
        assertEquals("25.00", fields(build(listOf(whole)), 1)[header.indexOf("Price")])
        val yen = sub("A").copy(prices = listOf(ExportPrice("1200.5", "2026-01-01")))
        assertEquals("1201", fields(build(listOf(yen), currency = "JPY"), 1)[header.indexOf("Price")])
        val long = sub("A").copy(prices = listOf(ExportPrice("84.005", "2026-01-01")))
        assertEquals("84.01", fields(build(listOf(long)), 1)[header.indexOf("Price")])
    }

    @Test fun `own share column holds what the user pays`() {
        val split = sub("Spotify").copy(prices = listOf(ExportPrice("10.99", "2026-01-01")), share = ExportShare("split", "3"))
        val row = fields(build(listOf(split), Locale.GERMANY), 1, ';')
        assertEquals("10,99", row[header.indexOf("Price")])
        assertEquals("3,66", row[header.indexOf("Own share")])
    }

    @Test fun `cancelled Subs have no last cancellation day`() {
        val cancelled = sub("A").copy(cancelledOn = "2027-03-01", endsOn = "2027-04-14")
        val row = fields(build(listOf(cancelled)), 1)
        assertEquals("", row[header.indexOf("Last cancellation day")])
        assertEquals("2027-04-14", row[header.indexOf("Ends on")])
    }

    @Test fun `next charge honours a trial that turns paid`() {
        // trial until 15.04.2027 and a Charge on that day: the first paid Charge is 15.04.
        val trial = sub("A").copy(trialEnd = "2027-04-15", trialOutcome = "PAID")
        assertEquals("2027-04-15", fields(build(listOf(trial)), 1)[header.indexOf("Next charge")])
    }

    @Test fun `header and interval text can be localized`() {
        val german = header.map { "de:$it" }
        val text = CsvExport.build(listOf(sub("A")), "EUR", today, Locale.GERMANY, { "Cat$it" }, german) { "${it.amount}x" }
        assertTrue(text.startsWith("\uFEFF\"de:Name\";"))
        assertEquals("1x", fields(text, 1, ';')[header.indexOf("Billing interval")])
    }
}
