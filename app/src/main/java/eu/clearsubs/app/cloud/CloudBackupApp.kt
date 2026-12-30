package eu.clearsubs.app.cloud

import android.content.Context
import android.util.Log
import eu.clearsubs.app.data.Backup
import eu.clearsubs.app.data.ImportResult
import eu.clearsubs.app.data.RoomBackupSink
import eu.clearsubs.app.data.Settings
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import eu.clearsubs.app.data.safetyCopy
import eu.clearsubs.app.reminders.Reminders
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/* What ties the cloud backup to the running app. */

private const val TAG = "CloudBackup"

/** Only a fixed text and the kind of error: addresses and answers may name the person or their files. */
private fun logProblem(text: String, error: Throwable) {
    Log.w(TAG, "$text: ${error.javaClass.simpleName}")
}

private val scope = CoroutineScope(
    SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> logProblem("Failed", e) },
)

private val watching = AtomicBoolean(false)

/** How the last sign-in in the browser ended, until the screen has shown it. */
val signInOutcome = MutableStateFlow<Boolean?>(null)

/** The browser came back with [address]. Goes on even if the activity that got it is gone. */
fun finishSignIn(context: Context, address: String) {
    val app = context.applicationContext
    scope.launch {
        CloudBackup.shared(app).finishSignIn(address)?.let { signInOutcome.value = it }
    }
}

internal fun createCloudBackup(app: Context): CloudBackup {
    val db = SubsDb.shared(app)
    val settings = Settings(app)
    val files = Backup(
        app.contentResolver, SubsRepository(db), settings, RoomBackupSink(db, settings), safetyCopy(app),
    )
    val data = object : BackupData {
        override suspend fun export() = files.exportText()

        override suspend fun import(text: String): ImportResult = files.importText(text).also {
            if (it is ImportResult.Imported) {
                Reminders.onTimeChanged(app)
                Reminders.onSubsChanged(app)
            }
        }
    }
    val config = CloudConfig.REGISTERED
    return CloudBackup(
        config = config,
        store = LinkStore(linkBlob(app), KeystoreSealer),
        oauth = OAuth(config, app.packageName, HttpsTransport, System::currentTimeMillis),
        google = PlayGoogleAccess(app),
        transport = HttpsTransport,
        deviceId = { deviceId(app) },
        // The dev app must not see, and above all not prune, the backups of the real one.
        prefix = if (app.packageName.endsWith(".debug")) "clearsubs-dev" else "clearsubs",
        data = data,
        clock = Instant::now,
        schedule = { CloudBackupJob.schedule(app) },
        cancelScheduled = { CloudBackupJob.cancel(app) },
        log = ::logProblem,
    )
}

/**
 * Tells the backup about changes to anything an export holds, once per process. The first value counts
 * too, which catches up on what changed while the app was not watching.
 */
@OptIn(FlowPreview::class)
fun watchForChanges(context: Context) {
    if (!watching.compareAndSet(false, true)) return
    val app = context.applicationContext
    scope.launch {
        val backup = CloudBackup.shared(app)
        val repository = SubsRepository(SubsDb.shared(app))
        val settings = Settings(app)
        val exported: List<Flow<Any?>> = listOf(
            repository.subs, repository.categories,
            settings.currencyCode, settings.reminderTime, settings.backupEnabled, settings.useAbo,
        )
        combine(exported) { it.toList() }.debounce(2_000).collect { backup.changed() }
    }
}
