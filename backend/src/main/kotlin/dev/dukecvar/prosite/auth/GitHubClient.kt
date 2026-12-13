package dev.dukecvar.prosite.auth

import dev.dukecvar.prosite.AppConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

interface GitHubClient {
    fun authorizeUrl(state: String, codeChallenge: String): String

    /** Exchanges an OAuth code for the GitHub user id, or null on any failure. */
    suspend fun exchange(code: String, codeVerifier: String): Long?
}

fun defaultHttpClient(): HttpClient = HttpClient(CIO) {
    install(HttpTimeout) {
        requestTimeoutMillis = 5_000
        connectTimeoutMillis = 3_000
    }
}

class KtorGitHubClient(private val config: AppConfig, private val http: HttpClient) : GitHubClient {
    private val redirectUri get() = config.siteUrl.trimEnd('/') + "/api/auth/github/callback"

    private fun enc(v: String) = URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")

    override fun authorizeUrl(state: String, codeChallenge: String): String =
        "${config.githubWebBase}/login/oauth/authorize" +
            "?client_id=${enc(config.githubClientId.orEmpty())}" +
            "&redirect_uri=${enc(redirectUri)}" +
            "&state=${enc(state)}" +
            "&code_challenge=${enc(codeChallenge)}" +
            "&code_challenge_method=S256"

    override suspend fun exchange(code: String, codeVerifier: String): Long? = try {
        val tokenResp = http.submitForm(
            url = "${config.githubWebBase}/login/oauth/access_token",
            formParameters = parameters {
                append("client_id", config.githubClientId.orEmpty())
                append("client_secret", config.githubClientSecret.orEmpty())
                append("code", code)
                append("redirect_uri", redirectUri)
                append("code_verifier", codeVerifier)
            },
        ) { accept(ContentType.Application.Json) }
        val token = if (tokenResp.status == HttpStatusCode.OK) {
            (Json.parseToJsonElement(tokenResp.bodyAsText()) as? JsonObject)
                ?.get("access_token")?.let { it as? JsonPrimitive }?.contentOrNull?.takeIf { it.isNotBlank() }
        } else null
        if (token == null) null else {
            val userResp = http.get("${config.githubApiBase}/user") {
                bearerAuth(token)
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "prosite")
            }
            if (userResp.status != HttpStatusCode.OK) null
            else (Json.parseToJsonElement(userResp.bodyAsText()).jsonObject["id"] as? JsonPrimitive)?.longOrNull
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
