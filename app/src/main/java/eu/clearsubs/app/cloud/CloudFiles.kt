package eu.clearsubs.app.cloud

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

open class CloudException(message: String) : IOException(message)

/** The person has to sign in again. */
class SignInNeededException : CloudException("Sign-in needed")

class StorageFullException : CloudException("Storage full")

/** Hands out the access token; [refused] is one the service just turned down. */
fun interface Access {
    suspend fun token(refused: String?): String
}

/** The folder of the app at one service. Everything throws [IOException] when it fails. */
interface CloudFiles {
    suspend fun list(): List<CloudFile>

    suspend fun read(file: CloudFile): String

    suspend fun write(name: String, content: String)

    /** A file that is gone already is fine. */
    suspend fun delete(file: CloudFile)
}

fun cloudFiles(service: CloudService, access: Access, transport: Transport): CloudFiles {
    val calls = Calls(access, transport)
    return when (service) {
        CloudService.KOOFR -> KoofrFiles(calls)
        CloudService.GOOGLE_DRIVE -> DriveFiles(calls)
        CloudService.DROPBOX -> DropboxFiles(calls)
    }
}

private class Calls(private val access: Access, private val transport: Transport) {
    /** Any answer but "not signed in"; a refused token is renewed once. */
    suspend fun ask(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null): HttpResponse =
        withContext(Dispatchers.IO) {
            val bytes = body?.toByteArray(Charsets.UTF_8)
            fun send(token: String) =
                transport.send(HttpRequest(method, url, headers + ("Authorization" to "Bearer $token"), bytes))
            val token = access.token(null)
            val first = send(token)
            if (first.status != 401) return@withContext first
            val second = send(access.token(token))
            if (second.status == 401) throw SignInNeededException()
            second
        }
}

private fun HttpResponse.orFail(): HttpResponse {
    if (ok) return this
    val full = status == 507 ||
        status == 409 && "insufficient_space" in text ||
        status == 403 && "storageQuotaExceeded" in text
    throw if (full) StorageFullException() else CloudException("Status $status")
}

private val JSON = mapOf("Content-Type" to "application/json")
private const val BYTES = "application/octet-stream"

