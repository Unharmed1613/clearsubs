package eu.clearsubs.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.util.Log
import eu.clearsubs.app.core.dueReminders
import eu.clearsubs.app.core.eventToday
import eu.clearsubs.app.core.parseReminderKey
import eu.clearsubs.app.core.sentKeysToKeep
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Entry points of the Reminders. The UI calls [onAppStart] when the app starts,
 * [onTimeChanged] after the reminder time was saved and [onSubsChanged] after a Sub was saved,
 * edited or its Cancellation changed; the receivers call the rest.
 */
object Reminders {
    private const val TAG = "Reminders"

    /** A failed check is logged and never crashes the app; the next alarm or app start tries again. */
    private val logErrors = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Reminder check failed", e) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + logErrors)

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

    /**
     * Call after a Sub was saved or changed. Past today's reminder time, a Reminder whose event is
     * today is posted at once, since the next check (tomorrow) would be too late; all others wait
     * for the next check at the set time. If today's check was missed, it runs in full now.
     */
    fun onSubsChanged(context: Context) {
        scope.launch { checkAfterChange(context.applicationContext) }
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

    private suspend fun checkAfterChange(context: Context) = mutex.withLock {
        val settings = Settings(context)
        val time = settings.reminderTime.first()
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        when {
            !isReminderTimeReached(now, time) -> Unit // today's check at the set time covers it
            isCatchUpDue(now, time, settings.lastReminderCheck.first()) -> check(context, settings, today)
            else -> check(context, settings, today, onlyEventToday = true)
        }
    }

    /**
     * Archives ended Subs, posts every due Reminder not sent yet and remembers those posted.
     * A Reminder that could not be posted (no permission) is not remembered, so it still comes
     * at a later check once notifications are allowed, as long as its event is not past.
     * With [onlyEventToday] it posts only Reminders whose event is today and does not count as
     * today's check.
     */
    private suspend fun check(context: Context, settings: Settings, today: LocalDate, onlyEventToday: Boolean = false) {
        Notifier.createChannel(context)
        val repository = SubsRepository(SubsDb.shared(context))
        repository.autoArchive(today)
        val subs = repository.allSubs()
        val byId = subs.associateBy { it.id }
        // One broken Sub is logged and skipped, so it never keeps the others' Reminders away.
        val plans = subs.mapNotNull { sub ->
            try {
                sub.toSubForReminders()
            } catch (e: RuntimeException) {
                Log.e(TAG, "Sub ${sub.id} cannot be planned", e)
                null
            }
        }
        val sent = settings.sentReminderKeys.first().mapNotNullTo(mutableSetOf(), ::parseReminderKey)
        val notifier = Notifier(context, settings.currencyCode.first())
        val due = dueReminders(plans, today, sent) { sub, e -> Log.e(TAG, "Sub ${sub.id} cannot be planned", e) }
            .let { if (onlyEventToday) eventToday(it, today) else it }
        val posted = due.filter { reminder ->
            try {
                notifier.post(reminder, byId.getValue(reminder.subId), today)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Reminder ${reminder.keyText()} could not be posted", e)
                false
            }
        }
        settings.setSentReminderKeys(sentKeysToKeep(plans, today, sent + posted).mapTo(mutableSetOf()) { it.keyText() })
        if (!onlyEventToday) settings.setLastReminderCheck(today)
    }
}
