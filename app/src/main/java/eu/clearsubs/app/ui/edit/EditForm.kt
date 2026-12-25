package eu.clearsubs.app.ui.edit

import eu.clearsubs.app.core.MAX_SPAN_AMOUNT
import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.nextCharge
import eu.clearsubs.app.core.plus
import eu.clearsubs.app.core.priceOn
import eu.clearsubs.app.data.ReminderDefaults
import eu.clearsubs.app.data.ReminderSetting
import eu.clearsubs.app.data.Sub
import java.math.BigDecimal
import java.time.LocalDate

/** The Billing intervals offered in the form; [CUSTOM] = every N days, weeks or months. */
enum class IntervalChoice(val span: Span?) {
    WEEKLY(Span(1, SpanUnit.WEEKS)),
    MONTHLY(Span(1, SpanUnit.MONTHS)),
    QUARTERLY(Span(3, SpanUnit.MONTHS)),
    HALF_YEARLY(Span(6, SpanUnit.MONTHS)),
    YEARLY(Span(1, SpanUnit.YEARS)),
    CUSTOM(null);

    companion object {
        /** The fixed choice for [span], or [CUSTOM]. 12 months count as yearly. */
        fun of(span: Span): IntervalChoice = when (span) {
            Span(12, SpanUnit.MONTHS) -> YEARLY
            else -> entries.firstOrNull { it.span == span } ?: CUSTOM
        }
    }
}

/** Renewal period prefilled in the form (spec: 1 month). */
val DEFAULT_RENEWAL = Span(1, SpanUnit.MONTHS)

/** True if both spans are the same length; 12 months and 1 year are the same Billing interval. */
fun sameLength(a: Span, b: Span): Boolean = a == b || (a.inMonthsOrNull() != null && a.inMonthsOrNull() == b.inMonthsOrNull())

private fun Span.inMonthsOrNull(): Int? = when (unit) {
    SpanUnit.MONTHS -> amount
    SpanUnit.YEARS -> amount * 12
    else -> null
}

/** How the own Share is entered. */
enum class ShareMode { FULL, AMOUNT, SPLIT }

/** Text input of a length (Term, Notice period, Renewal period, custom interval). */
data class SpanInput(val amount: String = "", val unit: SpanUnit = SpanUnit.MONTHS) {
    val isBlank: Boolean get() = amount.isBlank()

    companion object {
        fun of(span: Span?): SpanInput = if (span == null) SpanInput() else SpanInput(span.amount.toString(), span.unit)
    }
}

/** Text input of one Reminder setting. */
data class ReminderInput(val enabled: Boolean, val days: String) {
    companion object {
        fun of(setting: ReminderSetting) = ReminderInput(setting.enabled, setting.daysBefore.toString())
    }
}

/** Fields that can be wrong; the screen marks them. */
enum class Field {
    NAME, PRICE, INTERVAL, NEXT_CHARGE, START, TERM, NOTICE, RENEWAL, SHARE_AMOUNT, SHARE_PEOPLE,
    CANCEL_DAYS, CHARGE_DAYS, TRIAL_DAYS,
}

/** Why a field is wrong. */
enum class Problem { REQUIRED, AMOUNT, WHOLE_NUMBER, POSITIVE, TOO_LARGE, START_FOR_TERM, CHARGE_OR_START }

/**
 * Everything the form holds, as typed. Turned into a [Sub] by [toSub] once [validate] finds nothing.
 * Prices and dates are typed or picked; amounts accept "," or "." as decimal separator.
 */
