package eu.clearsubs.app.ui.cloud

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.cloud.CloudBackup
import eu.clearsubs.app.cloud.CloudLink
import eu.clearsubs.app.cloud.CloudService
import eu.clearsubs.app.cloud.GoogleGrant
import eu.clearsubs.app.cloud.OpenResult
import eu.clearsubs.app.cloud.SaveResult
import eu.clearsubs.app.cloud.SavedBackup
import eu.clearsubs.app.data.ImportResult
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Where the user has to go to sign in. */
sealed interface SignInStep {
    data class Page(val url: String) : SignInStep
    class Window(val window: PendingIntent) : SignInStep
}

/** One dialog at a time. They live here, so they survive rotation; what is typed into them does not. */
sealed interface CloudDialog {
    data object KoofrAccess : CloudDialog

    /** A new password, for a new connection or a change. */
    data class NewPassword(val change: Boolean) : CloudDialog
    data class Choose(val backups: List<SavedBackup>) : CloudDialog
    data class Password(val backup: SavedBackup, val wrong: Boolean = false) : CloudDialog
    class Replace(val ready: OpenResult.Ready) : CloudDialog
    data class Delete(val backup: SavedBackup) : CloudDialog
    data object Disconnect : CloudDialog
}

sealed interface CloudMessage {
    data object Saved : CloudMessage
    data object NotConnected : CloudMessage
    data object NoAnswer : CloudMessage
    data object NoBackups : CloudMessage
    data object TooNew : CloudMessage
    data object NotABackup : CloudMessage
    data object Unreadable : CloudMessage
    data class Restored(val subCount: Int) : CloudMessage
}

class CloudViewModel(application: Application) : AndroidViewModel(application) {
    private val cloud = CloudBackup.shared(application)

    /** Google Drive needs Play services. */
    val services: List<CloudService> =
        cloud.config.services.filter { it != CloudService.GOOGLE_DRIVE || cloud.google.available() }
    val link: StateFlow<CloudLink?> = cloud.link

    /** Something is under way that a second tap must not start again. */
    var busy by mutableStateOf(false)
        private set

    var step by mutableStateOf<SignInStep?>(null)
        private set

    var dialog by mutableStateOf<CloudDialog?>(null)

    var message by mutableStateOf<CloudMessage?>(null)

    /** Of a connection that still lacks a password: what is at the service already. Null: not known. */
    var found by mutableStateOf<List<SavedBackup>?>(null)
        private set

    /** The list could not be read, so nobody knows whether there is a backup to restore. */
    var lookFailed by mutableStateOf(false)
        private set

    private var looking: Job? = null
    private var lookedAt: String? = null

    /** The user went past the backups found, to keep the data on this phone. */
    var keepData by mutableStateOf(false)

    fun connect(service: CloudService) {
        dialog = if (service == CloudService.KOOFR) CloudDialog.KoofrAccess else null
        if (service != CloudService.KOOFR) signIn(service)
    }

    fun signIn(service: CloudService) = work {
        dialog = null
        try {
            if (service == CloudService.GOOGLE_DRIVE) {
                take(cloud.google.authorize())
            } else {
                step = SignInStep.Page(cloud.signInPage(service))
            }
        } catch (_: IOException) {
            message = CloudMessage.NotConnected
        }
    }

    fun googleAnswered(answer: Intent?) = work { take(cloud.google.grantFrom(answer)) }

    private suspend fun take(grant: GoogleGrant?) {
        when (grant) {
            is GoogleGrant.Ask -> step = SignInStep.Window(grant.window)
            is GoogleGrant.Granted -> if (!cloud.finishGoogle(grant.token)) message = CloudMessage.NotConnected
            null -> message = CloudMessage.NotConnected
        }
    }

    /** The page or window is open, or could not be opened. */
    fun stepTaken(opened: Boolean) {
        step = null
        if (!opened) message = CloudMessage.NotConnected
    }

    fun signInEnded(connected: Boolean) {
        if (!connected) message = CloudMessage.NotConnected
    }

    /** Looks for backups before a password is set: nothing is uploaded until the user has chosen. */
    fun look() {
        val connection = link.value?.id ?: return
        // A rotation asks again for what is already known.
        if (connection == lookedAt && (found != null || looking?.isActive == true)) return
        if (connection != lookedAt) keepData = false
        lookedAt = connection
        found = null
        lookFailed = false
        looking?.cancel()
        // Not through work(): it must not hold up the buttons, nor be dropped because one of them is busy.
        looking = viewModelScope.launch {
            val backups = cloud.backups()
            lookFailed = backups == null
            found = backups
        }
    }

    fun setPassword(password: String) {
        dialog = null
        work {
            val result = cloud.changePassword(password)
            message = if (result == SaveResult.SAVED) CloudMessage.Saved else CloudMessage.NoAnswer
        }
    }

    fun saveNow() = work {
        message = when (cloud.save(always = true)) {
            SaveResult.SAVED, SaveResult.UNCHANGED -> CloudMessage.Saved
            // The screen shows what is wrong with the connection itself.
            SaveResult.SIGN_IN_AGAIN, SaveResult.STORAGE_FULL, SaveResult.NOT_READY -> null
            SaveResult.FAILED -> CloudMessage.NoAnswer
        }
    }

    fun chooseBackup() = work {
        val backups = cloud.backups()
        when {
            backups == null -> message = CloudMessage.NoAnswer
            backups.isEmpty() -> message = CloudMessage.NoBackups
            else -> dialog = CloudDialog.Choose(backups)
        }
    }

    fun open(backup: SavedBackup, password: String? = null) {
        dialog = null
        work {
            when (val result = cloud.open(backup, password)) {
                is OpenResult.Ready -> dialog = CloudDialog.Replace(result)
                OpenResult.PasswordNeeded -> dialog = CloudDialog.Password(backup)
                OpenResult.WrongPassword -> dialog = CloudDialog.Password(backup, wrong = true)
                OpenResult.TooNew -> message = CloudMessage.TooNew
                OpenResult.NotABackup -> message = CloudMessage.NotABackup
                OpenResult.NoAnswer -> message = CloudMessage.NoAnswer
            }
        }
    }

    fun restore(ready: OpenResult.Ready) {
        dialog = null
        work {
            message = try {
                when (val result = cloud.restore(ready)) {
                    is ImportResult.Imported -> CloudMessage.Restored(result.subCount)
                    is ImportResult.UnsupportedVersion -> CloudMessage.TooNew
                    is ImportResult.Malformed -> CloudMessage.NotABackup
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CloudMessage.Unreadable
            }
        }
    }

    fun delete(backup: SavedBackup) {
        dialog = null
        work {
            if (!cloud.delete(backup)) message = CloudMessage.NoAnswer
            else found = found?.filterNot { it == backup }
        }
    }

    fun disconnect() {
        dialog = null
        work {
            cloud.disconnect()
            found = null
        }
    }

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: IOException) {
                message = CloudMessage.NoAnswer
            } finally {
                busy = false
            }
        }
    }
}
