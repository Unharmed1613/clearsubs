package eu.clearsubs.app.ui.detail

import eu.clearsubs.app.core.Deadline
import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.data.Sub
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailLogicTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val month = Span(1, SpanUnit.MONTHS)

    /** The "Handy" example of the spec sketch. */
    private val handy = Sub(
        id = 1,
        name = "Handy",
        categoryId = 6,
        interval = month,
        chargeAnchor = LocalDate.of(2025, 1, 15),
        prices = listOf(PricePoint(BigDecimal("29.99"), LocalDate.of(2025, 1, 15))),
        start = LocalDate.of(2025, 1, 15),
        term = Span(24, SpanUnit.MONTHS),
        noticePeriod = month,
        renewalPeriod = month,
    )

    @Test fun factsOfTheSpecSketch() {
        val facts = detailFacts(handy, today)
        assertEquals(LocalDate.of(2027, 1, 15), facts.nextCharge)
        assertEquals(BigDecimal("29.99"), facts.price)
        assertEquals(Deadline.Known(LocalDate.of(2027, 1, 14), LocalDate.of(2027, 2, 14)), facts.deadline)
    }

    @Test fun sharedSubShowsOwnAmount() {
        val facts = detailFacts(handy.copy(share = Share.SplitBy(3)), today)
        assertEquals(0, BigDecimal("9.996666").compareTo(facts.ownAmount.setScale(6, java.math.RoundingMode.DOWN)))
    }

    @Test fun cancelledOrArchivedSubHasNoDeadline() {
        assertNull(detailFacts(handy.copy(cancelledOn = today, endsOn = LocalDate.of(2027, 2, 14)), today).deadline)
        assertNull(detailFacts(handy.copy(archivedAt = today), today).deadline)
    }

    @Test fun unknownNoticePeriodAndStartArePassedOn() {
        assertEquals(Deadline.UnknownNoticePeriod, detailFacts(handy.copy(noticePeriod = null), today).deadline)
        assertEquals(Deadline.UnknownStart, detailFacts(handy.copy(start = null), today).deadline)
    }

    @Test fun trialThatEndsHasNothingToCancel() {
        val trial = handy.copy(term = null, chargeAnchor = null, trialEnd = LocalDate.of(2026, 12, 28), trialOutcome = TrialOutcome.ENDS)
        assertNull(detailFacts(trial, today).deadline)
        assertNull(detailFacts(trial, today).nextCharge)
    }

    // --- Cancellation prefill ---

    @Test fun prefillWithKnownNoticePeriodUsesTheComputedEnd() {
        assertEquals(CancellationPrefill(today, LocalDate.of(2027, 2, 14)), cancellationPrefill(handy, today))
    }

    @Test fun prefillWithoutNoticePeriodLeavesTheEndOpen() {
        assertEquals(CancellationPrefill(today, null), cancellationPrefill(handy.copy(noticePeriod = null), today))
        assertEquals(CancellationPrefill(today, null), cancellationPrefill(handy.copy(start = null), today))
    }

    @Test fun prefillForMonthlySubWithoutTermEndsBeforeTheNextCharge() {
        val netflix = handy.copy(term = null, start = null, noticePeriod = null, chargeAnchor = LocalDate.of(2026, 12, 23))
        assertEquals(LocalDate.of(2026, 12, 22), cancellationPrefill(netflix, today).endsOn)
    }

    @Test fun prefillDuringTrialThatTurnsPaidEndsWithTheTrial() {
        val trial = handy.copy(term = null, trialEnd = LocalDate.of(2027, 1, 3), trialOutcome = TrialOutcome.PAID, chargeAnchor = LocalDate.of(2027, 1, 4))
        assertEquals(LocalDate.of(2027, 1, 3), cancellationPrefill(trial, today).endsOn)
    }

    @Test fun cancellationDatesAreChecked() {
        assertEquals(CancellationProblem.ENDS_MISSING, cancellationProblem(today, null))
        assertEquals(CancellationProblem.ENDS_BEFORE_CANCELLED, cancellationProblem(today, today.minusDays(1)))
        assertNull(cancellationProblem(today, today))
    }

    @Test fun linksGetAScheme() {
        assertEquals("https://example.com/account", linkUri(" example.com/account "))
        assertEquals("http://example.com", linkUri("http://example.com"))
        assertEquals("https://example.com:8443/x", linkUri("example.com:8443/x"))
        assertEquals("mailto:kuendigung@example.com", linkUri("mailto:kuendigung@example.com"))
        assertNull(linkUri("  "))
        assertNull(linkUri(null))
    }

    @Test fun localAndAppInternalSchemesAreRefused() {
        for (link in listOf("file:///sdcard/Download/x.html", "FILE:///data/x", "content://media/1", "intent://x#Intent;end", "javascript:alert(1)", "data:text/html,x")) {
            assertNull(link, linkUri(link))
        }
        assertEquals("tel:+49301234", linkUri("tel:+49301234"))
    }
}