internal fun jsonOf(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

internal fun JsonElement?.field(name: String): JsonPrimitive? = (this as? JsonObject)?.get(name) as? JsonPrimitive

internal fun JsonElement?.text(name: String): String? = field(name)?.contentOrNull

private fun JsonElement?.flag(name: String): Boolean = field(name)?.booleanOrNull == true

private fun JsonElement?.items(name: String): List<JsonObject> =
    ((this as? JsonObject)?.get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

/** A list that cannot be understood must not pass for an empty one. */
private fun HttpResponse.listed(name: String): JsonObject =
    jsonOf(orFail().text)?.takeIf { it[name] is JsonArray } ?: throw CloudException("Unreadable answer")

/** In a visible folder at the top, as Koofr has none for apps. */
private class KoofrFiles(private val calls: Calls) : CloudFiles {
    private var mount: String? = null

    /** The person's own storage, not a connected one. */
    private suspend fun mount(): String = mount ?: run {
        val places = calls.ask("GET", "$API/places").listed("places").items("places")
        val id = places.firstOrNull { it.flag("isPrimary") }.text("id") ?: throw CloudException("No storage")
        encoded(id).also { mount = it }
    }

    private suspend fun files(operation: String) = "$API/mounts/${mount()}/files/$operation"

    private suspend fun content(operation: String) = "$CONTENT/mounts/${mount()}/files/$operation"

    override suspend fun list(): List<CloudFile> {
        val answer = calls.ask("GET", files("list") + "?" + formOf("path" to FOLDER))
        if (answer.status == 404) return emptyList()
        return answer.listed("files").items("files")
            .filter { it.text("type") != "dir" }
            .mapNotNull { it.text("name") }
            .map { CloudFile("$FOLDER/$it", it) }
    }

    override suspend fun read(file: CloudFile): String =
        calls.ask("GET", content("get/${encoded(file.name)}") + "?" + formOf("path" to file.key)).orFail().text

    override suspend fun write(name: String, content: String) {
        val url = content("put") + "?" +
            formOf("path" to FOLDER, "filename" to name, "autorename" to "false", "overwrite" to "true")
        val boundary = "clearsubs-${UUID.randomUUID()}"
        val headers = mapOf("Content-Type" to "multipart/form-data; boundary=$boundary")
        val body = "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n" +
            "Content-Type: $BYTES\r\n\r\n$content\r\n--$boundary--\r\n"
        val answer = calls.ask("POST", url, headers, body)
        if (answer.status != 404) {
            answer.orFail()
            return
        }
        // The first file: the folder is missing.
        val folder = buildJsonObject { put("name", FOLDER.removePrefix("/")) }.toString()
        val made = calls.ask("POST", files("folder") + "?" + formOf("path" to "/"), JSON, folder)
        if (made.status != 409) made.orFail()
        calls.ask("POST", url, headers, body).orFail()
    }

    override suspend fun delete(file: CloudFile) {
        val answer = calls.ask("DELETE", files("remove") + "?" + formOf("path" to file.key))
        if (answer.status != 404) answer.orFail()
    }

    private companion object {
        const val API = "https://app.koofr.net/api/v2.1"
        const val CONTENT = "https://app.koofr.net/content/api/v2.1"
        const val FOLDER = "/clearsubs"
    }
}

/** In the folder Dropbox gives the app, Apps/clearsubs; the app sees nothing else. */
private class DropboxFiles(private val calls: Calls) : CloudFiles {
    override suspend fun list(): List<CloudFile> {
        val found = mutableListOf<CloudFile>()
        var answer = calls.ask("POST", "$API/files/list_folder", JSON, """{"path":""}""").listed("entries")
        while (true) {
            answer.items("entries").filter { it.text(".tag") == "file" }.mapNotNullTo(found) { entry ->
                entry.text("name")?.let { CloudFile("/$it", it) }
            }
            if (!answer.flag("has_more")) return found
            val cursor = buildJsonObject { put("cursor", answer.text("cursor")) }.toString()
            answer = calls.ask("POST", "$API/files/list_folder/continue", JSON, cursor).listed("entries")
        }
    }

    override suspend fun read(file: CloudFile): String {
        val argument = buildJsonObject { put("path", file.key) }.toString()
        // Without a type Android calls it a form, which Dropbox refuses.
        val headers = mapOf("Dropbox-API-Arg" to argument, "Content-Type" to BYTES)
        return calls.ask("POST", "$CONTENT/files/download", headers).orFail().text
    }

    override suspend fun write(name: String, content: String) {
        val place = buildJsonObject {
            put("path", "/$name")
            put("mode", "overwrite")
            put("mute", true)
        }
        val headers = mapOf("Dropbox-API-Arg" to place.toString(), "Content-Type" to BYTES)
        calls.ask("POST", "$CONTENT/files/upload", headers, content).orFail()
    }

    override suspend fun delete(file: CloudFile) {
        val argument = buildJsonObject { put("path", file.key) }.toString()
        val answer = calls.ask("POST", "$API/files/delete_v2", JSON, argument)
        val gone = answer.status == 409 &&
            jsonOf(answer.text).text("error_summary").orEmpty().startsWith("path_lookup/not_found")
        if (!gone) answer.orFail()
    }

    private companion object {
        const val API = "https://api.dropboxapi.com/2"
        const val CONTENT = "https://content.dropboxapi.com/2"
    }
}

/** In the hidden folder of the app; it sees no other file in the person's Drive. */
private class DriveFiles(private val calls: Calls) : CloudFiles {
    override suspend fun list(): List<CloudFile> {
        val found = mutableListOf<CloudFile>()
        var page: String? = null
        do {
            val query = formOf(
                "spaces" to "appDataFolder",
                "pageSize" to "1000",
                "fields" to "nextPageToken,files(id,name)",
            ) + page?.let { "&" + formOf("pageToken" to it) }.orEmpty()
            val answer = calls.ask("GET", "$API/files?$query").listed("files")
            answer.items("files").mapNotNullTo(found) { file ->
                file.text("id")?.let { id -> file.text("name")?.let { CloudFile(id, it) } }
            }
            page = answer.text("nextPageToken")
        } while (page != null)
        return found
    }

    override suspend fun read(file: CloudFile): String =
        calls.ask("GET", "$API/files/${encoded(file.key)}?alt=media").orFail().text

    /** Always a new file: every backup has a name of its own. */
    override suspend fun write(name: String, content: String) {
        val about = buildJsonObject {
            put("name", name)
            put("parents", buildJsonArray { add(JsonPrimitive("appDataFolder")) })
        }
        // "Resumable" is the only way for more than 5 MB: first an address, then the content.
        val opened = calls.ask("POST", "$UPLOAD?uploadType=resumable", JSON, about.toString()).orFail()
        val address = opened.location ?: throw CloudException("No address to upload to")
        calls.ask("PUT", address, mapOf("Content-Type" to BYTES), content).orFail()
    }

    override suspend fun delete(file: CloudFile) {
        val answer = calls.ask("DELETE", "$API/files/${encoded(file.key)}")
        if (answer.status != 404) answer.orFail()
    }

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
    }
}
