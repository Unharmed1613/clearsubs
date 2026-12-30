package eu.clearsubs.app.data

import java.io.File
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SafetyCopyTest {
    @get:Rule val folder = TemporaryFolder()

    private val start = Instant.parse("2027-01-15T10:00:00Z")
    private var now = start

    @Test fun `a copy is kept for 30 days`() {
        val file = File(folder.root, "before-import.json")
        val copy = SafetyCopy(file) { now }
        copy.save("old data")

        now = start + Duration.ofDays(30)
        copy.dropIfOld()
        assertEquals("old data", copy.read())
        assertEquals(start, copy.savedAt())

        now = start + Duration.ofDays(31)
        copy.dropIfOld()
        assertNull(copy.read())
        assertNull(copy.savedAt())
        assertFalse(file.exists())
    }

    @Test fun `a second copy replaces the first`() {
        val copy = SafetyCopy(File(folder.root, "before-import.json")) { now }
        copy.save("first")
        copy.save("second")
        assertEquals("second", copy.read())
    }
}
