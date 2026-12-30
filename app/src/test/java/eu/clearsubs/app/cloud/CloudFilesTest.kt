package eu.clearsubs.app.cloud

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The requests as the services document them, against answers written down here. */
class CloudFilesTest {
    private val requests = mutableListOf<HttpRequest>()
    private val answers = mutableListOf<HttpResponse>()
    private val transport = Transport { request -> requests += request; answers.removeAt(0) }
    private val refused = mutableListOf<String?>()
    private val access = Access { old -> refused += old; if (old == null) "first" else "second" }

    private fun files(service: CloudService) = cloudFiles(service, access, transport)

    private fun answer(status: Int, text: String = "{}", location: String? = null) {
        answers += HttpResponse(status, text, location)
    }

    private val HttpRequest.sent get() = String(body!!, Charsets.UTF_8)

    private fun HttpRequest.query(): Map<String, String> = URI(url).rawQuery.split("&").associate {
        val (name, value) = it.split("=")
        name to URLDecoder.decode(value, "UTF-8")
    }

    private fun HttpRequest.path() = url.substringBefore('?')

    private val places = """{"places":[{"id":"other","isPrimary":false},{"id":"m-1","isPrimary":true}]}"""

    @Test fun `koofr makes the folder for the first file`() = runBlocking<Unit> {
        answer(200, places)
        answer(404)
        answer(409) // made by another device in the meantime
        answer(200)

        files(CloudService.KOOFR).write("a.csbackup", "{\"ü\":1}")

        assertEquals(
            listOf(
                "https://app.koofr.net/api/v2.1/places",
                "https://app.koofr.net/content/api/v2.1/mounts/m-1/files/put",
                "https://app.koofr.net/api/v2.1/mounts/m-1/files/folder",
                "https://app.koofr.net/content/api/v2.1/mounts/m-1/files/put",
            ),
            requests.map { it.path() },
        )
        assertEquals(listOf("GET", "POST", "POST", "POST"), requests.map { it.method })
        assertEquals("""{"name":"clearsubs"}""", requests[2].sent)
        assertEquals("/", requests[2].query()["path"])
        val put = requests[3]
        assertEquals(
            mapOf("path" to "/clearsubs", "filename" to "a.csbackup", "autorename" to "false", "overwrite" to "true"),
            put.query(),
        )
        val boundary = put.headers.getValue("Content-Type").substringAfter("boundary=")
        assertTrue(put.sent.startsWith("--$boundary\r\n"))
        assertTrue(put.sent.contains("Content-Type: application/octet-stream\r\n\r\n{\"ü\":1}\r\n--$boundary--"))
        assertEquals("Bearer first", put.headers["Authorization"])
    }

    @Test fun `koofr uses the primary storage`() = runBlocking<Unit> {
        answer(200, places)
        answer(200, """{"files":[]}""")
        files(CloudService.KOOFR).list()
        assertEquals("https://app.koofr.net/api/v2.1/mounts/m-1/files/list", requests[1].path())
        assertEquals("/clearsubs", requests[1].query()["path"])
    }

    @Test fun `koofr lists reads and deletes`() = runBlocking<Unit> {
        val koofr = files(CloudService.KOOFR)
        answer(200, places)
        answer(200, """{"files":[{"name":"a.csbackup","type":"file"},{"name":"sub","type":"dir"}]}""")
        val file = koofr.list().single()
        assertEquals(CloudFile("/clearsubs/a.csbackup", "a.csbackup"), file)

        answer(200, "text")
        assertEquals("text", koofr.read(file))
        assertEquals("GET", requests.last().method)
        assertEquals("https://app.koofr.net/content/api/v2.1/mounts/m-1/files/get/a.csbackup", requests.last().path())
        assertEquals("/clearsubs/a.csbackup", requests.last().query()["path"])

        answer(404)
        koofr.delete(file)
        assertEquals("DELETE", requests.last().method)
        assertEquals("/clearsubs/a.csbackup", requests.last().query()["path"])
    }

    @Test fun `a missing koofr folder is an empty list`() = runBlocking<Unit> {
        answer(200, places)
        answer(404)
        assertEquals(emptyList<CloudFile>(), files(CloudService.KOOFR).list())
    }

    @Test fun `dropbox follows every page`() = runBlocking<Unit> {
        answer(200, """{"entries":[{".tag":"file","name":"a"}],"cursor":"c1","has_more":true}""")
        answer(200, """{"entries":[{".tag":"folder","name":"x"},{".tag":"file","name":"b"}],"cursor":"c2","has_more":false}""")
        assertEquals(listOf(CloudFile("/a", "a"), CloudFile("/b", "b")), files(CloudService.DROPBOX).list())
        assertEquals("https://api.dropboxapi.com/2/files/list_folder", requests[0].url)
        assertEquals("""{"path":""}""", requests[0].sent)
        assertEquals("https://api.dropboxapi.com/2/files/list_folder/continue", requests[1].url)
        assertEquals("""{"cursor":"c1"}""", requests[1].sent)
        assertEquals("application/json", requests[1].headers["Content-Type"])
    }

