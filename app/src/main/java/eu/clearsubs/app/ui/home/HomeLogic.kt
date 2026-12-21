package eu.clearsubs.app.ui.home

import eu.clearsubs.app.core.Deadline
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.applyShare
import eu.clearsubs.app.core.deadline
import eu.clearsubs.app.core.watchesLastCancellationDay
import eu.clearsubs.app.core.upcomingCharge
import eu.clearsubs.app.core.priceOn
import eu.clearsubs.app.data.Sub
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How far ahead "Cancel soon" looks (spec: 30 days). */
const val CANCEL_SOON_DAYS = 30L

/** A deadline closer than this many days is shown in the `error` colour. */
const val URGENT_DAYS = 7L

/** What a row of the Subs list says besides name, amount and date. */
sealed interface RowStatus {
    data object Running : RowStatus

    /** Cancelled, still counts until [endsOn]. */
    data class Cancelled(val endsOn: LocalDate) : RowStatus

    /** In its trial period, which ends on [trialEnd]; [paidAfter] = turns paid afterwards. */
    data class Trial(val trialEnd: LocalDate, val paidAfter: Boolean) : RowStatus
}

/**
 * One row of the Subs list.
 *
 * @param nextCharge the next Charge still to come, or null if none follows (trial that ends,
 *   cancelled Sub whose end comes first).
 * @param ownAmount the user's Share of the price of [nextCharge] (or of today's price without one).
 * @param fullPrice the whole price before the Share, shown with shared Subs.
 */
data class HomeRow(
    val sub: Sub,
    val nextCharge: LocalDate?,
    val ownAmount: BigDecimal,
    val fullPrice: BigDecimal,
    val status: RowStatus,
)

/** An entry of "Cancel soon": cancel [sub] by [date], [daysLeft] days from today. */
data class CancelSoon(val sub: Sub, val date: LocalDate, val kind: Kind, val daysLeft: Long) {
    enum class Kind { LAST_CANCELLATION_DAY, TRIAL_END }

    val urgent: Boolean get() = daysLeft < URGENT_DAYS
}

/** The next paid Charge of [sub] still to come on or after [today], honouring trial and Cancellation. */
fun upcomingCharge(sub: Sub, today: LocalDate): LocalDate? =
    upcomingCharge(sub.chargeAnchor, sub.interval, today, sub.trialEnd, sub.trialOutcome, sub.endsOn)

/** The running (not archived) Subs as rows, sorted by Next charge; Subs without one come last. */
fun homeRows(subs: List<Sub>, today: LocalDate): List<HomeRow> =
    subs.filter { it.archivedAt == null }
        .map { sub ->
            val charge = upcomingCharge(sub, today)
            val price = priceOn(sub.prices, charge ?: today)
            HomeRow(sub, charge, applyShare(price, sub.share), price, status(sub, today))
        }
        .sortedWith(compareBy<HomeRow, LocalDate?>(nullsLast()) { it.nextCharge }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.sub.name })

private fun status(sub: Sub, today: LocalDate): RowStatus = when {
    sub.endsOn != null -> RowStatus.Cancelled(sub.endsOn)
    sub.trialEnd != null && sub.trialEnd >= today -> RowStatus.Trial(sub.trialEnd, sub.trialOutcome != TrialOutcome.ENDS)
    else -> RowStatus.Running
}

/**
 * "Cancel soon": Subs whose Last cancellation day or trial end lies within the next
 * [CANCEL_SOON_DAYS] days, the nearest first. Only the nearest date of each Sub is shown.
 *
 * - Cancelled and archived Subs are left out: there is nothing left to cancel.
 * - A trial that ends by itself is left out; a trial that turns paid counts with its end.
 * - A Last cancellation day counts only where [watchesLastCancellationDay] says so (Term, or
 *   billed less often than monthly); the cancel Reminder uses the same rule.
 */
fun cancelSoon(subs: List<Sub>, today: LocalDate): List<CancelSoon> {
    val horizon = today.plusDays(CANCEL_SOON_DAYS)
    fun inWindow(date: LocalDate) = date >= today && date <= horizon
    return subs.filter { it.archivedAt == null && it.cancelledOn == null && it.endsOn == null }
        .mapNotNull { sub ->
            val candidates = buildList {
                val lastDay = when (val d = deadline(sub.toSubTerms(), today)) {
                    is Deadline.Known -> d.lastDay
                    Deadline.UnknownNoticePeriod, Deadline.UnknownStart, Deadline.None -> null
                }
                if (lastDay != null && inWindow(lastDay) && watchesLastCancellationDay(sub.term, sub.interval)) {
                    add(CancelSoon.Kind.LAST_CANCELLATION_DAY to lastDay)
                }
                val trialEnd = sub.trialEnd
                if (trialEnd != null && sub.trialOutcome != TrialOutcome.ENDS && inWindow(trialEnd)) {
                    add(CancelSoon.Kind.TRIAL_END to trialEnd)
                }
            }
            candidates.minByOrNull { it.second }?.let { (kind, date) ->
                CancelSoon(sub, date, kind, ChronoUnit.DAYS.between(today, date))
            }
        }
        .sortedWith(compareBy<CancelSoon> { it.date }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.sub.name })
}
