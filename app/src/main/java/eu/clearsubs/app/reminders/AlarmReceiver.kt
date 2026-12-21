package eu.clearsubs.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires once a day at the reminder time: sets the next alarm, then runs the check. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.runAsync(goAsync()) { Reminders.onAlarm(context.applicationContext) }
    }
}
