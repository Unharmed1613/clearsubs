package eu.clearsubs.app.core

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals

class TotalsTest {
    private fun d(s: String) = BigDecimal(s)
    private val today = LocalDate.of(2026, 3, 15)
    private val monthly = Span(1, SpanUnit.MONTHS)

    private fun sub(
        price: String = "10",
        interval: Span = monthly,
        anchor: LocalDate? = LocalDate.of(2026, 1, 10),
        prices: List<PricePoint> = listOf(PricePoint(d(price), LocalDate.of(2020, 1, 1))),
        share: Share = Share.Full,
        trialEnd: LocalDate? = null,
        trialOutcome: TrialOutcome? = null,
        endsOn: LocalDate? = null,
        archivedOn: LocalDate? = null,
    ) = SubForTotals(prices, interval, anchor, share, trialEnd, trialOutcome, endsOn, archivedOn)

    private fun Totals.rounded() = Triple(monthlyAverage.roundForDisplay(), yearly.roundForDisplay(), thisMonth.roundForDisplay())

    @Test fun emptyListIsZero() = assertEquals(Triple(d("0.00"), d("0.00"), d("0.00")), totals(emptyList(), today).rounded())

    @Test fun simpleMonthlySub() =
        assertEquals(Triple(d("10.00"), d("120.00"), d("10.00")), totals(listOf(sub()), today).rounded())

    @Test fun thisMonthIncludesChargesAlreadyDone() {
        // charge on 10th is before today (15th) but in the same calendar month
        assertEquals(d("10.00"), totals(listOf(sub()), today).thisMonth.roundForDisplay())
    }

    @Test fun thisMonthCountsWeeklyChargesOfWholeMonth() {
        // anchor Mondays: March 2026 has Mondays 2, 9, 16, 23, 30
        val s = sub(interval = Span(1, SpanUnit.WEEKS), anchor = LocalDate.of(2026, 3, 2))
        assertEquals(d("50.00"), totals(listOf(s), today).thisMonth.roundForDisplay())
    }

    @Test fun priceIncreaseOnlyFromChargeOnOrAfterValidFrom() {
        val prices = listOf(
            PricePoint(d("10"), LocalDate.of(2020, 1, 1)),
            PricePoint(d("12"), LocalDate.of(2026, 3, 12)),
        )
        // charge 10.03. still 10; average uses today's price 12
        val t = totals(listOf(sub(prices = prices)), today)
        assertEquals(d("10.00"), t.thisMonth.roundForDisplay())
        assertEquals(d("12.00"), t.monthlyAverage.roundForDisplay())
        val onTheDay = prices.dropLast(1) + PricePoint(d("12"), LocalDate.of(2026, 3, 10))
        assertEquals(d("12.00"), totals(listOf(sub(prices = onTheDay)), today).thisMonth.roundForDisplay())
    }

    @Test fun shareAppliesToAllThree() {
        val t = totals(listOf(sub(price = "18", share = Share.SplitBy(3))), today)
        assertEquals(Triple(d("6.00"), d("72.00"), d("6.00")), t.rounded())
    }

    @Test fun archivedBeforeThisMonthNeverCounts() {
        val s = sub(endsOn = LocalDate.of(2026, 2, 27), archivedOn = LocalDate.of(2026, 2, 28))
        assertEquals(Triple(d("0.00"), d("0.00"), d("0.00")), totals(listOf(s), today).rounded())
    }

    @Test fun archivedThisMonthCountsItsChargesThisMonthUpToItsEndButNotInTheAverage() {
        // ends 12.03., archived 13.03.: the charge of 10.03. was paid this month
        val s = sub(endsOn = LocalDate.of(2026, 3, 12), archivedOn = LocalDate.of(2026, 3, 13))
        assertEquals(Triple(d("0.00"), d("0.00"), d("10.00")), totals(listOf(s), today).rounded())
        // ended 09.03., before the charge of 10.03.
        val early = sub(endsOn = LocalDate.of(2026, 3, 9), archivedOn = LocalDate.of(2026, 3, 10))
        assertEquals(d("0.00"), totals(listOf(early), today).thisMonth.roundForDisplay())
    }

