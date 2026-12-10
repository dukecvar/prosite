package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.db.ResumeType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.openApi
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class HealthDto(val status: String)

private val notFound = ErrorDto("not_found", "Not found")

internal fun RoutingContext.markPrivate() {
    call.response.header(HttpHeaders.CacheControl, "private, no-store")
    call.response.header(HttpHeaders.Vary, "Cookie")
}

private suspend fun RoutingContext.respondResume(services: Services, type: ResumeType) {
    val dto = services.content.resume(type, services.viewer(call).verified)
    markPrivate()
    if (dto == null) call.respond(HttpStatusCode.NotFound, notFound) else call.respond(dto)
}

private fun resumeDoc(desc: String): io.github.smiley4.ktoropenapi.config.RouteConfig.() -> Unit = {
    description = desc
    response {
        code(HttpStatusCode.OK) { body<ResumeDto>() }
        code(HttpStatusCode.NotFound) { body<ErrorDto>() }
        code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
    }
}

fun Route.apiRoutes(services: Services) {
    route("/api") {
        route("/openapi.json") {
            openApi()
        }
        get("/health", {
            description = "Liveness check"
            response {
                code(HttpStatusCode.OK) { body<HealthDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) { call.respond(HealthDto("ok")) }
        get("/userinfo", {
            description = "Public profile: name, titles, location, bio, summary, projects and links"
            response {
                code(HttpStatusCode.OK) { body<UserInfoDto>() }
                code(HttpStatusCode.NotFound) { body<ErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            val info = services.content.userInfo(services.viewer(call).verified)
            markPrivate()
            if (info == null) {
                call.respond(HttpStatusCode.NotFound, notFound)
            } else {
                val key = if (services.config.captchaEnabled) services.config.turnstileSiteKey else null
                call.respond(info.copy(captchaSiteKey = key))
            }
        }
        get("/resumes/current/brief", resumeDoc("The current brief resume as markdown")) { respondResume(services, ResumeType.brief) }
        get("/resumes/current/full", resumeDoc("The current full resume as markdown")) { respondResume(services, ResumeType.full) }
        authRoutes(services)
        captchaRoutes(services)
        messageRoutes(services)
        adminRoutes(services)
        // Catch-all for unmatched /api/* paths. More specific routes above win; this group is
        // registered before the SPA fallback so API misses never return HTML.
        route("{...}") {
            handle { call.respond(HttpStatusCode.NotFound, notFound) }
        }
    }
}
