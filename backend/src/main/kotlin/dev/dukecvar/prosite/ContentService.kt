package dev.dukecvar.prosite

import dev.dukecvar.prosite.auth.CaptchaPass
import dev.dukecvar.prosite.auth.GitHubClient
import dev.dukecvar.prosite.auth.RateLimiter
import dev.dukecvar.prosite.auth.SessionStore
import dev.dukecvar.prosite.auth.TurnstileVerifier
import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.MessageStore
import dev.dukecvar.prosite.db.ResumeType
import dev.dukecvar.prosite.web.LinkDto
import dev.dukecvar.prosite.web.ProjectDto
import dev.dukecvar.prosite.web.ResumeDto
import dev.dukecvar.prosite.web.UserInfoDto
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/** Public content, cached in memory until [invalidate]. Never exposes email or phone. */
class ContentService(private val repo: ContentRepository) {
    @Volatile
    private var userInfoCache: UserInfoDto? = null
    private val resumeCache = ConcurrentHashMap<ResumeType, ResumeDto>()

    fun userInfo(): UserInfoDto? {
        userInfoCache?.let { return it }
        val p = repo.profile() ?: return null
        val dto = UserInfoDto(
            name = p.name,
            titles = p.titles,
            location = p.location,
            bioMd = p.bioMd,
            summaryMd = p.summaryMd,
            projects = repo.projects().map { ProjectDto(it.slug, it.name, it.url, it.description) },
            links = listOf(LinkDto("LinkedIn", p.linkedinUrl), LinkDto("GitHub", p.githubUrl)),
        )
        userInfoCache = dto
        return dto
    }

    fun resume(type: ResumeType): ResumeDto? {
        resumeCache[type]?.let { return it }
        val r = repo.currentResume(type) ?: return null
        val dto = ResumeDto(type.name, r.contentMd, r.updatedAt.toString())
        resumeCache[type] = dto
        return dto
    }

    fun invalidate() {
        userInfoCache = null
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
