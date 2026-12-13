package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.db.ResumeRow
import dev.dukecvar.prosite.db.ResumeType
import dev.dukecvar.prosite.newAdminToken
import dev.dukecvar.prosite.newCaptchaCookie
import dev.dukecvar.prosite.testConfig
import dev.dukecvar.prosite.testServices
import dev.dukecvar.prosite.withCookies
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.time.Instant
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EMAIL = "secret.person@example.com"
private const val PHONE = "+1-555-0100-9999"

private fun repo(): FakeRepo {
    val base = FakeRepo()
    base.profile = base.profile!!.copy(bioMd = "Reach me: {{email}}", summaryMd = "Call {{phone}}", email = EMAIL, phone = PHONE)
    base.resumes = mapOf(
        ResumeType.brief to ResumeRow(ResumeType.brief, "Phone {{phone}}", Instant.parse("2026-01-01T00:00:00Z")),
    )
    return base
}

private fun ApplicationTestBuilder.setup(): dev.dukecvar.prosite.Services {
    val services = testServices(repo())
    application { module(services) }
    return services
}

private fun HttpResponse.assertGated() {
    assertEquals("private, no-store", headers[HttpHeaders.CacheControl])
    assertContains(headers[HttpHeaders.Vary] ?: "", "Cookie")
    assertNull(headers[HttpHeaders.ETag])
}

class ContactGatingTest {
    @Test
    fun `unverified userinfo hides contact and placeholders`() = testApplication {
        setup()
        val r = client.get("/api/userinfo")
        val body = r.bodyAsText()
        assertContains(body, "\"contact\":null")
        assertContains(body, "Reach me: Verify to view")
        assertFalse(body.contains(EMAIL))
        assertFalse(body.contains(PHONE))
        r.assertGated()
    }

    @Test
    fun `captcha cookie reveals contact`() = testApplication {
        val s = setup()
        val r = client.get("/api/userinfo") { withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie()) }
        val body = r.bodyAsText()
        assertContains(body, "\"email\":\"$EMAIL\"")
        assertContains(body, "\"phone\":\"$PHONE\"")
        assertContains(body, "Reach me: $EMAIL")
        r.assertGated()
    }

    @Test
    fun `admin session reveals contact`() = testApplication {
        val s = setup()
        val r = client.get("/api/userinfo") { withCookies(SESSION_COOKIE to s.newAdminToken()) }
        assertContains(r.bodyAsText(), "\"email\":\"$EMAIL\"")
        r.assertGated()
    }

    @Test
    fun `tampered captcha cookie is unverified`() = testApplication {
        val s = setup()
        val r = client.get("/api/userinfo") { withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie() + "x") }
        val body = r.bodyAsText()
        assertContains(body, "\"contact\":null")
        assertFalse(body.contains(EMAIL))
        r.assertGated()
    }

    @Test
    fun `cache never leaks a verified fill to an unverified viewer`() = testApplication {
        val s = setup()
        client.get("/api/userinfo") { withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie()) }
        client.get("/api/resumes/current/brief") { withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie()) }
        val u = client.get("/api/userinfo").bodyAsText()
        val b = client.get("/api/resumes/current/brief").bodyAsText()
        assertFalse(u.contains(EMAIL) || u.contains(PHONE))
        assertFalse(b.contains(PHONE))
    }

    @Test
    fun `resume placeholders are filled per viewer`() = testApplication {
        val s = setup()
        val anon = client.get("/api/resumes/current/brief")
        assertContains(anon.bodyAsText(), "Phone Verify to view")
        assertFalse(anon.bodyAsText().contains(PHONE))
        anon.assertGated()
        val ok = client.get("/api/resumes/current/brief") { withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie()) }
        assertContains(ok.bodyAsText(), "Phone $PHONE")
        ok.assertGated()
    }

    @Test
    fun `captchaSiteKey present by default and null when captcha disabled`() = testApplication {
        setup()
        assertContains(client.get("/api/userinfo").bodyAsText(), "\"captchaSiteKey\":\"site-key\"")
    }

    @Test
    fun `captchaSiteKey null without turnstile secret`() = testApplication {
        val cfg = testConfig(without = setOf("TURNSTILE_SECRET_KEY"))
        application { module(testServices(repo(), config = cfg)) }
        assertContains(client.get("/api/userinfo").bodyAsText(), "\"captchaSiteKey\":null")
    }

    @Test
    fun `prerendered html never contains contact even with a valid captcha cookie`() = testApplication {
        val root = Files.createTempDirectory("spa")
        val dir = root.resolve("static").createDirectories()
        dir.resolve("index.html").writeText("<html><head><!--app-head--></head><body><!--app-body--></body></html>")
        val cfg = testConfig(mapOf("STATIC_DIR" to dir.toString(), "SITE_URL" to "https://site.example"))
        val s = testServices(repo(), config = cfg)
        application { module(s) }
        val html = client.get("/about") { withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie()) }.bodyAsText()
        assertFalse(html.contains(EMAIL))
        assertFalse(html.contains(PHONE))
        assertFalse(html.contains("{{email}}"))
        assertTrue(html.contains("Verify to view"))
    }
}
