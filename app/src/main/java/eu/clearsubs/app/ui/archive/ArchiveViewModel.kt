package eu.clearsubs.app.ui.archive

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.reminders.Reminders
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ArchiveState(
    val loaded: Boolean = false,
    val rows: List<ArchiveRow> = emptyList(),
    /** Null while the currency follows the language; resolve with [eu.clearsubs.app.ui.currencyFor]. */
    val currencyCode: String? = null,
)

class ArchiveViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SubsRepository(SubsDb.shared(application))
    private val settings = Settings(application)

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    val state: StateFlow<ArchiveState> = combine(repository.subs, settings.chosenCurrencyCode) { subs, currency ->
        ArchiveState(loaded = true, rows = archiveRows(subs), currencyCode = currency)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArchiveState())

    fun restore(id: Long) = change {
        val sub = checkNotNull(repository.sub(id))
        repository.save(restored(sub, LocalDate.now()))
    }

    fun delete(id: Long) = change { repository.delete(id) }

    fun failureShown() {
        _failed.value = false
    }

    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { Reminders.onSubsChanged(getApplication()) }
                .onFailure { _failed.value = true }
        }
    }
}
