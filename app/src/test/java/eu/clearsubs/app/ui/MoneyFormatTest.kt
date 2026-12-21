package eu.clearsubs.app.ui

import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyFormatTest {
    /** NumberFormat may use a narrow no-break space; compare with plain spaces. */
    private fun MoneyFormat.text(amount: String) = format(BigDecimal(amount)).replace('\u00A0', ' ').replace('\u202F', ' ')

    @Test fun euroInGerman() = assertEquals("1.048,80 €", MoneyFormat("EUR", Locale.GERMANY).text("1048.8"))

    @Test fun roundsHalfUpForDisplayOnly() = assertEquals("3,67 €", MoneyFormat("EUR", Locale.GERMANY).text("3.665"))

    @Test fun appCurrencyNotLocaleCurrency() = assertEquals("$13.99", MoneyFormat("USD", Locale.US).text("13.99"))

    @Test fun currencyWithoutFractionDigits() {
        val yen = MoneyFormat("JPY", Locale.GERMANY)
        assertEquals(0, yen.fractionDigits)
        assertEquals("1.049 ¥", yen.text("1048.5"))
    }

    @Test fun plainAmountForInputField() {
        val de = MoneyFormat("EUR", Locale.GERMANY)
        assertEquals("13,99", de.plain(BigDecimal("13.99")))
        assertEquals("1048,80", de.plain(BigDecimal("1048.8")))
        assertEquals("10", de.plain(BigDecimal("10.00")))
    }
}
