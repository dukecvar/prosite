package dev.dukecvar.prosite.auth

import dev.dukecvar.prosite.AppConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseUrlEncodedParameters
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExternalClientsTest {
    private val config = AppConfig(
        port = 0, dbUrl = "", dbUser = "", dbPassword = "", staticDir = "",
        siteUrl = "https://example.com/",
        githubClientId = "cid", githubClientSecret = "csecret", turnstileSecretKey = "tsecret",
        githubWebBase = "https://gh.test", githubApiBase = "https://api.gh.test",
        turnstileVerifyUrl = "https://ts.test/verify",
    )
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private class Rec { val requests = mutableListOf<HttpRequestData>(); val bodies = mutableListOf<String>() }

    private fun client(rec: Rec = Rec(), h: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): HttpClient =
        HttpClient(MockEngine { req ->
            rec.requests += req
            rec.bodies += String(req.body.toByteArray())
            h(req)
        })

    private fun MockRequestHandleScope.ok(body: String) = respond(body, HttpStatusCode.OK, json)

    private fun gh(token: (MockRequestHandleScope) -> HttpResponseData, user: (MockRequestHandleScope) -> HttpResponseData, rec: Rec = Rec()) =
        client(rec) { req -> if (req.url.host == "gh.test") token(this) else user(this) }

    private suspend fun exchange(c: HttpClient) = KtorGitHubClient(config, c).exchange("thecode", "verifier")

    @Test
    fun `authorizeUrl has expected parameters`() {
        val url = KtorGitHubClient(config, client { ok("{}") }).authorizeUrl("st ate", "chal")
        assertTrue(url.startsWith("https://gh.test/login/oauth/authorize?"))
        assertTrue("client_id=cid" in url)
        assertTrue("redirect_uri=https%3A%2F%2Fexample.com%2Fapi%2Fauth%2Fgithub%2Fcallback" in url, url)
        assertTrue("code_challenge_method=S256" in url)
        assertTrue("code_challenge=chal" in url)
        assertTrue("state=st%20ate" in url || "state=st+ate" in url, url)
    }

    @Test
    fun `exchange happy path`() = runTest {
        val rec = Rec()
        val c = gh({ it.ok("""{"access_token":"tok123","token_type":"bearer"}""") }, { it.ok("""{"id":4242,"login":"x"}""") }, rec)
        assertEquals(4242L, exchange(c))
        val tokenReq = rec.requests[0]
        assertEquals(HttpMethod.Post, tokenReq.method)
        assertEquals("https://gh.test/login/oauth/access_token", tokenReq.url.toString())
        assertEquals("application/json", tokenReq.headers[HttpHeaders.Accept])
        val form = rec.bodies[0].parseUrlEncodedParameters()
        assertEquals("cid", form["client_id"])
        assertEquals("csecret", form["client_secret"])
        assertEquals("thecode", form["code"])
        assertEquals("https://example.com/api/auth/github/callback", form["redirect_uri"])
        assertEquals("verifier", form["code_verifier"])
        val userReq = rec.requests[1]
        assertEquals("https://api.gh.test/user", userReq.url.toString())
        assertEquals("Bearer tok123", userReq.headers[HttpHeaders.Authorization])
        assertEquals("application/vnd.github+json", userReq.headers[HttpHeaders.Accept])
        assertTrue(!userReq.headers[HttpHeaders.UserAgent].isNullOrBlank())
    }

    private val goodToken: (MockRequestHandleScope) -> HttpResponseData = { it.ok("""{"access_token":"tok123"}""") }
    private val goodUser: (MockRequestHandleScope) -> HttpResponseData = { it.ok("""{"id":1}""") }

    @Test
    fun `exchange returns null on failures`() = runTest {
        assertNull(exchange(gh({ it.respond("x", HttpStatusCode.InternalServerError) }, goodUser)))
        assertNull(exchange(gh({ it.ok("""{"error":"bad_verification_code"}""") }, goodUser)))
        assertNull(exchange(gh(goodToken, { it.respond("{}", HttpStatusCode.Unauthorized, json) })))
        assertNull(exchange(gh(goodToken, { it.ok("""{"login":"x"}""") })))
        assertNull(exchange(gh({ it.ok("not json") }, goodUser)))
        assertNull(exchange(gh(goodToken, { it.ok("not json") })))
        assertNull(exchange(client { throw IOException("boom") }))
    }

    @Test
    fun `turnstile success sends form`() = runTest {
        val rec = Rec()
        val v = KtorTurnstileVerifier(config, client(rec) { ok("""{"success":true}""") })
        assertTrue(v.verify("tok", "1.2.3.4"))
        assertEquals(HttpMethod.Post, rec.requests[0].method)
        assertEquals("https://ts.test/verify", rec.requests[0].url.toString())
        val form = rec.bodies[0].parseUrlEncodedParameters()
        assertEquals("tsecret", form["secret"])
        assertEquals("tok", form["response"])
        assertEquals("1.2.3.4", form["remoteip"])
    }

    @Test
    fun `turnstile omits remoteip when null`() = runTest {
        val rec = Rec()
        assertTrue(KtorTurnstileVerifier(config, client(rec) { ok("""{"success":true}""") }).verify("tok", null))
        assertNull(rec.bodies[0].parseUrlEncodedParameters()["remoteip"])
    }

    @Test
    fun `turnstile failures return false`() = runTest {
        assertFalse(KtorTurnstileVerifier(config, client { ok("""{"success":false}""") }).verify("t", null))
        assertFalse(KtorTurnstileVerifier(config, client { respond("x", HttpStatusCode.InternalServerError) }).verify("t", null))
        assertFalse(KtorTurnstileVerifier(config, client { ok("garbage") }).verify("t", null))
        assertFalse(KtorTurnstileVerifier(config, client { throw IOException("boom") }).verify("t", null))
    }

    @Test
    fun `defaultHttpClient builds`() {
        val c = defaultHttpClient()
        assertNotNull(c)
        c.close()
    }
}
