package eu.clearsubs.app.core

import java.time.LocalDate

/** Longest Span amount the app accepts (form and import), so a typo like 10000 years cannot overflow dates. */
const val MAX_SPAN_AMOUNT = 1000

enum class SpanUnit { DAYS, WEEKS, MONTHS, YEARS }

/** A length of time such as a Term, Notice period, Renewal period or Billing interval. */
data class Span(val amount: Int, val unit: SpanUnit) {
    init {
        require(amount >= 0) { "Span amount must not be negative: $amount" }
    }
}

/**
 * This date plus [times] × [span], computed from this date in one step so month ends
 * never drift (31.01. + 2 months = 31.03., not 28.03.). A missing day is clamped to the
 * last day of the month. [times] may be negative.
 */
fun LocalDate.plus(span: Span, times: Int = 1): LocalDate {
    val total = span.amount.toLong() * times
    return when (span.unit) {
        SpanUnit.DAYS -> plusDays(total)
        SpanUnit.WEEKS -> plusWeeks(total)
        SpanUnit.MONTHS -> plusMonths(total)
        SpanUnit.YEARS -> plusYears(total)
    }
}

/** This date minus [span], counted like the calendar (31.01.2027 − 1 month = 31.12.2026). */
fun LocalDate.minus(span: Span): LocalDate = plus(span, -1)

/** Upper bound of the span's length in days, used to jump close to a date without overshooting. */
internal fun Span.maxDays(): Long = amount.toLong() * when (unit) {
    SpanUnit.DAYS -> 1
    SpanUnit.WEEKS -> 7
    SpanUnit.MONTHS -> 31
    SpanUnit.YEARS -> 366
}
