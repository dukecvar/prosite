package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.FakeTurnstile
import dev.dukecvar.prosite.auth.TurnstileVerifier
import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.sameOrigin
import dev.dukecvar.prosite.testConfig
import dev.dukecvar.prosite.testServices
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CaptchaRoutesTest {
    private fun HttpResponse.captchaCookie(): String? =
        headers.getAll(HttpHeaders.SetCookie).orEmpty().firstOrNull { it.startsWith("$CAPTCHA_COOKIE=") }

    private suspend fun io.ktor.client.HttpClient.verify(s: Services, body: String, origin: Boolean = true) =
        post("/api/captcha/verify") {
            if (origin) sameOrigin(s.config)
            header("X-Forwarded-For", "203.0.113.9")
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(body)
        }

    @Test
    fun `valid token sets the pass cookie`() = testApplication {
        val t = FakeTurnstile()
        val s = testServices(turnstile = t)
        application { module(s) }
        val r = client.verify(s, """{"token":"tok123"}""")
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("ok"))
        val c = assertNotNull(r.captchaCookie())
        assertTrue(c.contains("HttpOnly"), c)
        assertTrue(c.contains("SameSite=Lax"), c)
        assertTrue(c.contains("Max-Age=86400"), c)
        assertTrue(c.contains("Path=/"), c)
        assertEquals("tok123", t.lastToken)
        assertEquals("203.0.113.9", t.lastIp)
        val value = c.substringBefore(";").substringAfter("=")
        assertTrue(s.captchaPass!!.isValid(value, s.clock.instant()))
    }

    @Test
    fun `failed verification is 403 without cookie`() = testApplication {
        val s = testServices(turnstile = FakeTurnstile(ok = false))
        application { module(s) }
        val r = client.verify(s, """{"token":"bad"}""")
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertTrue(r.bodyAsText().contains("captcha_failed"))
        assertNull(r.captchaCookie())
    }

    @Test
    fun `blank token is 422 and never reaches turnstile`() = testApplication {
        val t = FakeTurnstile()
        val s = testServices(turnstile = t)
        application { module(s) }
        val r = client.verify(s, """{"token":"   "}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, r.status)
        assertTrue(r.bodyAsText().contains("\"token\""))
        assertNull(t.lastToken)
        assertNull(r.captchaCookie())
    }

    @Test
    fun `malformed json is 400`() = testApplication {
        val s = testServices()
        application { module(s) }
        assertEquals(HttpStatusCode.BadRequest, client.verify(s, "{nope").status)
    }

    @Test
    fun `missing origin is 403 forbidden`() = testApplication {
        val s = testServices()
        application { module(s) }
        val r = client.verify(s, """{"token":"x"}""", origin = false)
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertTrue(r.bodyAsText().contains("forbidden"))
    }

    @Test
    fun `disabled captcha is 404`() = testApplication {
        val s = testServices(config = testConfig(without = setOf("TURNSTILE_SITE_KEY")))
        application { module(s) }
        val r = client.verify(s, """{"token":"x"}""")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertTrue(r.bodyAsText().contains("captcha_disabled"))
    }

    @Test
    fun `turnstile outage is 403 not 500`() = testApplication {
        val boom = object : TurnstileVerifier {
            override suspend fun verify(token: String, remoteIp: String?): Boolean = throw IOException("down")
        }
        val s = testServices()
        val s2 = Services(s.content, s.config, s.sessions, s.messages, s.github, boom, clock = s.clock)
        application { module(s2) }
        val r = client.verify(s2, """{"token":"x"}""")
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertTrue(r.bodyAsText().contains("captcha_failed"))
        assertNull(r.captchaCookie())
    }

    @Test
    fun `oversized verify body is 413 and never reaches turnstile`() = testApplication {
        val t = FakeTurnstile()
        val s = testServices(turnstile = t)
        application { module(s) }
        val r = client.verify(s, """{"token":"${"x".repeat(20_000)}"}""")
        assertEquals(HttpStatusCode.PayloadTooLarge, r.status)
        assertNull(r.captchaCookie())
        assertNull(t.lastToken)
        assertEquals(HttpStatusCode.OK, client.verify(s, """{"token":"x"}""").status)
    }
}
