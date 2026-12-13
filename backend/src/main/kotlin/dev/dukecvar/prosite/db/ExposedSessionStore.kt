package dev.dukecvar.prosite.db

import dev.dukecvar.prosite.auth.SessionStore
import dev.dukecvar.prosite.auth.SessionTimings
import dev.dukecvar.prosite.auth.randomToken
import dev.dukecvar.prosite.auth.sha256Hex
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant

class ExposedSessionStore(private val db: Database) : SessionStore {
    override fun create(now: Instant): String {
        val token = randomToken()
        transaction(db) {
            AdminSessionsTable.insert {
                it[tokenHash] = sha256Hex(token)
                it[createdAt] = now
                it[lastSeenAt] = now
                it[expiresAt] = now.plus(SessionTimings.ABSOLUTE)
            }
        }
        return token
    }

    override fun validate(token: String, now: Instant): Boolean = transaction(db) {
        AdminSessionsTable.deleteWhere { expiresAt lessEq now }
        val hash = sha256Hex(token)
        val row = AdminSessionsTable.selectAll().where { AdminSessionsTable.tokenHash eq hash }.singleOrNull()
            ?: return@transaction false
        if (java.time.Duration.between(row[AdminSessionsTable.lastSeenAt], now) > SessionTimings.IDLE) {
            AdminSessionsTable.deleteWhere { tokenHash eq hash }
            return@transaction false
        }
        AdminSessionsTable.update({ AdminSessionsTable.tokenHash eq hash }) { it[lastSeenAt] = now }
        true
    }

    override fun delete(token: String) {
        val hash = sha256Hex(token)
        transaction(db) { AdminSessionsTable.deleteWhere { tokenHash eq hash } }
    }

}
