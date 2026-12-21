package eu.clearsubs.app.reminders

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import eu.clearsubs.app.MainActivity
import eu.clearsubs.app.R
import eu.clearsubs.app.core.DueReminder
import eu.clearsubs.app.core.priceOn
import eu.clearsubs.app.data.Sub
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Currency

/** Shows Reminders in the one "Reminders" channel; tapping one opens its Sub. */
class Notifier(private val context: Context, currencyCode: String) {
    private val locale = context.resources.configuration.locales[0]
    private val dates = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "ddMM"), locale)
    private val money = NumberFormat.getCurrencyInstance(locale).apply {
        runCatching { Currency.getInstance(currencyCode) }.getOrNull()?.let { currency = it }
        roundingMode = RoundingMode.HALF_UP
    }

    /** Posts [reminder] about [sub]; false if notifications are not allowed, so nothing was shown. */
    @SuppressLint("MissingPermission") // checked by NotificationPermission.canPost
    fun post(reminder: DueReminder, sub: Sub, today: LocalDate): Boolean {
        if (!NotificationPermission.canPost(context)) return false
        val manager = NotificationManagerCompat.from(context)
        if (manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val id = reminder.keyText().hashCode()
        val text = text(reminder, sub, today)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openSub(sub.id, id))
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
        return true
    }

    private fun text(reminder: DueReminder, sub: Sub, today: LocalDate): String {
        val date = dates.format(reminder.forDate)
        val res = context.resources
        return when (reminder.kind) {
            DueReminder.Kind.CANCEL -> {
                val days = ChronoUnit.DAYS.between(today, reminder.forDate).toInt()
                if (days <= 0) {
                    res.getString(R.string.reminder_cancel_today, sub.name)
                } else {
                    res.getQuantityString(R.plurals.reminder_cancel_days, days, sub.name, days, date)
                }
            }
            DueReminder.Kind.CHARGE ->
                res.getString(R.string.reminder_charge, sub.name, money.format(priceOn(sub.prices, reminder.forDate)), date)
            DueReminder.Kind.TRIAL_END -> res.getString(R.string.reminder_trial_end, sub.name, date)
            DueReminder.Kind.CONFIRMATION -> res.getString(R.string.reminder_confirmation, sub.name)
        }
    }

    private fun openSub(subId: Long, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SUB_ID, subId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val CHANNEL_ID = "reminders"

        /** Creates the channel, or renames it after a language change. */
        fun createChannel(context: Context) {
            val name = context.getString(R.string.reminder_channel_name)
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_DEFAULT))
        }
    }
}
