package eu.clearsubs.app.cloud

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class LinkStoreTest {
    private class MemoryBlob : Blob {
        var bytes: ByteArray? = null
        override fun read() = bytes
        override fun write(bytes: ByteArray) { this.bytes = bytes }
    }

    private object PlainSealer : Sealer {
        override fun seal(text: String) = text.toByteArray()
        override fun open(bytes: ByteArray) = String(bytes)
    }

    private val blob = MemoryBlob()
    private fun store() = LinkStore(blob, PlainSealer)
    private val signIn = SignIn(CloudService.DROPBOX, "state-1", "verifier-1", 5)
    private val link = CloudLink(
        CloudService.DROPBOX,
        accessToken = "access-secret",
        refreshToken = "refresh-secret",
        key = BackupKey("salt", 600_000, "key-secret"),
    )

    @Test fun `a sign-in survives a new process`() {
        store().begin(signIn)
        assertEquals(signIn, store().takeSignIn("state-1"))
    }

    @Test fun `each sign-in counts once`() {
        val store = store()
        store.begin(signIn)
        assertNull(store.takeSignIn("other"))
        assertEquals(signIn, store.takeSignIn("state-1"))
        assertNull(store.takeSignIn("state-1"))
    }

    @Test fun `an update for a cut connection does nothing`() {
        val store = store()
        store.connect(link)
        store.update(link.id) { it.copy(account = "me") }
        assertEquals("me", store.link.value?.account)
        store.disconnect()
        store.update(link.id) { it.copy(account = "again") }
        assertNull(store.link.value)
        assertNull(store().link.value)
    }

    @Test fun `a file that cannot be read means not connected`() {
        blob.bytes = "not json".toByteArray()
        assertNull(store().link.value)
        val refusing = object : Sealer by PlainSealer {
            override fun open(bytes: ByteArray): String? = null
        }
        store().connect(link)
        assertNull(LinkStore(blob, refusing).link.value)
    }

    @Test fun `disconnecting forgets tokens and key`() {
        val store = store()
        store.connect(link)
        store.disconnect()
        val left = String(blob.bytes!!)
        for (secret in listOf("access-secret", "refresh-secret", "key-secret")) assertFalse(secret in left)
    }

    @Test fun `no secret shows up in a description`() {
        val described = "$link ${link.key} $signIn"
        for (secret in listOf("access-secret", "refresh-secret", "key-secret", "verifier-1", "state-1")) {
            assertFalse(secret in described)
        }
    }

    @Test fun `tokens are renewed once for two askers`() = runBlocking<Unit> {
        val asked = AtomicInteger()
        var answer = """{"access_token":"new","refresh_token":"next","expires_in":3600}"""
        val transport = Transport { asked.incrementAndGet(); Thread.sleep(50); HttpResponse(200, answer) }
        val store = store()
        store.connect(link)
        val access = OAuthAccess(link, store, OAuth(CloudConfig(dropboxAppKey = "k"), "eu.test", transport) { 0 }) { 0 }

        val tokens = List(2) { async(Dispatchers.IO) { access.token("access-secret") } }.awaitAll()
        assertEquals(listOf("new", "new"), tokens)
        assertEquals(1, asked.get())
        assertEquals("next", store.link.value?.refreshToken)

        // Without a new refresh token the old one stays.
        answer = """{"access_token":"newer"}"""
        assertEquals("newer", access.token("new"))
        assertEquals("next", store.link.value?.refreshToken)
    }
}