data class EditForm(
    val name: String = "",
    val price: String = "",
    val interval: IntervalChoice = IntervalChoice.MONTHLY,
    val customInterval: SpanInput = SpanInput("1", SpanUnit.MONTHS),
    val nextCharge: LocalDate? = null,
    val categoryId: Long? = null,
    // Contract
    val start: LocalDate? = null,
    val term: SpanInput = SpanInput(),
    val notice: SpanInput = SpanInput(),
    /** Prefilled with 1 month (spec). */
    val renewal: SpanInput = SpanInput.of(DEFAULT_RENEWAL),
    // Trial period
    val trialEnd: LocalDate? = null,
    val trialOutcome: TrialOutcome = TrialOutcome.PAID,
    // Details
    val paymentMethod: String = "",
    val shareMode: ShareMode = ShareMode.FULL,
    val shareAmount: String = "",
    val sharePeople: String = "2",
    val customerNumber: String = "",
    val contractNumber: String = "",
    val plan: String = "",
    val link: String = "",
    val note: String = "",
    // Reminders
    val cancelReminder: ReminderInput = ReminderInput.of(ReminderDefaults.cancel),
    val chargeReminder: ReminderInput = ReminderInput.of(ReminderDefaults.charge),
    val trialReminder: ReminderInput = ReminderInput.of(ReminderDefaults.trial),
) {
    /** A trial that ends by itself: price 0 and no Charge (spec). */
    val trialEnds: Boolean get() = trialEnd != null && trialOutcome == TrialOutcome.ENDS

    val hasContractInput: Boolean get() = start != null || !term.isBlank || !notice.isBlank

    val hasDetailsInput: Boolean
        get() = shareMode != ShareMode.FULL || listOf(paymentMethod, customerNumber, contractNumber, plan, link, note).any { it.isNotBlank() }

    companion object {
        /** A new Sub, optionally prefilled from a Template. */
        fun new(name: String = "", categoryId: Long? = null, interval: Span? = null): EditForm {
            val choice = interval?.let(IntervalChoice::of) ?: IntervalChoice.MONTHLY
            return EditForm(
                name = name,
                categoryId = categoryId,
                interval = choice,
                customInterval = if (choice == IntervalChoice.CUSTOM && interval != null) SpanInput.of(interval) else SpanInput("1", SpanUnit.MONTHS),
            )
        }

        /**
         * The form for an existing [sub] as seen on [today]. The price shown is the one of the next
         * Charge (so a price change already planned shows), the date is the next Charge, left empty if
         * it follows from the Start date or the trial ([computedNextCharge]).
         * [formatAmount] writes an amount for an input field in the user's locale.
         */
        fun of(sub: Sub, today: LocalDate, formatAmount: (BigDecimal) -> String): EditForm {
            val shownCharge = sub.chargeAnchor?.let { nextCharge(it, sub.interval, today) }
            val choice = IntervalChoice.of(sub.interval)
            return EditForm(
                name = sub.name,
                price = formatAmount(priceOn(sub.prices, shownCharge ?: today)),
                interval = choice,
                customInterval = if (choice == IntervalChoice.CUSTOM) SpanInput.of(sub.interval) else SpanInput("1", SpanUnit.MONTHS),
                // A Charge that follows from the other dates stays empty, so it moves along with them.
                nextCharge = shownCharge.takeIf { sub.chargeAnchor != computedAnchor(sub.start, sub.trialEnd) },
                categoryId = sub.categoryId,
                start = sub.start,
                term = SpanInput.of(sub.term),
                notice = SpanInput.of(sub.noticePeriod),
                renewal = SpanInput.of(sub.renewalPeriod.takeIf { it.amount > 0 } ?: DEFAULT_RENEWAL),
                trialEnd = sub.trialEnd,
                trialOutcome = sub.trialOutcome ?: TrialOutcome.PAID,
                paymentMethod = sub.paymentMethod.orEmpty(),
                shareMode = when (sub.share) {
                    Share.Full -> ShareMode.FULL
                    is Share.Amount -> ShareMode.AMOUNT
                    is Share.SplitBy -> ShareMode.SPLIT
                },
                shareAmount = (sub.share as? Share.Amount)?.value?.let(formatAmount).orEmpty(),
                sharePeople = (sub.share as? Share.SplitBy)?.people?.toString() ?: "2",
                customerNumber = sub.customerNumber.orEmpty(),
                contractNumber = sub.contractNumber.orEmpty(),
                plan = sub.plan.orEmpty(),
                link = sub.link.orEmpty(),
                note = sub.note.orEmpty(),
                cancelReminder = ReminderInput.of(sub.cancelReminder),
                chargeReminder = ReminderInput.of(sub.chargeReminder),
                trialReminder = ReminderInput.of(sub.trialReminder),
            )
        }
    }
}

/**
 * Reads an amount typed with "," or "." as decimal separator ("13,99", "1.234,50", "1,234.50").
 * The last separator is the decimal one when both appear. Null if it is not a non-negative number.
 */
fun parseAmount(text: String): BigDecimal? {
    val t = text.trim().replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace("'", "")
    if (t.isEmpty()) return null
    val lastComma = t.lastIndexOf(',')
    val lastDot = t.lastIndexOf('.')
    val normal = when {
        lastComma >= 0 && lastDot >= 0 -> {
            val decimal = if (lastComma > lastDot) ',' else '.'
            val group = if (decimal == ',') '.' else ','
            t.replace(group.toString(), "").replace(decimal, '.')
        }
        lastComma >= 0 -> if (t.count { it == ',' } == 1) t.replace(',', '.') else return null
        else -> if (t.count { it == '.' } <= 1) t else return null
    }
    if (!normal.matches(Regex("""\d+(\.\d+)?|\.\d+|\d+\."""))) return null
    return normal.trimEnd('.').toBigDecimal()
}

