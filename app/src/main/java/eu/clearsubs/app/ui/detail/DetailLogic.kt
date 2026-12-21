package eu.clearsubs.app.ui.detail

import eu.clearsubs.app.core.Deadline
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.applyShare
import eu.clearsubs.app.core.deadline
import eu.clearsubs.app.core.priceOn
import eu.clearsubs.app.data.Sub
import eu.clearsubs.app.ui.home.upcomingCharge
import java.math.BigDecimal
import java.time.LocalDate

/**
 * What the top of the Sub view shows (spec "Ansicht eines Subs").
 *
 * @param price the whole price of [nextCharge] (or today's price without one).
 * @param nextCharge the next Charge still to come; null without one and for an archived Sub.
 * @param ownAmount the user's Share of [price].
 * @param deadline the Last cancellation day; null when there is nothing left to cancel
 *   (already cancelled, archived, or a trial that ends by itself).
 */
data class DetailFacts(
    val price: BigDecimal,
    val ownAmount: BigDecimal,
    val nextCharge: LocalDate?,
    val deadline: Deadline?,
)

fun detailFacts(sub: Sub, today: LocalDate): DetailFacts {
    // An archived Sub is no longer charged.
    val charge = if (sub.archivedAt != null) null else upcomingCharge(sub, today)
    val price = priceOn(sub.prices, charge ?: today)
    val nothingToCancel = sub.cancelledOn != null || sub.endsOn != null || sub.archivedAt != null ||
        (sub.trialEnd != null && sub.trialOutcome == TrialOutcome.ENDS)
    return DetailFacts(
        price = price,
        ownAmount = applyShare(price, sub.share),
        nextCharge = charge,
        deadline = if (nothingToCancel) null else deadline(sub.toSubTerms(), today),
    )
}

/** The two dates of the "Record cancellation" dialog; [endsOn] null = unknown, the user picks it. */
data class CancellationPrefill(val cancelledOn: LocalDate, val endsOn: LocalDate?)

/**
 * Prefill for a Cancellation made on [today]: cancelled today; ends with the trial when cancelled
 * during a trial that would turn paid, otherwise on the computed end if the Notice period is known.
 */
fun cancellationPrefill(sub: Sub, today: LocalDate): CancellationPrefill {
    val trialEnd = sub.trialEnd
    val endsOn = if (trialEnd != null && trialEnd >= today && sub.trialOutcome != TrialOutcome.ENDS) {
        trialEnd
    } else {
        when (val d = deadline(sub.toSubTerms(), today)) {
            is Deadline.Known -> d.endsOn
            Deadline.UnknownNoticePeriod, Deadline.UnknownStart, Deadline.None -> null
        }
    }
    return CancellationPrefill(today, endsOn)
}

/** Why the dates of the Cancellation dialog cannot be saved, or null if they can. */
enum class CancellationProblem { ENDS_MISSING, ENDS_BEFORE_CANCELLED }

fun cancellationProblem(cancelledOn: LocalDate, endsOn: LocalDate?): CancellationProblem? = when {
    endsOn == null -> CancellationProblem.ENDS_MISSING
    endsOn < cancelledOn -> CancellationProblem.ENDS_BEFORE_CANCELLED
    else -> null
}

/**
 * The address to open for a typed link: "example.com/account" becomes "https://example.com/account";
 * a link with its own scheme stays. Null for an empty link.
 */
fun linkUri(link: String?): String? {
    val t = link?.trim().orEmpty()
    if (t.isEmpty()) return null
    // Local files and app-internal schemes are never opened from a typed link.
    if (refusedSchemes.any { t.startsWith(it, ignoreCase = true) }) return null
    val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t) ||
        t.startsWith("mailto:", ignoreCase = true) || t.startsWith("tel:", ignoreCase = true)
    return if (hasScheme) t else "https://$t"
}

private val refusedSchemes = listOf("file:", "content:", "intent:", "javascript:", "data:")
