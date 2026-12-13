package dev.dukecvar.prosite

import java.net.URI

data class AppConfig(
    val port: Int,
    val dbUrl: String,
    val dbUser: String,
    val dbPassword: String,
    val staticDir: String,
    val siteUrl: String,
    val adminGithubId: Long? = null,
    val githubClientId: String? = null,
    val githubClientSecret: String? = null,
    val turnstileSiteKey: String? = null,
    val turnstileSecretKey: String? = null,
    val cookieSecret: String? = null,
    val clientIpHeader: String = "X-Forwarded-For",
    val githubWebBase: String = "https://github.com",
    val githubApiBase: String = "https://api.github.com",
    val turnstileVerifyUrl: String = "https://challenges.cloudflare.com/turnstile/v0/siteverify",
) {
    /** Redacts secrets so that logging the config never leaks them. */
    override fun toString(): String {
        fun secret(value: Any?): String = if (value == null) "null" else "***"
        return "AppConfig(" + listOf(
            "port=$port",
            "dbUrl=$dbUrl",
            "dbUser=$dbUser",
            "dbPassword=${secret(dbPassword)}",
            "staticDir=$staticDir",
            "siteUrl=$siteUrl",
            "adminGithubId=$adminGithubId",
            "githubClientId=$githubClientId",
            "githubClientSecret=${secret(githubClientSecret)}",
            "turnstileSiteKey=$turnstileSiteKey",
            "turnstileSecretKey=${secret(turnstileSecretKey)}",
            "cookieSecret=${secret(cookieSecret)}",
            "clientIpHeader=$clientIpHeader",
            "githubWebBase=$githubWebBase",
            "githubApiBase=$githubApiBase",
            "turnstileVerifyUrl=$turnstileVerifyUrl",
        ).joinToString(", ") + ")"
    }

    /** scheme://host[:port] of [siteUrl]: lowercased, default port dropped, no path or trailing slash. */
    val siteOrigin: String
        get() {
            val uri = URI(siteUrl)
            val scheme = uri.scheme.lowercase()
            val defaultPort = if (scheme == "https") 443 else if (scheme == "http") 80 else -1
            val port = if (uri.port == -1 || uri.port == defaultPort) "" else ":${uri.port}"
            return "$scheme://${uri.host.lowercase()}$port"
        }

    val secureCookies: Boolean = siteUrl.startsWith("https://")

    /** UTF-8 bytes of [cookieSecret]; null when unset or shorter than 32 bytes. */
    val cookieSecretBytes: ByteArray? = cookieSecret
        ?.toByteArray(Charsets.UTF_8)
        ?.takeIf { it.size >= MIN_COOKIE_SECRET_BYTES }

    val loginEnabled: Boolean =
        adminGithubId != null && githubClientId != null && githubClientSecret != null && cookieSecretBytes != null

    val captchaEnabled: Boolean =
        turnstileSiteKey != null && turnstileSecretKey != null && cookieSecretBytes != null

    companion object {
        private const val MIN_COOKIE_SECRET_BYTES = 32

        fun fromEnv(env: Map<String, String> = System.getenv()): AppConfig {
            fun optional(name: String): String? = env[name]?.takeIf { it.isNotBlank() }

            return AppConfig(
                port = env["PORT"]?.let { raw ->
                    raw.trim().toIntOrNull() ?: throw IllegalStateException("PORT must be an integer, got \"$raw\"")
                } ?: 8080,
                dbUrl = optional("DB_URL")
                    ?: throw IllegalStateException("DB_URL is required (e.g. jdbc:postgresql://localhost:5432/prosite)"),
                dbUser = env["DB_USER"] ?: "",
                dbPassword = env["DB_PASSWORD"] ?: "",
                staticDir = env["STATIC_DIR"] ?: "/app/static",
                siteUrl = env["SITE_URL"] ?: "https://dukecvar.dev",
                adminGithubId = optional("ADMIN_GITHUB_ID")?.let { raw ->
                    raw.trim().toLongOrNull()
                        ?: throw IllegalStateException("ADMIN_GITHUB_ID must be a numeric GitHub user id, got \"$raw\"")
                },
                githubClientId = optional("GITHUB_CLIENT_ID"),
                githubClientSecret = optional("GITHUB_CLIENT_SECRET"),
                turnstileSiteKey = optional("TURNSTILE_SITE_KEY"),
                turnstileSecretKey = optional("TURNSTILE_SECRET_KEY"),
                cookieSecret = optional("COOKIE_SECRET"),
                clientIpHeader = optional("CLIENT_IP_HEADER") ?: "X-Forwarded-For",
                githubWebBase = optional("GITHUB_WEB_BASE") ?: "https://github.com",
                githubApiBase = optional("GITHUB_API_BASE") ?: "https://api.github.com",
                turnstileVerifyUrl = optional("TURNSTILE_VERIFY_URL")
                    ?: "https://challenges.cloudflare.com/turnstile/v0/siteverify",
            )
        }
    }
}
