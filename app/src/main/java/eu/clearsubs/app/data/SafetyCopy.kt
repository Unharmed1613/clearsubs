package eu.clearsubs.app.data

import android.content.Context
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private val KEPT_FOR: Duration = Duration.ofDays(30)

/** The data as it was before the last import, kept on this device only, for 30 days. */
class SafetyCopy(private val file: File, private val now: () -> Instant = Instant::now) {

    /** Writes beside the old copy first, so a failed write leaves the old one in place. */
    fun save(text: String) {
        val next = File(file.path + ".new")
        next.writeText(
            buildJsonObject {
                put("savedAt", now().toString())
                put("text", text)
            }.toString(),
        )
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    fun savedAt(): Instant? = load()?.first

    fun read(): String? = load()?.second

    fun dropIfOld() {
        val savedAt = savedAt() ?: return
        if (Duration.between(savedAt, now()) > KEPT_FOR) file.delete()
    }

    private fun load(): Pair<Instant, String>? = runCatching {
        val json = Json.parseToJsonElement(file.readText()).jsonObject
        Instant.parse(json.getValue("savedAt").jsonPrimitive.content) to json.getValue("text").jsonPrimitive.content
    }.getOrNull()
}

/** Outside Android's own backup: it is only for undoing an import on this device. */
fun safetyCopy(context: Context) = SafetyCopy(File(context.noBackupFilesDir, "before-import.json"))
