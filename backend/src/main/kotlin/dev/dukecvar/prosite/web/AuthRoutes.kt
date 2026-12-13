package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.auth.randomToken
import dev.dukecvar.prosite.auth.s256Challenge
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.ContentType
import io.ktor.http.Cookie
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.route
import java.security.MessageDigest

private const val OAUTH_PATH = "/api/auth"
private const val OAUTH_MAX_AGE = 600
private const val SESSION_MAX_AGE = 7 * 24 * 60 * 60

private val lax = mapOf("SameSite" to "Lax")

internal fun cookie(name: String, value: String, path: String, maxAge: Int, secure: Boolean) = Cookie(
    name = name,
    value = value,
    maxAge = maxAge,
    path = path,
    secure = secure,
    httpOnly = true,
    extensions = lax,
)

private fun RoutingContext.clearCookie(services: Services, name: String, path: String) {
    call.response.cookies.append(cookie(name, "", path, 0, services.config.secureCookies))
}

private const val NOT_AUTHORIZED_HTML =
    "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>Not authorized</title></head>" +
        "<body><h1>Not authorized</h1><p>This GitHub account is not allowed to sign in.</p>" +
        "<p><a href=\"/\">Back to the site</a></p></body></html>"

private fun constantTimeEquals(a: String, b: String): Boolean =
    MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

fun Route.authRoutes(services: Services) {
    val config = services.config
    route("/auth") {
        get("/github/start", {
            description = "Starts the GitHub login: sets a short-lived state cookie and redirects to GitHub"
            response {
                code(HttpStatusCode.Found) { description = "Redirect to GitHub's authorize URL" }
                code(HttpStatusCode.NotFound) { body<ErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            if (!config.loginEnabled) {
                call.respond(HttpStatusCode.NotFound, ErrorDto("login_disabled", "Login is not enabled"))
                return@get
            }
            val state = randomToken()
            val verifier = randomToken()
            call.response.cookies.append(cookie(OAUTH_COOKIE, "$state.$verifier", OAUTH_PATH, OAUTH_MAX_AGE, config.secureCookies))
            call.respondRedirect(services.github.authorizeUrl(state, s256Challenge(verifier)), permanent = false)
        }
        get("/github/callback", {
            description = "GitHub OAuth callback: verifies state, exchanges the code and starts an admin session"
            request {
                queryParameter<String>("code") { description = "Authorization code from GitHub"; required = false }
                queryParameter<String>("state") { description = "State echoed back by GitHub"; required = false }
            }
            response {
                code(HttpStatusCode.Found) { description = "Logged in; redirect to /" }
                code(HttpStatusCode.BadRequest) { body<ErrorDto>() }
                code(HttpStatusCode.Forbidden) { description = "HTML page: this GitHub account is not authorized" }
                code(HttpStatusCode.BadGateway) { body<ErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            // The one-time cookie is spent whatever happens next.
            val raw = call.request.cookies[OAUTH_COOKIE]
            clearCookie(services, OAUTH_COOKIE, OAUTH_PATH)
            if (!config.loginEnabled) {
                call.respond(HttpStatusCode.NotFound, ErrorDto("login_disabled", "Login is not enabled"))
                return@get
            }
            val cookieState = raw?.substringBefore('.', "").orEmpty()
            val verifier = raw?.substringAfter('.', "").orEmpty()
            val state = call.request.queryParameters["state"].orEmpty()
            val code = call.request.queryParameters["code"].orEmpty()
            if (cookieState.isEmpty() || verifier.isEmpty() || code.isEmpty() || !constantTimeEquals(state, cookieState)) {
                call.respond(HttpStatusCode.BadRequest, ErrorDto("invalid_state", "Invalid or expired login attempt"))
                return@get
            }
            val githubId = services.github.exchange(code, verifier)
            if (githubId == null) {
                call.respond(HttpStatusCode.BadGateway, ErrorDto("login_failed", "GitHub login failed"))
                return@get
            }
            if (githubId != config.adminGithubId) {
                call.respondText(NOT_AUTHORIZED_HTML, ContentType.Text.Html, HttpStatusCode.Forbidden)
                return@get
            }
            val token = services.sessions.create(services.clock.instant())
            call.response.cookies.append(cookie(SESSION_COOKIE, token, "/", SESSION_MAX_AGE, config.secureCookies))
            call.respondRedirect("/", permanent = false)
        }
        get("/me", {
            description = "Whether the caller is the logged-in admin, and whether login is enabled at all"
            response {
                code(HttpStatusCode.OK) { body<MeDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            markPrivate()
            call.respond(MeDto(loggedIn = services.viewer(call).admin, loginEnabled = config.loginEnabled))
        }
        post("/logout", {
            description = "Ends the admin session (idempotent)"
            response {
                code(HttpStatusCode.OK) { body<StatusDto>() }
                code(HttpStatusCode.Forbidden) { body<ErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            val token = call.request.cookies[SESSION_COOKIE]
            if (!token.isNullOrEmpty()) {
                try {
                    services.sessions.delete(token)
                } catch (e: Exception) {
                    call.application.environment.log.warn("Session delete failed on logout")
                }
            }
            clearCookie(services, SESSION_COOKIE, "/")
            call.respond(StatusDto("ok"))
        }
    }
}
