package eu.clearsubs.app.cloud

import eu.clearsubs.app.core.ExportSettings
import eu.clearsubs.app.data.ImportResult
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudBackupTest {
    private val cloud = FakeCloud()
    private val data = FakeData()
    private val blob = MemoryBlob()
    private var now = Instant.parse("2027-01-15T12:00:00Z")
    private val scheduled = AtomicInteger()
    private val store = LinkStore(blob, PlainSealer)
    private val config = CloudConfig(dropboxAppKey = "k")
    private val backup = CloudBackup(
        config = config,
        store = store,
        oauth = OAuth(config, "eu.test", cloud) { now.toEpochMilli() },
        google = NoGoogle,
        transport = cloud,
        deviceId = { "7f3a9c21" },
        prefix = "clearsubs",
        data = data,
        clock = { now },
        schedule = { scheduled.incrementAndGet() },
        cancelScheduled = {},
        log = { _, _ -> },
    )
    private val link get() = store.link.value!!

    private suspend fun connect(service: CloudService = CloudService.DROPBOX): Boolean? {
        val state = backup.signInPage(service).substringAfter("state=").substringBefore('&')
        return backup.finishSignIn("eu.test://oauth/${service.name.lowercase()}?code=c&state=$state")
    }

    private suspend fun setUp(password: String = "first-password") {
        connect()
        assertEquals(SaveResult.SAVED, backup.startWith(password))
    }

    private fun later() { now = now.plusSeconds(60) }

    private suspend fun newest() = backup.backups()!!.first()

    private suspend fun opened(password: String? = null) = backup.open(newest(), password)

    @Test fun `a first save that fails is planned again`() = runBlocking<Unit> {
        connect()
        cloud.offline = true
        assertEquals(SaveResult.FAILED, backup.startWith("first-password"))
        assertEquals(1, scheduled.get())
    }

    @Test fun `a manual save that finds the service full is planned again`() = runBlocking<Unit> {
        setUp()
        val before = scheduled.get()
        cloud.failUpload = 507
        later()
        backup.save(always = true)
        assertEquals(before + 1, scheduled.get())
    }

    @Test fun `the job's own attempt plans nothing, the system repeats it`() = runBlocking<Unit> {
        setUp()
        val before = scheduled.get()
        data.text = export("Pool")
        cloud.failUpload = 500
        later()
        assertEquals(SaveResult.FAILED, backup.save())
        assertEquals(before, scheduled.get())
    }

    @Test fun `a password that cannot be kept is not reported as saved`() = runBlocking<Unit> {
        setUp()
        blob.full = true
        later()
        assertEquals(SaveResult.FAILED, backup.changePassword("second-password"))
        assertEquals(1, cloud.files.size)
    }

    @Test fun `nothing is uploaded before a password is set`() = runBlocking<Unit> {
        assertEquals(true, connect())
        backup.changed()
        assertEquals(SaveResult.NOT_READY, backup.save(always = true))
        assertTrue(cloud.files.isEmpty())
        assertEquals(0, scheduled.get())
    }

    @Test fun `a stranger's answer counts for nothing`() = runBlocking<Unit> {
        val state = backup.signInPage(CloudService.DROPBOX).substringAfter("state=").substringBefore('&')
        assertNull(backup.finishSignIn("eu.test://oauth/dropbox?code=c&state=wrong"))
        assertEquals(false, backup.finishSignIn("eu.test://oauth/koofr?code=c&state=$state"))
        assertNull(store.link.value)
    }

    @Test fun `a saved backup opens again with its password`() = runBlocking<Unit> {
        setUp()
        assertEquals(listOf("clearsubs-20270115T120000Z-7f3a9c21.csbackup"), cloud.files.keys.toList())
        assertTrue("Gym" !in cloud.files.values.single())
        val ready = opened("first-password") as OpenResult.Ready
        assertEquals(data.text, ready.text)
        assertEquals(1, ready.subCount)
    }

    @Test fun `an unchanged state is not sent twice`() = runBlocking<Unit> {
        setUp()
        later()
        assertEquals(SaveResult.UNCHANGED, backup.save())
        assertEquals(1, cloud.files.size)
    }

    @Test fun `save now always sends`() = runBlocking<Unit> {
        setUp()
        later()
        assertEquals(SaveResult.SAVED, backup.save(always = true))
        assertEquals(2, cloud.files.size)
    }

    @Test fun `text that cannot be read back is not uploaded`() = runBlocking<Unit> {
        setUp()
        data.text = export("Gym", priced = false)
        later()
        assertEquals(SaveResult.FAILED, backup.save())
        assertEquals(1, cloud.files.size)
    }

    private fun fill(count: Int) = repeat(count) {
        cloud.files["clearsubs-202701%02dT080000Z-7f3a9c21.csbackup".format(it + 1)] = "old"
    }

    @Test fun `older backups go only after the new one arrived`() = runBlocking<Unit> {
        setUp()
        cloud.files.clear()
        fill(14)
        cloud.log.clear()
        cloud.failUpload = 500
        data.text = export("New")
        assertEquals(SaveResult.FAILED, backup.save())
        assertTrue("delete_v2" !in cloud.log)
        assertEquals(CloudProblem.NO_ANSWER, link.problem)

        cloud.failUpload = null
        assertEquals(SaveResult.SAVED, backup.save())
        assertEquals("upload", cloud.log.first { it == "upload" || it == "delete_v2" })
        // Ten newest; they are also the ten newest days here.
        assertEquals(10, cloud.files.size)
        assertNull(link.problem)
    }

    @Test fun `lost answer keeps every older backup`() = runBlocking<Unit> {
        setUp()
        cloud.files.clear()
        fill(14)
        cloud.loseAnswer = true
        data.text = export("New")
        assertEquals(SaveResult.FAILED, backup.save())
        assertEquals(15, cloud.files.size)
    }

    @Test fun `a failing clean-up still counts as saved`() = runBlocking<Unit> {
        setUp()
        fill(14)
        cloud.failDelete = true
        data.text = export("New")
        later()
        assertEquals(SaveResult.SAVED, backup.save())
        assertNull(link.problem)
    }

    @Test fun `two saves never overlap`() = runBlocking<Unit> {
        setUp()
        cloud.slow = 100
        later()
        List(2) { async(Dispatchers.IO) { backup.save(always = true) } }.awaitAll()
        assertEquals(1, cloud.mostAtOnce)
    }

    @Test fun `a change during a save is saved afterwards`() = runBlocking<Unit> {
        setUp()
        val started = CountDownLatch(1)
        cloud.onUpload = { started.countDown() }
        cloud.slow = 300
        later()
        data.text = export("One")
        val saving = launch(Dispatchers.IO) { backup.save() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val before = scheduled.get()
        data.text = export("Two")
        backup.changed()
        assertEquals(before, scheduled.get())
        saving.join()
        assertEquals(before + 1, scheduled.get())
    }

    @Test fun `a save that outlives its connection changes nothing`() = runBlocking<Unit> {
        setUp()
        val started = CountDownLatch(1)
        cloud.onUpload = { started.countDown() }
        cloud.slow = 200
        later()
        data.text = export("One")
        val saving = launch(Dispatchers.IO) { backup.save() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        backup.disconnect()
        saving.join()
        assertNull(store.link.value)
    }

    @Test fun `a new password sends a backup at once`() = runBlocking<Unit> {
        setUp()
        later()
        assertEquals(SaveResult.SAVED, backup.changePassword("second-password"))
        assertEquals(2, cloud.files.size)
        // A phone that only knows one password: the new file needs the new one.
        backup.disconnect()
        connect()
        assertEquals(OpenResult.WrongPassword, opened("first-password"))
        assertTrue(opened("second-password") is OpenResult.Ready)
    }

    @Test fun `leaving the screen does not drop a new password`() = runBlocking<Unit> {
        setUp()
        val old = link.key
        later()
        launch(start = CoroutineStart.UNDISPATCHED) { backup.changePassword("second-password") }.cancelAndJoin()
        assertNotEquals(old, link.key)
        assertTrue(opened("second-password") is OpenResult.Ready)
    }

    @Test fun `leaving the screen does not stop a restore halfway`() = runBlocking<Unit> {
        setUp()
        val ready = opened() as OpenResult.Ready
        backup.disconnect()
        connect()
        data.onImport = { delay(50) }
        launch(start = CoroutineStart.UNDISPATCHED) { backup.restore(ready) }.cancelAndJoin()
        assertEquals(ready.text, data.imported)
        assertEquals(ready.key, link.key)
    }

    @Test fun `offline the new password is used next time`() = runBlocking<Unit> {
        setUp()
        cloud.offline = true
        later()
        assertEquals(SaveResult.FAILED, backup.changePassword("second-password"))
        assertNull(link.savedPrint)
        cloud.offline = false
        later()
        assertEquals(SaveResult.SAVED, backup.save())
        assertTrue(opened("second-password") is OpenResult.Ready)
    }

    @Test fun `the stored key opens without asking`() = runBlocking<Unit> {
        setUp()
        assertTrue(opened() is OpenResult.Ready)
    }

    @Test fun `an older password is asked for`() = runBlocking<Unit> {
        setUp()
        val old = newest()
        later()
        backup.changePassword("second-password")
        assertEquals(OpenResult.PasswordNeeded, backup.open(old, null))
        assertTrue(backup.open(old, "first-password") is OpenResult.Ready)
    }

    @Test fun `restoring at connect keeps the password`() = runBlocking<Unit> {
        setUp()
        backup.disconnect()
        connect()
        assertEquals(OpenResult.PasswordNeeded, opened())
        val ready = opened("first-password") as OpenResult.Ready
        assertEquals(ImportResult.Imported(1), backup.restore(ready))
        assertEquals(ready.text, data.imported)
        assertEquals(ready.key, link.key)
    }

    @Test fun `a failed import sets no key`() = runBlocking<Unit> {
        setUp()
        backup.disconnect()
        connect()
        val ready = opened("first-password") as OpenResult.Ready
        data.result = ImportResult.Malformed("x")
        backup.restore(ready)
        assertNull(link.key)
    }

    @Test fun `what is no backup is told apart`() = runBlocking<Unit> {
        setUp()
        val saved = newest()
        cloud.files[saved.file.name] = "junk"
        assertEquals(OpenResult.NotABackup, backup.open(saved, null))
        cloud.files[saved.file.name] = """{"format":"clearsubs-backup","version":2}"""
        assertEquals(OpenResult.TooNew, backup.open(saved, null))
        cloud.offline = true
        assertEquals(OpenResult.NoAnswer, backup.open(saved, null))
        assertNull(backup.backups())
    }

    @Test fun `signing in again to the same service keeps the key`() = runBlocking<Unit> {
        setUp()
        val key = link.key
        connect()
        assertEquals(key, link.key)
    }

    @Test fun `signing in to another service does not`() = runBlocking<Unit> {
        setUp()
        assertTrue(backup.finishGoogle("token"))
        assertNull(link.key)
        assertEquals("me@example.org", link.account)
    }

    @Test fun `deleting removes one backup`() = runBlocking<Unit> {
        setUp()
        assertTrue(backup.delete(newest()))
        assertTrue(cloud.files.isEmpty())
    }

    @Test fun hints() {
        val ready = CloudLink(CloudService.DROPBOX, key = BackupKey("s", 600_000, "k"))
        assertNull(hintFor(null, now))
        assertEquals(CloudHint.UNFINISHED, hintFor(ready.copy(key = null), now))
        assertEquals(CloudHint.SIGN_IN_AGAIN, hintFor(ready.copy(problem = CloudProblem.SIGN_IN_AGAIN), now))
        assertEquals(CloudHint.STORAGE_FULL, hintFor(ready.copy(problem = CloudProblem.STORAGE_FULL), now))
        assertNull(hintFor(ready.copy(problem = CloudProblem.NO_ANSWER), now))
        val since = now.minus(Duration.ofDays(3))
        assertNull(hintFor(ready.copy(pendingSince = since.toEpochMilli()), now))
        assertEquals(CloudHint.OVERDUE, hintFor(ready.copy(pendingSince = since.toEpochMilli() - 1000), now))
    }

    @Test fun `pending starts with the first unsaved change`() = runBlocking<Unit> {
        setUp()
        assertNull(link.pendingSince)
        cloud.offline = true
        data.text = export("Changed")
        later()
        backup.changed()
        val since = link.pendingSince
        assertEquals(now.toEpochMilli(), since)
        later()
        backup.changed()
        assertEquals(since, link.pendingSince)
        assertNotEquals(since, now.toEpochMilli())
        cloud.offline = false
        assertEquals(SaveResult.SAVED, backup.save())
        assertNull(link.pendingSince)
    }

    @Test fun `an unchanged state does not count as pending`() = runBlocking<Unit> {
        setUp()
        later()
        backup.changed()
        assertNull(link.pendingSince)
    }

    @Test fun `a full storage is remembered`() = runBlocking<Unit> {
        setUp()
        cloud.failUpload = 507
        data.text = export("New")
        later()
        assertEquals(SaveResult.STORAGE_FULL, backup.save())
        assertEquals(CloudProblem.STORAGE_FULL, link.problem)
    }
}
