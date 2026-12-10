package dev.dukecvar.prosite

import dev.dukecvar.prosite.web.AdminContentDto
import dev.dukecvar.prosite.web.ProjectDto
import dev.dukecvar.prosite.web.UserInfoUpdateDto
import java.net.URI

/** Validates an admin content update. Messages never echo the submitted values. */
object ContentValidator {
    /** Shared with the Message Me form. */
    val EMAIL = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

    private val SLUG = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
    private val HTTP_URL = Regex("^(?i:https?)://\\S+$")
    private const val MARKDOWN_MAX = 200_000
    private const val TEXT_MAX = 200
    private const val URL_MAX = 500
    private const val MIN_PHONE_DIGITS = 7

    /** Phone digits needle: whole number up to 9 digits, else its last 9 (drops country codes and trunk prefixes). */
    private const val PHONE_NEEDLE_DIGITS = 9

    const val EMAIL_LEAK = "Contains your email address; use {{email}}"
    const val PHONE_LEAK = "Contains your phone number; use {{phone}}"
    const val EMAIL_LEAK_PLAIN = "Contains your email address"
    const val PHONE_LEAK_PLAIN = "Contains your phone number"
    const val NOTHING = "No fields to update."

    /** True for an absolute http or https URL with a host and no whitespace anywhere. */
    fun isHttpUrl(s: String): Boolean {
        if (s.length > URL_MAX || !HTTP_URL.matches(s)) return false
        return try {
            !URI(s).host.isNullOrEmpty()
        } catch (e: Exception) {
            false
        }
    }

    private fun digits(s: String): String = s.filter { it in '0'..'9' }

    fun validate(current: AdminContentDto, update: UserInfoUpdateDto): Map<String, String> {
        val u = update
        val present = listOf(
            u.name, u.titles, u.location, u.bioMd, u.summaryMd, u.linkedinUrl, u.githubUrl,
            u.email, u.phone, u.projects, u.masterResumeMd, u.briefResumeMd, u.fullResumeMd,
        ).any { it != null }
        if (!present) return mapOf("_" to NOTHING)

        val errors = LinkedHashMap<String, String>()

        fun text(key: String, value: String?) {
            if (value == null) return
            if (value.isBlank()) errors[key] = "Required"
            else if (value.length > TEXT_MAX) errors[key] = "Must be at most $TEXT_MAX characters"
        }
        text("name", u.name)
        text("location", u.location)

        u.titles?.let { titles ->
            when {
                titles.isEmpty() || titles.size > 10 -> errors["titles"] = "Between 1 and 10 titles are required"
                titles.any { it.isBlank() || it.length > TEXT_MAX } -> errors["titles"] = "Each title must be 1 to $TEXT_MAX characters"
            }
        }

        for ((key, value) in listOf("linkedinUrl" to u.linkedinUrl, "githubUrl" to u.githubUrl)) {
            if (value != null && !isHttpUrl(value)) errors[key] = "Must be an http or https URL of at most $URL_MAX characters"
        }

        u.email?.let { if (it.length > 254 || !EMAIL.matches(it)) errors["email"] = "A valid email is required" }
        u.phone?.let {
            if (it.length > 50 || digits(it).length < MIN_PHONE_DIGITS) {
                errors["phone"] = "Must have at least $MIN_PHONE_DIGITS digits and at most 50 characters"
            }
        }

        val markdown = listOf(
            "bioMd" to u.bioMd, "summaryMd" to u.summaryMd, "masterResumeMd" to u.masterResumeMd,
            "briefResumeMd" to u.briefResumeMd, "fullResumeMd" to u.fullResumeMd,
        )
        for ((key, value) in markdown) {
            if (value != null && value.length > MARKDOWN_MAX) errors[key] = "Must be at most $MARKDOWN_MAX characters"
        }

        u.projects?.let { projects -> projectError(projects)?.let { errors["projects"] = it } }

        // Leak guard over the values as they would be after this save.
        val email = (u.email ?: current.email).trim().lowercase()
        val phoneDigits = digits(u.phone ?: current.phone)
        val needle = if (phoneDigits.length < MIN_PHONE_DIGITS) null else phoneDigits.takeLast(PHONE_NEEDLE_DIGITS)
        fun leak(text: String, plain: Boolean = false): String? = when {
            email.isNotEmpty() && text.lowercase().contains(email) -> if (plain) EMAIL_LEAK_PLAIN else EMAIL_LEAK
            needle != null && digits(text).contains(needle) -> if (plain) PHONE_LEAK_PLAIN else PHONE_LEAK
            else -> null
        }
        val markdownMerged = listOf(
            "bioMd" to (u.bioMd ?: current.bioMd),
            "summaryMd" to (u.summaryMd ?: current.summaryMd),
            "masterResumeMd" to (u.masterResumeMd ?: current.masterResumeMd),
            "briefResumeMd" to (u.briefResumeMd ?: current.briefResumeMd),
            "fullResumeMd" to (u.fullResumeMd ?: current.fullResumeMd),
        )
        for ((key, value) in markdownMerged) {
            if (key !in errors) leak(value)?.let { errors[key] = it }
        }
        // Plain public text ends up in HTML, <title> and meta tags, where {{email}} cannot work.
        val plainMerged = listOf(
            "name" to listOf(u.name ?: current.name),
            "titles" to (u.titles ?: current.titles),
            "location" to listOf(u.location ?: current.location),
            "linkedinUrl" to listOf(u.linkedinUrl ?: current.linkedinUrl),
            "githubUrl" to listOf(u.githubUrl ?: current.githubUrl),
        )
        for ((key, values) in plainMerged) {
            if (key !in errors) values.firstNotNullOfOrNull { leak(it, plain = true) }?.let { errors[key] = it }
        }
        if ("projects" !in errors) {
            (u.projects ?: current.projects).firstNotNullOfOrNull { p ->
                leak(p.description) ?: listOfNotNull(p.name, p.slug, p.url).firstNotNullOfOrNull { leak(it, plain = true) }
            }?.let { errors["projects"] = it }
        }
        return errors
    }

    private fun projectError(projects: List<ProjectDto>): String? {
        if (projects.size > 50) return "At most 50 projects"
        if (projects.map { it.slug }.toSet().size != projects.size) return "Project slugs must be unique"
        projects.forEachIndexed { i, p ->
            val n = i + 1
            if (p.slug.length > 100 || !SLUG.matches(p.slug)) return "Project $n: slug must be up to 100 lowercase letters and digits separated by single hyphens"
            if (p.name.isBlank() || p.name.length > TEXT_MAX) return "Project $n: name must be 1 to $TEXT_MAX characters"
            if (p.description.length > 5000) return "Project $n: description must be at most 5000 characters"
            if (p.url != null && !isHttpUrl(p.url)) return "Project $n: URL must be an http or https URL of at most $URL_MAX characters"
        }
        return null
    }
}
