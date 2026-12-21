package eu.clearsubs.app.data

import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.priceOn
import eu.clearsubs.app.core.SubForReminders
import eu.clearsubs.app.core.SubForTotals
import eu.clearsubs.app.core.SubTerms
import eu.clearsubs.app.core.TrialOutcome
import java.math.BigDecimal
import java.time.LocalDate

/** One reminder setting of a Sub. */
data class ReminderSetting(val enabled: Boolean, val daysBefore: Int)

/** Standard reminder settings (spec "Erinnerungen"). */
object ReminderDefaults {
    val cancel = ReminderSetting(true, 7)
    val charge = ReminderSetting(false, 2)
    val trial = ReminderSetting(true, 2)
}

/** A Sub as the UI and the reminders see it; independent of Room entities. */
data class Sub(
    val id: Long = 0,
    val name: String,
    val categoryId: Long,
    val interval: Span,
    /** A Charge date the schedule is computed from; null if no Charge follows (trial that ends). */
    val chargeAnchor: LocalDate?,
    /** Prices with validFrom (ADR 0006); at least one. */
    val prices: List<PricePoint>,
    val start: LocalDate? = null,
    val term: Span? = null,
    val noticePeriod: Span? = null,
    val renewalPeriod: Span = Span(1, SpanUnit.MONTHS),
    val trialEnd: LocalDate? = null,
    val trialOutcome: TrialOutcome? = null,
    val share: Share = Share.Full,
    val paymentMethod: String? = null,
    val customerNumber: String? = null,
    val contractNumber: String? = null,
    val plan: String? = null,
    val link: String? = null,
    val note: String? = null,
    val cancelReminder: ReminderSetting = ReminderDefaults.cancel,
    val chargeReminder: ReminderSetting = ReminderDefaults.charge,
    val trialReminder: ReminderSetting = ReminderDefaults.trial,
    /** Cancellation: the day it was made, the day the Sub ends, the day the Confirmation arrived. */
    val cancelledOn: LocalDate? = null,
    val endsOn: LocalDate? = null,
    val confirmedOn: LocalDate? = null,
    val archivedAt: LocalDate? = null,
) {
    fun toSubTerms() = SubTerms(
        start = start,
        term = term,
        noticePeriod = noticePeriod,
        renewalPeriod = renewalPeriod,
        nextCharge = chargeAnchor,
        billingInterval = interval,
    )

    fun toSubForTotals() = SubForTotals(
        prices = prices,
        interval = interval,
        chargeAnchor = chargeAnchor,
        share = share,
        trialEnd = trialEnd,
        trialOutcome = trialOutcome,
        endsOn = endsOn,
        archived = archivedAt != null,
    )

    fun toSubForReminders() = SubForReminders(
        id = id,
        terms = toSubTerms(),
        cancelDaysBefore = cancelReminder.daysOrNull(),
        chargeDaysBefore = chargeReminder.daysOrNull(),
        trialDaysBefore = trialReminder.daysOrNull(),
        trialEnd = trialEnd,
        trialOutcome = trialOutcome,
        cancelledOn = cancelledOn,
        endsOn = endsOn,
        confirmedOn = confirmedOn,
        archived = archivedAt != null,
    )

    /** True if a Reminder is switched on that can apply; the trial reminder needs a trial. */
    fun hasReminder(): Boolean =
        cancelReminder.enabled || chargeReminder.enabled || (trialEnd != null && trialReminder.enabled)
}

private fun ReminderSetting.daysOrNull(): Int? = if (enabled) daysBefore else null

/** The latest price that has started by [today], or the earliest one. */
fun Sub.currentPrice(today: LocalDate): BigDecimal = priceOn(prices, today)

/** True if the Sub is to be archived on [today]: its Cancellation ended, or its trial that ends is over. */
fun shouldAutoArchive(
    archivedAt: LocalDate?,
    endsOn: LocalDate?,
    trialEnd: LocalDate?,
    trialOutcome: TrialOutcome?,
    today: LocalDate,
): Boolean {
    if (archivedAt != null) return false
    if (endsOn != null && endsOn < today) return true
    return trialOutcome == TrialOutcome.ENDS && trialEnd != null && trialEnd < today
}

fun Sub.shouldAutoArchive(today: LocalDate) = shouldAutoArchive(archivedAt, endsOn, trialEnd, trialOutcome, today)
