package eu.clearsubs.app.ui.archive

import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.priceOn
import eu.clearsubs.app.data.Sub
import java.math.BigDecimal
import java.time.LocalDate

/**
 * One ended Sub in the Archive: it ran from [from] (null if unknown) to [to], and its last
 * price was [lastPrice] per Billing interval (the whole price, without Share; spec: "ohne Ersparnis").
 */
data class ArchiveRow(val sub: Sub, val from: LocalDate?, val to: LocalDate, val lastPrice: BigDecimal)

/**
 * The archived Subs, the most recently ended first.
 *
 * - From: the Start date, else the first price (that is the first Charge).
 * - To: the day the Cancellation ended, else the last day of a trial that ended, else the day the
 *   Sub was moved to the Archive by hand.
 * - Last price: the price valid on that last day.
 */
fun archiveRows(subs: List<Sub>): List<ArchiveRow> =
    subs.mapNotNull { sub ->
        val archivedAt = sub.archivedAt ?: return@mapNotNull null
        val to = sub.endsOn
            ?: sub.trialEnd?.takeIf { sub.trialOutcome == TrialOutcome.ENDS }
            ?: archivedAt
        val firstPrice = sub.prices.minOfOrNull { it.validFrom }
        val from = listOfNotNull(sub.start, firstPrice).minOrNull()?.takeIf { it <= to }
        ArchiveRow(sub, from, to, if (sub.prices.isEmpty()) BigDecimal.ZERO else priceOn(sub.prices, to))
    }.sortedWith(
        compareByDescending<ArchiveRow> { it.to }
            .thenByDescending { it.sub.archivedAt }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.sub.name },
    )

/**
 * [sub] taken back from the Archive on [today]. Whatever ended it and is already past is removed
 * too, otherwise the next automatic archiving would move it straight back:
 * - a Cancellation whose end is before today is taken back (with its Confirmation);
 * - a trial that ended by itself before today is removed, so the Sub runs again
 *   (the user then enters its price and next Charge in the form).
 * A Cancellation that has not ended yet stays: the Sub was archived by hand and runs until then.
 */
fun restored(sub: Sub, today: LocalDate): Sub {
    val cancellationOver = sub.endsOn != null && sub.endsOn < today
    val trialOver = sub.trialOutcome == TrialOutcome.ENDS && sub.trialEnd != null && sub.trialEnd < today
    return sub.copy(
        archivedAt = null,
        cancelledOn = if (cancellationOver) null else sub.cancelledOn,
        endsOn = if (cancellationOver) null else sub.endsOn,
        confirmedOn = if (cancellationOver) null else sub.confirmedOn,
        trialEnd = if (trialOver) null else sub.trialEnd,
        trialOutcome = if (trialOver) null else sub.trialOutcome,
    )
}
