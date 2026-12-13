package dev.dukecvar.prosite.web

import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.request.ContentTransformationException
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
import io.ktor.server.application.log
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import kotlinx.coroutines.CancellationException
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
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorDto("bad_request", "Invalid request body"))
        }
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorDto("bad_request", "Invalid request body"))
        }
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            call.application.log.error("Unhandled exception on ${call.request.httpMethod.value} ${call.request.uri}", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorDto("internal", "Something went wrong"))
        }
    }
    originGuard(services.config)
    val indexFile = File(services.config.staticDir, "index.html")
    val index = indexFile.takeIf { it.isFile }?.readText()
        ?: run {
            log.warn("index.html not found at ${indexFile.absolutePath}; serving a minimal built-in shell")
            null
        }
        ?: "<!doctype html><html><head><!--app-head--></head><body><div id=\"root\"><!--app-body--></div></body></html>"
    val injector = MetaInjector(index, services.content, services.config.siteUrl)
    routing {
        apiRoutes(services)
        spaRoutes(services.config.staticDir, injector)
    }
}
