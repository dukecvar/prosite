package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.UpdateResult
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route

/** Admin content editing. Request and response bodies carry email, phone and resume text: never log them. */
fun Route.adminRoutes(services: Services) {
    get("/admin/content", {
        description = "Admin: all editable content with unfilled placeholders and the real email and phone"
        response {
            code(HttpStatusCode.OK) { body<AdminContentDto>() }
            code(HttpStatusCode.Unauthorized) { body<ErrorDto>() }
            code(HttpStatusCode.NotFound) { body<ErrorDto>() }
            code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
        }
    }) {
        if (!requireAdmin(services)) return@get
        call.response.header(HttpHeaders.CacheControl, "private, no-store")
        call.response.header(HttpHeaders.Vary, "Cookie")
        val dto = services.content.adminContent()
        if (dto == null) call.respond(HttpStatusCode.NotFound, ErrorDto("not_found", "Not found"))
        else call.respond(dto)
    }
    post("/userinfo", {
        description = "Admin: partial content update. Absent fields are unchanged; projects replaces the whole list; " +
            "each changed resume becomes the new current version"
        request { body<UserInfoUpdateDto>() }
        response {
            code(HttpStatusCode.OK) { body<StatusDto>() }
            code(HttpStatusCode.BadRequest) { body<ErrorDto>() }
            code(HttpStatusCode.Unauthorized) { body<ErrorDto>() }
            code(HttpStatusCode.Forbidden) { body<ErrorDto>() }
            code(HttpStatusCode.UnprocessableEntity) { body<ValidationErrorDto>() }
            code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
        }
    }) {
        if (!requireAdmin(services)) return@post
        call.response.header(HttpHeaders.CacheControl, "private, no-store")
        when (val r = services.content.update(call.receive<UserInfoUpdateDto>())) {
            UpdateResult.Saved -> call.respond(StatusDto("saved"))
            is UpdateResult.Invalid -> call.respond(
                HttpStatusCode.UnprocessableEntity,
                ValidationErrorDto("validation", "Some fields are invalid", r.fields),
            )
        }
    }
}
