package eu.clearsubs.app.ui.settings

import android.app.Application
import android.app.backup.BackupManager
import android.content.res.Resources
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.R
import eu.clearsubs.app.core.DecodeResult
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.decodeExport
import eu.clearsubs.app.data.Backup
import eu.clearsubs.app.data.ImportResult
import eu.clearsubs.app.data.RoomBackupSink
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.data.safetyCopy
import eu.clearsubs.app.reminders.Reminders
import eu.clearsubs.app.ui.categoryNameRes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Currency
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsState(
    val loaded: Boolean = false,
    /** Null while the currency follows the language; resolve with [eu.clearsubs.app.ui.currencyFor]. */
    val currencyCode: String? = null,
    val reminderTime: LocalTime = LocalTime.of(9, 0),
    val backupEnabled: Boolean = false,
    val useAbo: Boolean = false,
)

/** A file the user picked for import, checked but not imported yet. */
data class PendingImport(val text: String, val subCount: Int)

/** Results of export and import, shown once. */
sealed interface FileMessage {
    data object Exported : FileMessage
    data object ExportFailed : FileMessage
    data class Imported(val subCount: Int) : FileMessage
    data object Unreadable : FileMessage
    data class TooNew(val version: Int) : FileMessage
    data object NotABackup : FileMessage
}

/** "3 months" / "3 Monate" for the CSV, with the plural form the language needs. */
private fun intervalText(res: Resources, span: Span): String {
    val unit = when (span.unit) {
        SpanUnit.DAYS -> R.plurals.unit_days
        SpanUnit.WEEKS -> R.plurals.unit_weeks
        SpanUnit.MONTHS -> R.plurals.unit_months
        SpanUnit.YEARS -> R.plurals.unit_years
    }
    return res.getString(R.string.term_summary, span.amount.toString(), res.getQuantityString(unit, span.amount))
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SubsDb.shared(application)
    private val repository = SubsRepository(db)
    private val settings = Settings(application)
    private val safetyCopy = safetyCopy(application)
    private val backup = Backup(application.contentResolver, repository, settings, RoomBackupSink(db, settings), safetyCopy)

    val state: StateFlow<SettingsState> = combine(
        settings.chosenCurrencyCode,
        settings.reminderTime,
        settings.backupEnabled,
        settings.useAbo,
    ) { currency, time, backupOn, abo -> SettingsState(true, currency, time, backupOn, abo) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())

    private val _currencies = MutableStateFlow<List<CurrencyOption>>(emptyList())
    val currencies: StateFlow<List<CurrencyOption>> = _currencies.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _pendingImport = MutableStateFlow<PendingImport?>(null)
    val pendingImport: StateFlow<PendingImport?> = _pendingImport.asStateFlow()

    private val _message = MutableStateFlow<FileMessage?>(null)
    val message: StateFlow<FileMessage?> = _message.asStateFlow()

    private val _previousSavedAt = MutableStateFlow<Instant?>(null)
    /** When the data from before the last import was kept; null if there is none. */
    val previousSavedAt: StateFlow<Instant?> = _previousSavedAt.asStateFlow()

    init {
        refreshPrevious()
    }

    private val app get() = getApplication<Application>()
    private val locale get() = app.resources.configuration.locales[0]

    /** Builds the currency list on first use; it depends on the language, so it is made in the background. */
    fun loadCurrencies(selected: String) {
        val locale = locale
        viewModelScope.launch {
            _currencies.value = withContext(Dispatchers.Default) {
                val now = Date()
                currencyOptions(
                    codes = Currency.getAvailableCurrencies().map { it.currencyCode },
                    selected = selected,
                    locale = locale,
                    isInUse = { code -> isMoneyCode(code) && runCatching { android.icu.util.Currency.isAvailable(code, now, now) }.getOrDefault(false) },
                    nameOf = { currencyName(it, locale) },
                )
            }
        }
    }

    fun setCurrency(code: String) {
        viewModelScope.launch { settings.setCurrencyCode(code) }
    }

    fun setReminderTime(time: LocalTime) {
        viewModelScope.launch {
            settings.setReminderTime(time)
            Reminders.onTimeChanged(app)
        }
    }

    fun setBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setBackupEnabled(enabled)
            BackupManager(app).dataChanged()
        }
    }

    fun setUseAbo(on: Boolean) {
        viewModelScope.launch { settings.setUseAbo(on) }
    }

    fun exportJson(uri: Uri) = file { backup.exportJson(uri) }

    fun exportCsv(uri: Uri) = file {
        val res = app.resources
        val header = res.getStringArray(R.array.csv_header).toList()
        backup.exportCsv(uri, LocalDate.now(), locale, header, { span -> intervalText(res, span) }) { category ->
            category.key?.let(::categoryNameRes)?.let(app::getString)
                ?: category.name
                ?: app.getString(R.string.category_other)
        }
    }

    /** Reads the picked file without changing anything, then asks before replacing (spec). */
    fun pickedImport(uri: Uri) = offer { backup.read(uri) }

    /** The same question as for a picked file, for the data kept before the last import. */
    fun restorePrevious() = offer { withContext(Dispatchers.IO) { checkNotNull(safetyCopy.read()) } }

    private fun offer(read: suspend () -> String) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val result = runCatching { read().let { it to decodeExport(it) } }
            _busy.value = false
            result.onSuccess { (text, decoded) ->
                when (decoded) {
                    is DecodeResult.Ok -> _pendingImport.value = PendingImport(text, decoded.file.subs.size)
                    is DecodeResult.UnsupportedVersion -> _message.value = FileMessage.TooNew(decoded.found)
                    is DecodeResult.Malformed -> _message.value = FileMessage.NotABackup
                }
            }.onFailure { _message.value = FileMessage.Unreadable }
        }
    }

    fun confirmImport() {
        val pending = _pendingImport.value ?: return
        _pendingImport.value = null
        _busy.value = true
        viewModelScope.launch {
            val result = runCatching { backup.importText(pending.text) }
            refreshPrevious()
            _busy.value = false
            _message.value = result.fold(
                onSuccess = { imported ->
                    when (imported) {
                        is ImportResult.Imported -> {
                            Reminders.onTimeChanged(app)
                            Reminders.onSubsChanged(app)
                            FileMessage.Imported(imported.subCount)
                        }
                        is ImportResult.UnsupportedVersion -> FileMessage.TooNew(imported.found)
                        is ImportResult.Malformed -> FileMessage.NotABackup
                    }
                },
                onFailure = { FileMessage.Unreadable },
            )
        }
    }

    fun cancelImport() {
        _pendingImport.value = null
    }

    fun messageShown() {
        _message.update { null }
    }

    private fun refreshPrevious() {
        viewModelScope.launch { _previousSavedAt.value = withContext(Dispatchers.IO) { safetyCopy.savedAt() } }
    }

    private fun file(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = runCatching { block() }.isSuccess
            _busy.value = false
            _message.value = if (ok) FileMessage.Exported else FileMessage.ExportFailed
        }
    }
}
