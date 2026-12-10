package dev.dukecvar.prosite.auth

import dev.dukecvar.prosite.AppConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

interface TurnstileVerifier {
    suspend fun verify(token: String, remoteIp: String?): Boolean
}

class KtorTurnstileVerifier(private val config: AppConfig, private val http: HttpClient) : TurnstileVerifier {
    override suspend fun verify(token: String, remoteIp: String?): Boolean = try {
        val resp = http.submitForm(
            url = config.turnstileVerifyUrl,
            formParameters = parameters {
                append("secret", config.turnstileSecretKey.orEmpty())
                append("response", token)
                if (remoteIp != null) append("remoteip", remoteIp)
            },
        )
        resp.status == HttpStatusCode.OK &&
            ((Json.parseToJsonElement(resp.bodyAsText()) as? JsonObject)?.get("success") as? JsonPrimitive)?.booleanOrNull == true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
