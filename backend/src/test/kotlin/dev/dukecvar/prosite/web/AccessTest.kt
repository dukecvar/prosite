package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.testConfig
import dev.dukecvar.prosite.testServices
import dev.dukecvar.prosite.MutableClock
import dev.dukecvar.prosite.newAdminToken
import dev.dukecvar.prosite.newCaptchaCookie
import dev.dukecvar.prosite.sameOrigin
import dev.dukecvar.prosite.withCookies
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@Serializable
private data class Body(val a: String)

private fun ApplicationTestBuilder.setup(services: Services) {
    application {
        module(services)
        routing {
            get("/probe/viewer") {
                val v = services.viewer(call)
                call.respondText("${v.admin},${v.verified}")
            }
            get("/probe/ip") { call.respondText(call.clientIp(services.config)) }
            post("/api/probe/body") {
                val b = call.receive<Body>()
                call.respondText(b.a)
            }
            post("/probe/body") {
                val b = call.receive<Body>()
                call.respondText(b.a)
            }
            get("/probe/admin") {
                if (!requireAdmin(services)) return@get
                call.respondText("ok")
            }
        }
    }
}

class AccessTest {
    private suspend fun ApplicationTestBuilder.viewerOf(vararg cookies: Pair<String, String>): String {
        val r = client.get("/probe/viewer") { withCookies(*cookies) }
        assertEquals(HttpStatusCode.OK, r.status)
        return r.bodyAsText()
    }

    @Test
    fun `no cookies is anonymous`() = testApplication {
        setup(testServices())
        assertEquals("false,false", viewerOf())
    }

    @Test
    fun `valid session cookie is admin and verified`() = testApplication {
        val s = testServices()
        setup(s)
        assertEquals("true,true", viewerOf(SESSION_COOKIE to s.newAdminToken()))
    }

    @Test
    fun `valid captcha cookie is verified only`() = testApplication {
        val s = testServices()
        setup(s)
        assertEquals("false,true", viewerOf(CAPTCHA_COOKIE to s.newCaptchaCookie()))
    }

    @Test
    fun `garbage cookies never throw`() = testApplication {
        setup(testServices())
        for ((n, v) in listOf(
            SESSION_COOKIE to "zzz",
            CAPTCHA_COOKIE to "abc.def",
            CAPTCHA_COOKIE to "",
            SESSION_COOKIE to "",
            SESSION_COOKIE to "x".repeat(5000),
            CAPTCHA_COOKIE to "9".repeat(5000),
        )) {
            assertEquals("false,false", viewerOf(n to v), "cookie $n")
        }
    }

    @Test
    fun `expired session is anonymous`() = testApplication {
        val clock = MutableClock()
        val s = testServices(clock = clock)
        setup(s)
        val token = s.newAdminToken()
        clock.instant = clock.instant.plus(Duration.ofHours(13))
        assertEquals("false,false", viewerOf(SESSION_COOKIE to token))
    }

    @Test
    fun `login disabled means no admin`() = testApplication {
        val s = testServices(config = testConfig(without = setOf("GITHUB_CLIENT_ID")))
        setup(s)
        val token = s.newAdminToken()
        assertEquals("false,false", viewerOf(SESSION_COOKIE to token))
    }

    @Test
    fun `captcha disabled means not verified`() = testApplication {
        val s = testServices(config = testConfig(without = setOf("TURNSTILE_SECRET_KEY")))
        setup(s)
        // newCaptchaCookie uses the cookie secret directly, so it works without turnstile configured
        assertEquals("false,false", viewerOf(CAPTCHA_COOKIE to s.newCaptchaCookie()))
    }

    @Test
    fun `requireAdmin responds 401 for anonymous and passes admin`() = testApplication {
        val s = testServices()
        setup(s)
        val r = client.get("/probe/admin")
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertTrue(r.bodyAsText().contains("\"error\":\"unauthorized\""))
        val ok = client.get("/probe/admin") { withCookies(SESSION_COOKIE to s.newAdminToken()) }
        assertEquals("ok", ok.bodyAsText())
    }

    @Test
    fun `origin guard rejects missing or foreign origins on api writes`() = testApplication {
        setup(testServices())
        for (origin in listOf(null, "https://evil.example", "https://dukecvar.dev.evil.example", "http://dukecvar.dev")) {
            val r = client.post("/api/anything") { if (origin != null) header("Origin", origin) }
            assertEquals(HttpStatusCode.Forbidden, r.status, "origin $origin")
            assertTrue(r.bodyAsText().contains("\"error\":\"forbidden\""))
        }
    }

    @Test
    fun `origin guard stops the pipeline so the route does not run`() = testApplication {
        setup(testServices())
        val r = client.post("/api/probe/body") {
            contentType(ContentType.Application.Json)
            setBody("""{"a":"ran"}""")
        }
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertTrue(!r.bodyAsText().contains("ran"))
    }

    @Test
    fun `same origin reaches the route`() = testApplication {
        val s = testServices()
        setup(s)
        val r = client.post("/api/anything") { sameOrigin(s.config) }
        assertEquals(HttpStatusCode.NotFound, r.status)
    }

    @Test
    fun `origin guard ignores GET and non-api paths`() = testApplication {
        setup(testServices())
        assertNotEquals(HttpStatusCode.Forbidden, client.get("/api/anything").status)
        val r = client.post("/probe/body") {
            contentType(ContentType.Application.Json)
            setBody("""{"a":"hi"}""")
        }
        assertEquals("hi", r.bodyAsText())
    }

    @Test
    fun `clientIp uses the last forwarded entry`() = testApplication {
        setup(testServices())
        val r = client.get("/probe/ip") { header("X-Forwarded-For", "1.1.1.1, 2.2.2.2") }
        assertEquals("2.2.2.2", r.bodyAsText())
    }

    @Test
    fun `clientIp honours a custom header`() = testApplication {
        setup(testServices(config = testConfig(env = mapOf("CLIENT_IP_HEADER" to "CF-Connecting-IP"))))
        val r = client.get("/probe/ip") {
            header("CF-Connecting-IP", "9.9.9.9")
            header("X-Forwarded-For", "1.1.1.1")
        }
        assertEquals("9.9.9.9", r.bodyAsText())
    }

    @Test
    fun `clientIp falls back when the header is absent`() = testApplication {
        setup(testServices())
        assertTrue(client.get("/probe/ip").bodyAsText().isNotBlank())
    }

    @Test
    fun `malformed json body yields 400 bad_request`() = testApplication {
        val s = testServices()
        setup(s)
        val r = client.post("/api/probe/body") {
            sameOrigin(s.config)
            contentType(ContentType.Application.Json)
            setBody("{not json")
        }
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertTrue(r.bodyAsText().contains("\"error\":\"bad_request\""))
    }
}
