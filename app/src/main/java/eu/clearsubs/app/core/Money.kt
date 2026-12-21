package eu.clearsubs.app.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/** Enough digits that division never shows in the displayed result; rounding happens only for display. */
private val EXACT = MathContext.DECIMAL128

/** The price [amount] that holds for every Charge on or after [validFrom] (ADR 0006). */
data class PricePoint(val amount: BigDecimal, val validFrom: LocalDate)

/**
 * The price valid on [date]: the [PricePoint] with the latest validFrom on or before [date].
 * A [date] before the first validFrom uses the earliest price, so a Charge that predates
 * the first recorded price is not left without one. [prices] need not be sorted.
 */
fun priceOn(prices: List<PricePoint>, date: LocalDate): BigDecimal {
    require(prices.isNotEmpty()) { "A Sub needs at least one price" }
    val valid = prices.filter { it.validFrom <= date }.maxByOrNull { it.validFrom }
    return (valid ?: prices.minBy { it.validFrom }).amount
}

/** How much of a price the user pays. */
sealed interface Share {
    /** The whole price. */
    data object Full : Share

    /** A fixed own amount per Charge. */
    data class Amount(val value: BigDecimal) : Share

    /** The price divided evenly between [people]. */
    data class SplitBy(val people: Int) : Share {
        init {
            require(people > 0) { "People must be positive: $people" }
        }
    }
}

/** The part of [price] that the user pays under [share]. */
fun applyShare(price: BigDecimal, share: Share): BigDecimal = when (share) {
    Share.Full -> price
    is Share.Amount -> share.value
    is Share.SplitBy -> price.divide(BigDecimal(share.people), EXACT)
}

/**
 * Monthly average of one Charge of [price] repeating every [interval], after [share].
 * A week counts 52/12 months, a day 365/12 months, a month and a year as they are.
 */
fun monthlyAverage(price: BigDecimal, interval: Span, share: Share): BigDecimal {
    require(interval.amount > 0) { "Billing interval must be positive" }
    val own = applyShare(price, share)
    val n = BigDecimal(interval.amount)
    val twelve = BigDecimal(12)
    return when (interval.unit) {
        SpanUnit.DAYS -> own.multiply(BigDecimal(365)).divide(twelve.multiply(n), EXACT)
        SpanUnit.WEEKS -> own.multiply(BigDecimal(52)).divide(twelve.multiply(n), EXACT)
        SpanUnit.MONTHS -> own.divide(n, EXACT)
        SpanUnit.YEARS -> own.divide(twelve.multiply(n), EXACT)
    }
}

/** Rounds commercially (half up) to [fractionDigits]; only for display, never inside calculations. */
fun BigDecimal.roundForDisplay(fractionDigits: Int = 2): BigDecimal =
    setScale(fractionDigits, RoundingMode.HALF_UP)
