package dev.dukecvar.prosite

import dev.dukecvar.prosite.auth.GitHubClient
import dev.dukecvar.prosite.auth.SessionStore
import dev.dukecvar.prosite.auth.SessionTimings
import dev.dukecvar.prosite.auth.TurnstileVerifier
import dev.dukecvar.prosite.auth.randomToken
import dev.dukecvar.prosite.auth.sha256Hex
import dev.dukecvar.prosite.db.ContentRepository
import dev.dukecvar.prosite.db.MessageRow
import dev.dukecvar.prosite.db.MessageStore
import dev.dukecvar.prosite.web.FakeRepo
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class MutableClock(var instant: Instant = Instant.parse("2026-12-10T12:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = instant
}

class FakeSessionStore : SessionStore {
    private class Entry(val expiresAt: Instant, var lastSeen: Instant)

    private val sessions = HashMap<String, Entry>()

    /** Stored row keys (hashes), for asserting the raw token is never stored. */
    @Synchronized
    fun storedKeys(): Set<String> = sessions.keys.toSet()

    @Synchronized
    override fun create(now: Instant): String {
        val token = randomToken()
        sessions[sha256Hex(token)] = Entry(now.plus(SessionTimings.ABSOLUTE), now)
        return token
    }

    @Synchronized
    override fun validate(token: String, now: Instant): Boolean {
        sessions.entries.removeIf { !it.value.expiresAt.isAfter(now) }
        val hash = sha256Hex(token)
        val e = sessions[hash] ?: return false
        if (Duration.between(e.lastSeen, now) > SessionTimings.IDLE) {
            sessions.remove(hash)
            return false
        }
        e.lastSeen = now
        return true
    }

    @Synchronized
    override fun delete(token: String) {
        sessions.remove(sha256Hex(token))
    }
}

class FakeMessageStore : MessageStore {
    private val rows = ArrayList<MessageRow>()
    private var nextId = 1

    @Synchronized
    override fun add(fromName: String, fromEmail: String, subject: String, body: String, now: Instant): MessageRow {
        val row = MessageRow(nextId++, fromName, fromEmail, subject, body, false, now)
        rows.add(row)
        return row
    }

    @Synchronized
    override fun list(): List<MessageRow> = rows.sortedWith(compareByDescending<MessageRow> { it.createdAt }.thenByDescending { it.id })

    @Synchronized
    override fun get(id: Int): MessageRow? = rows.firstOrNull { it.id == id }

    @Synchronized
    override fun setRead(id: Int, read: Boolean): MessageRow? {
        val i = rows.indexOfFirst { it.id == id }
        if (i < 0) return null
        rows[i] = rows[i].copy(read = read)
        return rows[i]
    }

    @Synchronized
    override fun delete(id: Int): Boolean = rows.removeIf { it.id == id }

    @Synchronized
    override fun unreadCount(): Int = rows.count { !it.read }
}

class FakeGitHub(var userId: Long? = 4242, var fail: Boolean = false) : GitHubClient {
    var lastState: String? = null
    var lastVerifier: String? = null

    override fun authorizeUrl(state: String, codeChallenge: String): String {
        lastState = state
        return "https://github.test/authorize?state=$state"
    }

    override suspend fun exchange(code: String, codeVerifier: String): Long? {
        lastVerifier = codeVerifier
        return if (fail) null else userId
    }
}

class FakeTurnstile(var ok: Boolean = true) : TurnstileVerifier {
    var lastToken: String? = null
    var lastIp: String? = null

    override suspend fun verify(token: String, remoteIp: String?): Boolean {
        lastToken = token
        lastIp = remoteIp
        return ok
    }
}

private const val TEST_COOKIE_SECRET = "0123456789abcdef0123456789abcdef01234567"

fun testConfig(env: Map<String, String> = emptyMap(), without: Set<String> = emptySet()): AppConfig {
    val base = mapOf(
        "DB_URL" to "jdbc:unused",
        "ADMIN_GITHUB_ID" to "4242",
        "GITHUB_CLIENT_ID" to "cid",
        "GITHUB_CLIENT_SECRET" to "csecret",
        "TURNSTILE_SITE_KEY" to "site-key",
        "TURNSTILE_SECRET_KEY" to "tsecret",
        "COOKIE_SECRET" to TEST_COOKIE_SECRET,
    )
    return AppConfig.fromEnv((base + env) - without)
}

fun testServices(
    repo: ContentRepository = FakeRepo(),
    config: AppConfig = testConfig(),
    sessions: FakeSessionStore = FakeSessionStore(),
    messages: FakeMessageStore = FakeMessageStore(),
    github: FakeGitHub = FakeGitHub(),
    turnstile: FakeTurnstile = FakeTurnstile(),
    clock: MutableClock = MutableClock(),
): Services = Services(ContentService(repo), config, sessions, messages, github, turnstile, clock = clock)

fun Services.newAdminToken(): String = sessions.create(clock.instant())

/** Signs with the configured cookie secret regardless of whether captcha is enabled. */
fun Services.newCaptchaCookie(): String =
    dev.dukecvar.prosite.auth.CaptchaPass(requireNotNull(config.cookieSecretBytes)).issue(clock.instant())

fun HttpRequestBuilder.withCookies(vararg pairs: Pair<String, String>) {
    if (pairs.isNotEmpty()) header(HttpHeaders.Cookie, pairs.joinToString("; ") { "${it.first}=${it.second}" })
}

fun HttpRequestBuilder.sameOrigin(config: AppConfig) {
    header(HttpHeaders.Origin, config.siteOrigin)
}
