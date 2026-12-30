package eu.clearsubs.app.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.cloud.CloudBackup
import eu.clearsubs.app.cloud.CloudHint
import eu.clearsubs.app.cloud.hintFor
import eu.clearsubs.app.core.Totals
import eu.clearsubs.app.core.totals
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.reminders.NotificationPermission
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Everything the home screen shows; [loaded] is false until the database answered. */
data class HomeState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    /** Null while the currency follows the language; resolve with [eu.clearsubs.app.ui.currencyFor]. */
    val currencyCode: String? = null,
    val totals: Totals? = null,
    val cancelSoon: List<CancelSoon> = emptyList(),
    val rows: List<HomeRow> = emptyList(),
    val categories: Map<Long, Category> = emptyMap(),
    /** A Sub has a Reminder switched on, but notifications cannot show. */
    val notificationsBlocked: Boolean = false,
    /** Something about the cloud backup needs the user; [cloudService] is its service. */
    val cloudHint: CloudHint? = null,
    val cloudService: String = "",
) {
    val empty: Boolean get() = loaded && rows.isEmpty()
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SubsRepository(SubsDb.shared(application))
    private val settings = Settings(application)
    private val today = MutableStateFlow(LocalDate.now())
    private val canPost = MutableStateFlow(NotificationPermission.canPost(application))
    private var lastArchiveRun: LocalDate? = null

    /** Read away from the main thread: the connection lies sealed in a file. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val cloudLink = flow { emit(CloudBackup.shared(application)) }
        .flowOn(Dispatchers.IO)
        .flatMapLatest { it.link }

    private val data = combine(
        repository.subs,
        repository.categories,
        settings.chosenCurrencyCode,
        today,
        canPost,
    ) { subs, categories, currency, day, posting ->
        val running = subs.filter { it.archivedAt == null }
        HomeState(
            loaded = true,
            today = day,
            currencyCode = currency,
            // All Subs: one archived this month still adds what it cost this month (not to the average).
            totals = totals(subs.map { it.toSubForTotals() }, day),
            cancelSoon = cancelSoon(running, day),
            rows = homeRows(running, day),
            categories = categories.associateBy { it.id },
            notificationsBlocked = !posting && running.any { it.hasReminder() },
        )
    }

    val state: StateFlow<HomeState> = combine(data, cloudLink) { home, link ->
        home.copy(cloudHint = hintFor(link, Instant.now()), cloudService = link?.service?.title.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    /**
     * Called whenever the screen comes to the front: the day may have changed and notifications may
     * have been switched on or off in the system settings. Ended Subs go to the Archive once a day.
     */
    fun onResume() {
        val now = LocalDate.now()
        today.value = now
        canPost.value = NotificationPermission.canPost(getApplication())
        if (lastArchiveRun != now) {
            lastArchiveRun = now
            viewModelScope.launch { repository.autoArchive(now) }
        }
    }
}
