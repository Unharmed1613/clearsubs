package eu.clearsubs.app.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ChargeScheduleTest {

    private fun d(day: Int, month: Int, year: Int) = LocalDate.of(year, month, day)
    private val monthly = Span(1, SpanUnit.MONTHS)
    private val yearly = Span(1, SpanUnit.YEARS)

    @Test
    fun `monthly charges from the 31st clamp to month end without drifting`() {
        assertEquals(
            listOf(d(31, 1, 2026), d(28, 2, 2026), d(31, 3, 2026), d(30, 4, 2026)),
            chargesBetween(d(31, 1, 2026), monthly, d(1, 1, 2026), d(30, 4, 2026)),
        )
    }

    @Test
    fun `yearly charges from a leap day`() {
        assertEquals(
            listOf(d(28, 2, 2029), d(28, 2, 2030), d(28, 2, 2031), d(29, 2, 2032)),
            chargesBetween(d(29, 2, 2028), yearly, d(1, 1, 2029), d(31, 12, 2032)),
        )
    }

    @Test
    fun `range bounds are inclusive`() {
        assertEquals(
            listOf(d(15, 12, 2026), d(15, 1, 2027)),
            chargesBetween(d(15, 1, 2026), monthly, d(15, 12, 2026), d(15, 1, 2027)),
        )
    }

    @Test
    fun `no charges in an empty range`() {
        assertEquals(
            emptyList<LocalDate>(),
            chargesBetween(d(15, 1, 2026), monthly, d(16, 12, 2026), d(14, 1, 2027)),
        )
    }

    @Test
    fun `next charge every two weeks`() {
        assertEquals(d(29, 12, 2026), nextCharge(d(1, 12, 2026), Span(2, SpanUnit.WEEKS), d(21, 12, 2026)))
    }

    @Test
    fun `next charge on today is today`() {
        assertEquals(d(21, 12, 2026), nextCharge(d(21, 1, 2026), monthly, d(21, 12, 2026)))
    }

    @Test
    fun `next charge of a future anchor is the anchor`() {
        assertEquals(d(5, 1, 2027), nextCharge(d(5, 1, 2027), monthly, d(21, 12, 2026)))
    }

    @Test
    fun `next charge from an old month-end anchor stays exact`() {
        assertEquals(d(31, 12, 2026), nextCharge(d(31, 1, 1990), monthly, d(21, 12, 2026)))
    }
}
