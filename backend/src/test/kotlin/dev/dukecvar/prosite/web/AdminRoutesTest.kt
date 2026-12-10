package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.newAdminToken
import dev.dukecvar.prosite.newCaptchaCookie
import dev.dukecvar.prosite.sameOrigin
import dev.dukecvar.prosite.testServices
import dev.dukecvar.prosite.withCookies
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdminRoutesTest {
    private fun repo() = FakeRepo(profile = FakeRepo().profile!!.copy(bioMd = "Mail {{email}} or call {{phone}}"))

    private suspend fun HttpClient.save(
        s: Services,
        payload: String,
        cookies: Array<Pair<String, String>> = arrayOf(SESSION_COOKIE to s.newAdminToken()),
        origin: Boolean = true,
    ): HttpResponse = post("/api/userinfo") {
        if (origin) sameOrigin(s.config)
        withCookies(*cookies)
        header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        setBody(payload)
    }

    private fun body(vararg pairs: Pair<String, String>): String =
        Json.encodeToString(JsonObject.serializer(), buildJsonObject { pairs.forEach { put(it.first, JsonPrimitive(it.second)) } })

    @Test
    fun `both endpoints are 401 for non admins and nothing changes`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        val variants = listOf(
            emptyArray(),
            arrayOf(SESSION_COOKIE to "garbage"),
            arrayOf(CAPTCHA_COOKIE to s.newCaptchaCookie()),
        )
        for (cookies in variants) {
            val g = client.get("/api/admin/content") { withCookies(*cookies) }
            assertEquals(HttpStatusCode.Unauthorized, g.status)
            assertTrue(!g.bodyAsText().contains(repo.profile!!.email))
            assertEquals(HttpStatusCode.Unauthorized, client.save(s, body("location" to "Denver"), cookies).status)
        }
        assertEquals("Somewhere", repo.profile!!.location)
    }

    @Test
    fun `admin content returns raw email phone and unfilled placeholders with no-store`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        val r = client.get("/api/admin/content") { withCookies(SESSION_COOKIE to s.newAdminToken()) }
        assertEquals(HttpStatusCode.OK, r.status)
        assertContains(r.headers[HttpHeaders.CacheControl]!!, "no-store")
        val o = Json.parseToJsonElement(r.bodyAsText()).jsonObject
        assertEquals(repo.profile!!.email, o["email"]!!.jsonPrimitive.content)
        assertEquals(repo.profile!!.phone, o["phone"]!!.jsonPrimitive.content)
        assertEquals("Mail {{email}} or call {{phone}}", o["bioMd"]!!.jsonPrimitive.content)
        assertEquals("# Brief", o["briefResumeMd"]!!.jsonPrimitive.content)
        assertEquals("", o["masterResumeMd"]!!.jsonPrimitive.content)
    }

    @Test
    fun `save returns 200 and invalidates the public cache`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        assertContains(client.get("/api/userinfo").bodyAsText(), "\"location\":\"Somewhere\"")
        val r = client.save(s, body("location" to "Denver"))
        assertEquals(HttpStatusCode.OK, r.status)
        assertContains(r.bodyAsText(), "saved")
        assertContains(client.get("/api/userinfo").bodyAsText(), "\"location\":\"Denver\"")
        assertEquals("Duke Cvar", repo.profile!!.name)
    }

    @Test
    fun `resume save is visible on the public resume endpoint`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        assertContains(client.get("/api/resumes/current/brief").bodyAsText(), "# Brief")
        assertEquals(HttpStatusCode.OK, client.save(s, body("briefResumeMd" to "# New brief")).status)
        assertContains(client.get("/api/resumes/current/brief").bodyAsText(), "# New brief")
    }

    @Test
    fun `invalid input is 422 with fields and changes nothing`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        val before = repo.profile
        val r = client.save(s, body("location" to "Denver", "bioMd" to "mail ${repo.profile!!.email}"))
        assertEquals(HttpStatusCode.UnprocessableEntity, r.status)
        val o = Json.parseToJsonElement(r.bodyAsText()).jsonObject
        assertEquals("validation", o["error"]!!.jsonPrimitive.content)
        assertTrue("bioMd" in o["fields"]!!.jsonObject)
        assertEquals(before, repo.profile)
        assertEquals(0, repo.applied)
    }

    @Test
    fun `empty body is 422`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        val r = client.save(s, "{}")
        assertEquals(HttpStatusCode.UnprocessableEntity, r.status)
        assertContains(r.bodyAsText(), "No fields to update.")
        assertEquals(0, repo.applied)
    }

    @Test
    fun `oversized resume is 422`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        val r = client.save(s, body("briefResumeMd" to "x".repeat(200_001)))
        assertEquals(HttpStatusCode.UnprocessableEntity, r.status)
        assertContains(r.bodyAsText(), "briefResumeMd")
        assertEquals(0, repo.applied)
    }

    @Test
    fun `post without origin is 403`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        assertEquals(HttpStatusCode.Forbidden, client.save(s, body("location" to "Denver"), origin = false).status)
        assertEquals(0, repo.applied)
    }

    @Test
    fun `a failed apply surfaces without the submitted values`() {
        val inner = repo()
        val failing = object : dev.dukecvar.prosite.db.ContentRepository by inner {
            override fun apply(update: dev.dukecvar.prosite.db.ContentUpdate) =
                throw java.sql.SQLException("INSERT ... VALUES ('${update.resumes.values.single()}')", "23505")
        }
        val content = dev.dukecvar.prosite.ContentService(failing)
        val e = kotlin.test.assertFails { content.update(UserInfoUpdateDto(briefResumeMd = "SECRET RESUME TEXT")) }
        assertTrue(!e.toString().contains("SECRET RESUME TEXT"), e.toString())
        assertTrue(e.cause == null)
        assertContains(e.message!!, "23505")
    }

    @Test
    fun `email or phone in any public text field is 422 and nothing is saved`() = testApplication {
        val repo = repo()
        val s = testServices(repo)
        application { module(s) }
        val email = repo.profile!!.email
        val before = repo.profile
        val cases = mapOf(
            "location" to body("location" to "Mail $email"),
            "titles" to """{"titles":["Engineer","Call +1-555-0100-9999"]}""",
            "projects" to """{"projects":[{"slug":"a","name":"Mail $email","url":null,"description":"d"}]}""",
            "linkedinUrl" to body("linkedinUrl" to "https://linkedin.com/in/$email"),
        )
        for ((key, payload) in cases) {
            val r = client.save(s, payload)
            assertEquals(HttpStatusCode.UnprocessableEntity, r.status, key)
            assertTrue(key in Json.parseToJsonElement(r.bodyAsText()).jsonObject["fields"]!!.jsonObject, key)
        }
        assertEquals(before, repo.profile)
        assertEquals(0, repo.applied)
        assertEquals(HttpStatusCode.OK, client.save(s, body("location" to "Denver")).status)
    }
}
