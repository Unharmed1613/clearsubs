package eu.clearsubs.app.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class DailyAlarmTest {

    private val nine = LocalTime.of(9, 0)
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)

    @Test
    fun `before the set time the alarm comes today`() {
        assertEquals(at(21, 9), nextTriggerAt(at(21, 8, 59), nine))
    }

    @Test
    fun `at or after the set time the alarm comes tomorrow`() {
        assertEquals(at(22, 9), nextTriggerAt(at(21, 9), nine))
        assertEquals(at(22, 9), nextTriggerAt(at(21, 15, 30), nine))
    }

    @Test
    fun `next trigger crosses the end of the year`() {
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), nextTriggerAt(at(31, 10), nine))
    }

    @Test
    fun `catch-up runs once a day, only from the set time on`() {
        val yesterday = LocalDate.of(2026, 12, 20)
        val today = LocalDate.of(2026, 12, 21)
        assertFalse("before the set time the alarm will do it", isCatchUpDue(at(21, 8), nine, yesterday))
        assertTrue("alarm missed, phone was off at 9:00", isCatchUpDue(at(21, 11), nine, yesterday))
        assertTrue("never checked yet", isCatchUpDue(at(21, 9), nine, null))
        assertFalse("today's check already ran", isCatchUpDue(at(21, 15), nine, today))
    }

    @Test
    fun `reminder time reached from the set time on`() {
        assertFalse(isReminderTimeReached(at(21, 8, 59), nine))
        assertTrue(isReminderTimeReached(at(21, 9), nine))
        assertTrue(isReminderTimeReached(at(21, 15), nine))
    }
}
