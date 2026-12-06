package dev.dukecvar.prosite

import dev.dukecvar.prosite.db.ExposedContentRepository
import dev.dukecvar.prosite.db.connectAndMigrate
import dev.dukecvar.prosite.web.module
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty

fun main() {
    val config = AppConfig.fromEnv()
    val db = connectAndMigrate(config)
    val services = Services(ContentService(ExposedContentRepository(db)), config)
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(services) }.start(wait = true)
}
