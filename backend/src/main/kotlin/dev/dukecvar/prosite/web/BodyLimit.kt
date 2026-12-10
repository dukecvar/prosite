package dev.dukecvar.prosite.web

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingContext
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

const val MAX_BODY_BYTES = 16 * 1024L

private val bodyJson = Json { ignoreUnknownKeys = true }

/**
 * Reads a small JSON body. Answers 413 and returns null when the declared Content-Length exceeds
 * [MAX_BODY_BYTES], or when an undeclared (chunked) body turns out to be larger; the read is bounded either way.
 */
internal suspend inline fun <reified T> RoutingContext.receiveLimited(): T? {
    val declared = call.request.contentLength()
    if (declared != null && declared > MAX_BODY_BYTES) {
        call.respond(HttpStatusCode.PayloadTooLarge, ErrorDto("payload_too_large", "Request body too large"))
        return null
    }
    val bytes = call.receiveChannel().readRemaining(MAX_BODY_BYTES + 1).readByteArray()
    if (bytes.size > MAX_BODY_BYTES) {
        call.respond(HttpStatusCode.PayloadTooLarge, ErrorDto("payload_too_large", "Request body too large"))
        return null
    }
    return try {
        bodyJson.decodeFromString<T>(bytes.decodeToString())
    } catch (e: SerializationException) {
        throw BadRequestException("Invalid request body")
    } catch (e: IllegalArgumentException) {
        throw BadRequestException("Invalid request body")
    }
}
