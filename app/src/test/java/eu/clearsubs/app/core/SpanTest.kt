package eu.clearsubs.app.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class SpanTest {

    private fun d(day: Int, month: Int, year: Int) = LocalDate.of(year, month, day)

    @Test
    fun `month is clamped to the last day of a shorter month`() {
        assertEquals(d(30, 4, 2026), d(31, 1, 2026).plus(Span(1, SpanUnit.MONTHS), 3))
    }

    @Test
    fun `times are computed from the start date in one step`() {
        // Chaining 31.01 -> 28.02 -> 28.03 would be wrong; one step gives 31.03.
        assertEquals(d(31, 3, 2026), d(31, 1, 2026).plus(Span(1, SpanUnit.MONTHS), 2))
    }

    @Test
    fun `each unit adds the right amount`() {
        val start = d(1, 12, 2026)
        assertEquals(d(11, 12, 2026), start.plus(Span(5, SpanUnit.DAYS), 2))
        assertEquals(d(29, 12, 2026), start.plus(Span(2, SpanUnit.WEEKS), 2))
        assertEquals(d(1, 3, 2027), start.plus(Span(3, SpanUnit.MONTHS)))
        assertEquals(d(1, 12, 2030), start.plus(Span(2, SpanUnit.YEARS), 2))
    }

    @Test
    fun `leap day anchor keeps the 29th in later leap years`() {
        val anchor = d(29, 2, 2028)
        assertEquals(d(28, 2, 2029), anchor.plus(Span(1, SpanUnit.YEARS), 1))
        assertEquals(d(29, 2, 2032), anchor.plus(Span(1, SpanUnit.YEARS), 4))
    }

    @Test
    fun `minus counts months like the calendar`() {
        assertEquals(d(28, 11, 2026), d(28, 2, 2027).minus(Span(3, SpanUnit.MONTHS)))
        assertEquals(d(31, 12, 2026), d(31, 1, 2027).minus(Span(1, SpanUnit.MONTHS)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative amount is rejected`() {
        Span(-1, SpanUnit.DAYS)
    }
}
