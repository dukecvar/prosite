package dev.dukecvar.prosite.web

import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install

private val SECURITY_HEADERS = listOf(
    "Content-Security-Policy" to
        "default-src 'self'; script-src 'self' https://challenges.cloudflare.com; " +
        "frame-src https://challenges.cloudflare.com; connect-src 'self' https://challenges.cloudflare.com; " +
        "img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'",
    "Strict-Transport-Security" to "max-age=31536000; includeSubDomains",
    "X-Content-Type-Options" to "nosniff",
    "Referrer-Policy" to "strict-origin-when-cross-origin",
)

val SecurityHeadersPlugin = createApplicationPlugin("SecurityHeaders") {
    // Runs on the send pipeline for every response (routes, 404s, StatusPages, SPA, static files, 304s).
    onCallRespond { call, _ ->
        SECURITY_HEADERS.forEach { (k, v) ->
            if (!call.response.headers.contains(k)) call.response.headers.append(k, v)
        }
    }
}

fun Application.securityHeaders() {
    install(SecurityHeadersPlugin)
}
