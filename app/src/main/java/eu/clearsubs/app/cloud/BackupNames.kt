package eu.clearsubs.app.cloud

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/** A file at a service: [key] is what the service needs to read or delete it. */
data class CloudFile(val key: String, val name: String)

data class SavedBackup(val file: CloudFile, val savedAt: Instant, val own: Boolean)

private val STAMP = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'")
    .withZone(ZoneOffset.UTC)
    .withResolverStyle(ResolverStyle.STRICT)

private const val NEWEST_KEPT = 10
private const val DAYS_KEPT = 10

fun backupName(prefix: String, at: Instant, deviceId: String): String = "$prefix-${STAMP.format(at)}-$deviceId.csbackup"

/** The backups among [files], newest first; anything with another name is left out. */
fun backupsIn(files: List<CloudFile>, prefix: String, deviceId: String): List<SavedBackup> {
    val pattern = Regex("""^${Regex.escape(prefix)}-(\d{8}T\d{6}Z)-([0-9a-f]{8})\.csbackup$""")
    return files.mapNotNull { file ->
        val (stamp, device) = pattern.matchEntire(file.name)?.destructured ?: return@mapNotNull null
        val at = runCatching { Instant.from(STAMP.parse(stamp)) }.getOrNull() ?: return@mapNotNull null
        SavedBackup(file, at, device == deviceId)
    }.sortedByDescending { it.savedAt }
}

/**
 * This device's backups that may go: all but the newest ten and the last one of each of the ten most
 * recent days with a backup. [justSaved] always stays, whatever the clock says.
 */
fun outdated(backups: List<SavedBackup>, justSaved: String): List<SavedBackup> {
    val own = backups.filter { it.own }.sortedByDescending { it.savedAt }
    val daily = own.distinctBy { it.savedAt.atZone(ZoneOffset.UTC).toLocalDate() }.take(DAYS_KEPT)
    val kept = (own.take(NEWEST_KEPT) + daily).toSet()
    return own.filter { it !in kept && it.file.name != justSaved }
}
