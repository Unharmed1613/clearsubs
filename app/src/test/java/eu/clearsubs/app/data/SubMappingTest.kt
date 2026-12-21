package eu.clearsubs.app.data

import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubMappingTest {
    private val d = LocalDate.of(2027, 1, 15)
    private val full = Sub(
        id = 3, name = "Phone", categoryId = 6, interval = Span(1, SpanUnit.MONTHS), chargeAnchor = d,
        prices = listOf(PricePoint(BigDecimal("29.99"), d.minusYears(1)), PricePoint(BigDecimal("31.99"), d)),
        start = d.minusYears(2), term = Span(24, SpanUnit.MONTHS), noticePeriod = Span(1, SpanUnit.MONTHS),
        renewalPeriod = Span(3, SpanUnit.MONTHS), trialEnd = d, trialOutcome = TrialOutcome.ENDS,
        share = Share.SplitBy(4), paymentMethod = "Direct debit", customerNumber = "4711",
        contractNumber = "0815", plan = "Giga M", link = "https://example.org", note = "n",
        cancelReminder = ReminderSetting(false, 10), chargeReminder = ReminderSetting(true, 1),
        trialReminder = ReminderSetting(false, 5), cancelledOn = d, endsOn = d.plusDays(30),
        confirmedOn = d.plusDays(2), archivedAt = d.plusDays(31),
    )

    private fun roundTrip(sub: Sub): Sub {
        val prices = sub.prices.map { PriceEntity(subId = sub.id, amount = it.amount, validFrom = it.validFrom) }
        return sub.toEntity().toDomain(prices)
    }

    @Test fun `entity round trip keeps every field`() = assertEquals(full, roundTrip(full))

    @Test fun `share kinds round trip`() {
        for (s in listOf(Share.Full, Share.Amount(BigDecimal("4.50")), Share.SplitBy(3))) {
            assertEquals(s, shareFrom(shareKind(s), shareValue(s)))
        }
    }

    @Test fun `defaults match the spec`() {
        val s = full.copy(cancelReminder = ReminderDefaults.cancel)
        assertEquals(ReminderSetting(true, 7), ReminderDefaults.cancel)
        assertEquals(ReminderSetting(false, 2), ReminderDefaults.charge)
        assertEquals(ReminderSetting(true, 2), ReminderDefaults.trial)
        assertEquals(Span(1, SpanUnit.MONTHS), s.copy(renewalPeriod = Span(1, SpanUnit.MONTHS)).renewalPeriod)
    }

    @Test fun `maps to SubTerms`() {
        val t = full.toSubTerms()
        assertEquals(full.start, t.start)
        assertEquals(full.term, t.term)
        assertEquals(full.noticePeriod, t.noticePeriod)
        assertEquals(full.renewalPeriod, t.renewalPeriod)
        assertEquals(d, t.nextCharge)
        assertEquals(full.interval, t.billingInterval)
    }

    @Test fun `maps to SubForTotals`() {
        val t = full.toSubForTotals()
        assertEquals(full.prices, t.prices)
        assertEquals(full.share, t.share)
        assertEquals(TrialOutcome.ENDS, t.trialOutcome)
        assertEquals(full.endsOn, t.endsOn)
        assertEquals(full.archivedAt, t.archivedOn)
        assertNull(full.copy(archivedAt = null).toSubForTotals().archivedOn)
    }

    @Test fun `maps to SubForReminders`() {
        // full: cancel reminder off (10), charge on (1), trial off (5), cancelled and archived.
        val r = full.toSubForReminders()
        assertEquals(3L, r.id)
        assertEquals(full.toSubTerms(), r.terms)
        assertNull(r.cancelDaysBefore)
        assertEquals(1, r.chargeDaysBefore)
        assertNull(r.trialDaysBefore)
        assertEquals(full.trialEnd, r.trialEnd)
        assertEquals(TrialOutcome.ENDS, r.trialOutcome)
        assertEquals(full.cancelledOn, r.cancelledOn)
        assertEquals(full.endsOn, r.endsOn)
        assertEquals(full.confirmedOn, r.confirmedOn)
        assertTrue(r.archived)
        val defaults = full.copy(
            cancelReminder = ReminderDefaults.cancel, trialReminder = ReminderDefaults.trial, archivedAt = null,
        ).toSubForReminders()
        assertEquals(7, defaults.cancelDaysBefore)
        assertEquals(2, defaults.trialDaysBefore)
        assertFalse(defaults.archived)
    }

    @Test fun `has a reminder when any applicable reminder is on`() {
        val none = full.copy(cancelReminder = ReminderSetting(false, 7), chargeReminder = ReminderSetting(false, 2), trialEnd = null)
        assertFalse(none.hasReminder())
        assertTrue(none.copy(cancelReminder = ReminderDefaults.cancel).hasReminder())
        assertTrue(none.copy(chargeReminder = ReminderSetting(true, 2)).hasReminder())
        assertFalse("trial reminder without a trial", none.copy(trialReminder = ReminderDefaults.trial).hasReminder())
        assertTrue(none.copy(trialReminder = ReminderDefaults.trial, trialEnd = d).hasReminder())
    }

    @Test fun `span and decimal converters round trip`() {
        val c = Converters()
        assertEquals(Span(2, SpanUnit.WEEKS), c.stringToSpan(c.spanToString(Span(2, SpanUnit.WEEKS))))
        assertNull(c.stringToSpan(null))
        assertEquals(BigDecimal("0.10"), c.stringToDecimal(c.decimalToString(BigDecimal("0.10"))))
        assertEquals(d, c.stringToDate(c.dateToString(d)))
    }

    @Test fun `auto archive selection`() {
        val today = LocalDate.of(2027, 3, 10)
        val y = today.minusDays(1)
        fun a(archivedAt: LocalDate? = null, endsOn: LocalDate? = null, trialEnd: LocalDate? = null, o: TrialOutcome? = null) =
            shouldAutoArchive(archivedAt, endsOn, trialEnd, o, today)
        assertTrue(a(endsOn = y))
        assertFalse("ends today still runs", a(endsOn = today))
        assertFalse(a(endsOn = today.plusDays(1)))
        assertTrue(a(trialEnd = y, o = TrialOutcome.ENDS))
        assertFalse(a(trialEnd = today, o = TrialOutcome.ENDS))
        assertFalse("paid trial stays", a(trialEnd = y, o = TrialOutcome.PAID))
        assertFalse("already archived", a(archivedAt = y, endsOn = y))
        assertFalse(a())
    }

    @Test fun `currency default falls back to EUR`() {
        assertEquals("USD", defaultCurrencyCode(Locale.US))
        assertEquals("EUR", defaultCurrencyCode(Locale.GERMANY))
        assertEquals("EUR", defaultCurrencyCode(Locale.ROOT))
    }
}
