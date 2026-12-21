package eu.clearsubs.app.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import eu.clearsubs.app.core.roundForDisplay
import eu.clearsubs.app.data.defaultCurrencyCode
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/**
 * Formats amounts in the app's one currency for [locale]: currency symbol of [currencyCode],
 * as many fraction digits as the currency has, rounded half up (only for display).
 */
class MoneyFormat(currencyCode: String, private val locale: Locale) {
    private val appCurrency: Currency? = runCatching { Currency.getInstance(currencyCode) }.getOrNull()

    /** Fraction digits of the currency; 2 if it has none defined. */
    val fractionDigits: Int = appCurrency?.defaultFractionDigits?.takeIf { it >= 0 } ?: 2

    private val format = NumberFormat.getCurrencyInstance(locale).apply {
        appCurrency?.let { currency = it }
        minimumFractionDigits = fractionDigits
        maximumFractionDigits = fractionDigits
        roundingMode = RoundingMode.HALF_UP
    }

    /** The currency symbol as shown in [locale], for example "€". */
    val symbol: String = appCurrency?.getSymbol(locale) ?: currencyCode

    fun format(amount: BigDecimal): String = format.format(amount.roundForDisplay(fractionDigits))

    /** A plain number without symbol, for prefilling an input field (for example "13,99"). */
    fun plain(amount: BigDecimal): String =
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            minimumFractionDigits = if (amount.stripTrailingZeros().scale() > 0) fractionDigits else 0
            maximumFractionDigits = maxOf(fractionDigits, amount.stripTrailingZeros().scale().coerceAtLeast(0))
            roundingMode = RoundingMode.HALF_UP
        }.format(amount)
}

/** Date formats of the current locale. */
class DateFormats(locale: Locale) {
    /** Day and month, for example "23.12." or "12/23". */
    private val dayMonth = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "ddMM"), locale)

    /** Day, month and short year, for dates outside the current year. */
    private val dayMonthYear = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "ddMMyy"), locale)

    /** Full date for forms, for example "21.12.2026". */
    private val medium = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)

    /** Short date in lists: without year in [today]'s year. */
    fun short(date: LocalDate, today: LocalDate): String =
        if (date.year == today.year) dayMonth.format(date) else dayMonthYear.format(date)

    fun full(date: LocalDate): String = medium.format(date)
}

@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** The chosen [currencyCode], or the one of the current language while none was chosen. */
@Composable
fun currencyFor(currencyCode: String?): String = currencyCode ?: defaultCurrencyCode(currentLocale())

@Composable
fun rememberMoneyFormat(currencyCode: String?): MoneyFormat {
    val locale = currentLocale()
    val code = currencyFor(currencyCode)
    return remember(code, locale) { MoneyFormat(code, locale) }
}

@Composable
fun rememberDateFormats(): DateFormats {
    val locale = currentLocale()
    return remember(locale) { DateFormats(locale) }
}
