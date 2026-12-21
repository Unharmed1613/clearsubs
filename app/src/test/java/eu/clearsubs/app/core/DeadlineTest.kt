package eu.clearsubs.app.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DeadlineTest {

    private fun d(day: Int, month: Int, year: Int) = LocalDate.of(year, month, day)
    private val today = d(21, 12, 2026)
    private fun months(n: Int) = Span(n, SpanUnit.MONTHS)
    private fun days(n: Int) = Span(n, SpanUnit.DAYS)

    // The six examples from "Fristen berechnen" in the design (today = 21.12.2026).

    @Test
    fun `24 month term, past day rolls to next monthly end`() {
        val sub = SubTerms(start = d(15, 1, 2025), term = months(24), noticePeriod = months(1), renewalPeriod = months(1), nextCharge = null)
        assertEquals(Deadline.Known(d(14, 1, 2027), d(14, 2, 2027)), deadline(sub, today))
    }

    @Test
    fun `12 month term with yearly renewal ends on leap day`() {
        val sub = SubTerms(start = d(1, 3, 2026), term = months(12), noticePeriod = months(3), renewalPeriod = months(12), nextCharge = null)
        assertEquals(Deadline.Known(d(29, 11, 2027), d(29, 2, 2028)), deadline(sub, today))
    }

    @Test
    fun `12 month term, month end notice counted like the calendar`() {
        val sub = SubTerms(start = d(1, 1, 2026), term = months(12), noticePeriod = months(1), renewalPeriod = months(1), nextCharge = null)
        assertEquals(Deadline.Known(d(31, 12, 2026), d(31, 1, 2027)), deadline(sub, today))
    }

    @Test
    fun `monthly sub without notice period ends the day before the next charge`() {
        val sub = SubTerms(start = null, term = null, noticePeriod = null, nextCharge = d(1, 1, 2027), billingInterval = months(1))
        assertEquals(Deadline.Known(d(31, 12, 2026), d(31, 12, 2026)), deadline(sub, today))
    }

    @Test
    fun `monthly sub with 7 day notice period`() {
        val sub = SubTerms(start = null, term = null, noticePeriod = days(7), nextCharge = d(5, 1, 2027), billingInterval = months(1))
        assertEquals(Deadline.Known(d(28, 12, 2026), d(4, 1, 2027)), deadline(sub, today))
    }

    @Test
    fun `term without notice period is unknown`() {
        val sub = SubTerms(start = d(1, 6, 2025), term = months(24), noticePeriod = null, nextCharge = null)
        assertEquals(Deadline.UnknownNoticePeriod, deadline(sub, today))
    }

    // Extra cases from the task brief and edge cases.

    @Test
    fun `last cancellation day today still counts`() {
        val sub = SubTerms(start = d(22, 1, 2026), term = months(12), noticePeriod = months(1), nextCharge = null)
        assertEquals(Deadline.Known(today, d(21, 1, 2027)), deadline(sub, today))
    }

    @Test
    fun `sub without term, last cancellation day today still counts`() {
        val sub = SubTerms(start = null, term = null, noticePeriod = null, nextCharge = d(22, 12, 2026), billingInterval = months(1))
        assertEquals(Deadline.Known(today, today), deadline(sub, today))
    }

    @Test
    fun `sub without term rolls to the following charge when the day is past`() {
        val sub = SubTerms(start = null, term = null, noticePeriod = days(7), nextCharge = d(23, 12, 2026), billingInterval = months(1))
        assertEquals(Deadline.Known(d(15, 1, 2027), d(22, 1, 2027)), deadline(sub, today))
    }

    @Test
    fun `sub without term computes later charges from the given charge date`() {
        // Charges from 31.01.2026: ... 31.12.2026, 31.01.2027 – not drifted to the 28th.
        val sub = SubTerms(start = null, term = null, noticePeriod = days(1), nextCharge = d(31, 1, 2026), billingInterval = months(1))
        assertEquals(Deadline.Known(d(29, 12, 2026), d(30, 12, 2026)), deadline(sub, today))
    }

    @Test
    fun `term without start date is unknown, not guessed from the next charge`() {
        val sub = SubTerms(
            start = null, term = months(24), noticePeriod = months(3), renewalPeriod = months(12),
            nextCharge = d(5, 1, 2027), billingInterval = months(1),
        )
        assertEquals(Deadline.UnknownStart, deadline(sub, today))
    }

    @Test
    fun `term without start date and notice period reports the missing notice period`() {
        val sub = SubTerms(start = null, term = months(24), noticePeriod = null, nextCharge = d(5, 1, 2027), billingInterval = months(1))
        assertEquals(Deadline.UnknownNoticePeriod, deadline(sub, today))
    }

    @Test
    fun `nothing to cancel without term and next charge`() {
        val sub = SubTerms(start = d(1, 1, 2026), term = null, noticePeriod = months(1), nextCharge = null)
        assertEquals(Deadline.None, deadline(sub, today))
    }

    @Test
    fun `term and renewal counted from the start in one step`() {
        // 31.01.2026 + 1 month + 10 × 1 month = 31.12.2026 (not drifted via 28.02).
        val sub = SubTerms(start = d(31, 1, 2026), term = months(1), noticePeriod = days(0), nextCharge = null)
        assertEquals(Deadline.Known(d(30, 12, 2026), d(30, 12, 2026)), deadline(sub, today))
    }

    @Test
    fun `years and months mix in one step`() {
        val sub = SubTerms(start = d(15, 1, 2025), term = Span(2, SpanUnit.YEARS), noticePeriod = months(1), renewalPeriod = months(1), nextCharge = null)
        assertEquals(Deadline.Known(d(14, 1, 2027), d(14, 2, 2027)), deadline(sub, today))
    }

    @Test
    fun `term still running uses the end of the term`() {
        val sub = SubTerms(start = d(1, 1, 2026), term = months(24), noticePeriod = months(3), nextCharge = null)
        assertEquals(Deadline.Known(d(30, 9, 2027), d(31, 12, 2027)), deadline(sub, today))
    }

    @Test
    fun `very old contract with daily renewal finishes quickly`() {
        val sub = SubTerms(start = d(1, 1, 1950), term = days(1), noticePeriod = Span(10, SpanUnit.YEARS), renewalPeriod = days(1), nextCharge = null)
        val result = deadline(sub, today) as Deadline.Known
        assertEquals(today, result.lastDay)
        assertEquals(d(21, 12, 2036), result.endsOn)
    }
}
