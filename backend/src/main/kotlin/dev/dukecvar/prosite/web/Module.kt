package dev.dukecvar.prosite.web

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import dev.dukecvar.prosite.Services
import java.io.File

fun Application.module(services: Services) {
    install(ContentNegotiation) { json() }
    install(StatusPages) {
        exception<Throwable> { call, _ ->
            call.respond(HttpStatusCode.InternalServerError, ErrorDto("internal", "Something went wrong"))
        }
    }
    val index = File(services.config.staticDir, "index.html").takeIf { it.isFile }?.readText()
        ?: "<!doctype html><html><head><!--app-head--></head><body><div id=\"root\"><!--app-body--></div></body></html>"
    val injector = MetaInjector(index, services.content, services.config.siteUrl)
    routing {
        apiRoutes(services)
        spaRoutes(services.config.staticDir, injector)
    }
}
