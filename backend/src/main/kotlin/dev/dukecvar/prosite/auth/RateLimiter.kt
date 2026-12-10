package dev.dukecvar.prosite.auth

import java.time.Duration
import java.time.Instant

class RateLimiter(private val limit: Int, private val window: Duration) {
    private val hits = HashMap<String, ArrayDeque<Instant>>()

    @Synchronized
    fun tryAcquire(key: String, now: Instant): Boolean {
        val cutoff = now.minus(window)
        val it = hits.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            while (e.value.isNotEmpty() && !e.value.first().isAfter(cutoff)) e.value.removeFirst()
            if (e.value.isEmpty()) it.remove()
        }
        val q = hits.getOrPut(key) { ArrayDeque() }
        if (q.size >= limit) return false
        q.addLast(now)
        return true
    }
}
