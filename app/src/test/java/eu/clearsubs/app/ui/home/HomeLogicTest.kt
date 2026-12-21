package eu.clearsubs.app.ui.home

import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.isMonthlyOrShorter
import eu.clearsubs.app.data.Sub
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLogicTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val month = Span(1, SpanUnit.MONTHS)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    private fun sub(
        id: Long,
        name: String = "Sub $id",
        price: String = "10",
        interval: Span = month,
        anchor: LocalDate? = d(2026, 12, 23),
        share: Share = Share.Full,
        start: LocalDate? = null,
        term: Span? = null,
        notice: Span? = null,
        trialEnd: LocalDate? = null,
        trialOutcome: TrialOutcome? = null,
        cancelledOn: LocalDate? = null,
        endsOn: LocalDate? = null,
        archivedAt: LocalDate? = null,
    ) = Sub(
        id = id, name = name, categoryId = 1, interval = interval, chargeAnchor = anchor,
        prices = listOf(PricePoint(BigDecimal(price), d(2020, 1, 1))), start = start, term = term, noticePeriod = notice,
        trialEnd = trialEnd, trialOutcome = trialOutcome, share = share,
        cancelledOn = cancelledOn, endsOn = endsOn, archivedAt = archivedAt,
    )

    // --- Subs list ---

    @Test fun rowsAreSortedByNextChargeAndSubsWithoutChargeComeLast() {
        val rows = homeRows(
            listOf(
                sub(1, "Strom", anchor = d(2027, 1, 15)),
                sub(2, "Trial", anchor = null, trialEnd = d(2026, 12, 28), trialOutcome = TrialOutcome.ENDS),
                sub(3, "Netflix", anchor = d(2026, 11, 23)),
                sub(4, "Handy", anchor = d(2027, 1, 15)),
            ),
            today,
        )
        assertEquals(listOf("Netflix", "Handy", "Strom", "Trial"), rows.map { it.sub.name })
        assertEquals(d(2026, 12, 23), rows[0].nextCharge)
        assertNull(rows[3].nextCharge)
    }

    @Test fun archivedSubsAreNotListed() {
        val rows = homeRows(listOf(sub(1), sub(2, archivedAt = d(2026, 12, 1))), today)
        assertEquals(listOf(1L), rows.map { it.sub.id })
    }

    @Test fun rowShowsOwnShare() {
        val row = homeRows(listOf(sub(1, price = "10.98", share = Share.SplitBy(3))), today).single()
        assertEquals(BigDecimal("3.66"), row.ownAmount.setScale(2, java.math.RoundingMode.HALF_UP))
        assertEquals(0, BigDecimal("10.98").compareTo(row.fullPrice))
    }

    @Test fun chargeOnTodayIsStillNext() {
        assertEquals(today, homeRows(listOf(sub(1, anchor = d(2026, 11, 21))), today).single().nextCharge)
    }

    @Test fun cancelledSubRunsUntilItsEndAndHasNoChargeAfterIt() {
        val row = homeRows(listOf(sub(1, anchor = d(2027, 1, 15), cancelledOn = d(2026, 12, 1), endsOn = d(2027, 1, 14))), today).single()
        assertEquals(RowStatus.Cancelled(d(2027, 1, 14)), row.status)
        assertNull(row.nextCharge)
    }

    @Test fun cancelledSubKeepsChargesBeforeItsEnd() {
        val row = homeRows(listOf(sub(1, anchor = d(2026, 12, 23), cancelledOn = d(2026, 12, 1), endsOn = d(2027, 2, 14))), today).single()
        assertEquals(d(2026, 12, 23), row.nextCharge)
    }

    @Test fun trialThatTurnsPaidIsFirstChargedAfterItsEnd() {
        val row = homeRows(
            listOf(sub(1, anchor = d(2026, 12, 1), trialEnd = d(2026, 12, 28), trialOutcome = TrialOutcome.PAID)),
            today,
        ).single()
        assertEquals(d(2027, 1, 1), row.nextCharge)
        assertEquals(RowStatus.Trial(d(2026, 12, 28), paidAfter = true), row.status)
    }

    @Test fun chargeOnTheTrialEndIsTheNextCharge() {
        // Emulator check: Disney+ trial until 28.12.2026, next charge 28.12.2026, turns paid.
        val row = homeRows(
            listOf(sub(1, anchor = d(2026, 12, 28), trialEnd = d(2026, 12, 28), trialOutcome = TrialOutcome.PAID)),
            today,
        ).single()
        assertEquals(d(2026, 12, 28), row.nextCharge)
    }

    // --- Cancel soon ---

    @Test fun contractWithLastDayWithin30DaysIsListedWithDaysLeft() {
        // Spec example: Start 15.01.2025, 24 months, notice 1 month → cancel by 14.01.2027.
        val handy = sub(1, "Handy", anchor = d(2027, 1, 15), start = d(2025, 1, 15), term = Span(24, SpanUnit.MONTHS), notice = month)
        val soon = cancelSoon(listOf(handy), today).single()
        assertEquals(d(2027, 1, 14), soon.date)
        assertEquals(CancelSoon.Kind.LAST_CANCELLATION_DAY, soon.kind)
        assertEquals(24L, soon.daysLeft)
        assertFalse(soon.urgent)
    }

    @Test fun lastDayMoreThan30DaysAwayIsNotListed() {
        // Spec example: Start 01.03.2026, 12 months, notice 3 months, +12 months → cancel by 29.11.2027.
        val contract = sub(1, start = d(2026, 3, 1), term = Span(12, SpanUnit.MONTHS), notice = Span(3, SpanUnit.MONTHS))
            .copy(renewalPeriod = Span(12, SpanUnit.MONTHS))
        assertTrue(cancelSoon(listOf(contract), today).isEmpty())
    }

    @Test fun lastDayExactly30DaysAwayIsListedAnd31IsNot() {
        val in30 = sub(1, interval = Span(1, SpanUnit.YEARS), anchor = d(2027, 1, 21)) // last day 20.01.2027 = +30
        val in31 = sub(2, interval = Span(1, SpanUnit.YEARS), anchor = d(2027, 1, 22))
        assertEquals(listOf(1L), cancelSoon(listOf(in30, in31), today).map { it.sub.id })
    }

    @Test fun monthlySubWithoutTermIsNotListed() {
        assertTrue(cancelSoon(listOf(sub(1, anchor = d(2026, 12, 23))), today).isEmpty())
    }

    @Test fun yearlySubWithoutTermIsListedBeforeRenewal() {
        val prime = sub(1, interval = Span(1, SpanUnit.YEARS), anchor = d(2027, 1, 5), notice = Span(7, SpanUnit.DAYS))
        val soon = cancelSoon(listOf(prime), today).single()
        assertEquals(d(2026, 12, 28), soon.date)
    }

    @Test fun trialThatTurnsPaidIsListedButTrialThatEndsIsNot() {
        val paid = sub(1, "Disney+", anchor = d(2026, 12, 29), trialEnd = d(2026, 12, 28), trialOutcome = TrialOutcome.PAID)
        val ends = sub(2, anchor = null, trialEnd = d(2026, 12, 28), trialOutcome = TrialOutcome.ENDS)
        val soon = cancelSoon(listOf(paid, ends), today).single()
        assertEquals(1L, soon.sub.id)
        assertEquals(CancelSoon.Kind.TRIAL_END, soon.kind)
        assertEquals(7L, soon.daysLeft)
        assertFalse(soon.urgent)
    }

    @Test fun lessThanSevenDaysIsUrgent() {
        val s = sub(1, anchor = d(2026, 12, 29), trialEnd = d(2026, 12, 27), trialOutcome = TrialOutcome.PAID)
        val soon = cancelSoon(listOf(s), today).single()
        assertEquals(6L, soon.daysLeft)
        assertTrue(soon.urgent)
    }

    @Test fun cancelledAndArchivedSubsAreNotListed() {
        val contract = sub(1, anchor = d(2027, 1, 15), start = d(2025, 1, 15), term = Span(24, SpanUnit.MONTHS), notice = month)
        val list = listOf(
            contract.copy(id = 2, cancelledOn = d(2026, 12, 1), endsOn = d(2027, 2, 14)),
            contract.copy(id = 3, archivedAt = d(2026, 12, 1)),
        )
        assertTrue(cancelSoon(list, today).isEmpty())
    }

    @Test fun unknownDeadlinesAreNotListed() {
        val noNotice = sub(1, start = d(2025, 1, 15), term = Span(24, SpanUnit.MONTHS))
        val noStart = sub(2, term = Span(24, SpanUnit.MONTHS), notice = month)
        assertTrue(cancelSoon(listOf(noNotice, noStart), today).isEmpty())
    }

    @Test fun nearestFirstAndOneEntryPerSub() {
        val contract = sub(1, "Handy", anchor = d(2027, 1, 15), start = d(2025, 1, 15), term = Span(24, SpanUnit.MONTHS), notice = month)
        // Trial end 28.12. and a yearly renewal: only the nearer date counts.
        val both = sub(2, "Disney+", interval = Span(1, SpanUnit.YEARS), anchor = d(2027, 1, 10), trialEnd = d(2026, 12, 28), trialOutcome = TrialOutcome.PAID)
        val soon = cancelSoon(listOf(contract, both), today)
        assertEquals(listOf("Disney+", "Handy"), soon.map { it.sub.name })
        assertEquals(d(2026, 12, 28), soon[0].date)
    }

    @Test fun monthlyOrShorter() {
        assertTrue(Span(1, SpanUnit.MONTHS).isMonthlyOrShorter())
        assertTrue(Span(4, SpanUnit.WEEKS).isMonthlyOrShorter())
        assertTrue(Span(30, SpanUnit.DAYS).isMonthlyOrShorter())
        assertFalse(Span(2, SpanUnit.MONTHS).isMonthlyOrShorter())
        assertFalse(Span(6, SpanUnit.WEEKS).isMonthlyOrShorter())
        assertFalse(Span(1, SpanUnit.YEARS).isMonthlyOrShorter())
    }
}
