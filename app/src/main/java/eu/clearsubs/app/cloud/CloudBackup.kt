package eu.clearsubs.app.cloud

import android.content.Context
import androidx.annotation.VisibleForTesting
import eu.clearsubs.app.core.DecodeResult
import eu.clearsubs.app.core.decodeExport
import eu.clearsubs.app.data.ImportResult
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The data of the app as export text, and back. */
interface BackupData {
    suspend fun export(): String
    suspend fun import(text: String): ImportResult
}

enum class SaveResult { SAVED, UNCHANGED, NOT_READY, SIGN_IN_AGAIN, STORAGE_FULL, FAILED }

sealed interface OpenResult {
    class Ready(val text: String, val subCount: Int, val key: BackupKey) : OpenResult

    /** The stored key does not fit, and no password was given. */
    data object PasswordNeeded : OpenResult

    /** Or a damaged file: the two cannot be told apart. */
    data object WrongPassword : OpenResult
    data object TooNew : OpenResult
    data object NotABackup : OpenResult
    data object NoAnswer : OpenResult
}

/** What the home screen says about the backup. */
enum class CloudHint { UNFINISHED, SIGN_IN_AGAIN, STORAGE_FULL, OVERDUE }

private val OVERDUE_AFTER: Duration = Duration.ofDays(3)
private const val MAX_FILE = 10 * 1024 * 1024

fun hintFor(link: CloudLink?, now: Instant): CloudHint? = when {
    link == null -> null
    link.key == null -> CloudHint.UNFINISHED
    link.problem == CloudProblem.SIGN_IN_AGAIN -> CloudHint.SIGN_IN_AGAIN
    link.problem == CloudProblem.STORAGE_FULL -> CloudHint.STORAGE_FULL
    link.pendingSince?.let { Duration.between(Instant.ofEpochMilli(it), now) > OVERDUE_AFTER } == true -> CloudHint.OVERDUE
    else -> null
}

