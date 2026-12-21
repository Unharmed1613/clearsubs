package eu.clearsubs.app.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.Sub
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.reminders.Reminders
import eu.clearsubs.app.ui.archive.restored
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the Sub view shows; [sub] null and [loaded] true = the Sub no longer exists. */
data class DetailState(
    val loaded: Boolean = false,
    val sub: Sub? = null,
    val category: Category? = null,
    /** Null while the currency follows the language; resolve with [eu.clearsubs.app.ui.currencyFor]. */
    val currencyCode: String? = null,
    val today: LocalDate = LocalDate.now(),
)

/** One-off results the screen reacts to. */
enum class DetailEvent { DELETED, FAILED }

class DetailViewModel(application: Application, private val subId: Long) : AndroidViewModel(application) {
    private val repository = SubsRepository(SubsDb.shared(application))
    private val settings = Settings(application)
    private val today = MutableStateFlow(LocalDate.now())

    private val _event = MutableStateFlow<DetailEvent?>(null)
    val event: StateFlow<DetailEvent?> = _event.asStateFlow()

    /** True once the Sub is being deleted, so the view does not flash "no longer exists". */
    private val deleting = MutableStateFlow(false)

    val state: StateFlow<DetailState> = combine(
        repository.subs,
        repository.categories,
        settings.chosenCurrencyCode,
        today,
        deleting,
    ) { subs, categories, currency, day, isDeleting ->
        val sub = subs.firstOrNull { it.id == subId }
        DetailState(
            loaded = !isDeleting || sub != null,
            sub = sub,
            category = sub?.let { s -> categories.firstOrNull { it.id == s.categoryId } },
            currencyCode = currency,
            today = day,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState())

    fun onResume() {
        today.value = LocalDate.now()
    }

    fun eventHandled() {
        _event.value = null
    }

    fun recordCancellation(cancelledOn: LocalDate, endsOn: LocalDate) =
        change { repository.cancel(subId, cancelledOn, endsOn) }

    fun confirmCancellation() = change { repository.confirmCancellation(subId, LocalDate.now()) }

    fun undoCancellation() = change { repository.undoCancellation(subId) }

    fun archive() = change { repository.archive(subId, LocalDate.now()) }

    fun restore() = change {
        val sub = checkNotNull(repository.sub(subId))
        repository.save(restored(sub, LocalDate.now()))
    }

    fun delete() {
        deleting.value = true
        viewModelScope.launch {
            runCatching { repository.delete(subId) }
                .onSuccess {
                    Reminders.onSubsChanged(getApplication())
                    _event.value = DetailEvent.DELETED
                }
                .onFailure {
                    deleting.value = false
                    _event.value = DetailEvent.FAILED
                }
        }
    }

    /** Runs a change of this Sub, then lets the Reminders catch up; a failure shows a message. */
    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { Reminders.onSubsChanged(getApplication()) }
                .onFailure { _event.value = DetailEvent.FAILED }
        }
    }
}
