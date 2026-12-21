package eu.clearsubs.app.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Currency
import java.util.Locale

/** CSV export for looking at the data in a spreadsheet; one row per Sub (read-only, not importable). */
object CsvExport {
    const val BOM = "\uFEFF"

    /** English column names; the app passes translated ones in the same order. */
    val defaultHeader = listOf(
        "Name", "Category", "Price", "Own share", "Currency", "Billing interval", "Next charge",
        "Last cancellation day", "Ends on", "Trial end", "Cancelled on", "Archived on", "Payment method", "Note",
    )

    /** `;` where the locale writes a decimal comma (Excel then opens the file correctly), else `,`. */
    fun delimiter(locale: Locale): Char =
        if (DecimalFormatSymbols.getInstance(locale).decimalSeparator == ',') ';' else ','

    /**
     * The CSV text, starting with a BOM so Excel reads UTF-8 umlauts. Every field is quoted, quotes doubled.
     * [categoryName] resolves a category id to its display name (string resources live outside core),
     * [header] names the columns of [defaultHeader] and [intervalText] writes a Billing interval.
     *
     * - Price: the one valid on [today]; Own share: what the user pays of it. Both plain decimals with the
     *   locale's decimal separator and the currency's fraction digits (2 if it has none), rounded half up.
     * - Next charge: the next paid Charge ([upcomingCharge]); empty for archived Subs and when none follows.
     * - Last cancellation day: empty for cancelled and archived Subs, and when it is unknown.
     */
    fun build(
        subs: List<ExportSub>,
        currency: String,
        today: LocalDate,
        locale: Locale,
        categoryName: (Long) -> String,
        header: List<String> = defaultHeader,
        intervalText: (Span) -> String = { "${it.amount} ${it.unit.name.lowercase()}" },
    ): String {
        require(header.size == defaultHeader.size) { "Header needs ${defaultHeader.size} columns" }
        val sep = delimiter(locale)
        val digits = runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrNull()?.takeIf { it >= 0 } ?: 2
        val decimal = DecimalFormatSymbols.getInstance(locale).decimalSeparator
        fun money(amount: BigDecimal) = amount.setScale(digits, RoundingMode.HALF_UP).toPlainString().replace('.', decimal)
        val out = StringBuilder(BOM)
        fun row(fields: List<String>) {
            out.append(fields.joinToString(sep.toString()) { "\"" + it.replace("\"", "\"\"") + "\"" }).append("\r\n")
        }
        row(header)
        for (s in subs) {
            val price = priceOn(s.prices.map { PricePoint(it.amount(), it.validFromDate()) }, today)
            val interval = s.interval.toSpan()
            val anchor = s.chargeAnchor?.let(LocalDate::parse)
            val trialEnd = s.trialEnd?.let(LocalDate::parse)
            val trialOutcome = s.trialOutcome?.let { TrialOutcome.valueOf(it) }
            val archived = s.archivedAt != null
            val next = if (archived) null else upcomingCharge(anchor, interval, today, trialEnd, trialOutcome, s.endsOn?.let(LocalDate::parse))
            val terms = SubTerms(
                start = s.start?.let(LocalDate::parse),
                term = s.term?.toSpan(),
                noticePeriod = s.noticePeriod?.toSpan(),
                renewalPeriod = s.renewalPeriod.toSpan(),
                nextCharge = anchor,
                billingInterval = interval,
            )
            val last = if (archived || s.cancelledOn != null) null else (deadline(terms, today) as? Deadline.Known)?.lastDay
            row(
                listOf(
                    s.name, categoryName(s.categoryId), money(price), money(applyShare(price, s.toShare())), currency,
                    intervalText(interval), next?.toString().orEmpty(), last?.toString().orEmpty(),
                    s.endsOn.orEmpty(), s.trialEnd.orEmpty(), s.cancelledOn.orEmpty(), s.archivedAt.orEmpty(),
                    s.paymentMethod.orEmpty(), s.note.orEmpty(),
                ),
            )
        }
        return out.toString()
    }
}
