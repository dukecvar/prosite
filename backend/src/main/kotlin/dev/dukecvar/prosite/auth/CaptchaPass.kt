package dev.dukecvar.prosite.auth

import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class CaptchaPass(private val secret: ByteArray) {
    init {
        require(secret.isNotEmpty()) { "secret must not be empty" }
    }

    private fun sign(payload: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        return mac.doFinal(payload.toByteArray(Charsets.UTF_8))
    }

    fun issue(now: Instant): String {
        val exp = now.plus(LIFETIME).epochSecond.toString()
        return exp + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(exp))
    }

    fun isValid(value: String?, now: Instant): Boolean {
        return try {
            if (value == null || value.length > 256) return false
            val dot = value.indexOf('.')
            if (dot <= 0 || dot == value.length - 1) return false
            val exp = value.substring(0, dot)
            if (!EXP_FORMAT.matches(exp)) return false
            val given = Base64.getUrlDecoder().decode(value.substring(dot + 1))
            val expected = sign(exp)
            val sigOk = MessageDigest.isEqual(expected, given)
            val expiry = exp.toLong()
            sigOk && now.epochSecond < expiry
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        // canonical decimal: no sign, no leading zeros, at most 12 digits
        private val EXP_FORMAT = Regex("0|[1-9][0-9]{0,11}")
        val LIFETIME: Duration = Duration.ofHours(24)
    }
}
