package eu.clearsubs.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import eu.clearsubs.app.core.dueReminders
import eu.clearsubs.app.core.parseReminderKey
import eu.clearsubs.app.core.sentKeysToKeep
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Entry points of the Reminders. The UI calls [onAppStart] when the app starts and
 * [onTimeChanged] after the reminder time was saved; the receivers call the rest.
 */
object Reminders {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** One check at a time, so the alarm and a catch-up never post the same Reminder twice. */
    private val mutex = Mutex()

    /** Sets the daily alarm and makes up for a check missed today (phone off, app force-stopped). */
    fun onAppStart(context: Context) {
        scope.launch { rescheduleAndCatchUp(context.applicationContext) }
    }

    /** Call after [Settings.setReminderTime] has returned: moves the alarm to the new time. */
    fun onTimeChanged(context: Context) {
        scope.launch { rescheduleAndCatchUp(context.applicationContext) }
    }

    internal fun runAsync(pending: BroadcastReceiver.PendingResult, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }

    /** The alarm fired: next alarm first, so a failing check never breaks the chain. */
    internal suspend fun onAlarm(context: Context) = mutex.withLock {
        val settings = Settings(context)
        DailyAlarm.schedule(context, settings.reminderTime.first())
        check(context, settings, LocalDate.now())
    }

    internal suspend fun rescheduleAndCatchUp(context: Context) = mutex.withLock {
        val settings = Settings(context)
        val time = settings.reminderTime.first()
        val now = LocalDateTime.now()
        Notifier.createChannel(context)
        DailyAlarm.schedule(context, time, now)
        if (isCatchUpDue(now, time, settings.lastReminderCheck.first())) check(context, settings, now.toLocalDate())
    }

    /**
     * Archives ended Subs, posts every due Reminder not sent yet and remembers those posted.
     * A Reminder that could not be posted (no permission) is not remembered, so it still comes
     * at a later check once notifications are allowed, as long as its event is not past.
     */
    private suspend fun check(context: Context, settings: Settings, today: LocalDate) {
        Notifier.createChannel(context)
        val repository = SubsRepository(SubsDb.shared(context))
        repository.autoArchive(today)
        val subs = repository.allSubs()
        val byId = subs.associateBy { it.id }
        val plans = subs.map { it.toSubForReminders() }
        val sent = settings.sentReminderKeys.first().mapNotNullTo(mutableSetOf(), ::parseReminderKey)
        val notifier = Notifier(context, settings.currencyCode.first())
        val posted = dueReminders(plans, today, sent).filter { notifier.post(it, byId.getValue(it.subId), today) }
        settings.setSentReminderKeys(sentKeysToKeep(plans, today, sent + posted).mapTo(mutableSetOf()) { it.keyText() })
        settings.setLastReminderCheck(today)
    }
}
