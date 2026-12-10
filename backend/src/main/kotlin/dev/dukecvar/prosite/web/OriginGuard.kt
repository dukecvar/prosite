package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.AppConfig
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.httpMethod
import io.ktor.server.response.respond

private val SAFE_METHODS = setOf(HttpMethod.Get, HttpMethod.Head, HttpMethod.Options)

/**
 * CSRF defence: every state-changing request (anything but GET/HEAD/OPTIONS) must carry an Origin exactly
 * equal to the site origin. Deliberately path-agnostic, so percent-encoded or non-normalised variants of
 * /api cannot slip past a prefix check; all legitimate writes are under /api and send the site Origin.
 */
fun Application.originGuard(config: AppConfig) {
    val allowed = config.siteOrigin
    intercept(ApplicationCallPipeline.Plugins) {
        if (call.request.httpMethod !in SAFE_METHODS && call.request.headers[HttpHeaders.Origin] != allowed) {
            call.respond(HttpStatusCode.Forbidden, ErrorDto("forbidden", "Cross-origin request blocked"))
            finish()
        }
    }
}
