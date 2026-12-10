package dev.dukecvar.prosite

import dev.dukecvar.prosite.auth.CaptchaPass
import dev.dukecvar.prosite.auth.GitHubClient
import dev.dukecvar.prosite.auth.RateLimiter
import dev.dukecvar.prosite.auth.SessionStore
import dev.dukecvar.prosite.auth.TurnstileVerifier
import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.MessageStore
import dev.dukecvar.prosite.db.ProfileRow
import dev.dukecvar.prosite.db.ProjectRow
import dev.dukecvar.prosite.db.ResumeRow
import dev.dukecvar.prosite.db.ResumeType
import dev.dukecvar.prosite.web.ContactDto
import dev.dukecvar.prosite.web.LinkDto
import dev.dukecvar.prosite.web.ProjectDto
import dev.dukecvar.prosite.web.ResumeDto
import dev.dukecvar.prosite.web.UserInfoDto
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * Public content. Caches raw rows (placeholders and contact values untouched) until [invalidate];
 * placeholder substitution happens per request so a filled string is never shared between viewers.
 */
class ContentService(private val repo: ContentRepository) {
    private class RawProfile(val profile: ProfileRow, val projects: List<ProjectRow>)

    @Volatile
    private var profileCache: RawProfile? = null
    private val resumeCache = ConcurrentHashMap<ResumeType, ResumeRow>()

    fun userInfo(revealContact: Boolean = false): UserInfoDto? {
        val raw = profileCache ?: run {
            val p = repo.profile() ?: return null
            RawProfile(p, repo.projects()).also { profileCache = it }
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
            val row = repo.currentResume(type) ?: return null
            resumeCache[type] = row
            row
        }
        // Contact values live only in the profile row; fetched uncached-safe from the raw cache.
        val p = if (revealContact) (profileCache?.profile ?: repo.profile()) else null
        return ResumeDto(type.name, Placeholders.fill(r.contentMd, p?.email, p?.phone), r.updatedAt.toString())
    }

    fun invalidate() {
        profileCache = null
        resumeCache.clear()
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
