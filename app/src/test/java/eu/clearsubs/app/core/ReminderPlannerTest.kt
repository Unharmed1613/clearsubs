package eu.clearsubs.app.core

import eu.clearsubs.app.core.DueReminder.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReminderPlannerTest {

    private fun d(day: Int, month: Int, year: Int) = LocalDate.of(year, month, day)
    private val today = d(21, 12, 2026)
    private fun months(n: Int) = Span(n, SpanUnit.MONTHS)
    private fun days(n: Int) = Span(n, SpanUnit.DAYS)

    /** Monthly Sub, next Charge 05.01.2027, Notice period 7 days → Last cancellation day 28.12.2026. */
    private val monthly = SubForReminders(
        id = 1,
        terms = SubTerms(start = null, term = null, noticePeriod = days(7), nextCharge = d(5, 1, 2027), billingInterval = months(1)),
        cancelDaysBefore = 7,
        chargeDaysBefore = null,
        trialDaysBefore = 2,
    )

    private fun due(sub: SubForReminders, on: LocalDate, sent: Set<ReminderKey> = emptySet()) =
        dueReminders(listOf(sub), on, sent)

    // Cancel reminder

    @Test
    fun `cancel reminder is due from days before the last cancellation day`() {
        assertEquals(listOf(DueReminder(1, Kind.CANCEL, d(28, 12, 2026))), due(monthly, today))
    }

    @Test
    fun `cancel reminder is not due before its window`() {
        assertEquals(emptyList<DueReminder>(), due(monthly, d(20, 12, 2026)))
    }

    @Test
    fun `cancel reminder is still due on the last cancellation day itself`() {
        assertEquals(listOf(DueReminder(1, Kind.CANCEL, d(28, 12, 2026))), due(monthly, d(28, 12, 2026)))
    }

    @Test
    fun `after the last cancellation day the next one is planned, not the old one`() {
        // On 29.12. the next Last cancellation day is 28.01.2027; its window opens on 21.01.
        assertEquals(emptyList<DueReminder>(), due(monthly, d(29, 12, 2026)))
        assertEquals(listOf(DueReminder(1, Kind.CANCEL, d(28, 1, 2027))), due(monthly, d(21, 1, 2027)))
    }

    @Test
    fun `day already past when the Sub is created - reminder comes on the next check`() {
        // Created on 26.12. with 7 days lead: 21.12. is already past, the reminder is due right away.
        assertEquals(listOf(DueReminder(1, Kind.CANCEL, d(28, 12, 2026))), due(monthly, d(26, 12, 2026)))
    }

    @Test
    fun `no cancel reminder when switched off`() {
        assertEquals(emptyList<DueReminder>(), due(monthly.copy(cancelDaysBefore = null), today))
    }

    @Test
    fun `no cancel reminder without a known last cancellation day`() {
        val unknownNotice = monthly.copy(terms = SubTerms(start = d(15, 1, 2025), term = months(24), noticePeriod = null, nextCharge = null))
        val unknownStart = monthly.copy(terms = SubTerms(start = null, term = months(24), noticePeriod = months(1), nextCharge = null))
        val none = monthly.copy(terms = SubTerms(start = null, term = null, noticePeriod = null, nextCharge = null))
        for (sub in listOf(unknownNotice, unknownStart, none)) assertEquals(emptyList<DueReminder>(), due(sub, today))
    }

    // Sent reminders come only once

    @Test
    fun `an already sent reminder is not due again`() {
        val sent = setOf(DueReminder(1, Kind.CANCEL, d(28, 12, 2026)))
        assertEquals(emptyList<DueReminder>(), due(monthly, today, sent))
        assertEquals(emptyList<DueReminder>(), due(monthly, d(27, 12, 2026), sent))
    }

    @Test
    fun `a sent key for another event date does not block the new one`() {
        val sent = setOf(DueReminder(1, Kind.CANCEL, d(28, 11, 2026)))
        assertEquals(listOf(DueReminder(1, Kind.CANCEL, d(28, 12, 2026))), due(monthly, today, sent))
    }

    // Charge reminder

    @Test
    fun `charge reminder is due days before the next charge, up to the charge day`() {
        val sub = monthly.copy(cancelDaysBefore = null, chargeDaysBefore = 2)
        assertEquals(emptyList<DueReminder>(), due(sub, d(2, 1, 2027)))
        assertEquals(listOf(DueReminder(1, Kind.CHARGE, d(5, 1, 2027))), due(sub, d(3, 1, 2027)))
        assertEquals(listOf(DueReminder(1, Kind.CHARGE, d(5, 1, 2027))), due(sub, d(5, 1, 2027)))
        assertEquals(emptyList<DueReminder>(), due(sub, d(6, 1, 2027)))
    }

    @Test
    fun `no charge reminder for charges inside a trial that turns paid`() {
        val sub = monthly.copy(
            cancelDaysBefore = null, chargeDaysBefore = 2, trialDaysBefore = null,
            trialEnd = d(10, 1, 2027), trialOutcome = TrialOutcome.PAID,
        )
        assertEquals(emptyList<DueReminder>(), due(sub, d(3, 1, 2027)))
        assertEquals(listOf(DueReminder(1, Kind.CHARGE, d(5, 2, 2027))), due(sub, d(3, 2, 2027)))
    }

    @Test
    fun `no charge reminder for a trial that ends`() {
        val sub = monthly.copy(
            cancelDaysBefore = null, chargeDaysBefore = 2, trialDaysBefore = null,
            trialEnd = d(10, 1, 2027), trialOutcome = TrialOutcome.ENDS,
        )
        assertEquals(emptyList<DueReminder>(), due(sub, d(3, 2, 2027)))
    }

    // Trial reminder

    @Test
    fun `trial reminder only with a trial`() {
        val trial = monthly.copy(cancelDaysBefore = null, trialEnd = d(28, 12, 2026), trialOutcome = TrialOutcome.ENDS)
        assertEquals(emptyList<DueReminder>(), due(trial, d(25, 12, 2026)))
        assertEquals(listOf(DueReminder(1, Kind.TRIAL_END, d(28, 12, 2026))), due(trial, d(26, 12, 2026)))
        assertEquals(listOf(DueReminder(1, Kind.TRIAL_END, d(28, 12, 2026))), due(trial, d(28, 12, 2026)))
        assertEquals(emptyList<DueReminder>(), due(trial, d(29, 12, 2026)))
        assertEquals(emptyList<DueReminder>(), due(monthly.copy(cancelDaysBefore = null), d(26, 12, 2026)))
        assertEquals(emptyList<DueReminder>(), due(trial.copy(trialDaysBefore = null), d(26, 12, 2026)))
    }

    // Cancellation and Confirmation

    private val cancelled = monthly.copy(
        chargeDaysBefore = 2,
        cancelledOn = d(1, 12, 2026),
        endsOn = d(4, 1, 2027),
    )

    @Test
    fun `cancelled Subs get no cancel and no charge reminder`() {
        // 03.01.: cancel window (21.–28.12.) is past anyway, charge window (03.–05.01.) would be open.
        assertEquals(listOf(DueReminder(1, Kind.CONFIRMATION, d(15, 12, 2026))), due(cancelled, d(3, 1, 2027)))
        assertEquals(listOf(DueReminder(1, Kind.CONFIRMATION, d(15, 12, 2026))), due(cancelled, today))
    }

    @Test
    fun `confirmation reminder comes 14 days after the cancellation, not before`() {
        assertEquals(emptyList<DueReminder>(), due(cancelled, d(14, 12, 2026)))
        assertEquals(listOf(DueReminder(1, Kind.CONFIRMATION, d(15, 12, 2026))), due(cancelled, d(15, 12, 2026)))
    }

    @Test
    fun `no confirmation reminder once the confirmation is recorded`() {
        assertEquals(emptyList<DueReminder>(), due(cancelled.copy(confirmedOn = d(10, 12, 2026)), d(15, 12, 2026)))
    }

    @Test
    fun `confirmation reminder comes only once`() {
        val sent = setOf(DueReminder(1, Kind.CONFIRMATION, d(15, 12, 2026)))
        assertEquals(emptyList<DueReminder>(), due(cancelled, today, sent))
    }

    @Test
    fun `no confirmation reminder after the Sub has ended`() {
        assertEquals(emptyList<DueReminder>(), due(cancelled, d(5, 1, 2027)))
    }

    @Test
    fun `archived Subs get no reminder at all`() {
        val archived = cancelled.copy(archived = true, chargeDaysBefore = 2, trialEnd = d(22, 12, 2026))
        assertEquals(emptyList<DueReminder>(), due(archived, today))
        assertEquals(emptyList<DueReminder>(), due(monthly.copy(archived = true), today))
    }

    @Test
    fun `several Subs and kinds are planned together`() {
        val other = monthly.copy(id = 2, chargeDaysBefore = 10)
        assertEquals(
            listOf(
                DueReminder(1, Kind.CANCEL, d(28, 12, 2026)),
                DueReminder(2, Kind.CANCEL, d(28, 12, 2026)),
                DueReminder(2, Kind.CHARGE, d(5, 1, 2027)),
            ),
            dueReminders(listOf(monthly, other), d(26, 12, 2026), emptySet()),
        )
    }

    // Saved after the reminder time: only events of today are posted at once

    @Test
    fun `only reminders whose event is today are posted right after saving`() {
        val due = listOf(
            DueReminder(1, Kind.CANCEL, today),
            DueReminder(1, Kind.CHARGE, d(23, 12, 2026)),
            DueReminder(2, Kind.TRIAL_END, today),
            DueReminder(3, Kind.CONFIRMATION, d(15, 12, 2026)),
        )
        assertEquals(
            listOf(DueReminder(1, Kind.CANCEL, today), DueReminder(2, Kind.TRIAL_END, today)),
            eventToday(due, today),
        )
    }

    @Test
    fun `last cancellation day today on a Sub saved after the reminder time is not lost`() {
        // Next charge 29.12., no Notice period → Last cancellation day 28.12.; saved on 28.12. at 15:00.
        val sub = monthly.copy(terms = monthly.terms.copy(noticePeriod = null, nextCharge = d(29, 12, 2026)))
        val saveDay = d(28, 12, 2026)
        assertEquals(listOf(DueReminder(1, Kind.CANCEL, saveDay)), eventToday(dueReminders(listOf(sub), saveDay, emptySet()), saveDay))
        assertEquals("the next 9:00 check is too late", emptyList<DueReminder>(), due(sub, saveDay.plusDays(1)))
    }

    // Cleanup of sent keys

    @Test
    fun `old keys are dropped, current ones kept`() {
        val sent = setOf(
            DueReminder(1, Kind.CANCEL, d(20, 12, 2026)), // past → drop
            DueReminder(1, Kind.CANCEL, d(21, 12, 2026)), // today → keep
            DueReminder(1, Kind.CHARGE, d(5, 1, 2027)), // future → keep
            DueReminder(9, Kind.CANCEL, d(28, 12, 2026)), // Sub no longer exists → drop
        )
        assertEquals(
            setOf(DueReminder(1, Kind.CANCEL, d(21, 12, 2026)), DueReminder(1, Kind.CHARGE, d(5, 1, 2027))),
            sentKeysToKeep(listOf(monthly), today, sent),
        )
    }

    @Test
    fun `confirmation key stays while the Confirmation is still missing, so it is not sent again`() {
        val key = DueReminder(1, Kind.CONFIRMATION, d(15, 12, 2026))
        assertEquals(setOf(key), sentKeysToKeep(listOf(cancelled), today, setOf(key)))
        assertEquals(emptySet<ReminderKey>(), sentKeysToKeep(listOf(cancelled.copy(confirmedOn = today)), today, setOf(key)))
        assertEquals(emptySet<ReminderKey>(), sentKeysToKeep(listOf(cancelled.copy(cancelledOn = null, endsOn = null)), today, setOf(key)))
    }

    // Key text form

    @Test
    fun `key text round trip`() {
        val key = DueReminder(42, Kind.TRIAL_END, d(28, 12, 2026))
        assertEquals(key, parseReminderKey(key.keyText()))
    }

    @Test
    fun `broken key text is ignored`() {
        for (text in listOf("", "x", "1|NOPE|2026-12-28", "a|CANCEL|2026-12-28", "1|CANCEL|28.12.2026", "1|CANCEL")) {
            assertNull(text, parseReminderKey(text))
        }
    }
}
