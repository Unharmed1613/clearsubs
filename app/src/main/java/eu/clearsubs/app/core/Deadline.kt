package eu.clearsubs.app.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The Last cancellation day of a Sub, or why there is none. */
sealed interface Deadline {
    /** Cancel by [lastDay] (inclusive) and the Sub ends on [endsOn]. */
    data class Known(val lastDay: LocalDate, val endsOn: LocalDate) : Deadline

    /** The Sub has a Term but no Notice period, so no day can be computed. */
    data object UnknownNoticePeriod : Deadline

    /** The Sub has a Term but no Start date, so the end of the Term is unknown. */
    data object UnknownStart : Deadline

    /** Nothing to cancel: no Term and no Next charge (for example a trial that just ends). */
    data object None : Deadline
}

/**
 * What [deadline] needs to know about a Sub.
 *
 * @param start Start date; needed for a Term, otherwise unused.
 * @param term Term; null for a normal Sub that can end after every Billing interval.
 * @param noticePeriod Notice period; null means none entered.
 * @param renewalPeriod how long the Sub runs on after its Term.
 * @param nextCharge a Charge date of the Sub, best the anchor of its Charge schedule.
 *   Later Charges are computed from it with [billingInterval]; null if no Charge follows.
 * @param billingInterval Billing interval; lets a Sub without Term move on to the following
 *   Charge when the day for [nextCharge] is already past.
 */
data class SubTerms(
    val start: LocalDate?,
    val term: Span?,
    val noticePeriod: Span?,
    val renewalPeriod: Span = Span(1, SpanUnit.MONTHS),
    val nextCharge: LocalDate?,
    val billingInterval: Span? = null,
) {
    init {
        require(renewalPeriod.amount > 0) { "Renewal period must be positive" }
        require(billingInterval == null || billingInterval.amount > 0) { "Billing interval must be positive" }
    }
}

/**
 * The Last cancellation day for [sub] as seen on [today]. A day equal to [today] still counts.
 *
 * - Term and no Notice period → [Deadline.UnknownNoticePeriod] (checked first, also without Start date).
 * - Term and no Start date → [Deadline.UnknownStart]: the Term cannot be placed in time, and
 *   no day is better than a wrong one.
 * - Term and Start date → ends are Start + Term + k × Renewal period − 1 day (k = 0, 1, …);
 *   the first end whose day (end − Notice period) is not past wins.
 * - No Term → ends are the
 *   day before each Charge from [SubTerms.nextCharge] on; the day is that end minus the Notice
 *   period, or the end itself without one. Without Billing interval only [SubTerms.nextCharge]
 *   is used, even if its day is past.
 * - No Term and no Next charge → [Deadline.None].
 */
fun deadline(sub: SubTerms, today: LocalDate): Deadline {
    if (sub.term != null) {
        val notice = sub.noticePeriod ?: return Deadline.UnknownNoticePeriod
        val start = sub.start ?: return Deadline.UnknownStart
        return termDeadline(start, sub.term, sub.renewalPeriod, notice, today)
    }
    val charge = sub.nextCharge ?: return Deadline.None
    return chargeDeadline(charge, sub.billingInterval, sub.noticePeriod, today)
}

private fun termDeadline(start: LocalDate, term: Span, renewal: Span, notice: Span, today: LocalDate): Deadline.Known {
    fun end(k: Int) = termEndExclusive(start, term, renewal, k).minusDays(1)
    var k = jumpEstimate(ChronoUnit.DAYS.between(end(0), today), renewal)
    while (end(k).minus(notice) < today) k++
    return Deadline.Known(end(k).minus(notice), end(k))
}

private fun chargeDeadline(anchor: LocalDate, interval: Span?, notice: Span?, today: LocalDate): Deadline.Known {
    fun known(charge: LocalDate): Deadline.Known {
        val end = charge.minusDays(1)
        return Deadline.Known(if (notice == null) end else end.minus(notice), end)
    }
    if (interval == null) return known(anchor)
    // A Charge on or before today has its end in the past, so start after today.
    var j = firstChargeIndexOnOrAfter(anchor, interval, today.plusDays(1))
    while (known(anchor.plus(interval, j)).lastDay < today) j++
    return known(anchor.plus(interval, j))
}

/**
 * Start + Term + k × Renewal period in one step when both share a calendar base
 * (days/weeks or months/years), so month ends never drift; otherwise Term first.
 */
private fun termEndExclusive(start: LocalDate, term: Span, renewal: Span, k: Int): LocalDate {
    val termDays = term.inDays()
    val renewalDays = renewal.inDays()
    if (termDays != null && renewalDays != null) return start.plusDays(termDays + renewalDays * k)
    val termMonths = term.inMonths()
    val renewalMonths = renewal.inMonths()
    if (termMonths != null && renewalMonths != null) return start.plusMonths(termMonths + renewalMonths * k)
    return start.plus(term).plus(renewal, k)
}

private fun Span.inDays(): Long? = when (unit) {
    SpanUnit.DAYS -> amount.toLong()
    SpanUnit.WEEKS -> amount * 7L
    else -> null
}

private fun Span.inMonths(): Long? = when (unit) {
    SpanUnit.MONTHS -> amount.toLong()
    SpanUnit.YEARS -> amount * 12L
    else -> null
}

/** True for a Billing interval of one month or less. */
fun Span.isMonthlyOrShorter(): Boolean = when (unit) {
    SpanUnit.DAYS -> amount <= 31
    SpanUnit.WEEKS -> amount <= 4
    SpanUnit.MONTHS -> amount <= 1
    SpanUnit.YEARS -> false
}

/**
 * True if the Last cancellation day of a Sub is worth watching: in "Cancel soon" and for the
 * cancel Reminder. That holds for a Sub with a [term] and for one billed less often than monthly.
 * A Sub billed monthly or more often can be cancelled at any time and its day is always near,
 * so a warning would only repeat the Subs list (spec sketch: Netflix and Spotify are not listed).
 */
fun watchesLastCancellationDay(term: Span?, billingInterval: Span?): Boolean =
    term != null || billingInterval == null || !billingInterval.isMonthlyOrShorter()
