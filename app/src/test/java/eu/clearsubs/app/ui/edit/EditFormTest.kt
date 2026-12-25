package eu.clearsubs.app.ui.edit

import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Share
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.TrialOutcome
import eu.clearsubs.app.core.nextCharge
import eu.clearsubs.app.data.ReminderDefaults
import eu.clearsubs.app.data.Sub
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditFormTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val month = Span(1, SpanUnit.MONTHS)
    private val valid = EditForm(name = "Netflix", price = "13,99", nextCharge = LocalDate.of(2026, 12, 23), categoryId = 5)

    private fun amount(s: String) = BigDecimal(s)

    // --- parseAmount ---

    @Test fun amountsWithCommaOrDot() {
        assertEquals(amount("13.99"), parseAmount("13,99"))
        assertEquals(amount("13.99"), parseAmount("13.99"))
        assertEquals(amount("1234.50"), parseAmount("1.234,50"))
        assertEquals(amount("1234.50"), parseAmount("1,234.50"))
        assertEquals(amount("7"), parseAmount(" 7 "))
        assertEquals(amount("0.5"), parseAmount(",5"))
        assertEquals(amount("0"), parseAmount("0"))
    }

    @Test fun notAnAmount() {
        listOf("", "abc", "-3", "1,2,3", "1.2.3", "12a", ",").forEach { assertNull(it, parseAmount(it)) }
    }

    // --- validate ---

    @Test fun validFormHasNoProblems() = assertTrue(valid.validate().isEmpty())

    @Test fun requiredFields() {
        val problems = EditForm().validate()
        assertEquals(Problem.REQUIRED, problems[Field.NAME])
        assertEquals(Problem.REQUIRED, problems[Field.PRICE])
        assertEquals(Problem.CHARGE_OR_START, problems[Field.NEXT_CHARGE])
        assertEquals(3, problems.size)
    }

    @Test fun spansAreCappedAt1000() {
        val long = valid.copy(
            interval = IntervalChoice.CUSTOM, customInterval = SpanInput("1001", SpanUnit.DAYS),
            term = SpanInput("1001"), notice = SpanInput("1001"), renewal = SpanInput("1001"),
            start = LocalDate.of(2025, 1, 15),
        )
        val problems = long.validate()
        for (field in listOf(Field.INTERVAL, Field.TERM, Field.NOTICE, Field.RENEWAL)) {
            assertEquals(field.name, Problem.TOO_LARGE, problems[field])
        }
        val longest = long.copy(
            customInterval = SpanInput("1000", SpanUnit.DAYS), term = SpanInput("1000"), notice = SpanInput("1000"), renewal = SpanInput("1000"),
        )
        assertTrue(longest.validate().isEmpty())
    }

    @Test fun badPrice() = assertEquals(Problem.AMOUNT, valid.copy(price = "abc").validate()[Field.PRICE])

    @Test fun trialThatEndsNeedsNoPriceAndNoCharge() {
        val trial = EditForm(name = "Disney+", trialEnd = LocalDate.of(2026, 12, 28), trialOutcome = TrialOutcome.ENDS)
        assertTrue(trial.validate().isEmpty())
    }

    @Test fun trialThatTurnsPaidNeedsAPriceButNoCharge() {
        val trial = EditForm(name = "Disney+", trialEnd = LocalDate.of(2026, 12, 28), trialOutcome = TrialOutcome.PAID)
        assertEquals(setOf(Field.PRICE), trial.validate().keys)
    }

    @Test fun termNeedsStartDate() {
        val problems = valid.copy(term = SpanInput("24", SpanUnit.MONTHS)).validate()
        assertEquals(mapOf(Field.START to Problem.START_FOR_TERM), problems)
    }

    @Test fun termNeedsRenewalPeriod() {
        val problems = valid.copy(term = SpanInput("24"), start = today, renewal = SpanInput("")).validate()
        assertEquals(mapOf(Field.RENEWAL to Problem.REQUIRED), problems)
    }

    @Test fun termAndCustomIntervalMustBePositive() {
        val problems = valid.copy(
            term = SpanInput("0"),
            start = today,
            interval = IntervalChoice.CUSTOM,
            customInterval = SpanInput("0", SpanUnit.DAYS),
        ).validate()
        assertEquals(Problem.POSITIVE, problems[Field.TERM])
        assertEquals(Problem.POSITIVE, problems[Field.INTERVAL])
    }

    @Test fun noticePeriodOfZeroIsAllowed() = assertTrue(valid.copy(notice = SpanInput("0", SpanUnit.DAYS)).validate().isEmpty())

    @Test fun shareChecks() {
        assertEquals(Problem.REQUIRED, valid.copy(shareMode = ShareMode.AMOUNT).validate()[Field.SHARE_AMOUNT])
        assertEquals(Problem.AMOUNT, valid.copy(shareMode = ShareMode.AMOUNT, shareAmount = "x").validate()[Field.SHARE_AMOUNT])
        assertEquals(Problem.POSITIVE, valid.copy(shareMode = ShareMode.SPLIT, sharePeople = "0").validate()[Field.SHARE_PEOPLE])
        assertTrue(valid.copy(shareMode = ShareMode.SPLIT, sharePeople = "3").validate().isEmpty())
    }

    @Test fun reminderDaysOnlyCheckedWhenOn() {
        assertEquals(Problem.REQUIRED, valid.copy(cancelReminder = ReminderInput(true, "")).validate()[Field.CANCEL_DAYS])
        assertTrue(valid.copy(cancelReminder = ReminderInput(false, "")).validate().isEmpty())
    }

    // --- new Sub ---

    @Test fun newFormHasSpecDefaults() {
        val form = EditForm.new()
        assertEquals(SpanInput("1", SpanUnit.MONTHS), form.renewal)
        assertEquals(ReminderInput(true, "7"), form.cancelReminder)
        assertEquals(ReminderInput(false, "2"), form.chargeReminder)
        assertEquals(ReminderInput(true, "2"), form.trialReminder)
    }

    @Test fun templatePrefillsNameCategoryAndInterval() {
        val form = EditForm.new("Netflix", 3, Span(1, SpanUnit.YEARS))
        assertEquals("Netflix", form.name)
        assertEquals(3L, form.categoryId)
        assertEquals(IntervalChoice.YEARLY, form.interval)
        assertEquals(IntervalChoice.CUSTOM, EditForm.new(interval = Span(2, SpanUnit.WEEKS)).interval)
        assertEquals(SpanInput("2", SpanUnit.WEEKS), EditForm.new(interval = Span(2, SpanUnit.WEEKS)).customInterval)
    }

    @Test fun newSubFromForm() {
        val result = valid.copy(
            shareMode = ShareMode.SPLIT,
            sharePeople = "3",
            start = LocalDate.of(2025, 1, 15),
            term = SpanInput("24", SpanUnit.MONTHS),
            notice = SpanInput("1", SpanUnit.MONTHS),
            customerNumber = " 4711 ",
        ).toSub(null, today, defaultCategoryId = 12)
        val sub = result.sub
        assertNull(result.newPrice)
        assertEquals(0L, sub.id)
        assertEquals("Netflix", sub.name)
        assertEquals(5L, sub.categoryId)
        assertEquals(month, sub.interval)
        assertEquals(LocalDate.of(2026, 12, 23), sub.chargeAnchor)
        assertEquals(listOf(PricePoint(amount("13.99"), LocalDate.of(2026, 12, 23))), sub.prices)
        assertEquals(Share.SplitBy(3), sub.share)
        assertEquals(Span(24, SpanUnit.MONTHS), sub.term)
        assertEquals(month, sub.noticePeriod)
        assertEquals(month, sub.renewalPeriod)
        assertEquals("4711", sub.customerNumber)
        assertNull(sub.paymentMethod)
        assertEquals(ReminderDefaults.cancel, sub.cancelReminder)
        assertNull(sub.trialOutcome)
    }

    @Test fun trialThatEndsIsSavedWithPriceZeroAndNoCharge() {
        val sub = EditForm(name = "Disney+", trialEnd = LocalDate.of(2026, 12, 28), trialOutcome = TrialOutcome.ENDS)
            .toSub(null, today, defaultCategoryId = 12).sub
        assertNull(sub.chargeAnchor)
        assertEquals(0, BigDecimal.ZERO.compareTo(sub.prices.single().amount))
        assertEquals(TrialOutcome.ENDS, sub.trialOutcome)
        assertEquals(12L, sub.categoryId)
    }

    // --- existing Sub ---

    private val existing = Sub(
        id = 7,
        name = "Handy",
        categoryId = 6,
        interval = month,
        chargeAnchor = LocalDate.of(2026, 1, 31),
        prices = listOf(PricePoint(amount("29.99"), LocalDate.of(2026, 1, 31))),
        cancelledOn = LocalDate.of(2026, 12, 1),
        endsOn = LocalDate.of(2027, 2, 14),
    )

    @Test fun existingSubFillsTheForm() {
        val form = EditForm.of(existing, today) { it.toPlainString().replace('.', ',') }
        assertEquals("29,99", form.price)
        assertEquals(LocalDate.of(2026, 12, 31), form.nextCharge)
        assertEquals(IntervalChoice.MONTHLY, form.interval)
        assertTrue(form.validate().isEmpty())
    }

    @Test fun unchangedDateKeepsTheAnchorSoMonthEndsDoNotDrift() {
        val form = EditForm.of(existing, today) { it.toPlainString() }
        val result = form.copy(name = "Handy neu").toSub(existing, today, 12)
        assertEquals(LocalDate.of(2026, 1, 31), result.sub.chargeAnchor)
        assertEquals("Handy neu", result.sub.name)
        assertNull(result.newPrice)
        // Cancellation and prices stay as they were.
        assertEquals(existing.prices, result.sub.prices)
        assertEquals(existing.endsOn, result.sub.endsOn)
        assertEquals(7L, result.sub.id)
    }

    @Test fun changedDateBecomesTheNewAnchor() {
        val form = EditForm.of(existing, today) { it.toPlainString() }.copy(nextCharge = LocalDate.of(2027, 1, 5))
        assertEquals(LocalDate.of(2027, 1, 5), form.toSub(existing, today, 12).sub.chargeAnchor)
    }

    @Test fun changedPriceIsReportedAsNewPriceAndOldPricesStay() {
        val form = EditForm.of(existing, today) { it.toPlainString() }.copy(price = "34,99")
        val result = form.toSub(existing, today, 12)
        assertEquals(amount("34.99"), result.newPrice)
        assertEquals(existing.prices, result.sub.prices)
    }

    @Test fun samePriceWrittenDifferentlyIsNoChange() {
        val form = EditForm.of(existing, today) { it.toPlainString() }.copy(price = "29,990")
        assertNull(form.toSub(existing, today, 12).newPrice)
    }

    @Test fun formShowsThePlannedPriceOfTheNextCharge() {
        val planned = existing.copy(
            prices = existing.prices + PricePoint(amount("34.99"), LocalDate.of(2026, 12, 31)),
        )
        val form = EditForm.of(planned, today) { it.toPlainString() }
        assertEquals("34.99", form.price)
        assertNull(form.toSub(planned, today, 12).newPrice)
    }

    @Test fun changingOnlyTheIntervalKeepsTheDayOfMonth() {
        // Charged on the 31st; next Charge shown as 31.12.2026. Switch to quarterly, date untouched.
        val form = EditForm.of(existing, today) { it.toPlainString() }.copy(interval = IntervalChoice.QUARTERLY)
        val sub = form.toSub(existing, today, 12).sub
        assertEquals(Span(3, SpanUnit.MONTHS), sub.interval)
        val anchor = checkNotNull(sub.chargeAnchor)
        assertEquals(LocalDate.of(2026, 12, 31), nextCharge(anchor, sub.interval, today))
        // The schedule keeps the 31st where the month has one, not the 28th of February.
        assertEquals(LocalDate.of(2027, 3, 31), nextCharge(anchor, sub.interval, LocalDate.of(2027, 1, 1)))
    }

    @Test fun changingOnlyTheIntervalWhenTheShownDateWasClampedKeepsTheDayOfMonth() {
        // On 01.02.2027 the next Charge of a Sub charged on the 31st is 28.02.2027 (clamped).
        val feb = LocalDate.of(2027, 2, 1)
        val form = EditForm.of(existing, feb) { it.toPlainString() }.copy(interval = IntervalChoice.QUARTERLY)
        assertEquals(LocalDate.of(2027, 2, 28), form.nextCharge)
        val sub = form.toSub(existing, feb, 12).sub
        val anchor = checkNotNull(sub.chargeAnchor)
        assertEquals(LocalDate.of(2027, 2, 28), nextCharge(anchor, sub.interval, feb))
        assertEquals(LocalDate.of(2027, 5, 31), nextCharge(anchor, sub.interval, LocalDate.of(2027, 3, 1)))
    }

    @Test fun intervalChoiceOfSpan() {
        assertEquals(IntervalChoice.QUARTERLY, IntervalChoice.of(Span(3, SpanUnit.MONTHS)))
        assertEquals(IntervalChoice.YEARLY, IntervalChoice.of(Span(12, SpanUnit.MONTHS)))
        assertEquals(IntervalChoice.WEEKLY, IntervalChoice.of(Span(1, SpanUnit.WEEKS)))
        assertEquals(IntervalChoice.CUSTOM, IntervalChoice.of(Span(10, SpanUnit.DAYS)))
    }

    // --- Next charge worked out from the Start date ---

    private val started = valid.copy(nextCharge = null, start = LocalDate.of(2025, 1, 31))

    @Test fun startDateReplacesTheNextCharge() {
        assertTrue(started.validate().isEmpty())
        assertEquals(LocalDate.of(2026, 12, 31), started.computedNextCharge(today))
        val sub = started.toSub(null, today, 12).sub
        assertEquals(LocalDate.of(2025, 1, 31), sub.chargeAnchor)
        assertEquals(LocalDate.of(2025, 1, 31), sub.prices.single().validFrom)
    }

    @Test fun computedChargeFollowsTheBillingIntervalNotTheTerm() {
        val contract = started.copy(term = SpanInput("24"), interval = IntervalChoice.QUARTERLY)
        assertEquals(LocalDate.of(2027, 1, 31), contract.computedNextCharge(today))
    }

    @Test fun futureStartIsTheFirstCharge() {
        val start = LocalDate.of(2027, 2, 10)
        assertEquals(start, started.copy(start = start).computedNextCharge(today))
    }

    @Test fun enteredNextChargeWinsOverTheStartDate() {
        val form = valid.copy(start = LocalDate.of(2025, 1, 31))
        assertNull(form.computedNextCharge(today))
        assertEquals(LocalDate.of(2026, 12, 23), form.toSub(null, today, 12).sub.chargeAnchor)
    }

    @Test fun nothingIsComputedWithoutStartOrWithABrokenInterval() {
        assertNull(started.copy(start = null).computedNextCharge(today))
        assertNull(started.copy(interval = IntervalChoice.CUSTOM, customInterval = SpanInput("")).computedNextCharge(today))
    }

    @Test fun trialThatTurnsPaidIsFirstChargedOnTheDayAfterItEnds() {
        val trial = started.copy(trialEnd = LocalDate.of(2026, 12, 28), trialOutcome = TrialOutcome.PAID)
        assertEquals(LocalDate.of(2026, 12, 29), trial.computedNextCharge(today))
        assertEquals(LocalDate.of(2026, 12, 29), trial.toSub(null, today, 12).sub.chargeAnchor)
    }

    @Test fun trialThatEndsHasNoComputedCharge() {
        val trial = started.copy(trialEnd = LocalDate.of(2026, 12, 28), trialOutcome = TrialOutcome.ENDS)
        assertNull(trial.computedNextCharge(today))
        assertNull(trial.toSub(null, today, 12).sub.chargeAnchor)
    }

    @Test fun computedChargeStaysComputedWhenEditedAndFollowsACorrectedStart() {
        val saved = started.toSub(null, today, 12).sub.copy(id = 7)
        val form = EditForm.of(saved, today) { it.toPlainString() }
        assertNull(form.nextCharge)
        assertEquals(LocalDate.of(2026, 12, 31), form.computedNextCharge(today))
        assertEquals(saved, form.toSub(saved, today, 12).sub)
        val corrected = form.copy(start = LocalDate.of(2025, 1, 15))
        assertEquals(LocalDate.of(2025, 1, 15), corrected.toSub(saved, today, 12).sub.chargeAnchor)
    }

    // --- 8a review fixes ---

    @Test fun untouchedTwelveMonthSubKeepsItsIntervalAndAnchor() {
        val yearly = existing.copy(interval = Span(12, SpanUnit.MONTHS), chargeAnchor = LocalDate.of(2026, 1, 31), cancelledOn = null, endsOn = null)
        val form = EditForm.of(yearly, today) { it.toPlainString() }
        assertEquals(IntervalChoice.YEARLY, form.interval)
        val sub = form.toSub(yearly, today, 12).sub
        assertEquals(Span(12, SpanUnit.MONTHS), sub.interval)
        assertEquals(LocalDate.of(2026, 1, 31), sub.chargeAnchor)
    }

    @Test fun yearlyChosenForAMonthlySubIsSavedAsOneYear() {
        val form = EditForm.of(existing, today) { it.toPlainString() }.copy(interval = IntervalChoice.YEARLY)
        assertEquals(Span(1, SpanUnit.YEARS), form.toSub(existing, today, 12).sub.interval)
    }

    @Test fun sameLengthTreatsTwelveMonthsAsOneYear() {
        assertTrue(sameLength(Span(12, SpanUnit.MONTHS), Span(1, SpanUnit.YEARS)))
        assertTrue(sameLength(Span(2, SpanUnit.WEEKS), Span(2, SpanUnit.WEEKS)))
        assertTrue(!sameLength(Span(14, SpanUnit.DAYS), Span(1, SpanUnit.MONTHS)))
    }

    @Test fun existingSubWithoutTermShowsTheDefaultRenewalAndTakesATerm() {
        val noTerm = existing.copy(cancelledOn = null, endsOn = null)
        val form = EditForm.of(noTerm, today) { it.toPlainString() }
        assertEquals(SpanInput("1", SpanUnit.MONTHS), form.renewal)
        val withTerm = form.copy(term = SpanInput("24", SpanUnit.MONTHS), start = LocalDate.of(2025, 1, 15))
        assertTrue(withTerm.validate().isEmpty())
        assertEquals(month, withTerm.toSub(noTerm, today, 12).sub.renewalPeriod)
    }

    @Test fun existingSubWithRenewalOfZeroFallsBackToOneMonth() {
        val broken = existing.copy(renewalPeriod = Span(0, SpanUnit.MONTHS), cancelledOn = null, endsOn = null)
        assertEquals(SpanInput("1", SpanUnit.MONTHS), EditForm.of(broken, today) { it.toPlainString() }.renewal)
    }
}
