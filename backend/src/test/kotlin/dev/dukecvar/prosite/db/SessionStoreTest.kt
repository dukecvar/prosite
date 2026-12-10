package dev.dukecvar.prosite.db

import dev.dukecvar.prosite.AppConfig
import dev.dukecvar.prosite.auth.SessionStore
import dev.dukecvar.prosite.auth.sha256Hex
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Duration
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionStoreTest {
    companion object {
        private val container = PostgreSQLContainer("postgres:16-alpine").also { it.start() }
        private val db = connectAndMigrate(
            AppConfig(
                port = 0,
                dbUrl = container.jdbcUrl,
                dbUser = container.username,
                dbPassword = container.password,
                staticDir = "",
                siteUrl = "",
            ),
        )
        private val store: SessionStore = ExposedSessionStore(db)
    }

    private val now = Instant.parse("2026-12-10T12:00:00Z")

    @AfterTest
    fun cleanup() {
        transaction(db) { exec("delete from admin_sessions") }
    }

    private fun rowCount() = transaction(db) { AdminSessionsTable.selectAll().count() }

    @Test
    fun `create then validate at same instant is true`() {
        val t = store.create(now)
        assertTrue(store.validate(t, now))
    }

    @Test
    fun `raw token is not stored, only its sha256`() {
        val t = store.create(now)
        transaction(db) {
            val row = AdminSessionsTable.selectAll().single()
            assertEquals(sha256Hex(t), row[AdminSessionsTable.tokenHash])
            assertFalse(row[AdminSessionsTable.tokenHash] == t)
        }
    }

    @Test
    fun `use extends idle window`() {
        val t = store.create(now)
        val h = Duration.ofHours(11)
        assertTrue(store.validate(t, now + h))
        assertTrue(store.validate(t, now + h + h))
    }

    @Test
    fun `idle beyond 12h is false and row removed`() {
        val t = store.create(now)
        assertTrue(store.validate(t, now + Duration.ofHours(11)))
        assertFalse(store.validate(t, now + Duration.ofHours(11 + 13)))
        assertEquals(0L, rowCount())
    }

    @Test
    fun `absolute lifetime of 7 days is enforced even with continuous use`() {
        val t = store.create(now)
        var at = now
        while (at < now + Duration.ofDays(7) - Duration.ofHours(11)) {
            at += Duration.ofHours(11)
            assertTrue(store.validate(t, at))
        }
        assertFalse(store.validate(t, now + Duration.ofDays(7)))
        assertEquals(0L, rowCount())
    }

    @Test
    fun `delete makes validate false`() {
        val t = store.create(now)
        store.delete(t)
        assertFalse(store.validate(t, now))
    }

    @Test
    fun `garbage token is false`() {
        assertFalse(store.validate("garbage", now))
    }

    @Test
    fun `validate purges other expired rows`() {
        store.create(now)
        val live = store.create(now + Duration.ofDays(8))
        assertTrue(store.validate(live, now + Duration.ofDays(8)))
        assertEquals(1L, rowCount())
    }
}
