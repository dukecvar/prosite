package dev.dukecvar.prosite.web

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.github.smiley4.ktoropenapi.OpenApi
import io.github.smiley4.ktoropenapi.config.SchemaGenerator
import io.github.smiley4.schemakenerator.swagger.SwaggerSteps
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import dev.dukecvar.prosite.Services
import java.io.File

fun Application.module(services: Services) {
    securityHeaders()
    install(AutoHeadResponse)
    install(OpenApi) {
        info {
            title = "prosite API"
            version = "0.1.0"
        }
        schemas {
            // Nullable fields (e.g. ProjectDto.url) are always present in the JSON, so mark them required.
            generator = SchemaGenerator.kotlinx {
                nullables = SwaggerSteps.RequiredHandling.REQUIRED
                optionals = SwaggerSteps.RequiredHandling.NON_REQUIRED
            }
        }
    }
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