private fun parseWhole(text: String): Int? = text.trim().toIntOrNull()

/** The [Span] of a filled [SpanInput] if its amount is a whole number from [min] to [MAX_SPAN_AMOUNT], else null. */
private fun SpanInput.toSpan(min: Int): Span? = parseWhole(amount)?.takeIf { it in min..MAX_SPAN_AMOUNT }?.let { Span(it, unit) }

/** The chosen Billing interval, or null if the custom one is not valid. */
fun EditForm.intervalSpan(): Span? = interval.span ?: customInterval.toSpan(min = 1)

/**
 * Checks the form. Required: name, price, Billing interval and a Next charge, entered or worked
 * out ([computedNextCharge]), except for a trial that ends (no price, no Charge). A Term needs a Start date and a Renewal period. Every length
 * is at most [MAX_SPAN_AMOUNT]. Optional
 * fields are checked only when filled; Reminder days only when the Reminder is on. Empty means valid.
 */
fun EditForm.validate(): Map<Field, Problem> = buildMap {
    if (name.isBlank()) put(Field.NAME, Problem.REQUIRED)
    if (!trialEnds) {
        when {
            price.isBlank() -> put(Field.PRICE, Problem.REQUIRED)
            parseAmount(price) == null -> put(Field.PRICE, Problem.AMOUNT)
        }
        if (nextCharge == null && computedAnchor(start, trialEnd) == null) put(Field.NEXT_CHARGE, Problem.CHARGE_OR_START)
    }
    if (interval == IntervalChoice.CUSTOM) checkSpan(Field.INTERVAL, customInterval, required = true, min = 1)
    checkSpan(Field.TERM, term, required = false, min = 1)
    checkSpan(Field.NOTICE, notice, required = false, min = 0)
    if (!term.isBlank) {
        checkSpan(Field.RENEWAL, renewal, required = true, min = 1)
        if (start == null) put(Field.START, Problem.START_FOR_TERM)
    }
    when (shareMode) {
        ShareMode.FULL -> Unit
        ShareMode.AMOUNT -> when {
            shareAmount.isBlank() -> put(Field.SHARE_AMOUNT, Problem.REQUIRED)
            parseAmount(shareAmount) == null -> put(Field.SHARE_AMOUNT, Problem.AMOUNT)
        }
        ShareMode.SPLIT -> when (val n = parseWhole(sharePeople)) {
            null -> put(Field.SHARE_PEOPLE, if (sharePeople.isBlank()) Problem.REQUIRED else Problem.WHOLE_NUMBER)
            else -> if (n < 1) put(Field.SHARE_PEOPLE, Problem.POSITIVE)
        }
    }
    checkReminder(Field.CANCEL_DAYS, cancelReminder)
    if (!trialEnds) checkReminder(Field.CHARGE_DAYS, chargeReminder)
    if (trialEnd != null) checkReminder(Field.TRIAL_DAYS, trialReminder)
}

private fun MutableMap<Field, Problem>.checkSpan(field: Field, input: SpanInput, required: Boolean, min: Int) {
    if (input.isBlank) {
        if (required) put(field, Problem.REQUIRED)
        return
    }
    val n = parseWhole(input.amount)
    when {
        n == null -> put(field, Problem.WHOLE_NUMBER)
        n < min -> put(field, Problem.POSITIVE)
        n > MAX_SPAN_AMOUNT -> put(field, Problem.TOO_LARGE)
    }
}

private fun MutableMap<Field, Problem>.checkReminder(field: Field, input: ReminderInput) {
    if (!input.enabled) return
    if (input.days.isBlank()) put(field, Problem.REQUIRED) else if ((parseWhole(input.days) ?: -1) < 0) put(field, Problem.WHOLE_NUMBER)
}

/**
 * The [Sub] described by a valid form ([validate] is empty).
 *
 * - New Sub ([original] null): one price valid from its first Charge (0 for a trial that ends).
 * - Existing Sub: all its prices and its Cancellation/Archive fields are kept; a changed price
 *   is stored separately with [EditResult.newPrice] (ADR 0006). The Charge anchor stays as it
 *   was while date and interval are unchanged, so a Sub charged on the 31st keeps its day.
 */