/** Backs the data up, encrypted, at the service the user has connected (docs/adr/0007). */
class CloudBackup(
    val config: CloudConfig,
    private val store: LinkStore,
    private val oauth: OAuth,
    val google: GoogleAccess,
    private val transport: Transport,
    private val deviceId: () -> String,
    private val prefix: String,
    private val data: BackupData,
    private val clock: () -> Instant,
    private val schedule: () -> Unit,
    private val cancelScheduled: () -> Unit,
    private val log: (String, Throwable) -> Unit,
) {
    /** One at a time: saving, restoring, a new password and disconnecting. */
    private val busy = Mutex()

    /** Something changed while [busy] was held. */
    private val changedMeanwhile = AtomicBoolean(false)

    val link: StateFlow<CloudLink?> = store.link

    /** The page to sign in on. The answer comes to [finishSignIn]. */
    suspend fun signInPage(service: CloudService): String = withContext(Dispatchers.IO) {
        oauth.begin(service).also(store::begin).let(oauth::pageFor)
    }

    /** Takes the address the browser came back with: true if connected, null if nobody waits for such an answer. */
    suspend fun finishSignIn(answer: String): Boolean? = withContext(Dispatchers.IO) {
        // Anyone can open such an address, so one with a wrong state is not worth a word.
        val address = runCatching { URI(answer) }.getOrNull() ?: return@withContext null
        val query = address.rawQuery.orEmpty().split('&')
            .associate { it.substringBefore('=') to it.substringAfter('=', "") }
            .mapValues { runCatching { java.net.URLDecoder.decode(it.value, "UTF-8") }.getOrDefault("") }
        val signIn = query["state"]?.let { takeSignIn(it) } ?: return@withContext null
        val code = query["code"]
        if (code.isNullOrBlank() || !oauth.isFresh(signIn) || address.path != URI(oauth.redirect(signIn.service)).path) {
            return@withContext false
        }
        connect {
            val tokens = oauth.exchange(signIn, code)
            CloudLink(
                signIn.service, accessToken = tokens.access, refreshToken = tokens.refresh.orEmpty(),
                expiresAt = tokens.expiresAt,
            )
        }
    }

    /** [token] is what Play services gave after the user agreed. */
    suspend fun finishGoogle(token: String): Boolean = withContext(Dispatchers.IO) {
        connect {
            val account = google.accountOf(token, transport)
            // Several accounts may be on the phone, so it has to work for this one without a question.
            google.forAccount(account).token(null)
            CloudLink(CloudService.GOOGLE_DRIVE, account = account)
        }
    }

    private fun takeSignIn(state: String): SignIn? = try {
        store.takeSignIn(state)
    } catch (_: IOException) {
        null
    }

    private suspend fun connect(newLink: suspend () -> CloudLink): Boolean {
        try {
            val new = newLink()
            val old = link.value?.takeIf { it.service == new.service && it.account == new.account }
            // Signing in again keeps the password. What was saved is sent again: it may be another account.
            store.connect(
                if (old == null) new else new.copy(key = old.key, savedAt = old.savedAt, pendingSince = old.pendingSince),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Not connected", e)
            return false
        }
        changed()
        return true
    }

    /** Newest first; null when the service does not answer. */
    suspend fun backups(): List<SavedBackup>? = asking { backupsIn(it.list(), prefix, deviceId()) }

    suspend fun delete(backup: SavedBackup): Boolean = asking { it.delete(backup.file) } != null

    /** Sets the password of a new connection and saves. */
    suspend fun startWith(password: String): SaveResult = changePassword(password)

    /** New backups take [password]; older ones keep theirs. Leaving the screen does not stop it. */
    suspend fun changePassword(password: String): SaveResult = withContext(NonCancellable) { setPassword(password) }

    private suspend fun setPassword(password: String): SaveResult = locked {
        val link = link.value ?: return@locked SaveResult.NOT_READY
        val key = withContext(Dispatchers.Default) { BackupCrypto.derive(password) }
        // Without a print the next attempt saves, should this one fail.
        // A key that cannot be kept must not be reported as the new password.
        if (!note(link) { it.copy(key = key, savedPrint = null) }) return@locked SaveResult.FAILED
        saveNow(always = true)
    }.also(::planAgain)

    /** Fetches [backup] and decrypts it; nothing is changed yet. */
    suspend fun open(backup: SavedBackup, password: String?): OpenResult {
        val text = asking { it.read(backup.file) } ?: return OpenResult.NoAnswer
        val file = when (val read = BackupCrypto.read(text)) {
            is ReadResult.Ok -> read.file
            is ReadResult.TooNew -> return OpenResult.TooNew
            ReadResult.NotABackup -> return OpenResult.NotABackup
        }
        return withContext(Dispatchers.Default) { decrypted(file, password) }
    }

    private fun decrypted(file: EncryptedFile, password: String?): OpenResult {
        var key = link.value?.key?.takeIf { it.salt == file.salt && it.iterations == file.iterations }
        var content = key?.let { BackupCrypto.decrypt(file, it) }
        if (content == null) {
            if (password == null) return OpenResult.PasswordNeeded
            val salt = runCatching { Base64.getDecoder().decode(file.salt) }.getOrNull()?.takeIf { it.isNotEmpty() }
                ?: return OpenResult.NotABackup
            val derived = BackupCrypto.derive(password, salt, file.iterations)
            content = BackupCrypto.decrypt(file, derived) ?: return OpenResult.WrongPassword
            // A weaker file must not set the strength of the backups that follow.
            key = if (file.iterations < BackupCrypto.ITERATIONS_WRITTEN) BackupCrypto.derive(password) else derived
        }
        return when (val export = decodeExport(content)) {
            is DecodeResult.Ok -> OpenResult.Ready(content, export.file.subs.size, checkNotNull(key))
            is DecodeResult.UnsupportedVersion -> OpenResult.TooNew
            is DecodeResult.Malformed -> OpenResult.NotABackup
        }
    }

    /** Replaces the data with the opened backup. Leaving the screen must not stop it halfway. */
    suspend fun restore(ready: OpenResult.Ready): ImportResult = withContext(NonCancellable) {
        val result = busy.withLock {
            val result = data.import(ready.text)
            val link = link.value
            if (result is ImportResult.Imported && link != null && link.key == null) {
                note(link) { it.copy(key = ready.key) }
            }
            result
        }
        changed()
        result
    }

    /** The data or a setting may have changed: plans a backup if there is something to save. */
    suspend fun changed() {
        // Planning now would stop the job that is saving.
        changedMeanwhile.set(true)
        if (busy.isLocked) return
        changedMeanwhile.set(false)
        val link = link.value?.takeIf { it.key != null } ?: return
        val print = try {
            printOf(data.export())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Not compared", e)
            null
        }
        if (print == link.savedPrint && link.problem == null) {
            if (link.pendingSince != null) note(link) { it.copy(pendingSince = null) }
            return
        }
        note(link) { it.copy(pendingSince = it.pendingSince ?: now()) }
        if (link.problem != CloudProblem.SIGN_IN_AGAIN) schedule()
    }

    /** Saves when something has changed since the last time, or [always]. */
    suspend fun save(always: Boolean = false): SaveResult =
        locked { saveNow(always) }.also { if (always) planAgain(it) }

    /** Android repeats a failed job by itself; an attempt from the screen has to plan one. */
    private fun planAgain(result: SaveResult) {
        if (link.value?.key != null && (result == SaveResult.FAILED || result == SaveResult.STORAGE_FULL)) schedule()
    }

    private suspend fun locked(work: suspend () -> SaveResult): SaveResult {
        val result = busy.withLock {
            changedMeanwhile.set(false)
            work()
        }
        if (changedMeanwhile.get()) changed()
        return result
    }

    private suspend fun saveNow(always: Boolean): SaveResult {
        val link = link.value ?: return SaveResult.NOT_READY
        val key = link.key ?: return SaveResult.NOT_READY
        return withContext(Dispatchers.IO) {
            try {
                val text = data.export()
                val print = printOf(text)
                if (!always && print == link.savedPrint && link.problem == null) {
                    if (link.pendingSince != null) note(link) { it.copy(pendingSince = null) }
                    return@withContext SaveResult.UNCHANGED
                }
                note(link) { it.copy(pendingSince = it.pendingSince ?: now()) }
                // A backup that cannot be restored is worse than none, as older ones make room for it.
                check(decodeExport(text) is DecodeResult.Ok) { "The export cannot be read back" }
                val content = BackupCrypto.encrypt(text, key)
                check(content.length <= MAX_FILE) { "Too big" }
                val files = filesOf(link)
                val name = backupName(prefix, clock(), deviceId())
                // Android may stop the job meanwhile. What arrives all the same has to be remembered.
                withContext(NonCancellable) {
                    files.write(name, content)
                    note(link) { it.copy(savedAt = now(), savedPrint = print, pendingSince = null, problem = null) }
                }
                tidyUp(files, name)
                SaveResult.SAVED
            } catch (e: SignInNeededException) {
                failed(link, CloudProblem.SIGN_IN_AGAIN, e)
                SaveResult.SIGN_IN_AGAIN
            } catch (e: StorageFullException) {
                failed(link, CloudProblem.STORAGE_FULL, e)
                SaveResult.STORAGE_FULL
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not only IOException: a full or locked phone also fails in the database and the keystore.
                failed(link, CloudProblem.NO_ANSWER, e)
                SaveResult.FAILED
            }
        }
    }

    /** Only backups of this device. When it fails, the next save does it. */
    private suspend fun tidyUp(files: CloudFiles, justSaved: String) = try {
        outdated(backupsIn(files.list(), prefix, deviceId()), justSaved).forEach { files.delete(it.file) }
    } catch (e: IOException) {
        log("Old backups stay", e)
    }

    /** Forgets the service. The backups there stay. */
    suspend fun disconnect() = busy.withLock {
        withContext(Dispatchers.IO) {
            cancelScheduled()
            store.disconnect()
        }
    }

    private suspend fun <T : Any> asking(question: suspend (CloudFiles) -> T): T? = withContext(Dispatchers.IO) {
        val link = link.value ?: return@withContext null
        try {
            question(filesOf(link))
        } catch (e: SignInNeededException) {
            failed(link, CloudProblem.SIGN_IN_AGAIN, e)
            null
        } catch (e: IOException) {
            log("No answer", e)
            null
        }
    }

    private fun failed(link: CloudLink, problem: CloudProblem, error: Exception) {
        log("Not saved in the cloud", error)
        note(link) { it.copy(problem = problem) }
    }

    /** False when nothing could be written. */
    private fun note(link: CloudLink, change: (CloudLink) -> CloudLink): Boolean = try {
        store.update(link.id, change)
        true
    } catch (e: IOException) {
        // No room even for that; the next attempt finds out again.
        log("Not noted", e)
        false
    }

    private fun filesOf(link: CloudLink): CloudFiles {
        val access = when (link.service) {
            CloudService.GOOGLE_DRIVE -> google.forAccount(link.account.orEmpty())
            else -> OAuthAccess(link, store, oauth, ::now)
        }
        return cloudFiles(link.service, access, transport)
    }

    private fun now() = clock().toEpochMilli()

    private fun printOf(text: String): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)))

    companion object {
        /** Tests put one without a network here. */
        @VisibleForTesting
        @Volatile internal var instance: CloudBackup? = null

        /** The one of the process, so that every screen and the job see the same connection. */
        fun shared(context: Context): CloudBackup = instance ?: synchronized(this) {
            instance ?: createCloudBackup(context.applicationContext).also { instance = it }
        }
    }
}