    @Test fun archivedByHandWithoutEndCountsChargesUpToTheArchiveDay() {
        val s = sub(archivedOn = LocalDate.of(2026, 3, 11))
        assertEquals(Triple(d("0.00"), d("0.00"), d("10.00")), totals(listOf(s), today).rounded())
        val before = sub(archivedOn = LocalDate.of(2026, 3, 9))
        assertEquals(d("0.00"), totals(listOf(before), today).thisMonth.roundForDisplay())
    }

    @Test fun trialThatEndsNeverCounts() {
        val s = sub(trialEnd = LocalDate.of(2026, 3, 1), trialOutcome = TrialOutcome.ENDS)
        assertEquals(Triple(d("0.00"), d("0.00"), d("0.00")), totals(listOf(s), today).rounded())
    }

    @Test fun trialThatBecomesPaidCountsFromItsTrialEnd() {
        // trial ends 20.03. (future): nothing counts yet, also not the past charge of 10.03.
        val running = sub(trialEnd = LocalDate.of(2026, 3, 20), trialOutcome = TrialOutcome.PAID)
        assertEquals(Triple(d("0.00"), d("0.00"), d("0.00")), totals(listOf(running), today).rounded())
        // trial end today: the first paid Charge may fall on it, so it counts from today
        val endsToday = sub(trialEnd = today, trialOutcome = TrialOutcome.PAID)
        assertEquals(d("10.00"), totals(listOf(endsToday), today).monthlyAverage.roundForDisplay())
        // trial ended 12.03.: average counts, charge of 10.03. (before trial end) does not, 
        val paid = sub(trialEnd = LocalDate.of(2026, 3, 12), trialOutcome = TrialOutcome.PAID)
        assertEquals(Triple(d("10.00"), d("120.00"), d("0.00")), totals(listOf(paid), today).rounded())
    }

    @Test fun chargeOnTheTrialEndIsTheFirstPaidCharge() {
        // Disney+ case: trial until 10.03., Charge on 10.03. → paid
        val paid = sub(trialEnd = LocalDate.of(2026, 3, 10), trialOutcome = TrialOutcome.PAID)
        assertEquals(d("10.00"), totals(listOf(paid), today).thisMonth.roundForDisplay())
    }

    @Test fun trialChargeAfterTrialEndCountsThisMonth() {
        val paid = sub(trialEnd = LocalDate.of(2026, 3, 9), trialOutcome = TrialOutcome.PAID)
        assertEquals(d("10.00"), totals(listOf(paid), today).thisMonth.roundForDisplay())
    }

    @Test fun cancelledSubCountsUntilItEnds() {
        val endsLater = sub(endsOn = LocalDate.of(2026, 3, 31))
        assertEquals(Triple(d("10.00"), d("120.00"), d("10.00")), totals(listOf(endsLater), today).rounded())
        val endsToday = sub(endsOn = today)
        assertEquals(d("10.00"), totals(listOf(endsToday), today).monthlyAverage.roundForDisplay())
        val ended = sub(endsOn = LocalDate.of(2026, 3, 14))
        assertEquals(Triple(d("0.00"), d("0.00"), d("10.00")), totals(listOf(ended), today).rounded())
    }

    @Test fun cancelledSubChargesAfterEndDoNotCount() {
        val s = sub(endsOn = LocalDate.of(2026, 3, 9)) // charge 10.03. is after the end
        assertEquals(d("0.00"), totals(listOf(s), today).thisMonth.roundForDisplay())
    }

    @Test fun sumsSeveralSubs() {
        val t = totals(listOf(sub(), sub(price = "120", interval = Span(1, SpanUnit.YEARS), anchor = LocalDate.of(2026, 3, 1))), today)
        assertEquals(Triple(d("20.00"), d("240.00"), d("130.00")), t.rounded())
    }

    @Test fun subWithoutChargeDateHasNoChargesThisMonth() {
        val t = totals(listOf(sub(anchor = null)), today)
        assertEquals(d("0.00"), t.thisMonth.roundForDisplay())
        assertEquals(d("10.00"), t.monthlyAverage.roundForDisplay())
    }
}