fun EditForm.toSub(original: Sub?, today: LocalDate, defaultCategoryId: Long): EditResult {
    val chosen = checkNotNull(intervalSpan())
    // "Yearly" shows a stored 12 months too; keep the stored form so the anchor stays.
    val interval = if (original != null && sameLength(original.interval, chosen)) original.interval else chosen
    val anchor = if (trialEnds) null else chargeAnchor(original, today, interval)
    val price = if (trialEnds) BigDecimal.ZERO else checkNotNull(parseAmount(price))
    val termSpan = term.toSpan(min = 1)
    val base = original ?: Sub(
        name = "",
        categoryId = defaultCategoryId,
        interval = interval,
        chargeAnchor = anchor,
        prices = listOf(PricePoint(price, anchor ?: today)),
    )
    val sub = base.copy(
        name = name.trim(),
        categoryId = categoryId ?: base.categoryId,
        interval = interval,
        chargeAnchor = anchor,
        start = start,
        term = termSpan,
        noticePeriod = notice.toSpan(min = 0),
        renewalPeriod = if (termSpan != null) checkNotNull(renewal.toSpan(min = 1)) else (renewal.toSpan(min = 1) ?: base.renewalPeriod),
        trialEnd = trialEnd,
        trialOutcome = if (trialEnd != null) trialOutcome else null,
        share = when (shareMode) {
            ShareMode.FULL -> Share.Full
            ShareMode.AMOUNT -> Share.Amount(checkNotNull(parseAmount(shareAmount)))
            ShareMode.SPLIT -> Share.SplitBy(checkNotNull(parseWhole(sharePeople)))
        },
        paymentMethod = paymentMethod.trim().ifEmpty { null },
        customerNumber = customerNumber.trim().ifEmpty { null },
        contractNumber = contractNumber.trim().ifEmpty { null },
        plan = plan.trim().ifEmpty { null },
        link = link.trim().ifEmpty { null },
        note = note.trim().ifEmpty { null },
        cancelReminder = cancelReminder.toSetting(),
        chargeReminder = chargeReminder.toSetting(),
        trialReminder = trialReminder.toSetting(),
    )
    val newPrice = if (original == null || trialEnds) null else price.takeIf { it.compareTo(shownPrice(original, today)) != 0 }
    return EditResult(sub, newPrice)
}

/**
 * The first Charge worked out from the other dates, for a Sub without an entered Next charge: the
 * day after a trial that turns paid, else the Start date. Later Charges follow the Billing
 * interval, not the Term (24 months can be billed monthly). Null if neither date is known.
 */
private fun computedAnchor(start: LocalDate?, trialEnd: LocalDate?): LocalDate? = trialEnd?.plusDays(1) ?: start

/** The Next charge the app works out while the field is empty; null if it is filled or cannot be computed. */
fun EditForm.computedNextCharge(today: LocalDate): LocalDate? {
    if (nextCharge != null || trialEnds) return null
    val anchor = computedAnchor(start, trialEnd) ?: return null
    return intervalSpan()?.let { nextCharge(anchor, it, today) }
}

/** A [Sub] to save and, for an existing Sub, a new price to store from its next Charge on. */
data class EditResult(val sub: Sub, val newPrice: BigDecimal?)

/** The price the form showed for [original]: the one of its next Charge (see [EditForm.of]). */
private fun shownPrice(original: Sub, today: LocalDate): BigDecimal {
    val charge = original.chargeAnchor?.let { nextCharge(it, original.interval, today) }
    return priceOn(original.prices, charge ?: today)
}

/**
 * The Charge anchor to save. With the date untouched the old anchor stays; if only the interval
 * changed, the new schedule runs through the shown date and keeps the old anchor's day of month
 * (a Sub charged on the 31st stays on the 31st, also when the date shown was clamped to the 28th).
 */
private fun EditForm.chargeAnchor(original: Sub?, today: LocalDate, interval: Span): LocalDate? {
    val oldAnchor = original?.chargeAnchor
    val date = nextCharge ?: return computedAnchor(start, trialEnd)
    if (oldAnchor == null || date != nextCharge(oldAnchor, original.interval, today)) return date
    if (interval == original.interval) return oldAnchor
    return anchorKeepingDay(date, oldAnchor.dayOfMonth, interval)
}

/**
 * An anchor whose schedule with [interval] hits [date] and otherwise falls on [day] of the month.
 * [date] itself if it is on [day] or the interval is not counted in months; else the latest
 * earlier Charge of that schedule whose month has [day], so later Charges are not clamped for good.
 */
internal fun anchorKeepingDay(date: LocalDate, day: Int, interval: Span): LocalDate {
    if (date.dayOfMonth == day || (interval.unit != SpanUnit.MONTHS && interval.unit != SpanUnit.YEARS)) return date
    for (k in 1..12) {
        val month = date.withDayOfMonth(1).plus(interval, -k)
        if (month.lengthOfMonth() < day) continue
        val anchor = month.withDayOfMonth(day)
        if (anchor.plus(interval, k) == date) return anchor
    }
    return date
}

private fun ReminderInput.toSetting(): ReminderSetting = ReminderSetting(enabled, parseWhole(days)?.coerceAtLeast(0) ?: 0)
