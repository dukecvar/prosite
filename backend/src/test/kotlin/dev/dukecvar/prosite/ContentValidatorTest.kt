package dev.dukecvar.prosite

import dev.dukecvar.prosite.web.AdminContentDto
import dev.dukecvar.prosite.web.ProjectDto
import dev.dukecvar.prosite.web.UserInfoUpdateDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContentValidatorTest {
    private val current = AdminContentDto(
        name = "Duke Cvar",
        titles = listOf("Engineer"),
        location = "Fort Collins",
        bioMd = "Bio. Mail {{email}}",
        summaryMd = "Summary",
        linkedinUrl = "https://www.linkedin.com/in/dukecvar/",
        githubUrl = "https://github.com/dukecvar",
        email = "me@example.com",
        phone = "+1 (555) 010-0199",
        projects = listOf(ProjectDto("bridgespeak", "BridgeSpeak.ai", "https://bridgespeak.ai", "desc")),
        masterResumeMd = "",
        briefResumeMd = "# Brief {{phone}}",
        fullResumeMd = "# Full",
    )

    private fun v(u: UserInfoUpdateDto) = ContentValidator.validate(current, u)

    private fun assertInvalid(key: String, u: UserInfoUpdateDto) {
        val errors = v(u)
        assertTrue(key in errors, "expected $key in $errors")
    }

    private fun assertValid(u: UserInfoUpdateDto) = assertEquals(emptyMap(), v(u))

    @Test
    fun `all null update is rejected with the underscore message`() {
        assertEquals(mapOf("_" to "No fields to update."), v(UserInfoUpdateDto()))
    }

    @Test
    fun `a single valid field is accepted`() {
        assertValid(UserInfoUpdateDto(location = "Denver"))
    }

    @Test
    fun `name location rules`() {
        assertInvalid("name", UserInfoUpdateDto(name = ""))
        assertInvalid("name", UserInfoUpdateDto(name = "   "))
        assertInvalid("name", UserInfoUpdateDto(name = "x".repeat(201)))
        assertValid(UserInfoUpdateDto(name = "x".repeat(200)))
        assertInvalid("location", UserInfoUpdateDto(location = ""))
        assertInvalid("location", UserInfoUpdateDto(location = "x".repeat(201)))
    }

    @Test
    fun `titles rules`() {
        assertInvalid("titles", UserInfoUpdateDto(titles = emptyList()))
        assertInvalid("titles", UserInfoUpdateDto(titles = List(11) { "t$it" }))
        assertInvalid("titles", UserInfoUpdateDto(titles = listOf("ok", "")))
        assertInvalid("titles", UserInfoUpdateDto(titles = listOf("x".repeat(201))))
        assertValid(UserInfoUpdateDto(titles = List(10) { "x".repeat(200) }))
    }

    @Test
    fun `profile url rules`() {
        for (bad in listOf("javascript:alert(1)", "JavaScript:alert(1)", " https://x.com", "data:text/html,x", "mailto:a@b.cc", "ftp://x.com", "https://", "https://x.com/" + "a".repeat(500))) {
            assertInvalid("linkedinUrl", UserInfoUpdateDto(linkedinUrl = bad))
            assertInvalid("githubUrl", UserInfoUpdateDto(githubUrl = bad))
        }
        assertValid(UserInfoUpdateDto(linkedinUrl = "https://www.linkedin.com/in/x/", githubUrl = "http://github.com/x"))
    }

    @Test
    fun `email rules`() {
        assertInvalid("email", UserInfoUpdateDto(email = "nope"))
        assertInvalid("email", UserInfoUpdateDto(email = "a@b"))
        assertInvalid("email", UserInfoUpdateDto(email = "a".repeat(250) + "@b.cc"))
        assertValid(UserInfoUpdateDto(email = "new@example.org"))
    }

    @Test
    fun `phone rules`() {
        assertInvalid("phone", UserInfoUpdateDto(phone = "555-012"))
        assertInvalid("phone", UserInfoUpdateDto(phone = "12-34-56"))
        assertInvalid("phone", UserInfoUpdateDto(phone = "1".repeat(51)))
        assertValid(UserInfoUpdateDto(phone = "555-0123"))
    }

    @Test
    fun `markdown length rules`() {
        val big = "x".repeat(200_001)
        for ((key, u) in listOf(
            "bioMd" to UserInfoUpdateDto(bioMd = big),
            "summaryMd" to UserInfoUpdateDto(summaryMd = big),
            "masterResumeMd" to UserInfoUpdateDto(masterResumeMd = big),
            "briefResumeMd" to UserInfoUpdateDto(briefResumeMd = big),
            "fullResumeMd" to UserInfoUpdateDto(fullResumeMd = big),
        )) assertInvalid(key, u)
        assertValid(UserInfoUpdateDto(briefResumeMd = "x".repeat(200_000)))
    }

    @Test
    fun `project rules`() {
        val p = ProjectDto("ok-slug", "Name", "https://x.com", "desc")
        assertValid(UserInfoUpdateDto(projects = emptyList()))
        assertValid(UserInfoUpdateDto(projects = listOf(p, p.copy(slug = "other", url = null))))
        assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p, p.copy(name = "dup"))))
        assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p.copy(slug = "Bad Slug"))))
        assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p.copy(slug = "-a"))))
        assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p.copy(name = ""))))
        assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p.copy(name = "x".repeat(201)))))
        assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p.copy(description = "x".repeat(5001)))))
        assertInvalid("projects", UserInfoUpdateDto(projects = List(51) { p.copy(slug = "s$it") }))
        for (bad in listOf("javascript:alert(1)", "  javascript:alert(1)", "JAVASCRIPT:alert(1)", "data:text/html,x", "mailto:a@b.cc", "")) {
            assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p.copy(url = bad))))
        }
    }

    @Test
    fun `leak guard catches email case-insensitively`() {
        assertEquals(
            "Contains your email address; use {{email}}",
            v(UserInfoUpdateDto(bioMd = "Mail ME@Example.COM"))["bioMd"],
        )
        assertInvalid("summaryMd", UserInfoUpdateDto(summaryMd = "me@example.com"))
        assertInvalid("fullResumeMd", UserInfoUpdateDto(fullResumeMd = "x me@example.com"))
        assertInvalid("masterResumeMd", UserInfoUpdateDto(masterResumeMd = "x me@example.com"))
        assertInvalid(
            "projects",
            UserInfoUpdateDto(projects = listOf(ProjectDto("a", "A", null, "ping me@example.com"))),
        )
    }

    @Test
    fun `leak guard catches phone in any formatting and allows the placeholder`() {
        for (text in listOf("call 555.010.0199", "5550100199", "+1 555 010 0199", "(555) 010-0199")) {
            val errors = v(UserInfoUpdateDto(briefResumeMd = text))
            assertEquals("Contains your phone number; use {{phone}}", errors["briefResumeMd"], text)
        }
        assertValid(UserInfoUpdateDto(briefResumeMd = "call {{phone}} or {{ email }}"))
        assertValid(UserInfoUpdateDto(briefResumeMd = "2019 to 2024, 12 projects"))
    }

    @Test
    fun `leak guard uses merged values so changing only the email is checked against saved text`() {
        val withAddress = current.copy(bioMd = "write to new@example.org")
        val errors = ContentValidator.validate(withAddress, UserInfoUpdateDto(email = "new@example.org"))
        assertTrue("bioMd" in errors, "$errors")
        val phoneErrors = ContentValidator.validate(current.copy(fullResumeMd = "tel 303 555 0142"), UserInfoUpdateDto(phone = "303-555-0142"))
        assertTrue("fullResumeMd" in phoneErrors, "$phoneErrors")
    }

    @Test
    fun `short phones never trigger the digits guard`() {
        val shortPhone = current.copy(phone = "12345")
        assertEquals(emptyMap(), ContentValidator.validate(shortPhone, UserInfoUpdateDto(bioMd = "id 12345678")))
    }

    @Test
    fun `leak guard covers all public text fields`() {
        assertEquals("Contains your email address", v(UserInfoUpdateDto(location = "Mail me@example.com"))["location"])
        assertEquals("Contains your phone number", v(UserInfoUpdateDto(titles = listOf("Engineer", "Call 555 010 0199")))["titles"])
        assertInvalid("name", UserInfoUpdateDto(name = "ME@example.com"))
        assertInvalid("linkedinUrl", UserInfoUpdateDto(linkedinUrl = "https://x.com/in/me@example.com"))
        assertInvalid("githubUrl", UserInfoUpdateDto(githubUrl = "https://x.com/5550100199"))
        for (p in listOf(
            ProjectDto("a", "Mail me@example.com", null, "d"),
            ProjectDto("me-example-5550100199", "A", null, "d"),
            ProjectDto("a", "A", "https://x.com/?e=me@example.com", "d"),
        )) assertInvalid("projects", UserInfoUpdateDto(projects = listOf(p)))
    }

    @Test
    fun `leak guard on plain fields uses merged values and passes legitimate text`() {
        val errors = ContentValidator.validate(current.copy(location = "me@example.com"), UserInfoUpdateDto(email = "me@example.com"))
        assertTrue("location" in errors, "$errors")
        assertValid(UserInfoUpdateDto(name = "Duke", titles = listOf("Staff Engineer"), location = "Denver, CO", projects = listOf(ProjectDto("a-b", "A B", "https://a.example/x", "d"))))
    }
}
