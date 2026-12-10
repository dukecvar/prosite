package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.AppConfig
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respond

private val SAFE_METHODS = setOf(HttpMethod.Get, HttpMethod.Head, HttpMethod.Options)

/** CSRF defence: state-changing /api requests must carry an Origin exactly equal to the site origin. */
fun Application.originGuard(config: AppConfig) {
    val allowed = config.siteOrigin
    intercept(ApplicationCallPipeline.Plugins) {
        val path = call.request.path()
        val isApi = path == "/api" || path.startsWith("/api/")
        if (isApi && call.request.httpMethod !in SAFE_METHODS &&
            call.request.headers[HttpHeaders.Origin] != allowed
        ) {
            call.respond(HttpStatusCode.Forbidden, ErrorDto("forbidden", "Cross-origin request blocked"))
            finish()
        }
    }
}
