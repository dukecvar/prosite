package dev.dukecvar.prosite.web

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.io.File

/**
 * Serves existing files from [staticDir] and returns the meta-injected index for every other
 * non-API GET. Mount after [apiRoutes]: `/api` is a constant segment and wins over the catch-all.
 */
fun Route.spaRoutes(staticDir: String, injector: MetaInjector) {
    val root = File(staticDir).canonicalFile
    val rootPrefix = root.path + File.separator
    get("{path...}") {
        val segments = call.parameters.getAll("path").orEmpty().filter { it.isNotEmpty() }
        if (segments.firstOrNull() == "api") {
            call.respond(HttpStatusCode.NotFound, ErrorDto("not_found", "Not found"))
            return@get
        }
        val file = resolveStatic(root, rootPrefix, segments)
        if (file != null) {
            if (segments.first() == "assets") {
                call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
            }
            call.respondFile(file)
        } else {
            call.respondText(injector.render("/" + segments.joinToString("/")), ContentType.Text.Html, HttpStatusCode.OK)
        }
    }
}

private fun resolveStatic(root: File, rootPrefix: String, segments: List<String>): File? {
    if (segments.isEmpty()) return null
    if (segments.any { it == ".." || it == "." || it.contains('/') || it.contains('\\') || it.contains('\u0000') }) return null
    val candidate = try {
        File(root, segments.joinToString(File.separator)).canonicalFile
    } catch (_: Exception) {
        return null
    }
    if (!candidate.path.startsWith(rootPrefix)) return null
    if (!candidate.isFile || candidate.name == "index.html") return null
    return candidate
}
