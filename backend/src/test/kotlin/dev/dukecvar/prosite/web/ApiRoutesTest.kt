package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.AppConfig
import dev.dukecvar.prosite.ContentService
import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.ProfileRow
import dev.dukecvar.prosite.db.ProjectRow
import dev.dukecvar.prosite.db.ResumeRow
import dev.dukecvar.prosite.db.ResumeType
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val EMAIL = "secret.person@example.com"
private const val PHONE = "+1-555-0100-9999"

class FakeRepo(
    var profile: ProfileRow? = ProfileRow(
        name = "Duke Cvar",
        titles = listOf("Engineer", "Founder"),
        location = "Somewhere",
        bioMd = "bio",
        summaryMd = "summary",
        linkedinUrl = "https://linkedin.com/in/duke",
        githubUrl = "https://github.com/duke",
        email = EMAIL,
        phone = PHONE,
    ),
    var resumes: Map<ResumeType, ResumeRow> = mapOf(
        ResumeType.brief to ResumeRow(ResumeType.brief, "# Brief", Instant.parse("2026-01-01T00:00:00Z")),
    ),
    var fail: Boolean = false,
) : ContentRepository {
    override fun profile(): ProfileRow? = if (fail) error("db exploded at secret.Class.line") else profile
    override fun projects() = listOf(
        ProjectRow("a", "A", "https://a.example", "desc a"),
        ProjectRow("dinky", "DinkyLink", null, "desc d"),
    )
    override fun currentResume(type: ResumeType): ResumeRow? = resumes[type]
}

fun testServices(repo: ContentRepository = FakeRepo()): Services =
    Services(ContentService(repo), AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:unused")))

private fun ApplicationTestBuilder.setup(repo: FakeRepo) {
    application { module(testServices(repo)) }
}

class ApiRoutesTest {
    @Test
    fun `userinfo returns 200 with name titles location projects and two links`() = testApplication {
        setup(FakeRepo())
        val r = client.get("/api/userinfo")
        assertEquals(HttpStatusCode.OK, r.status)
        val body = r.bodyAsText()
        assertTrue(body.contains("\"name\":\"Duke Cvar\""))
        assertTrue(body.contains("\"titles\":[\"Engineer\",\"Founder\"]"))
        assertTrue(body.contains("\"location\":\"Somewhere\""))
        assertTrue(body.contains("\"slug\":\"dinky\""))
        assertTrue(body.contains("\"label\":\"LinkedIn\""))
        assertTrue(body.contains("\"label\":\"GitHub\""))
        assertEquals(2, Regex("\"label\"").findAll(body).count())
    }

    @Test
    fun `userinfo json never contains the seeded email or phone`() = testApplication {
        setup(FakeRepo())
        val body = client.get("/api/userinfo").bodyAsText()
        assertFalse(body.contains(EMAIL))
        assertFalse(body.contains(PHONE))
        assertFalse(body.contains("email", ignoreCase = true))
        assertFalse(body.contains("phone", ignoreCase = true))
    }

    @Test
    fun `userinfo returns 404 error body when profile row is missing`() = testApplication {
        setup(FakeRepo(profile = null))
        val r = client.get("/api/userinfo")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertTrue(r.bodyAsText().contains("\"error\":\"not_found\""))
    }

    @Test
    fun `brief returns contentMd with ETag and Cache-Control`() = testApplication {
        setup(FakeRepo())
        val r = client.get("/api/resumes/current/brief")
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("\"contentMd\":\"# Brief\""))
        val etag = r.headers[HttpHeaders.ETag]
        assertNotNull(etag)
        assertTrue(etag.startsWith("\"") && etag.endsWith("\""))
        assertEquals("public, max-age=300, must-revalidate", r.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun `brief returns 304 when If-None-Match matches`() = testApplication {
        setup(FakeRepo())
        val etag = client.get("/api/resumes/current/brief").headers[HttpHeaders.ETag]
        assertNotNull(etag)
        val r = client.get("/api/resumes/current/brief") { header(HttpHeaders.IfNoneMatch, etag) }
        assertEquals(HttpStatusCode.NotModified, r.status)
    }

    @Test
    fun `full returns 404 not_found when no current full resume`() = testApplication {
        setup(FakeRepo())
        val r = client.get("/api/resumes/current/full")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertTrue(r.bodyAsText().contains("\"error\":\"not_found\""))
    }

    @Test
    fun `old resume path returns json 404`() = testApplication {
        setup(FakeRepo())
        val r = client.get("/api/resume/brief")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertTrue(r.bodyAsText().contains("\"error\":\"not_found\""))
    }

    @Test
    fun `unknown api path returns json 404 not html`() = testApplication {
        setup(FakeRepo())
        val r = client.get("/api/nope")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertEquals(ContentType.Application.Json, r.contentType()?.withoutParameters())
        assertTrue(r.bodyAsText().contains("\"error\":\"not_found\""))
    }

    @Test
    fun `repository exception returns 500 json and no stack trace`() = testApplication {
        setup(FakeRepo(fail = true))
        val r = client.get("/api/userinfo")
        assertEquals(HttpStatusCode.InternalServerError, r.status)
        val body = r.bodyAsText()
        assertEquals("""{"error":"internal","message":"Something went wrong"}""", body)
        assertFalse(body.contains("secret.Class"))
    }
}
