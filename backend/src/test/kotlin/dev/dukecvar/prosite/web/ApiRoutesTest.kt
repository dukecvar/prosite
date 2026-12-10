package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.testServices
import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.ContentUpdate
import dev.dukecvar.prosite.db.ProfileRow
import dev.dukecvar.prosite.db.ProjectRow
import dev.dukecvar.prosite.db.ResumeRow
import dev.dukecvar.prosite.db.ResumeType
import io.ktor.client.request.get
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
    var projects: List<ProjectRow> = listOf(
        ProjectRow("a", "A", "https://a.example", "desc a"),
        ProjectRow("dinky", "DinkyLink", null, "desc d"),
    ),
) : ContentRepository {
    /** Number of successful [apply] calls. */
    var applied = 0

    override fun profile(): ProfileRow? = if (fail) error("db exploded at secret.Class.line") else profile
    override fun projects() = projects
    override fun currentResume(type: ResumeType): ResumeRow? = resumes[type]

    /** All-or-nothing, like the real transaction: computes the new state, then assigns it. */
    @Synchronized
    override fun apply(update: ContentUpdate) {
        if (fail) error("db exploded")
        val p = update.profile
        val newProjects = update.projects ?: projects
        require(newProjects.map { it.slug }.toSet().size == newProjects.size) { "duplicate slug" }
        val newProfile = profile?.let {
            it.copy(
                name = p.name ?: it.name,
                titles = p.titles ?: it.titles,
                location = p.location ?: it.location,
                bioMd = p.bioMd ?: it.bioMd,
                summaryMd = p.summaryMd ?: it.summaryMd,
                linkedinUrl = p.linkedinUrl ?: it.linkedinUrl,
                githubUrl = p.githubUrl ?: it.githubUrl,
                email = p.email ?: it.email,
                phone = p.phone ?: it.phone,
            )
        }
        val now = Instant.parse("2026-12-10T12:00:00Z")
        profile = newProfile
        projects = newProjects
        resumes = resumes + update.resumes.mapValues { (t, md) -> ResumeRow(t, md, now) }
        applied++
    }
}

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
        assertTrue(body.contains("\"contact\":null"))
    }

    @Test
    fun `userinfo returns 404 error body when profile row is missing`() = testApplication {
        setup(FakeRepo(profile = null))
        val r = client.get("/api/userinfo")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertTrue(r.bodyAsText().contains("\"error\":\"not_found\""))
    }

    @Test
    fun `brief returns contentMd with private no-store and no ETag`() = testApplication {
        setup(FakeRepo())
        val r = client.get("/api/resumes/current/brief")
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.bodyAsText().contains("\"contentMd\":\"# Brief\""))
        assertEquals(null, r.headers[HttpHeaders.ETag])
        assertEquals("private, no-store", r.headers[HttpHeaders.CacheControl])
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
