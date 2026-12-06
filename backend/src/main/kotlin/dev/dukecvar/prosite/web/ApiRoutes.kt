package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.db.ResumeType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import java.security.MessageDigest

@Serializable
data class HealthDto(val status: String)

private val notFound = ErrorDto("not_found", "Not found")

private fun etagOf(dto: ResumeDto): String {
    val digest = MessageDigest.getInstance("SHA-256").digest("${dto.contentMd}\n${dto.updatedAt}".toByteArray())
    return "\"" + digest.take(16).joinToString("") { "%02x".format(it) } + "\""
}

private suspend fun RoutingContext.respondResume(services: Services, type: ResumeType) {
    val dto = services.content.resume(type)
    if (dto == null) {
        call.respond(HttpStatusCode.NotFound, notFound)
        return
    }
    val etag = etagOf(dto)
    call.response.header(HttpHeaders.ETag, etag)
    call.response.header(HttpHeaders.CacheControl, "public, max-age=300, must-revalidate")
    val inm = call.request.headers[HttpHeaders.IfNoneMatch]
    if (inm != null && inm.split(",").map { it.trim().removePrefix("W/") }.any { it == etag || it == "*" }) {
        call.respond(HttpStatusCode.NotModified)
    } else {
        call.respond(dto)
    }
}

fun Route.apiRoutes(services: Services) {
    route("/api") {
        get("/health") { call.respond(HealthDto("ok")) }
        get("/userinfo") {
            val info = services.content.userInfo()
            if (info == null) call.respond(HttpStatusCode.NotFound, notFound) else call.respond(info)
        }
        get("/resumes/current/brief") { respondResume(services, ResumeType.brief) }
        get("/resumes/current/full") { respondResume(services, ResumeType.full) }
        // Catch-all for unmatched /api/* paths. More specific routes above win; this group is
        // registered before the SPA fallback so API misses never return HTML.
        route("{...}") {
            handle { call.respond(HttpStatusCode.NotFound, notFound) }
        }
    }
}
