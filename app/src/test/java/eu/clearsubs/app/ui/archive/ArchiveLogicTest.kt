package eu.clearsubs.app.ui.archive

import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.data.Sub
import eu.clearsubs.app.data.shouldAutoArchive
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ArchiveLogicTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val month = Span(1, SpanUnit.MONTHS)

    private fun sub(id: Long, name: String, archivedAt: LocalDate?, endsOn: LocalDate? = null) = Sub(
        id = id,
        name = name,
        categoryId = 1,
        interval = month,
        chargeAnchor = LocalDate.of(2025, 3, 1),
        prices = listOf(
            PricePoint(BigDecimal("9.99"), LocalDate.of(2025, 3, 1)),
            PricePoint(BigDecimal("12.99"), LocalDate.of(2026, 6, 1)),
        ),
        cancelledOn = endsOn?.minusMonths(1),
        endsOn = endsOn,
        archivedAt = archivedAt,
    )

    @Test fun onlyArchivedSubsMostRecentlyEndedFirst() {
        val rows = archiveRows(
            listOf(
                sub(1, "Running", null),
                sub(2, "Old", LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)),
                sub(3, "Recent", LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)),
                sub(4, "By hand", LocalDate.of(2026, 10, 5)),
            ),
        )
        assertEquals(listOf("Recent", "By hand", "Old"), rows.map { it.sub.name })
    }

    @Test fun periodAndLastPrice() {
        val row = archiveRows(listOf(sub(3, "Recent", LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)))).single()
        assertEquals(LocalDate.of(2025, 3, 1), row.from)
        assertEquals(LocalDate.of(2026, 12, 1), row.to)
        assertEquals(BigDecimal("12.99"), row.lastPrice)
        // Ended before the price change: the old price was the last one.
        val old = archiveRows(listOf(sub(2, "Old", LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)))).single()
        assertEquals(BigDecimal("9.99"), old.lastPrice)
    }

    @Test fun startDateCountsAsBeginningAndArchivingByHandAsEnd() {
        val row = archiveRows(listOf(sub(4, "By hand", LocalDate.of(2026, 10, 5)).copy(start = LocalDate.of(2024, 1, 1)))).single()
        assertEquals(LocalDate.of(2024, 1, 1), row.from)
        assertEquals(LocalDate.of(2026, 10, 5), row.to)
    }

    @Test fun trialThatEndedEndsWithItsTrial() {
        val trial = sub(5, "Trial", LocalDate.of(2026, 12, 1)).copy(
            chargeAnchor = null,
            prices = listOf(PricePoint(BigDecimal.ZERO, LocalDate.of(2026, 11, 1))),
            trialEnd = LocalDate.of(2026, 11, 30),
            trialOutcome = TrialOutcome.ENDS,
        )
        val row = archiveRows(listOf(trial)).single()
        assertEquals(LocalDate.of(2026, 11, 1), row.from)
        assertEquals(LocalDate.of(2026, 11, 30), row.to)
    }

    // --- Restore rule ---

    @Test fun restoringAnEndedCancellationTakesTheCancellationBack() {
        val ended = sub(2, "Old", LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)).copy(confirmedOn = LocalDate.of(2026, 2, 5))
        val r = restored(ended, today)
        assertNull(r.archivedAt)
        assertNull(r.cancelledOn)
        assertNull(r.endsOn)
        assertNull(r.confirmedOn)
        assertFalse(r.shouldAutoArchive(today))
        assertFalse(r.shouldAutoArchive(today.plusDays(1)))
    }

    @Test fun restoringASubArchivedByHandKeepsACancellationStillRunning() {
        val byHand = sub(6, "Later", today, LocalDate.of(2027, 2, 14))
        val r = restored(byHand, today)
        assertNull(r.archivedAt)
        assertEquals(LocalDate.of(2027, 2, 14), r.endsOn)
        assertEquals(byHand.cancelledOn, r.cancelledOn)
    }

    @Test fun restoringAnEndedTrialRemovesTheTrial() {
        val trial = sub(5, "Trial", LocalDate.of(2026, 12, 1)).copy(trialEnd = LocalDate.of(2026, 11, 30), trialOutcome = TrialOutcome.ENDS)
        val r = restored(trial, today)
        assertNull(r.trialEnd)
        assertNull(r.trialOutcome)
        assertFalse(r.shouldAutoArchive(today.plusDays(1)))
    }
}
