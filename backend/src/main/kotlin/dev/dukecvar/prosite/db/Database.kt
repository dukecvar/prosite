package dev.dukecvar.prosite.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import dev.dukecvar.prosite.AppConfig
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database

fun connectAndMigrate(cfg: AppConfig): Database {
    val ds = HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = cfg.dbUrl
            username = cfg.dbUser
            password = cfg.dbPassword
            maximumPoolSize = 5
        },
    )
    Flyway.configure().dataSource(ds).load().migrate()
    return Database.connect(ds)
}