    @Test fun `dropbox writes reads and deletes`() = runBlocking<Unit> {
        val dropbox = files(CloudService.DROPBOX)
        val file = CloudFile("/a", "a")
        answer(200)
        dropbox.write("a", "text")
        assertEquals("POST", requests[0].method)
        assertEquals("https://content.dropboxapi.com/2/files/upload", requests[0].url)
        assertEquals("""{"path":"/a","mode":"overwrite","mute":true}""", requests[0].headers["Dropbox-API-Arg"])
        assertEquals("application/octet-stream", requests[0].headers["Content-Type"])
        assertEquals("text", requests[0].sent)

        answer(200, "text")
        assertEquals("text", dropbox.read(file))
        assertEquals("https://content.dropboxapi.com/2/files/download", requests[1].url)
        assertEquals("""{"path":"/a"}""", requests[1].headers["Dropbox-API-Arg"])
        assertEquals("application/octet-stream", requests[1].headers["Content-Type"])

        answer(409, """{"error_summary":"path_lookup/not_found/.."}""")
        dropbox.delete(file)
        assertEquals("https://api.dropboxapi.com/2/files/delete_v2", requests[2].url)
        assertEquals("""{"path":"/a"}""", requests[2].sent)
        answer(409, """{"error_summary":"path_write/no_write_permission/.."}""")
        fails<CloudException> { dropbox.delete(file) }
    }

    @Test fun `drive uses only the hidden folder`() = runBlocking<Unit> {
        val drive = files(CloudService.GOOGLE_DRIVE)
        answer(200, """{"files":[{"id":"1","name":"a"}]}""")
        val file = drive.list().single()
        assertEquals(CloudFile("1", "a"), file)
        assertEquals("https://www.googleapis.com/drive/v3/files", requests[0].path())
        assertEquals("appDataFolder", requests[0].query()["spaces"])

        val address = "https://www.googleapis.com/upload/drive/v3/files?upload_id=u"
        answer(200, "", address)
        answer(200)
        drive.write("b", "text")
        assertEquals("POST", requests[1].method)
        assertEquals("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable", requests[1].url)
        assertEquals("""{"name":"b","parents":["appDataFolder"]}""", requests[1].sent)
        assertEquals("PUT", requests[2].method)
        assertEquals(address, requests[2].url)
        assertEquals("text", requests[2].sent)

        answer(200, "text")
        assertEquals("text", drive.read(file))
        assertEquals("https://www.googleapis.com/drive/v3/files/1?alt=media", requests[3].url)

        answer(404)
        drive.delete(file)
        assertEquals("DELETE", requests[4].method)
        assertEquals("https://www.googleapis.com/drive/v3/files/1", requests[4].url)
    }

    @Test fun `drive follows every page`() = runBlocking<Unit> {
        answer(200, """{"files":[{"id":"1","name":"a"}],"nextPageToken":"p2"}""")
        answer(200, """{"files":[{"id":"2","name":"b"}]}""")
        assertEquals(listOf("a", "b"), files(CloudService.GOOGLE_DRIVE).list().map { it.name })
        assertEquals("p2", requests[1].query()["pageToken"])
    }

    @Test fun `a refused token is renewed once`() = runBlocking<Unit> {
        answer(401)
        answer(200, "text")
        assertEquals("text", files(CloudService.DROPBOX).read(CloudFile("/a", "a")))
        assertEquals(listOf(null, "first"), refused)
        assertEquals("Bearer second", requests[1].headers["Authorization"])

        answer(401)
        answer(401)
        fails<SignInNeededException> { files(CloudService.DROPBOX).read(CloudFile("/a", "a")) }
    }

    @Test fun `a full storage is told apart`() {
        val full = listOf(
            CloudService.KOOFR to HttpResponse(507),
            CloudService.DROPBOX to HttpResponse(409, """{"error_summary":"path/insufficient_space/.."}"""),
            CloudService.GOOGLE_DRIVE to HttpResponse(403, """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}"""),
        )
        for ((service, response) in full) {
            answers.clear()
            if (service == CloudService.KOOFR) answer(200, places)
            answers += response
            fails<StorageFullException> { files(service).write("a", "text") }
        }
        answers.clear()
        answer(403, """{"error":{"errors":[{"reason":"rateLimitExceeded"}]}}""")
        val error = fails<CloudException> { files(CloudService.GOOGLE_DRIVE).write("a", "text") }
        assertTrue(error !is StorageFullException)
    }

    @Test fun `an error is never taken for a file`() {
        for (service in CloudService.entries) {
            answers.clear()
            if (service == CloudService.KOOFR) answer(200, places)
            answer(500, "broken")
            fails<CloudException> { files(service).read(CloudFile("/a", "a")) }
            answers.clear()
            if (service == CloudService.KOOFR) answer(200, places)
            answer(500)
            fails<CloudException> { files(service).list() }
        }
    }

    @Test fun `an answer over 10 MB is refused`() {
        val limit = 10 * 1024 * 1024
        assertEquals(limit, readLimited(ByteArrayInputStream(ByteArray(limit) { 'a'.code.toByte() })).length)
        assertThrows(IOException::class.java) { readLimited(ByteArrayInputStream(ByteArray(limit + 1))) }
    }

    @Test fun `the transport leads nowhere else`() {
        val elsewhere = listOf(
            "http://app.koofr.net/api",
            "https://example.org/",
            "https://app.koofr.net.example.org/",
            "https://user@app.koofr.net/",
            "https://app.koofr.net:8443/",
        )
        for (url in elsewhere) {
            assertThrows(IllegalArgumentException::class.java) { HttpsTransport.send(HttpRequest("GET", url)) }
        }
    }

    @Test fun `only registered services are offered`() {
        assertEquals(emptyList<CloudService>(), CloudConfig().services)
        assertEquals(
            listOf(CloudService.GOOGLE_DRIVE, CloudService.DROPBOX),
            CloudConfig(dropboxAppKey = "key", googleRegistered = true).services,
        )
        // Koofr needs both halves.
        assertEquals(emptyList<CloudService>(), CloudConfig(koofrClientId = "id").services)
    }

    private inline fun <reified T : Throwable> fails(noinline block: suspend () -> Unit): T =
        assertThrows(T::class.java) { runBlocking { block() } }
}
