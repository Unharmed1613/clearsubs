package eu.clearsubs.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import eu.clearsubs.app.core.ExportSettings
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Preferences in memory; the file-backed store needs Android to move files. */
private class MemoryStore : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        transform(data.value).also { data.value = it }
}

class SettingsImportTest {
    private fun settings() = Settings(MemoryStore())

    @Test fun `import replaces currency, reminder time and wording but keeps this device's backup choice`() = runBlocking {
        val settings = settings()
        settings.setBackupEnabled(false)
        settings.applyImported(ExportSettings("CHF", "07:30", backupEnabled = true, useAbo = true))
        assertEquals("CHF", settings.currencyCode.first())
        assertEquals(LocalTime.of(7, 30), settings.reminderTime.first())
        assertTrue(settings.useAbo.first())
        assertFalse("the backup switch stays as set on this device", settings.backupEnabled.first())
    }

    @Test fun `import forgets which Reminders were sent, since the Sub ids now mean other Subs`() = runBlocking {
        val settings = settings()
        settings.setSentReminderKeys(setOf("1|CANCEL|2026-12-28"))
        settings.applyImported(ExportSettings("EUR", "09:00", backupEnabled = false))
        assertEquals(emptySet<String>(), settings.sentReminderKeys.first())
        assertFalse(settings.useAbo.first())
    }
}
