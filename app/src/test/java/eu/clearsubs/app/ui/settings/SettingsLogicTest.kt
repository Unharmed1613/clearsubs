package eu.clearsubs.app.ui.settings

import eu.clearsubs.app.data.Category
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLogicTest {
    private val names = mapOf("EUR" to "Euro", "USD" to "US-Dollar", "CHF" to "Schweizer Franken", "DEM" to "Deutsche Mark", "XAU" to "Gold")

    @Test fun currenciesInUseSortedByName() {
        val options = currencyOptions(names.keys, "EUR", Locale.GERMAN, isInUse = { it in setOf("EUR", "USD", "CHF") }, nameOf = { names.getValue(it) })
        assertEquals(listOf("EUR", "CHF", "USD"), options.map { it.code })
        assertEquals("Euro", options.first().name)
    }

    @Test fun selectedCurrencyStaysEvenIfNoLongerInUse() {
        val options = currencyOptions(names.keys, "DEM", Locale.GERMAN, isInUse = { it == "EUR" }, nameOf = { names.getValue(it) })
        assertEquals(listOf("DEM", "EUR"), options.map { it.code })
    }

    @Test fun selectedCodeUnknownToTheListIsAdded() {
        val options = currencyOptions(listOf("EUR"), "ABC", Locale.ENGLISH, isInUse = { true }, nameOf = { if (it == "EUR") "Euro" else it })
        assertEquals(listOf("ABC", "EUR"), options.map { it.code })
    }

    @Test fun metalsAndTestCodesAreNoMoney() {
        assertTrue(isMoneyCode("EUR"))
        assertTrue(isMoneyCode("JPY"))
        assertFalse(isMoneyCode("XAU"))
        assertFalse(isMoneyCode("XTS"))
        assertFalse(isMoneyCode("XXX"))
        assertFalse(isMoneyCode("CHE"))
    }

    @Test fun currencyNamesAreLocalized() {
        assertEquals("Euro", currencyName("EUR", Locale.GERMAN))
        assertEquals("NOPE", currencyName("NOPE", Locale.GERMAN))
    }

    @Test fun categoriesStandardFirstThenCustomByName() {
        val categories = listOf(
            Category(20, null, "zoo", false),
            Category(12, "other", null, false),
            Category(1, "streaming", null, true),
            Category(21, null, "Auto", false),
        )
        val rows = categoryRows(categories, listOf(1L, 1L, 21L)) { it.name ?: it.key.orEmpty() }
        assertEquals(listOf(1L, 12L, 21L, 20L), rows.map { it.category.id })
        assertEquals(listOf(2, 0, 1, 0), rows.map { it.subCount })
        assertEquals(listOf(true, false, false, false), rows.map { it.canHide })
    }
}
