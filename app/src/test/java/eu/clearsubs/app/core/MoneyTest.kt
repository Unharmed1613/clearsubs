package eu.clearsubs.app.core

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals

class MoneyTest {
    private fun d(s: String) = BigDecimal(s)
    private fun avg(price: String, interval: Span, share: Share = Share.Full) =
        monthlyAverage(d(price), interval, share).roundForDisplay()

    @Test fun yearlyPriceAveragesToTenPerMonth() =
        assertEquals(d("10.00"), avg("120", Span(1, SpanUnit.YEARS)))

    @Test fun weeklyPrice() = assertEquals(d("43.33"), avg("10", Span(1, SpanUnit.WEEKS)))

    @Test fun everyTenDays() = assertEquals(d("91.25"), avg("30", Span(10, SpanUnit.DAYS)))

    @Test fun monthlyAndMultiMonth() {
        assertEquals(d("9.99"), avg("9.99", Span(1, SpanUnit.MONTHS)))
        assertEquals(d("10.00"), avg("30", Span(3, SpanUnit.MONTHS)))
        assertEquals(d("5.00"), avg("120", Span(2, SpanUnit.YEARS)))
    }

    @Test fun multiWeeks() = assertEquals(d("21.67"), avg("10", Span(2, SpanUnit.WEEKS)))

    @Test fun splitByThree() = assertEquals(d("6.00"), avg("18", Span(1, SpanUnit.MONTHS), Share.SplitBy(3)))

    @Test fun fixedAmountShare() = assertEquals(d("6.00"), avg("18", Span(1, SpanUnit.MONTHS), Share.Amount(d("6"))))

    @Test fun shareAppliedBeforeConversion() =
        assertEquals(d("10.00"), avg("360", Span(1, SpanUnit.YEARS), Share.SplitBy(3)))

    @Test fun roundsHalfUpOnlyForDisplay() {
        assertEquals(d("0.01"), d("0.005").roundForDisplay())
        assertEquals(d("0.0033"), d("0.00333").roundForDisplay(4))
    }

    private val prices = listOf(
        PricePoint(d("10"), LocalDate.of(2026, 1, 1)),
        PricePoint(d("12"), LocalDate.of(2026, 3, 1)),
    )

    @Test fun priceChangeTakesEffectOnValidFrom() {
        assertEquals(d("10"), priceOn(prices, LocalDate.of(2026, 2, 28)))
        assertEquals(d("12"), priceOn(prices, LocalDate.of(2026, 3, 1)))
        assertEquals(d("12"), priceOn(prices.reversed(), LocalDate.of(2026, 6, 1)))
    }

    @Test fun beforeFirstValidFromUsesEarliestPrice() =
        assertEquals(d("10"), priceOn(prices, LocalDate.of(2025, 5, 1)))
}
