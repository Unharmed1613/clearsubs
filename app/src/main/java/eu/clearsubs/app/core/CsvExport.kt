package eu.clearsubs.app.core

import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

/** CSV export for looking at the data in a spreadsheet; one row per Sub (read-only, not importable). */
object CsvExport {
    const val BOM = "\uFEFF"

    val defaultHeader = listOf(
        "Name", "Category", "Price", "Currency", "Billing interval", "Next charge", "Last cancellation day",
        "Ends on", "Trial end", "Cancelled on", "Archived on", "Payment method", "Note",
    )

    /** `;` where the locale writes a decimal comma (Excel then opens the file correctly), else `,`. */
    fun delimiter(locale: Locale): Char =
        if (DecimalFormatSymbols.getInstance(locale).decimalSeparator == ',') ';' else ','

    /**
     * The CSV text, starting with a BOM so Excel reads UTF-8 umlauts. Every field is quoted, quotes doubled.
     * [categoryName] resolves a category id to its display name (string resources live outside core).
     * The price is the current one on [today], exact as stored (a plain decimal, no rounding).
     */
    fun build(
        subs: List<ExportSub>,
        currency: String,
        today: LocalDate,
        locale: Locale,
        categoryName: (Long) -> String,
        header: List<String> = defaultHeader,
    ): String {
        val sep = delimiter(locale)
        val out = StringBuilder(BOM)
        fun row(fields: List<String>) {
            out.append(fields.joinToString(sep.toString()) { "\"" + it.replace("\"", "\"\"") + "\"" }).append("\r\n")
        }
        row(header)
        for (s in subs) {
            val price = priceOn(s.prices.map { PricePoint(it.amount(), it.validFromDate()) }, today)
            val interval = s.interval.toSpan()
            val next = s.chargeAnchor?.let { nextCharge(LocalDate.parse(it), interval, today).toString() }
            val terms = SubTerms(
                start = s.start?.let(LocalDate::parse),
                term = s.term?.toSpan(),
                noticePeriod = s.noticePeriod?.toSpan(),
                renewalPeriod = s.renewalPeriod.toSpan(),
                nextCharge = s.chargeAnchor?.let(LocalDate::parse),
                billingInterval = interval,
            )
            val last = (deadline(terms, today) as? Deadline.Known)?.lastDay?.toString()
            row(
                listOf(
                    s.name, categoryName(s.categoryId), price.toPlainString(), currency,
                    "${interval.amount} ${interval.unit.name.lowercase()}", next.orEmpty(), last.orEmpty(),
                    s.endsOn.orEmpty(), s.trialEnd.orEmpty(), s.cancelledOn.orEmpty(), s.archivedAt.orEmpty(),
                    s.paymentMethod.orEmpty(), s.note.orEmpty(),
                ),
            )
        }
        return out.toString()
    }
}
