package eu.clearsubs.app.data

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import eu.clearsubs.app.core.CsvExport
import eu.clearsubs.app.core.DecodeResult
import eu.clearsubs.app.core.ExportFile
import eu.clearsubs.app.core.ExportSettings
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.decodeExport
import eu.clearsubs.app.core.encodeExport
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Suggested file names for the Android file dialog. */
fun backupFileName(today: LocalDate = LocalDate.now()) = "clearsubs-$today.json"

fun csvFileName(today: LocalDate = LocalDate.now()) = "clearsubs-$today.csv"

/** What happened to an import. Anything but [Imported] left the data untouched. */
sealed interface ImportResult {
    data class Imported(val subCount: Int) : ImportResult
    data class UnsupportedVersion(val found: Int) : ImportResult
    data class Malformed(val message: String) : ImportResult
}

/** Where a decoded file goes; replaces everything or nothing. */
interface BackupSink {
    suspend fun replaceAll(file: ExportFile)
}

/**
 * Decodes [text] completely, and only if that works hands it to [sink]. A broken or too new file
 * never reaches the sink, so nothing is changed. Subs that have ended by [today] arrive archived.
 */
suspend fun importBackup(text: String, sink: BackupSink, today: LocalDate): ImportResult = when (val result = decodeExport(text)) {
    is DecodeResult.Ok -> {
        val subs = result.file.subs.map {
            if (it.toDomain().shouldAutoArchive(today)) it.copy(archivedAt = today.toString()) else it
        }
        sink.replaceAll(result.file.copy(subs = subs))
        ImportResult.Imported(result.file.subs.size)
    }
    is DecodeResult.UnsupportedVersion -> ImportResult.UnsupportedVersion(result.found)
    is DecodeResult.Malformed -> ImportResult.Malformed(result.message)
}

/**
 * Like [importBackup], but first keeps [current] in [copy]. If that fails nothing is replaced; a file
 * that cannot be imported leaves the earlier copy alone.
 */
suspend fun importSafely(
    text: String,
    current: suspend () -> String,
    copy: SafetyCopy,
    sink: BackupSink,
    today: LocalDate,
): ImportResult {
    if (decodeExport(text) is DecodeResult.Ok) copy.save(current())
    return importBackup(text, sink, today)
}

/** Writes the imported file into Room in one transaction, then the settings. */
class RoomBackupSink(private val db: SubsDb, private val settings: Settings) : BackupSink {
    override suspend fun replaceAll(file: ExportFile) {
        val dao = db.dao()
        db.withTransaction {
            dao.deleteAllSubs() // prices go with their Subs
            dao.deleteAllCategories()
            file.categories.forEach { dao.insertCategory(CategoryEntity(it.id, it.key, it.name, it.hidden)) }
            // A file may lack a standard category (older version); the app expects all of them.
            val present = file.categories.mapNotNull { it.key }.toSet()
            StandardCategories.keys.filter { it !in present }
                .forEach { dao.insertCategory(CategoryEntity(key = it)) }
            file.subs.forEach { exported ->
                val sub = exported.toDomain()
                dao.insertSub(sub.toEntity())
                dao.insertPrices(sub.prices.map { PriceEntity(subId = sub.id, amount = it.amount, validFrom = it.validFrom) })
            }
        }
        settings.applyImported(file.settings)
    }
}

/** Reading and writing export files through Android file dialog URIs (SAF). */
class Backup(
    private val resolver: ContentResolver,
    private val repository: SubsRepository,
    private val settings: Settings,
    private val sink: BackupSink,
    private val safetyCopy: SafetyCopy,
) {
    suspend fun exportJson(uri: Uri) = write(uri, exportText())

    /** Everything as the text of an export file. */
    suspend fun exportText(): String = lock.withLock { currentText() }

    /** Replaces all data with [text], keeping what was there before in the safety copy. */
    suspend fun importText(text: String): ImportResult = lock.withLock {
        withContext(Dispatchers.IO) { importSafely(text, { currentText() }, safetyCopy, sink, LocalDate.now()) }
    }

    /** Only with [lock] held: a [Mutex] cannot be locked twice. */
    private suspend fun currentText(): String {
        val (subs, categories) = repository.snapshot()
        return encodeExport(buildExport(subs, categories, currentSettings()))
    }

    /**
     * [categoryName] turns a category into its display name (standard ones come from string resources);
     * [header] and [intervalText] are the translated column names and interval words.
     */
    suspend fun exportCsv(
        uri: Uri,
        today: LocalDate,
        locale: Locale,
        header: List<String>,
        intervalText: (Span) -> String,
        categoryName: (Category) -> String,
    ) {
        val categories = repository.categories.first().associateBy { it.id }
        val export = buildExport(repository.allSubs(), categories.values.toList(), currentSettings())
        val text = CsvExport.build(
            subs = export.subs,
            currency = export.settings.currency,
            today = today,
            locale = locale,
            categoryName = { id -> categories[id]?.let(categoryName).orEmpty() },
            header = header,
            intervalText = intervalText,
        )
        write(uri, text)
    }

    private suspend fun currentSettings() = ExportSettings(
        currency = settings.currencyCode.first(),
        reminderTime = settings.reminderTime.first().toString(),
        backupEnabled = settings.backupEnabled.first(),
        useAbo = settings.useAbo.first(),
    )

    private suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        val stream = resolver.openOutputStream(uri, "wt") ?: error("Cannot open $uri for writing")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /** Reads a picked file without changing anything. */
    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        val stream = resolver.openInputStream(uri) ?: error("Cannot open $uri for reading")
        stream.use { String(it.readBytes(), Charsets.UTF_8) }
    }

    private companion object {
        /** Shared by every [Backup]: an export must not read halfway through an import. */
        val lock = Mutex()
    }
}
