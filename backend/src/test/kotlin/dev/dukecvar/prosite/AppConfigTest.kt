package dev.dukecvar.prosite

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test
    fun `malformed ADMIN_GITHUB_ID gives a clear message`() {
        val e = assertFailsWith<IllegalStateException> {
            AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x", "ADMIN_GITHUB_ID" to "abc"))
        }
        assertTrue("ADMIN_GITHUB_ID" in e.message!! && "abc" in e.message!!, e.message)
    }

    @Test
    fun `auth and captcha are disabled by default`() {
        val c = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x"))
        assertEquals(false, c.loginEnabled)
        assertEquals(false, c.captchaEnabled)
        assertEquals("X-Forwarded-For", c.clientIpHeader)
    }

    @Test
    fun `login is enabled only with admin id, github credentials and a 32-char cookie secret`() {
        val full = mapOf(
            "DB_URL" to "jdbc:x",
            "ADMIN_GITHUB_ID" to "4242",
            "GITHUB_CLIENT_ID" to "gh-id",
            "GITHUB_CLIENT_SECRET" to "gh-secret",
            "COOKIE_SECRET" to "a".repeat(32),
        )
        assertEquals(true, AppConfig.fromEnv(full).loginEnabled)
        val short = full + ("COOKIE_SECRET" to "a".repeat(31)) +
            ("TURNSTILE_SITE_KEY" to "site") + ("TURNSTILE_SECRET_KEY" to "secret")
        val c = AppConfig.fromEnv(short)
        assertEquals(false, c.loginEnabled)
        assertEquals(false, c.captchaEnabled)
        assertEquals(null, c.cookieSecretBytes)
    }

    @Test
    fun `captcha needs both turnstile keys and a valid cookie secret`() {
        val base = mapOf("DB_URL" to "jdbc:x", "COOKIE_SECRET" to "b".repeat(40))
        assertEquals(true, AppConfig.fromEnv(base + mapOf(
            "TURNSTILE_SITE_KEY" to "site", "TURNSTILE_SECRET_KEY" to "secret",
        )).captchaEnabled)
        assertEquals(false, AppConfig.fromEnv(base + ("TURNSTILE_SITE_KEY" to "site")).captchaEnabled)
    }

    @Test
    fun `blank optional values count as unset`() {
        val c = AppConfig.fromEnv(mapOf(
            "DB_URL" to "jdbc:x",
            "ADMIN_GITHUB_ID" to "  ",
            "COOKIE_SECRET" to "",
            "CLIENT_IP_HEADER" to " ",
        ))
        assertEquals(null, c.adminGithubId)
        assertEquals(null, c.cookieSecret)
        assertEquals("X-Forwarded-For", c.clientIpHeader)
    }

    @Test
    fun `siteOrigin and secureCookies derive from SITE_URL`() {
        val a = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x", "SITE_URL" to "https://dukecvar.dev/"))
        assertEquals("https://dukecvar.dev", a.siteOrigin)
        assertEquals(true, a.secureCookies)
        val b = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x", "SITE_URL" to "http://localhost:8080/x"))
        assertEquals("http://localhost:8080", b.siteOrigin)
        assertEquals(false, b.secureCookies)
    }

    @Test
    fun `toString never reveals secret values`() {
        val c = AppConfig.fromEnv(mapOf(
            "DB_URL" to "jdbc:x",
            "DB_PASSWORD" to "dbpw-SECRET-7731",
            "GITHUB_CLIENT_SECRET" to "ghsec-SECRET-7732",
            "TURNSTILE_SECRET_KEY" to "tssec-SECRET-7733",
            "COOKIE_SECRET" to "cookie-SECRET-7734-" + "x".repeat(20),
        ))
        val text = c.toString()
        for (secret in listOf("dbpw-SECRET-7731", "ghsec-SECRET-7732", "tssec-SECRET-7733", "cookie-SECRET-7734")) {
            assertFalse(secret in text, "toString leaked a secret: $text")
        }
        assertTrue("jdbc:x" in text, text)
    }

    @Test
    fun `toString shows null for unset secrets`() {
        val text = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x", "DB_PASSWORD" to "")).toString()
        assertTrue("githubClientSecret=null" in text, text)
        assertTrue("cookieSecret=null" in text, text)
    }

    @Test
    fun `siteOrigin is normalised`() {
        fun origin(url: String) = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:x", "SITE_URL" to url)).siteOrigin
        assertEquals("https://dukecvar.dev", origin("HTTPS://DukeCvar.DEV/"))
        assertEquals("https://dukecvar.dev", origin("https://dukecvar.dev:443"))
        assertEquals("http://localhost", origin("http://localhost:80/x"))
        assertEquals("http://localhost:8080", origin("http://LocalHost:8080"))
        assertEquals("https://dukecvar.dev:8443", origin("https://dukecvar.dev:8443"))
    }
}
