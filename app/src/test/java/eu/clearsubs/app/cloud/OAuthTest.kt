package eu.clearsubs.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthTest {
    private var now = 1_000_000L
    private var answer = HttpResponse(200, """{"access_token":"a","refresh_token":"r","expires_in":3600}""")
    private var sent = ""
    private val config = CloudConfig("kid", "ksecret", "dkey", googleRegistered = true)
    private val transport = Transport { sent = "${it.url} ${String(it.body!!)}"; answer }
    private val oauth = OAuth(config, "eu.clearsubs.app", transport) { now }

    @Test fun `the challenge is the one of the standard`() {
        // RFC 7636, appendix B.
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            challengeOf("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test fun `koofr page`() {
        val signIn = oauth.begin(CloudService.KOOFR)
        val page = oauth.pageFor(signIn)
        assertTrue(page.startsWith("https://app.koofr.net/oauth2/auth?"))
        assertTrue(page.contains("client_id=kid"))
        assertTrue(page.contains("response_type=code"))
        assertTrue(page.contains("scope=mounts.read%20files.read%20files.edit"))
        assertTrue(page.contains("redirect_uri=eu.clearsubs.app%3A%2F%2Foauth%2Fkoofr"))
        assertTrue(page.contains("state=${signIn.state}"))
        assertFalse(page.contains("ksecret"))
    }

    @Test fun `dropbox page`() {
        val signIn = oauth.begin(CloudService.DROPBOX)
        val page = oauth.pageFor(signIn)
        assertTrue(page.startsWith("https://www.dropbox.com/oauth2/authorize?"))
        assertTrue(page.contains("client_id=dkey"))
        assertTrue(page.contains("token_access_type=offline"))
        assertTrue(page.contains("redirect_uri=eu.clearsubs.app%3A%2F%2Foauth%2Fdropbox"))
        assertTrue(page.contains("code_challenge=${challengeOf(signIn.verifier)}"))
        assertTrue(page.contains("code_challenge_method=S256"))
        assertFalse(page.contains(signIn.verifier))
    }

    @Test fun `each sign-in has its own state`() {
        val first = oauth.begin(CloudService.DROPBOX)
        val second = oauth.begin(CloudService.DROPBOX)
        assertNotEquals(first.state, second.state)
        assertNotEquals(first.verifier, second.verifier)
    }

    @Test fun `codes become tokens`() {
        val signIn = oauth.begin(CloudService.DROPBOX)
        val tokens = oauth.exchange(signIn, "c o+de")
        assertEquals("a", tokens.access)
        assertEquals("r", tokens.refresh)
        assertEquals(now + 3_540_000, tokens.expiresAt)
        assertTrue(sent.startsWith("https://api.dropboxapi.com/oauth2/token "))
        assertTrue(sent.contains("grant_type=authorization_code"))
        assertTrue(sent.contains("code=c%20o%2Bde"))
        assertTrue(sent.contains("code_verifier=${signIn.verifier}"))

        oauth.exchange(oauth.begin(CloudService.KOOFR), "x")
        assertTrue(sent.startsWith("https://app.koofr.net/oauth2/token "))
        assertTrue(sent.contains("client_secret=ksecret"))
        assertFalse(sent.contains("code_verifier"))
    }

    @Test fun `a sign-in without a refresh token is no sign-in`() {
        answer = HttpResponse(200, """{"access_token":"a"}""")
        assertThrows(CloudException::class.java) { oauth.exchange(oauth.begin(CloudService.DROPBOX), "x") }
        // Renewing may keep the old one.
        assertEquals(null, oauth.renew(CloudService.DROPBOX, "r").refresh)
    }

    @Test fun `a sign-in waits ten minutes`() {
        val signIn = oauth.begin(CloudService.KOOFR)
        now += 10 * 60_000
        assertTrue(oauth.isFresh(signIn))
        now += 1
        assertFalse(oauth.isFresh(signIn))
        now = signIn.startedAt - 1
        assertFalse(oauth.isFresh(signIn))
    }

    @Test fun `a withdrawn grant is told from a failure`() {
        answer = HttpResponse(400, """{"error":"invalid_grant"}""")
        assertThrows(SignInNeededException::class.java) { oauth.renew(CloudService.KOOFR, "r") }
        for (other in listOf(HttpResponse(400, "?"), HttpResponse(500), HttpResponse(200, "[]"))) {
            answer = other
            assertThrows(CloudException::class.java) { oauth.renew(CloudService.KOOFR, "r") }
        }
    }
}
