package dev.dukecvar.prosite

import dev.dukecvar.prosite.auth.CaptchaPass
import dev.dukecvar.prosite.auth.GitHubClient
import dev.dukecvar.prosite.auth.RateLimiter
import dev.dukecvar.prosite.auth.SessionStore
import dev.dukecvar.prosite.auth.TurnstileVerifier
import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.ContentUpdate
import dev.dukecvar.prosite.db.ProfilePatch
import dev.dukecvar.prosite.db.MessageStore
import dev.dukecvar.prosite.db.ProfileRow
import dev.dukecvar.prosite.db.ProjectRow
import dev.dukecvar.prosite.db.ResumeRow
import dev.dukecvar.prosite.db.ResumeType
import dev.dukecvar.prosite.web.AdminContentDto
import dev.dukecvar.prosite.web.ContactDto
import dev.dukecvar.prosite.web.LinkDto
import dev.dukecvar.prosite.web.ProjectDto
import dev.dukecvar.prosite.web.ResumeDto
import dev.dukecvar.prosite.web.UserInfoDto
import dev.dukecvar.prosite.web.UserInfoUpdateDto
import java.sql.SQLException
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

sealed interface UpdateResult {
    data object Saved : UpdateResult
    data class Invalid(val fields: Map<String, String>) : UpdateResult
}

/**
 * Public content. Caches raw rows (placeholders and contact values untouched) until [invalidate];
 * placeholder substitution happens per request so a filled string is never shared between viewers.
 */
class ContentService(private val repo: ContentRepository) {
    private class RawProfile(val profile: ProfileRow, val projects: List<ProjectRow>)

    @Volatile
    private var profileCache: RawProfile? = null
    private val resumeCache = ConcurrentHashMap<ResumeType, ResumeRow>()

    /** Bumped by [invalidate]; a loader stores its rows only if no invalidation happened since it started. */
    private val generation = java.util.concurrent.atomic.AtomicLong()

    fun userInfo(revealContact: Boolean = false): UserInfoDto? {
        val raw = profileCache ?: run {
            val gen = generation.get()
            val p = repo.profile() ?: return null
            RawProfile(p, repo.projects()).also { loaded ->
                synchronized(this) { if (generation.get() == gen) profileCache = loaded }
            }
        }
        val p = raw.profile
        val email = if (revealContact) p.email else null
        val phone = if (revealContact) p.phone else null
        return UserInfoDto(
            name = p.name,
            titles = p.titles,
            location = p.location,
            bioMd = Placeholders.fill(p.bioMd, email, phone),
            summaryMd = Placeholders.fill(p.summaryMd, email, phone),
            projects = raw.projects.map { ProjectDto(it.slug, it.name, it.url, it.description) },
            links = listOf(LinkDto("LinkedIn", p.linkedinUrl), LinkDto("GitHub", p.githubUrl)),
            contact = if (revealContact) ContactDto(p.email, p.phone) else null,
        )
    }

    fun resume(type: ResumeType, revealContact: Boolean = false): ResumeDto? {
        val r = resumeCache[type] ?: run {
            val gen = generation.get()
            val row = repo.currentResume(type) ?: return null
            synchronized(this) { if (generation.get() == gen) resumeCache[type] = row }
            row
        }
        // Contact values live only in the profile row; fetched uncached-safe from the raw cache.
        val p = if (revealContact) (profileCache?.profile ?: repo.profile()) else null
        return ResumeDto(type.name, Placeholders.fill(r.contentMd, p?.email, p?.phone), r.updatedAt.toString())
    }

    /** Everything the admin editor shows, read straight from the repository (no cache), placeholders unfilled. */
    fun adminContent(): AdminContentDto? {
        val p = repo.profile() ?: return null
        fun md(t: ResumeType) = repo.currentResume(t)?.contentMd ?: ""
        return AdminContentDto(
            name = p.name,
            titles = p.titles,
            location = p.location,
            bioMd = p.bioMd,
            summaryMd = p.summaryMd,
            linkedinUrl = p.linkedinUrl,
            githubUrl = p.githubUrl,
            email = p.email,
            phone = p.phone,
            projects = repo.projects().map { ProjectDto(it.slug, it.name, it.url, it.description) },
            masterResumeMd = md(ResumeType.master),
            briefResumeMd = md(ResumeType.brief),
            fullResumeMd = md(ResumeType.full),
        )
    }

    /**
     * Validates [update] against the current content, then applies it in one repository transaction and
     * drops the caches. Invalid input changes nothing. Resumes identical to the current text are not re-saved.
     */
    fun update(update: UserInfoUpdateDto): UpdateResult {
        val current = checkNotNull(adminContent()) { "Profile row is missing" }
        val errors = ContentValidator.validate(current, update)
        if (errors.isNotEmpty()) return UpdateResult.Invalid(errors)
        val resumes = buildMap {
            fun changed(t: ResumeType, new: String?, old: String) { if (new != null && new != old) put(t, new) }
            changed(ResumeType.master, update.masterResumeMd, current.masterResumeMd)
            changed(ResumeType.brief, update.briefResumeMd, current.briefResumeMd)
            changed(ResumeType.full, update.fullResumeMd, current.fullResumeMd)
        }
        val change = ContentUpdate(
            profile = ProfilePatch(
                name = update.name,
                titles = update.titles,
                location = update.location,
                bioMd = update.bioMd,
                summaryMd = update.summaryMd,
                linkedinUrl = update.linkedinUrl,
                githubUrl = update.githubUrl,
                email = update.email,
                phone = update.phone,
            ),
            projects = update.projects?.map { ProjectRow(it.slug, it.name, it.url, it.description) },
            resumes = resumes,
            )
        try {
            repo.apply(change)
        } catch (e: Exception) {
            // Driver and Exposed messages embed the SQL with its values (email, phone, resume text). The
            // caller logs what we throw, so drop the cause and keep only the type and SQLState.
            val state = (e as? SQLException)?.sqlState?.let { ", SQLState $it" } ?: ""
            throw IllegalStateException("Content update failed (${e.javaClass.simpleName}$state)")
        }
        invalidate()
        return UpdateResult.Saved
    }

    fun invalidate() {
        synchronized(this) {
            generation.incrementAndGet()
            profileCache = null
            resumeCache.clear()
        }
    }
}

class Services(
    val content: ContentService,
    val config: AppConfig,
    val sessions: SessionStore,
    val messages: MessageStore,
    val github: GitHubClient,
    val turnstile: TurnstileVerifier,
    val messageLimiter: RateLimiter = RateLimiter(5, Duration.ofHours(1)),
    val clock: Clock = Clock.systemUTC(),
) {
    val captchaPass: CaptchaPass? = config.cookieSecretBytes?.let(::CaptchaPass)
}
