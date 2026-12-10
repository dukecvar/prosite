package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.FakeGitHub
import dev.dukecvar.prosite.FakeSessionStore
import dev.dukecvar.prosite.MutableClock
import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.newAdminToken
import dev.dukecvar.prosite.sameOrigin
import dev.dukecvar.prosite.testConfig
import dev.dukecvar.prosite.testServices
import dev.dukecvar.prosite.withCookies
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthRoutesTest {
    private fun ApplicationTestBuilder.noRedirect(s: Services): HttpClient {
        application { module(s) }
        return createClient { followRedirects = false }
    }

    private fun HttpResponse.setCookies(name: String): List<String> =
        headers.getAll(HttpHeaders.SetCookie).orEmpty().filter { it.startsWith("$name=") }

    private fun HttpResponse.cookie(name: String): String? = setCookies(name).firstOrNull()

    private fun cookieValue(setCookie: String): String = setCookie.substringBefore(";").substringAfter("=")

    private fun assertOauthCleared(r: HttpResponse) {
        val c = assertNotNull(r.cookie(OAUTH_COOKIE), "oauth cookie must be cleared")
        assertTrue(c.contains("Max-Age=0"), c)
    }

    private suspend fun HttpClient.start(): Pair<String, String> {
        val r = get("/api/auth/github/start")
        val c = assertNotNull(r.cookie(OAUTH_COOKIE))
        val value = cookieValue(c)
        return value to value.substringBefore(".")
    }

    @Test
    fun `start redirects to github and sets oauth cookie`() = testApplication {
        val s = testServices(config = testConfig(env = mapOf("SITE_URL" to "http://localhost:8080")))
        val client = noRedirect(s)
        val r = client.get("/api/auth/github/start")
        assertEquals(HttpStatusCode.Found, r.status)
        assertTrue(r.headers[HttpHeaders.Location]!!.startsWith("https://github.test/authorize?state="))
        val c = assertNotNull(r.cookie(OAUTH_COOKIE))
        assertTrue(c.contains("HttpOnly"), c)
        assertTrue(c.contains("SameSite=Lax"), c)
        assertTrue(c.contains("Path=/api/auth"), c)
        assertTrue(c.contains("Max-Age=600"), c)
        assertFalse(c.contains("Secure"), c)
    }

    @Test
    fun `start sets Secure on https sites`() = testApplication {
        val s = testServices(config = testConfig(env = mapOf("SITE_URL" to "https://example.com")))
        val client = noRedirect(s)
        val c = assertNotNull(client.get("/api/auth/github/start").cookie(OAUTH_COOKIE))
        assertTrue(c.contains("Secure"), c)
    }

    @Test
    fun `start is 404 when login disabled`() = testApplication {
        val s = testServices(config = testConfig(without = setOf("GITHUB_CLIENT_SECRET")))
        val client = noRedirect(s)
        val r = client.get("/api/auth/github/start")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertTrue(r.bodyAsText().contains("login_disabled"))
        assertNull(r.cookie(OAUTH_COOKIE))
    }

    @Test
    fun `full login flow creates a hashed session`() = testApplication {
        val store = FakeSessionStore()
        val gh = FakeGitHub()
        val s = testServices(sessions = store, github = gh)
        val client = noRedirect(s)
        val (cookie, state) = client.start()
        val r = client.get("/api/auth/github/callback?code=c&state=$state") { withCookies(OAUTH_COOKIE to cookie) }
        assertEquals(HttpStatusCode.Found, r.status)
        assertEquals("/", r.headers[HttpHeaders.Location])
        assertEquals(cookie.substringAfter("."), gh.lastVerifier)
        val sc = assertNotNull(r.cookie(SESSION_COOKIE))
        assertTrue(sc.contains("HttpOnly"), sc)
        assertTrue(sc.contains("SameSite=Lax"), sc)
        assertTrue(sc.contains("Path=/;") || sc.endsWith("Path=/"), sc)
        assertTrue(sc.contains("Max-Age=604800"), sc)
        assertOauthCleared(r)
        val token = cookieValue(sc)
        assertFalse(store.storedKeys().contains(token))
        assertEquals(1, store.storedKeys().size)
        val me = client.get("/api/auth/me") { withCookies(SESSION_COOKIE to token) }
        assertEquals("""{"loggedIn":true,"loginEnabled":true}""", me.bodyAsText())
    }

    @Test
    fun `callback rejects bad state, missing cookie, missing code`() = testApplication {
        val client = noRedirect(testServices())
        val (cookie, state) = client.start()
        val cases = listOf(
            "wrong state" to client.get("/api/auth/github/callback?code=c&state=nope") { withCookies(OAUTH_COOKIE to cookie) },
            "missing state" to client.get("/api/auth/github/callback?code=c") { withCookies(OAUTH_COOKIE to cookie) },
            "no cookie" to client.get("/api/auth/github/callback?code=c&state=$state"),
            "no code" to client.get("/api/auth/github/callback?state=$state") { withCookies(OAUTH_COOKIE to cookie) },
            "garbage cookie" to client.get("/api/auth/github/callback?code=c&state=x") { withCookies(OAUTH_COOKIE to "garbage") },
            "empty cookie" to client.get("/api/auth/github/callback?code=c&state=") { withCookies(OAUTH_COOKIE to "") },
        )
        for ((name, r) in cases) {
            assertEquals(HttpStatusCode.BadRequest, r.status, name)
            assertTrue(r.bodyAsText().contains("invalid_state"), name)
            assertNull(r.cookie(SESSION_COOKIE), name)
            assertOauthCleared(r)
        }
    }

    @Test
    fun `callback with other github user is forbidden`() = testApplication {
        val store = FakeSessionStore()
        val client = noRedirect(testServices(sessions = store, github = FakeGitHub(userId = 999)))
        val (cookie, state) = client.start()
        val r = client.get("/api/auth/github/callback?code=c&state=$state") { withCookies(OAUTH_COOKIE to cookie) }
        assertEquals(HttpStatusCode.Forbidden, r.status)
        val body = r.bodyAsText()
        assertTrue(body.contains("Not authorized"))
        assertFalse(body.contains(state))
        assertNull(r.cookie(SESSION_COOKIE))
        assertTrue(store.storedKeys().isEmpty())
        assertOauthCleared(r)
    }

    @Test
    fun `callback with failed exchange is 502`() = testApplication {
        val client = noRedirect(testServices(github = FakeGitHub(fail = true)))
        val (cookie, state) = client.start()
        val r = client.get("/api/auth/github/callback?code=c&state=$state") { withCookies(OAUTH_COOKIE to cookie) }
        assertEquals(HttpStatusCode.BadGateway, r.status)
        assertTrue(r.bodyAsText().contains("login_failed"))
        assertNull(r.cookie(SESSION_COOKIE))
        assertOauthCleared(r)
    }

    @Test
    fun `me is false for no, garbage and expired sessions`() = testApplication {
        val clock = MutableClock()
        val s = testServices(clock = clock)
        val client = noRedirect(s)
        val expected = """{"loggedIn":false,"loginEnabled":true}"""
        assertEquals(expected, client.get("/api/auth/me").bodyAsText())
        assertEquals(expected, client.get("/api/auth/me") { withCookies(SESSION_COOKIE to "garbage") }.bodyAsText())
        val token = s.newAdminToken()
        clock.instant = clock.instant.plus(Duration.ofHours(13))
        assertEquals(expected, client.get("/api/auth/me") { withCookies(SESSION_COOKIE to token) }.bodyAsText())
    }

    @Test
    fun `me reports login disabled`() = testApplication {
        val client = noRedirect(testServices(config = testConfig(without = setOf("ADMIN_GITHUB_ID"))))
        assertEquals("""{"loggedIn":false,"loginEnabled":false}""", client.get("/api/auth/me").bodyAsText())
    }

    @Test
    fun `logout deletes session and clears cookie`() = testApplication {
        val s = testServices()
        val client = noRedirect(s)
        val token = s.newAdminToken()
        val r = client.post("/api/auth/logout") { sameOrigin(s.config); withCookies(SESSION_COOKIE to token) }
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("ok"))
        assertTrue(assertNotNull(r.cookie(SESSION_COOKIE)).contains("Max-Age=0"))
        val me = client.get("/api/auth/me") { withCookies(SESSION_COOKIE to token) }
        assertTrue(me.bodyAsText().contains("\"loggedIn\":false"))
    }

    @Test
    fun `logout without origin is forbidden and keeps session`() = testApplication {
        val s = testServices()
        val client = noRedirect(s)
        val token = s.newAdminToken()
        val r = client.post("/api/auth/logout") { withCookies(SESSION_COOKIE to token) }
        assertEquals(HttpStatusCode.Forbidden, r.status)
        val me = client.get("/api/auth/me") { withCookies(SESSION_COOKIE to token) }
        assertTrue(me.bodyAsText().contains("\"loggedIn\":true"))
    }

    @Test
    fun `logout without cookie is still ok`() = testApplication {
        val s = testServices()
        val client = noRedirect(s)
        val r = client.post("/api/auth/logout") { sameOrigin(s.config) }
        assertEquals(HttpStatusCode.OK, r.status)
    }

    @Test
    fun `me is private no-store`() = testApplication {
        val s = testServices()
        application { module(s) }
        val r = client.get("/api/auth/me")
        assertEquals("private, no-store", r.headers[HttpHeaders.CacheControl])
        assertEquals("Cookie", r.headers[HttpHeaders.Vary])
    }
}
