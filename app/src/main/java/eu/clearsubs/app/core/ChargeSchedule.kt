package eu.clearsubs.app.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * All Charges from [from] to [to] (both inclusive). Charge number j is always
 * [anchor] + j × [interval], computed from the anchor, never from the previous Charge.
 */
fun chargesBetween(anchor: LocalDate, interval: Span, from: LocalDate, to: LocalDate): List<LocalDate> {
    val charges = mutableListOf<LocalDate>()
    var j = firstChargeIndexOnOrAfter(anchor, interval, from)
    while (true) {
        val charge = anchor.plus(interval, j)
        if (charge > to) return charges
        charges += charge
        j++
    }
}

/** The earliest Charge on or after [today]; a Charge on [today] counts as still to come. */
fun nextCharge(anchor: LocalDate, interval: Span, today: LocalDate): LocalDate =
    anchor.plus(interval, firstChargeIndexOnOrAfter(anchor, interval, today))

/**
 * True if a Charge on [charge] is paid. A trial that ends has no paid Charge; for a trial that
 * turns paid, the first paid Charge is the first one on or after [trialEnd] (one on that day counts).
 */
fun isPaidCharge(charge: LocalDate, trialEnd: LocalDate?, trialOutcome: TrialOutcome?): Boolean {
    if (trialEnd == null) return true
    return trialOutcome != TrialOutcome.ENDS && charge >= trialEnd
}

/**
 * The next paid Charge still to come on or after [today]: Charges before the end of a trial that
 * turns paid are skipped ([isPaidCharge]), a trial that ends has none, and none follows after
 * [endsOn]. Without [interval] only [anchor] itself counts. Home, totals, reminders and CSV share it.
 */
fun upcomingCharge(
    anchor: LocalDate?,
    interval: Span?,
    today: LocalDate,
    trialEnd: LocalDate? = null,
    trialOutcome: TrialOutcome? = null,
    endsOn: LocalDate? = null,
): LocalDate? {
    if (anchor == null) return null
    if (trialEnd != null && trialOutcome == TrialOutcome.ENDS) return null
    val from = if (trialEnd != null && trialEnd > today) trialEnd else today
    val charge = if (interval == null) anchor.takeIf { it >= from } else nextCharge(anchor, interval, from)
    if (charge == null || (endsOn != null && charge > endsOn)) return null
    return charge
}

/**
 * Smallest j ≥ 0 with anchor + j × interval ≥ [date]. Jumps close to [date] first,
 * so an anchor decades ago costs only a few steps.
 */
internal fun firstChargeIndexOnOrAfter(anchor: LocalDate, interval: Span, date: LocalDate): Int {
    require(interval.amount > 0) { "Billing interval must be positive" }
    var j = jumpEstimate(ChronoUnit.DAYS.between(anchor, date), interval)
    while (anchor.plus(interval, j) < date) j++
    return j
}

/**
 * A step count that surely stays below [daysAhead] when each step is [step] long:
 * the step's longest possible length is used and one step held back for month-end clamping.
 */
internal fun jumpEstimate(daysAhead: Long, step: Span): Int =
    (daysAhead / step.maxDays() - 1).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
