package eu.clearsubs.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFormatTest {
    private val reminder = ExportReminder(true, 7)
    private fun sub(id: Long = 1, categoryId: Long = 1, prices: List<ExportPrice> = listOf(ExportPrice("9.90", "2026-01-01"))) =
        ExportSub(
            id = id, name = "S$id", categoryId = categoryId, interval = ExportSpan(1, "MONTHS"),
            prices = prices, renewalPeriod = ExportSpan(1, "MONTHS"),
            cancelReminder = reminder, chargeReminder = reminder, trialReminder = reminder,
        )

    private fun file(vararg subs: ExportSub, categories: List<ExportCategory> = listOf(ExportCategory(1, key = "other"))) =
        ExportFile(
            settings = ExportSettings("EUR", "09:00", false),
            categories = categories,
            subs = subs.toList(),
        )

    private fun decoded(file: ExportFile) = (decodeExport(encodeExport(file)) as DecodeResult.Ok).file

    @Test fun `encode then decode gives the same file`() {
        val f = file(sub(1), sub(2, prices = listOf(ExportPrice("5.00", "2026-01-01"), ExportPrice("6.50", "2027-01-01"))))
        assertEquals(f, decoded(f))
    }

    @Test fun `money is written as a string and the version is 1`() {
        val text = encodeExport(file(sub()))
        assertTrue(text.contains("\"amount\": \"9.90\""))
        assertTrue(text.contains("\"formatVersion\": 1"))
    }

    @Test fun `unknown fields are ignored`() {
        val text = encodeExport(file(sub())).replaceFirst("{", "{\"future\": {\"a\": 1},")
        assertTrue(decodeExport(text) is DecodeResult.Ok)
    }

    @Test fun `higher version is rejected even if the rest looks different`() {
        assertEquals(DecodeResult.UnsupportedVersion(2), decodeExport("""{"formatVersion": 2, "other": []}"""))
    }

    @Test fun `broken json is malformed`() {
        assertTrue(decodeExport("{ not json") is DecodeResult.Malformed)
        assertTrue(decodeExport("") is DecodeResult.Malformed)
        assertTrue(decodeExport("[1,2]") is DecodeResult.Malformed)
    }

    @Test fun `missing version or fields are malformed`() {
        assertTrue(decodeExport("{}") is DecodeResult.Malformed)
        assertTrue(decodeExport("""{"formatVersion": 1}""") is DecodeResult.Malformed)
    }

    @Test fun `invalid values are malformed`() {
        val bad = listOf(
            sub(prices = listOf(ExportPrice("abc", "2026-01-01"))),
            sub(prices = listOf(ExportPrice("1.00", "2026-13-01"))),
            sub(prices = emptyList()),
            sub(categoryId = 99),
            sub().copy(interval = ExportSpan(1, "FORTNIGHTS")),
            sub().copy(share = ExportShare("split", "0")),
            sub().copy(trialOutcome = "MAYBE"),
        )
        for (s in bad) assertTrue("$s", decodeExport(encodeExport(file(s))) is DecodeResult.Malformed)
    }

    @Test fun `duplicate price dates, sub ids and category ids are malformed`() {
        val twice = listOf(ExportPrice("1", "2026-01-01"), ExportPrice("2", "2026-01-01"))
        assertTrue(decodeExport(encodeExport(file(sub(prices = twice)))) is DecodeResult.Malformed)
        assertTrue(decodeExport(encodeExport(file(sub(1), sub(1)))) is DecodeResult.Malformed)
        val cats = listOf(ExportCategory(1, key = "other"), ExportCategory(1, name = "X"))
        assertTrue(decodeExport(encodeExport(file(sub(), categories = cats))) is DecodeResult.Malformed)
    }

    @Test fun `a leading BOM is tolerated`() {
        assertTrue(decodeExport("\uFEFF" + encodeExport(file(sub()))) is DecodeResult.Ok)
    }
}
