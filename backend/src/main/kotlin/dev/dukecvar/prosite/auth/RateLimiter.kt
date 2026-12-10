package dev.dukecvar.prosite.auth

import java.time.Duration
import java.time.Instant

class RateLimiter(private val limit: Int, private val window: Duration) {
    private val hits = HashMap<String, ArrayDeque<Instant>>()
    private var nextSweep: Instant = Instant.MIN

    internal val trackedKeys: Int
        @Synchronized get() = hits.size

    @Synchronized
    fun tryAcquire(key: String, now: Instant): Boolean {
        val cutoff = now.minus(window)
        if (!now.isBefore(nextSweep)) {
            val iter = hits.entries.iterator()
            while (iter.hasNext()) {
                val e = iter.next()
                prune(e.value, cutoff)
                if (e.value.isEmpty()) iter.remove()
            }
            nextSweep = now.plus(window)
        }
        val q = hits.getOrPut(key) { ArrayDeque() }
        prune(q, cutoff)
        if (q.size >= limit) return false
        q.addLast(now)
        return true
    }

    private fun prune(q: ArrayDeque<Instant>, cutoff: Instant) {
        while (q.isNotEmpty() && !q.first().isAfter(cutoff)) q.removeFirst()
    }
}
