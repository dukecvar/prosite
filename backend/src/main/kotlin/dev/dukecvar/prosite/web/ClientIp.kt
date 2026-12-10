package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.AppConfig
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin

/** The proxy appends the real peer last, so take the last non-blank entry of the configured header. */
fun ApplicationCall.clientIp(config: AppConfig): String {
    val fromHeader = request.headers.getAll(config.clientIpHeader)
        ?.flatMap { it.split(',') }?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }
    return fromHeader ?: request.origin.remoteHost
}
