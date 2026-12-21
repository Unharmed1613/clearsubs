package eu.clearsubs.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import eu.clearsubs.app.core.ExportSettings
import java.time.LocalDate
import java.time.LocalTime
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

/** A damaged settings file is replaced by the defaults instead of breaking every read. */
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** ISO 4217 code of the phone's currency for [locale], or "EUR" if it has none. */
fun defaultCurrencyCode(locale: Locale = Locale.getDefault()): String =
    try {
        Currency.getInstance(locale).currencyCode
    } catch (_: Exception) {
        "EUR"
    }

/** App settings in DataStore. */
class Settings(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsStore)

    /** Currency code; changing it only changes the symbol, nothing is converted. */
    val currencyCode: Flow<String> = store.data.map { it[CURRENCY] ?: defaultCurrencyCode() }

    /**
     * The currency the user chose, or null while it follows the language. Screens resolve null with
     * their current locale, so they follow a language change at once (the flow does not re-emit).
     */
    val chosenCurrencyCode: Flow<String?> = store.data.map { it[CURRENCY] }

    /** Time of day for reminders; 09:00 by default. */
    val reminderTime: Flow<LocalTime> = store.data.map {
        LocalTime.of(it[REMINDER_HOUR] ?: 9, it[REMINDER_MINUTE] ?: 0)
    }

    /** Android backup (Google); off by default (ADR 0003). */
    val backupEnabled: Flow<Boolean> = store.data.map { it[BACKUP] ?: false }

    /** German UI only: say "Abo" instead of "Sub"; off by default. */
    val useAbo: Flow<Boolean> = store.data.map { it[USE_ABO] ?: false }

    /** True once the notification permission was asked. */
    val notificationPermissionAsked: Flow<Boolean> = store.data.map { it[PERMISSION_ASKED] ?: false }

    /** Keys (DueReminder.keyText) of Reminders already shown, so each comes only once. */
    val sentReminderKeys: Flow<Set<String>> = store.data.map { it[SENT_REMINDERS] ?: emptySet() }

    /** Day the daily Reminder check last ran; null before the first one. */
    val lastReminderCheck: Flow<LocalDate?> = store.data.map { prefs -> prefs[LAST_CHECK]?.let { LocalDate.parse(it) } }

    suspend fun setCurrencyCode(code: String) { store.edit { it[CURRENCY] = code } }

    suspend fun setReminderTime(time: LocalTime) {
        store.edit {
            it[REMINDER_HOUR] = time.hour
            it[REMINDER_MINUTE] = time.minute
        }
    }

    suspend fun setBackupEnabled(enabled: Boolean) { store.edit { it[BACKUP] = enabled } }

    suspend fun setUseAbo(on: Boolean) { store.edit { it[USE_ABO] = on } }

    /**
     * Takes over the settings of an imported file in one write: currency, reminder time and wording.
     * The Android backup switch stays as chosen on this device (ADR 0003: only the user turns it on
     * here). The sent Reminders are forgotten, since the imported Sub ids name other Subs.
     */
    suspend fun applyImported(imported: ExportSettings) {
        val time = LocalTime.parse(imported.reminderTime)
        store.edit {
            it[CURRENCY] = imported.currency
            it[REMINDER_HOUR] = time.hour
            it[REMINDER_MINUTE] = time.minute
            it[USE_ABO] = imported.useAbo
            it.remove(SENT_REMINDERS)
        }
    }

    suspend fun setNotificationPermissionAsked(asked: Boolean) { store.edit { it[PERMISSION_ASKED] = asked } }

    suspend fun setSentReminderKeys(keys: Set<String>) { store.edit { it[SENT_REMINDERS] = keys } }

    suspend fun setLastReminderCheck(day: LocalDate) { store.edit { it[LAST_CHECK] = day.toString() } }

    /** Blocking read for callers that cannot suspend, such as the BackupAgent. */
    fun backupEnabledBlocking(): Boolean = runBlocking { backupEnabled.first() }

    private companion object {
        val CURRENCY = stringPreferencesKey("currency")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val BACKUP = booleanPreferencesKey("backup_enabled")
        val USE_ABO = booleanPreferencesKey("use_abo")
        val PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
        val SENT_REMINDERS = stringSetPreferencesKey("sent_reminder_keys")
        val LAST_CHECK = stringPreferencesKey("last_reminder_check")
    }
}
