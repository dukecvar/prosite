package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import kotlinx.coroutines.CancellationException

private const val CAPTCHA_MAX_AGE = 24 * 60 * 60

fun Route.captchaRoutes(services: Services) {
    val config = services.config
    route("/captcha") {
        post("/verify", {
            description = "Verifies a Turnstile token and, on success, sets the captcha_pass cookie"
            request { body<CaptchaVerifyDto>() }
            response {
                code(HttpStatusCode.OK) { body<StatusDto>() }
                code(HttpStatusCode.BadRequest) { body<ErrorDto>() }
                code(HttpStatusCode.Forbidden) { body<ErrorDto>() }
                code(HttpStatusCode.NotFound) { body<ErrorDto>() }
                code(HttpStatusCode.PayloadTooLarge) { body<ErrorDto>() }
                code(HttpStatusCode.UnprocessableEntity) { body<ValidationErrorDto>() }
                code(HttpStatusCode.InternalServerError) { body<ErrorDto>() }
            }
        }) {
            val pass = services.captchaPass
            if (!config.captchaEnabled || pass == null) {
                call.respond(HttpStatusCode.NotFound, ErrorDto("captcha_disabled", "Captcha is not enabled"))
                return@post
            }
            val dto = receiveLimited<CaptchaVerifyDto>() ?: return@post
            if (dto.token.isBlank()) {
                call.respond(
                    HttpStatusCode.UnprocessableEntity,
                    ValidationErrorDto("validation", "Invalid request", mapOf("token" to "Token is required")),
                )
                return@post
            }
            val ok = try {
                services.turnstile.verify(dto.token, call.clientIp(config))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                call.application.environment.log.warn("Turnstile verification failed: ${e::class.simpleName}")
                false
            }
            if (!ok) {
                call.respond(HttpStatusCode.Forbidden, ErrorDto("captcha_failed", "Captcha verification failed"))
                return@post
            }
            call.response.cookies.append(
                cookie(CAPTCHA_COOKIE, pass.issue(services.clock.instant()), "/", CAPTCHA_MAX_AGE, config.secureCookies),
            )
            call.respond(StatusDto("ok"))
        }
    }
}
