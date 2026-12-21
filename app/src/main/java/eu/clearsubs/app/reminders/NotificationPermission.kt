package eu.clearsubs.app.reminders

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * The notification permission (Android 13+). The UI asks for it when the first Sub with a
 * Reminder is saved ([eu.clearsubs.app.data.Sub.hasReminder]) and shows a hint while [canPost] is false.
 */
object NotificationPermission {
    /** The runtime permission to request, or null below Android 13 where none is needed. */
    val name: String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null

    fun isGranted(context: Context): Boolean =
        name == null || ContextCompat.checkSelfPermission(context, name) == PackageManager.PERMISSION_GRANTED

    /** True if a Reminder would actually show: permission granted and notifications not switched off. */
    fun canPost(context: Context): Boolean =
        isGranted(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()
}
