package eu.clearsubs.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Today at [time] if that is still ahead of [now], otherwise tomorrow at [time]. */
internal fun nextTriggerAt(now: LocalDateTime, time: LocalTime): LocalDateTime {
    val todayAt = now.toLocalDate().atTime(time)
    return if (todayAt > now) todayAt else todayAt.plusDays(1)
}

/**
 * True if the daily check should run now outside the alarm: it has not run today ([lastCheck])
 * and the set [time] has been reached (before it, the alarm will run it). So a missed alarm is
 * made up for, but a Reminder never comes before the set time.
 */
internal fun isCatchUpDue(now: LocalDateTime, time: LocalTime, lastCheck: LocalDate?): Boolean =
    (lastCheck == null || lastCheck < now.toLocalDate()) && isReminderTimeReached(now, time)

/** True from today's reminder [time] on until midnight. */
internal fun isReminderTimeReached(now: LocalDateTime, time: LocalTime): Boolean = !now.toLocalTime().isBefore(time)

/**
 * The one daily alarm at the reminder time. Inexact on purpose: [AlarmManager.setAndAllowWhileIdle]
 * needs no exact-alarm permission and still fires in Doze, possibly a few minutes late.
 */
object DailyAlarm {
    fun schedule(context: Context, time: LocalTime, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()) {
        val at = nextTriggerAt(now, time).atZone(zone).toInstant().toEpochMilli()
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
