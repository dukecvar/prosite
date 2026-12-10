package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingContext

const val SESSION_COOKIE = "session"
const val CAPTCHA_COOKIE = "captcha_pass"
const val OAUTH_COOKIE = "oauth_state"

data class Viewer(val admin: Boolean, val verified: Boolean)

/** Resolves who is calling from cookies alone. Never throws, whatever the cookie contains. */
fun Services.viewer(call: ApplicationCall): Viewer {
    val now = clock.instant()
    val admin = config.loginEnabled && try {
        val token = call.request.cookies[SESSION_COOKIE]
        !token.isNullOrEmpty() && sessions.validate(token, now)
    } catch (e: Exception) {
        false
    }
    val verified = admin || (config.captchaEnabled && try {
        captchaPass?.isValid(call.request.cookies[CAPTCHA_COOKIE], now) == true
    } catch (e: Exception) {
        false
    })
    return Viewer(admin, verified)
}

suspend fun RoutingContext.requireAdmin(services: Services): Boolean {
    markPrivate()
    if (services.viewer(call).admin) return true
    call.respond(HttpStatusCode.Unauthorized, ErrorDto("unauthorized", "Login required"))
    return false
}
