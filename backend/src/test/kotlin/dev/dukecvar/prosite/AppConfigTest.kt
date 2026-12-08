package dev.dukecvar.prosite

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AppConfigTest {
    @Test
    fun `missing or blank DB_URL fails fast with a clear message`() {
        for (env in listOf(emptyMap(), mapOf("DB_URL" to ""), mapOf("DB_URL" to "   "))) {
            val e = assertFailsWith<IllegalStateException> { AppConfig.fromEnv(env) }
            assertTrue("DB_URL is required" in e.message!!, e.message)
        }
    }

    @Test
    fun `malformed PORT gives a clear message`() {
        val e = assertFailsWith<IllegalStateException> {
            AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x", "PORT" to "eighty"))
        }
        assertTrue("PORT" in e.message!! && "eighty" in e.message!!, e.message)
    }

    @Test
    fun `defaults apply and blank db credentials are tolerated`() {
        val c = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x"))
        assertEquals(8080, c.port)
        assertEquals("", c.dbUser)
        assertEquals("", c.dbPassword)
    }
}
