package dev.dukecvar.prosite.web

import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class HealthDto(val status: String)

fun Route.apiRoutes() {
    route("/api") {
        get("/health") { call.respond(HealthDto("ok")) }
    }
}
