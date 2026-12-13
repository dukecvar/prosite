package dev.dukecvar.prosite.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

private val secureRandom = SecureRandom()
private val b64 = Base64.getUrlEncoder().withoutPadding()

fun randomToken(bytes: Int = 32): String {
    val buf = ByteArray(bytes)
    secureRandom.nextBytes(buf)
    return b64.encodeToString(buf)
}

private fun sha256(s: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))

fun sha256Hex(s: String): String = sha256(s).joinToString("") { "%02x".format(it) }

fun s256Challenge(verifier: String): String = b64.encodeToString(sha256(verifier))
