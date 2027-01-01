package eu.clearsubs.app.cloud

import eu.clearsubs.app.core.ExportSettings
import eu.clearsubs.app.core.PricePoint
import eu.clearsubs.app.core.Span
import eu.clearsubs.app.core.SpanUnit
import eu.clearsubs.app.core.encodeExport
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.data.ImportResult
import eu.clearsubs.app.data.Sub
import eu.clearsubs.app.data.buildExport
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A Dropbox folder in memory, which can also fail. */
class FakeCloud : Transport {
    val files = LinkedHashMap<String, String>()
    val log = mutableListOf<String>()
    @Volatile var offline = false
    var failUpload: Int? = null
    var loseAnswer = false
    var failDelete = false
    @Volatile var failList = false
    @Volatile var slowList = 0L
    var slow = 0L
    var onUpload: () -> Unit = {}
    private val running = AtomicInteger()
    var mostAtOnce = 0

    private fun String.field(name: String) = Json.parseToJsonElement(this).jsonObject.getValue(name).jsonPrimitive.content

    override fun send(request: HttpRequest): HttpResponse {
        if (offline) throw IOException("offline")
        val body = request.body?.let { String(it) }.orEmpty()
        val url = request.url
        if (url.endsWith("/oauth2/token")) {
            return HttpResponse(200, """{"access_token":"a","refresh_token":"r","expires_in":3600}""")
        }
        val operation = url.substringAfter("/files/")
        synchronized(this) { log += operation }
        return when (operation) {
            "list_folder" -> {
                Thread.sleep(slowList)
                if (failList) return HttpResponse(500)
                val entries = files.keys.joinToString(",") { """{".tag":"file","name":"$it"}""" }
                HttpResponse(200, """{"entries":[$entries],"has_more":false}""")
            }
            "upload" -> {
                mostAtOnce = max(mostAtOnce, running.incrementAndGet())
                onUpload()
                Thread.sleep(slow)
                running.decrementAndGet()
                failUpload?.let { return HttpResponse(it) }
                val name = request.headers.getValue("Dropbox-API-Arg").field("path").removePrefix("/")
                synchronized(this) { files[name] = body }
                if (loseAnswer) throw IOException("lost")
                HttpResponse(200, "{}")
            }
            "download" -> {
                val name = request.headers.getValue("Dropbox-API-Arg").field("path").removePrefix("/")
                files[name]?.let { HttpResponse(200, it) } ?: HttpResponse(409, """{"error_summary":"path/not_found/"}""")
            }
            "delete_v2" -> {
                if (failDelete) return HttpResponse(500)
                files.remove(body.field("path").removePrefix("/"))
                HttpResponse(200, "{}")
            }
            else -> HttpResponse(404)
        }
    }
}

class MemoryBlob : Blob {
    var bytes: ByteArray? = null
    var full = false
    override fun read() = bytes
    override fun write(bytes: ByteArray) {
        if (full) throw java.io.IOException("full")
        this.bytes = bytes
    }
}

object PlainSealer : Sealer {
    override fun seal(text: String) = text.toByteArray()
    override fun open(bytes: ByteArray) = String(bytes)
}

object NoGoogle : GoogleAccess {
    override fun available() = false
    override suspend fun authorize() = error("not used")
    override fun grantFrom(answer: android.content.Intent?) = null
    override fun forAccount(account: String) = Access { "g" }
    override fun accountOf(token: String, transport: Transport) = "me@example.org"
}

fun export(name: String, priced: Boolean = true): String {
    val day = LocalDate.of(2027, 1, 1)
    val sub = Sub(
        id = 1, name = name, categoryId = 1, interval = Span(1, SpanUnit.MONTHS), chargeAnchor = day,
        prices = if (priced) listOf(PricePoint(BigDecimal("1.00"), day)) else emptyList(),
    )
    return encodeExport(buildExport(listOf(sub), listOf(Category(1, "other", null, false)), ExportSettings("EUR", "09:00", false)))
}

class FakeData : BackupData {
    var text = export("Gym")
    var imported: String? = null
    var result: ImportResult = ImportResult.Imported(1)
    var onImport: suspend () -> Unit = {}
    override suspend fun export() = text
    override suspend fun import(text: String): ImportResult {
        onImport()
        if (result is ImportResult.Imported) imported = text
        return result
    }
}
