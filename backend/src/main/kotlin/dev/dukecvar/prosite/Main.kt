package dev.dukecvar.prosite

import dev.dukecvar.prosite.auth.KtorGitHubClient
import dev.dukecvar.prosite.auth.KtorTurnstileVerifier
import dev.dukecvar.prosite.auth.defaultHttpClient
import dev.dukecvar.prosite.db.ExposedContentRepository
import dev.dukecvar.prosite.db.ExposedMessageStore
import dev.dukecvar.prosite.db.ExposedSessionStore
import dev.dukecvar.prosite.db.connectAndMigrate
import dev.dukecvar.prosite.web.module
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

fun main() {
    val config = AppConfig.fromEnv()
    val db = connectAndMigrate(config)
    val http = defaultHttpClient()
    val services = Services(
        content = ContentService(ExposedContentRepository(db)),
        config = config,
        sessions = ExposedSessionStore(db),
        messages = ExposedMessageStore(db),
        github = KtorGitHubClient(config, http),
        turnstile = KtorTurnstileVerifier(config, http),
    )
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(services) }.start(wait = true)
}
