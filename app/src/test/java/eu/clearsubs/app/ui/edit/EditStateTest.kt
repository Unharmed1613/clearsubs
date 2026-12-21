package eu.clearsubs.app.ui.edit

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditStateTest {
    private val loaded = EditForm(name = "Netflix", price = "13,99", nextCharge = LocalDate.of(2026, 12, 23), categoryId = 5)

    @Test fun nothingTypedIsNoChange() {
        assertFalse(EditState().hasUnsavedChanges)
        assertFalse(EditState(form = loaded, initialForm = loaded).hasUnsavedChanges)
    }

    @Test fun anEditIsAChange() {
        assertTrue(EditState(form = loaded.copy(price = "14,99"), initialForm = loaded).hasUnsavedChanges)
    }

    @Test fun typingBackTheOldValueIsNoChange() {
        val edited = loaded.copy(name = "Netflix 2").copy(name = "Netflix")
        assertFalse(EditState(form = edited, initialForm = loaded).hasUnsavedChanges)
    }

    @Test fun afterSavingNothingIsLost() {
        assertFalse(EditState(form = loaded.copy(price = "14,99"), initialForm = loaded, outcome = SaveOutcome(false)).hasUnsavedChanges)
    }
}
