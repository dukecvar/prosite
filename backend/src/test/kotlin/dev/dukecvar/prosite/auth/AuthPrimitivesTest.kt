package dev.dukecvar.prosite.auth

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthPrimitivesTest {
    private val now = Instant.parse("2026-12-10T12:00:00Z")

    @Test
    fun `s256Challenge matches RFC 7636 vector`() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            s256Challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun `sha256Hex of abc`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc"))
    }

    @Test
    fun `randomToken is unique url-safe 43 chars`() {
        val a = randomToken()
        val b = randomToken()
        assertNotEquals(a, b)
        for (t in listOf(a, b)) {
            assertEquals(43, t.length)
            assertTrue(Regex("[A-Za-z0-9_-]+").matches(t))
        }
    }

    @Test
    fun `captcha pass lifetime`() {
        val pass = CaptchaPass("secret".toByteArray())
        val v = pass.issue(now)
        assertTrue(pass.isValid(v, now))
        assertTrue(pass.isValid(v, now.plus(Duration.ofHours(23).plusMinutes(59))))
        assertTrue(pass.isValid(v, now.plus(Duration.ofHours(24)).minusSeconds(1)))
        assertFalse(pass.isValid(v, now.plus(Duration.ofHours(24))))
    }

    @Test
    fun `captcha pass rejects tampering`() {
        val pass = CaptchaPass("secret".toByteArray())
        val v = pass.issue(now)
        val (exp, sig) = v.split(".")
        val flipped = (if (sig.first() == 'A') 'B' else 'A') + sig.drop(1)
        assertFalse(pass.isValid("$exp.$flipped", now))
        assertFalse(pass.isValid("${exp.toLong() + 1000}.$sig", now))
        assertFalse(pass.isValid(CaptchaPass("other".toByteArray()).issue(now), now))
    }

    @Test
    fun `captcha pass garbage never throws`() {
        val pass = CaptchaPass("secret".toByteArray())
        for (g in listOf(null, "", "abc", "123.", ".abc", "notanumber.sig", "x".repeat(10_000))) {
            assertFalse(pass.isValid(g, now))
        }
    }

    @Test
    fun `rate limiter sliding window`() {
        val rl = RateLimiter(5, Duration.ofHours(1))
        repeat(5) { assertTrue(rl.tryAcquire("a", now)) }
        assertFalse(rl.tryAcquire("a", now))
        assertTrue(rl.tryAcquire("b", now))
        assertTrue(rl.tryAcquire("a", now.plus(Duration.ofHours(1)).plusSeconds(1)))
    }

    private fun hmac(secret: String, payload: String): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.toByteArray()))
    }

    @Test
    fun `captcha pass rejects non canonical expiry even with valid mac`() {
        val pass = CaptchaPass("secret".toByteArray())
        val exp = now.plusSeconds(3600).epochSecond
        assertTrue(pass.isValid("$exp.${hmac("secret", "$exp")}", now))
        for (e in listOf("+$exp", "0$exp")) {
            assertFalse(pass.isValid("$e.${hmac("secret", e)}", now))
        }
    }

    @Test
    fun `captcha pass requires non-empty secret`() {
        assertFailsWith<IllegalArgumentException> { CaptchaPass(ByteArray(0)) }
    }

    @Test
    fun `rate limiter evicts stale keys`() {
        val rl = RateLimiter(5, Duration.ofHours(1))
        rl.tryAcquire("old", now)
        assertEquals(1, rl.trackedKeys)
        rl.tryAcquire("new", now.plus(Duration.ofHours(2)))
        assertEquals(1, rl.trackedKeys)
    }
}
