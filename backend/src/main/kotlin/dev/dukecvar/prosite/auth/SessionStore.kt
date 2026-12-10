package dev.dukecvar.prosite.auth

import java.time.Duration
import java.time.Instant

object SessionTimings {
    val IDLE: Duration = Duration.ofHours(12)
    val ABSOLUTE: Duration = Duration.ofDays(7)
}

interface SessionStore {
    /** Creates a session and returns the raw token; only its hash is stored. */
    fun create(now: Instant): String
    fun validate(token: String, now: Instant): Boolean
    fun delete(token: String)
}
