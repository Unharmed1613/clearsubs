package eu.clearsubs.app.core

import java.time.LocalDate

/** Days after "cancelled on" until the Confirmation reminder asks to follow up (spec "Kündigung vermerken"). */
const val CONFIRMATION_AFTER_DAYS = 14L

/**
 * What [dueReminders] needs to know about a Sub.
 *
 * @param cancelDaysBefore lead in days before the Last cancellation day; null = reminder off.
 * @param chargeDaysBefore lead in days before the Next charge; null = reminder off.
 * @param trialDaysBefore lead in days before the trial end; null = reminder off.
 * @param cancelledOn day of the Cancellation; null if not cancelled.
 * @param endsOn day a cancelled Sub ends.
 * @param confirmedOn day the Confirmation arrived; null while it is missing.
 */
data class SubForReminders(
    val id: Long,
    val terms: SubTerms,
    val cancelDaysBefore: Int?,
    val chargeDaysBefore: Int?,
    val trialDaysBefore: Int?,
    val trialEnd: LocalDate? = null,
    val trialOutcome: TrialOutcome? = null,
    val cancelledOn: LocalDate? = null,
    val endsOn: LocalDate? = null,
    val confirmedOn: LocalDate? = null,
    val archived: Boolean = false,
)

/** A Reminder to show for Sub [subId] about the event on [forDate]. */
data class DueReminder(val subId: Long, val kind: Kind, val forDate: LocalDate) {
    enum class Kind { CANCEL, CHARGE, TRIAL_END, CONFIRMATION }

    /** Text form for storage: "subId|KIND|yyyy-mm-dd". */
    fun keyText(): String = "$subId|${kind.name}|$forDate"
}

/** A sent Reminder is identified by all its fields: Sub, kind and event date. */
typealias ReminderKey = DueReminder

/** The key stored by [DueReminder.keyText], or null if [text] is not one. */
fun parseReminderKey(text: String): ReminderKey? {
    val parts = text.split('|')
    if (parts.size != 3) return null
    val id = parts[0].toLongOrNull() ?: return null
    val kind = DueReminder.Kind.entries.firstOrNull { it.name == parts[1] } ?: return null
    val date = runCatching { LocalDate.parse(parts[2]) }.getOrNull() ?: return null
    return DueReminder(id, kind, date)
}

/**
 * Reminders to show on [today] that are not in [alreadySent], per Sub in the order of [subs]
 * and within a Sub in the order of [DueReminder.Kind].
 *
 * A Reminder is due when today ≥ event day − lead days and the event is not past (today ≤ event day).
 * A day that was already past when the Sub was saved therefore makes it due at the next check.
 * - CANCEL: event = Last cancellation day ([Deadline.Known]); none for an unknown day, and only
 *   for Subs whose day is watched ([watchesLastCancellationDay], same rule as "Cancel soon").
 * - CHARGE: event = the next paid Charge on or after today ([upcomingCharge]): Charges before the
 *   end of a trial that turns paid are skipped, a Charge on the trial end counts, a trial that
 *   ends has none.
 * - TRIAL_END: event = the trial end; none once the Sub was cancelled.
 * - CONFIRMATION: event = cancelled on + [CONFIRMATION_AFTER_DAYS]; due from then on while the
 *   Confirmation is missing and the Sub has not ended. It keeps its event date, so it comes once.
 * - Cancelled Subs get no CANCEL and no CHARGE reminder; archived Subs get none at all.
 *
 * A Sub whose planning throws is left out and handed to [onError], so one broken Sub never keeps
 * the Reminders of all others from coming.
 */
fun dueReminders(
    subs: List<SubForReminders>,
    today: LocalDate,
    alreadySent: Set<ReminderKey>,
    onError: (SubForReminders, RuntimeException) -> Unit = { _, _ -> },
): List<DueReminder> =
    subs.flatMap { sub ->
        try {
            candidates(sub, today)
        } catch (e: RuntimeException) {
            onError(sub, e)
            emptyList()
        }
    }.filter { it !in alreadySent }

/**
 * The Reminders of [due] whose event is [today]. Posted right after a Sub was saved past the
 * reminder time: tomorrow's check would be too late for them, all others wait for the next check.
 */
fun eventToday(due: List<DueReminder>, today: LocalDate): List<DueReminder> = due.filter { it.forDate == today }

/**
 * The part of [sent] still worth keeping: keys of existing Subs whose event is today or later.
 * A CONFIRMATION key is kept while it still matches its Sub's open Cancellation, because its
 * event date lies in the past for as long as the reminder could be due.
 */
fun sentKeysToKeep(subs: List<SubForReminders>, today: LocalDate, sent: Set<ReminderKey>): Set<ReminderKey> {
    val byId = subs.associateBy { it.id }
    return sent.filterTo(mutableSetOf()) { key ->
        val sub = byId[key.subId] ?: return@filterTo false
        when (key.kind) {
            DueReminder.Kind.CONFIRMATION -> confirmationDay(sub) == key.forDate
            else -> key.forDate >= today
        }
    }
}

private fun candidates(sub: SubForReminders, today: LocalDate): List<DueReminder> {
    if (sub.archived) return emptyList()
    val cancelled = sub.cancelledOn != null
    return listOfNotNull(
        if (cancelled) null else inWindow(sub, DueReminder.Kind.CANCEL, cancelDay(sub, today), sub.cancelDaysBefore, today),
        if (cancelled) null else inWindow(sub, DueReminder.Kind.CHARGE, chargeDay(sub, today), sub.chargeDaysBefore, today),
        if (cancelled) null else inWindow(sub, DueReminder.Kind.TRIAL_END, sub.trialEnd, sub.trialDaysBefore, today),
        confirmation(sub, today),
    )
}

private fun inWindow(sub: SubForReminders, kind: DueReminder.Kind, event: LocalDate?, daysBefore: Int?, today: LocalDate): DueReminder? {
    if (event == null || daysBefore == null) return null
    if (today < event.minusDays(daysBefore.toLong()) || today > event) return null
    return DueReminder(sub.id, kind, event)
}

private fun cancelDay(sub: SubForReminders, today: LocalDate): LocalDate? {
    if (!watchesLastCancellationDay(sub.terms.term, sub.terms.billingInterval)) return null
    return (deadline(sub.terms, today) as? Deadline.Known)?.lastDay
}

private fun chargeDay(sub: SubForReminders, today: LocalDate): LocalDate? =
    upcomingCharge(sub.terms.nextCharge, sub.terms.billingInterval, today, sub.trialEnd, sub.trialOutcome)

private fun confirmationDay(sub: SubForReminders): LocalDate? {
    if (sub.archived || sub.confirmedOn != null) return null
    return sub.cancelledOn?.plusDays(CONFIRMATION_AFTER_DAYS)
}

private fun confirmation(sub: SubForReminders, today: LocalDate): DueReminder? {
    val day = confirmationDay(sub) ?: return null
    if (today < day || (sub.endsOn != null && today > sub.endsOn)) return null
    return DueReminder(sub.id, DueReminder.Kind.CONFIRMATION, day)
}
