package eu.clearsubs.app.ui.edit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.StandardCategories
import eu.clearsubs.app.data.Sub
import eu.clearsubs.app.data.defaultCurrencyCode
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.reminders.NotificationPermission
import eu.clearsubs.app.reminders.Reminders
import eu.clearsubs.app.ui.MoneyFormat
import eu.clearsubs.app.ui.Route
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the form screen shows besides the categories. */
data class EditState(
    /** Null while an existing Sub is still loading. */
    val form: EditForm? = null,
    /** The form as loaded, to tell whether anything was changed. */
    val initialForm: EditForm? = null,
    val errors: Map<Field, Problem> = emptyMap(),
    /** Errors are shown only after the first try to save. */
    val showErrors: Boolean = false,
    /** Null while the currency follows the language; resolve with [eu.clearsubs.app.ui.currencyFor]. */
    val currencyCode: String? = null,
    val saving: Boolean = false,
    val outcome: SaveOutcome? = null,
    val saveFailed: Boolean = false,
    /** The Sub to edit no longer exists (deleted meanwhile). */
    val missing: Boolean = false,
) {
    /** True if leaving now would lose typed input: the form differs from how it was loaded and was not saved. */
    val hasUnsavedChanges: Boolean get() = outcome == null && form != null && form != initialForm
}

/** After saving: [askPermission] = explain and request the notification permission first. */
data class SaveOutcome(val askPermission: Boolean)

class EditViewModel(application: Application, private val route: Route.Edit) : AndroidViewModel(application) {
    private val repository = SubsRepository(SubsDb.shared(application))
    private val settings = Settings(application)
    private var original: Sub? = null

    private val _state = MutableStateFlow(EditState())
    val state: StateFlow<EditState> = _state.asStateFlow()

    val categories: StateFlow<List<Category>> =
        repository.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            val currency = settings.chosenCurrencyCode.first()
            val locale = getApplication<Application>().resources.configuration.locales[0]
            val money = MoneyFormat(currency ?: defaultCurrencyCode(locale), locale)
            val form = if (route.isNew) {
                val all = repository.categories.first()
                val categoryId = (all.firstOrNull { it.key == route.categoryKey } ?: all.firstOrNull { it.key == StandardCategories.OTHER })?.id
                EditForm.new(route.name.orEmpty(), categoryId, route.interval())
            } else {
                val sub = repository.sub(route.subId)
                original = sub
                sub?.let { EditForm.of(it, LocalDate.now(), money::plain) }
            }
            _state.update { it.copy(form = form, initialForm = form, currencyCode = currency, missing = form == null) }
        }
    }

    fun update(change: (EditForm) -> EditForm) {
        _state.update { s ->
            val form = s.form?.let(change) ?: return@update s
            s.copy(form = form, errors = if (s.showErrors) form.validate() else s.errors)
        }
    }

    fun save() {
        val s = _state.value
        val form = s.form ?: return
        if (s.saving) return
        val errors = form.validate()
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors, showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = runCatching {
                val today = LocalDate.now()
                val defaultCategory = repository.categories.first().first { it.key == StandardCategories.OTHER }.id
                val edit = form.toSub(original, today, defaultCategory)
                val id = repository.save(edit.sub)
                edit.newPrice?.let { repository.changePrice(id, it, today) }
                edit.sub
            }
            result.onSuccess { sub ->
                Reminders.onSubsChanged(app)
                val ask = sub.hasReminder() &&
                    NotificationPermission.name != null &&
                    !NotificationPermission.isGranted(app) &&
                    !settings.notificationPermissionAsked.first()
                // Remember the question before the screen can leave, so the write is never cancelled
                // with this ViewModel; the explanation is shown only once either way.
                if (ask) runCatching { settings.setNotificationPermissionAsked(true) }
                // Stay in "saving" until the screen leaves, so a second tap cannot insert the Sub twice.
                _state.update { it.copy(outcome = SaveOutcome(ask)) }
            }.onFailure {
                _state.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }
}
