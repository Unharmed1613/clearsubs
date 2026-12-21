package eu.clearsubs.app.core

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** What happens when a trial ends. */
enum class TrialOutcome { PAID, ENDS }

/**
 * What [totals] needs to know about a Sub.
 *
 * @param prices all prices with their valid-from dates; at least one.
 * @param chargeAnchor a Charge date the schedule is computed from; null if no Charge is known.
 * @param trialEnd last day of the trial; null without trial.
 * @param trialOutcome null without trial.
 * @param endsOn last day of a cancelled Sub (end after a Cancellation); null if not cancelled.
 * @param archivedOn day the Sub went to the Archive; null while it runs.
 */
data class SubForTotals(
    val prices: List<PricePoint>,
    val interval: Span,
    val chargeAnchor: LocalDate?,
    val share: Share = Share.Full,
    val trialEnd: LocalDate? = null,
    val trialOutcome: TrialOutcome? = null,
    val endsOn: LocalDate? = null,
    val archivedOn: LocalDate? = null,
) {
    init {
        require(prices.isNotEmpty()) { "A Sub needs at least one price" }
    }
}

/** Exact, unrounded sums; use [roundForDisplay] to show them. */
data class Totals(val monthlyAverage: BigDecimal, val yearly: BigDecimal, val thisMonth: BigDecimal)

/**
 * Sums over all Subs as seen on [today].
 *
 * - Trials that end never count. Archived Subs never count in the average.
 * - Monthly average and yearly (= average × 12) use the price valid today. A Sub with a trial that
 *   becomes paid counts from its trial end on (its first paid Charge may fall on that day); a
 *   cancelled Sub counts while [today] is on or before its end.
 * - This month: every Charge in today's calendar month, also past ones, at the price valid on its
 *   own date and with the share applied. Only paid Charges count ([isPaidCharge]), none after a
 *   cancelled Sub's end, and for an archived Sub none after its end or, without one, its archive day.
 *   So a Sub archived this month still shows what it cost this month.
 */
fun totals(subs: List<SubForTotals>, today: LocalDate): Totals {
    val month = YearMonth.from(today)
    var average = BigDecimal.ZERO
    var thisMonth = BigDecimal.ZERO
    for (sub in subs) {
        if (sub.trialOutcome == TrialOutcome.ENDS) continue
        if (sub.archivedOn == null && sub.countsInAverage(today)) {
            average += monthlyAverage(priceOn(sub.prices, today), sub.interval, sub.share)
        }
        val anchor = sub.chargeAnchor ?: continue
        for (charge in chargesBetween(anchor, sub.interval, month.atDay(1), month.atEndOfMonth())) {
            if (!isPaidCharge(charge, sub.trialEnd, sub.trialOutcome)) continue
            val lastDay = sub.endsOn ?: sub.archivedOn
            if (lastDay != null && charge > lastDay) continue
            thisMonth += applyShare(priceOn(sub.prices, charge), sub.share)
        }
    }
    return Totals(average, average.multiply(BigDecimal(12)), thisMonth)
}

private fun SubForTotals.countsInAverage(today: LocalDate): Boolean {
    if (trialEnd != null && today < trialEnd) return false
    if (endsOn != null && today > endsOn) return false
    return true
}
