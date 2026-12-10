package dev.dukecvar.prosite.db

import dev.dukecvar.prosite.AppConfig
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessageStoreTest {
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
        private val store: MessageStore = ExposedMessageStore(db)
    }

    private val now = Instant.parse("2026-12-10T12:00:00Z")

    @AfterTest
    fun cleanup() {
        transaction(db) { exec("delete from messages") }
    }

    @Test
    fun `add returns unread row`() {
        val m = store.add("Ann", "ann@example.com", "Hi", "Hello", now)
        assertFalse(m.read)
        assertEquals("Ann", m.fromName)
        assertEquals(now, m.createdAt)
        assertEquals(m, store.get(m.id))
    }

    @Test
    fun `list is newest first`() {
        val a = store.add("A", "a@x.io", "s", "b", now)
        val b = store.add("B", "b@x.io", "s", "b", now.plusSeconds(60))
        val c = store.add("C", "c@x.io", "s", "b", now.plusSeconds(30))
        assertEquals(listOf(b.id, c.id, a.id), store.list().map { it.id })
    }

    @Test
    fun `setRead flips flag and unreadCount drops`() {
        val m = store.add("A", "a@x.io", "s", "b", now)
        store.add("B", "b@x.io", "s", "b", now)
        assertEquals(2, store.unreadCount())
        assertTrue(assertNotNull(store.setRead(m.id, true)).read)
        assertEquals(1, store.unreadCount())
        assertFalse(assertNotNull(store.setRead(m.id, false)).read)
        assertEquals(2, store.unreadCount())
    }

    @Test
    fun `setRead on missing id is null`() {
        assertNull(store.setRead(999999, true))
    }

    @Test
    fun `delete returns true then false`() {
        val m = store.add("A", "a@x.io", "s", "b", now)
        assertTrue(store.delete(m.id))
        assertFalse(store.delete(m.id))
        assertNull(store.get(m.id))
    }

    @Test
    fun `script and long body round-trip verbatim`() {
        val script = "<script>alert(1)</script>"
        val long = "x".repeat(5000)
        val a = store.add("A", "a@x.io", script, script, now)
        val b = store.add("B", "b@x.io", "s", long, now)
        assertEquals(script, store.get(a.id)?.body)
        assertEquals(script, store.get(a.id)?.subject)
        assertEquals(long, store.get(b.id)?.body)
    }

    @Test
    fun `sanitizeFailure keeps only type and SQLState`() {
        val e = kotlin.test.assertFailsWith<IllegalStateException> {
            sanitizeFailure("Message insert") {
                throw RuntimeException(
                    "wrapped",
                    java.sql.SQLException("INSERT ... VALUES ('SECRET BODY')", "23505"),
                )
            }
        }
        assertTrue(!e.toString().contains("SECRET"), e.toString())
        assertNull(e.cause)
        assertTrue(e.message!!.contains("23505"), e.message)
    }
}
