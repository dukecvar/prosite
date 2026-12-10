package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.ContentValidator
import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.db.MessageRow
import io.github.smiley4.ktoropenapi.delete
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.route

private val EMAIL = ContentValidator.EMAIL
private val notFound = ErrorDto("not_found", "Not found")

private fun MessageRow.toDto() = MessageDto(id, fromName, fromEmail, subject, body, read, createdAt.toString())

/** Non-integer or out-of-range ids parse to null, which callers answer with 404. */
private fun RoutingContext.messageId(): Int? = call.parameters["id"]?.toIntOrNull()

private fun validate(input: MessageInputDto): Map<String, String> {
    val errors = LinkedHashMap<String, String>()
    if (input.fromName.isEmpty()) errors["fromName"] = "Name is required"
    else if (input.fromName.length > 200) errors["fromName"] = "Name must be at most 200 characters"
    if (input.fromEmail.isEmpty()) errors["fromEmail"] = "Email is required"
    else if (input.fromEmail.length > 254 || !EMAIL.matches(input.fromEmail)) errors["fromEmail"] = "A valid email is required"
    if (input.subject.isEmpty()) errors["subject"] = "Subject is required"
    else if (input.subject.length > 200) errors["subject"] = "Subject must be at most 200 characters"
    if (input.body.isEmpty()) errors["body"] = "Message is required"
    else if (input.body.length > 5000) errors["body"] = "Message must be at most 5000 characters"
    return errors
}

fun Route.messageRoutes(services: Services) {
    val config = services.config
    route("/messages") {
        post({
            description = "Sends a message to the site owner. Verified viewers only; rate limited per client IP"
            request { body<MessageInputDto>() }
            response {
                code(HttpStatusCode.Created) { body<StatusDto>() }
                code(HttpStatusCode.BadRequest) { body<ErrorDto>() }
                code(HttpStatusCode.Forbidden) { body<ErrorDto>() }
                code(HttpStatusCode.PayloadTooLarge) { body<ErrorDto>() }
                code(HttpStatusCode.UnprocessableEntity) { body<ValidationErrorDto>() }
                code(HttpStatusCode.TooManyRequests) { body<ErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            if (!services.viewer(call).verified) {
                call.respond(HttpStatusCode.Forbidden, ErrorDto("captcha_required", "Verification required"))
                return@post
            }
            val raw = receiveLimited<MessageInputDto>() ?: return@post
            val input = MessageInputDto(raw.fromName.trim(), raw.fromEmail.trim(), raw.subject.trim(), raw.body.trim())
            val errors = validate(input)
            if (errors.isNotEmpty()) {
                call.respond(HttpStatusCode.UnprocessableEntity, ValidationErrorDto("validation", "Invalid message", errors))
                return@post
            }
            val now = services.clock.instant()
            if (!services.messageLimiter.tryAcquire(call.clientIp(config), now)) {
                call.respond(HttpStatusCode.TooManyRequests, ErrorDto("rate_limited", "Too many messages, try again later"))
                return@post
            }
            services.messages.add(input.fromName, input.fromEmail, input.subject, input.body, now)
            call.respond(HttpStatusCode.Created, StatusDto("sent"))
        }
        get({
            description = "Admin: all messages, newest first, with the unread count"
            response {
                code(HttpStatusCode.OK) { body<MessagesDto>() }
                code(HttpStatusCode.Unauthorized) { body<ErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            if (!requireAdmin(services)) return@get
            call.respond(MessagesDto(services.messages.list().map { it.toDto() }, services.messages.unreadCount()))
        }
        route("/{id}") {
            get({
                description = "Admin: one message"
                request { pathParameter<String>("id") }
                response {
                    code(HttpStatusCode.OK) { body<MessageDto>() }
                    code(HttpStatusCode.Unauthorized) { body<ErrorDto>() }
                    code(HttpStatusCode.NotFound) { body<ErrorDto>() }
                    code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
                }
            }) {
                if (!requireAdmin(services)) return@get
                val row = messageId()?.let { services.messages.get(it) }
                if (row == null) call.respond(HttpStatusCode.NotFound, notFound) else call.respond(row.toDto())
            }
            post({
                description = "Admin: marks a message read or unread"
                request {
                    pathParameter<String>("id")
                    body<MessageReadDto>()
                }
                response {
                    code(HttpStatusCode.OK) { body<MessageDto>() }
                    code(HttpStatusCode.BadRequest) { body<ErrorDto>() }
                    code(HttpStatusCode.Unauthorized) { body<ErrorDto>() }
                    code(HttpStatusCode.Forbidden) { body<ErrorDto>() }
                    code(HttpStatusCode.NotFound) { body<ErrorDto>() }
                    code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
                }
            }) {
                if (!requireAdmin(services)) return@post
                val id = messageId()
                if (id == null) {
                    call.respond(HttpStatusCode.NotFound, notFound)
                    return@post
                }
                val dto = call.receive<MessageReadDto>()
                val row = services.messages.setRead(id, dto.read)
                if (row == null) call.respond(HttpStatusCode.NotFound, notFound) else call.respond(row.toDto())
            }
            delete({
                description = "Admin: deletes a message"
                request { pathParameter<String>("id") }
                response {
                    code(HttpStatusCode.NoContent) { }
                    code(HttpStatusCode.Unauthorized) { body<ErrorDto>() }
                    code(HttpStatusCode.Forbidden) { body<ErrorDto>() }
                    code(HttpStatusCode.NotFound) { body<ErrorDto>() }
                    code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
                }
            }) {
                if (!requireAdmin(services)) return@delete
                val id = messageId()
                if (id != null && services.messages.delete(id)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.NotFound, notFound)
            }
        }
    }
}
