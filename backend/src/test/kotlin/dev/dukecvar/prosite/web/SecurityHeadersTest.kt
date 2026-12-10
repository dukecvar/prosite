package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.testServices
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class SecurityHeadersTest {
    private fun assertHeaders(r: HttpResponse) {
        assertEquals(
            "default-src 'self'; script-src 'self' https://challenges.cloudflare.com; frame-src https://challenges.cloudflare.com; " +
                "connect-src 'self' https://challenges.cloudflare.com; img-src 'self' data:; " +
                "style-src 'self' 'unsafe-inline'; frame-ancestors 'none'",
            r.headers["Content-Security-Policy"],
        )
        assertEquals("max-age=31536000; includeSubDomains", r.headers["Strict-Transport-Security"])
        assertEquals("nosniff", r.headers["X-Content-Type-Options"])
        assertEquals("strict-origin-when-cross-origin", r.headers["Referrer-Policy"])
    }

    @Test
    fun `headers on api health, spa route and api 404`() = testApplication {
        application { module(testServices()) }
        assertHeaders(client.get("/api/health"))
        assertHeaders(client.get("/about"))
        val nf = client.get("/api/nope")
        assertEquals(HttpStatusCode.NotFound, nf.status)
        assertHeaders(nf)
    }

    @Test
    fun `headers on 500`() = testApplication {
        application { module(testServices(FakeRepo(fail = true))) }
        val r = client.get("/api/userinfo")
        assertEquals(HttpStatusCode.InternalServerError, r.status)
        assertHeaders(r)
    }

    @Test
    fun `headers on 304`() = testApplication {
        application { module(testServices()) }
        val etag = client.get("/api/resumes/current/brief").headers[HttpHeaders.ETag]!!
        val r = client.get("/api/resumes/current/brief") { header(HttpHeaders.IfNoneMatch, etag) }
        assertEquals(HttpStatusCode.NotModified, r.status)
        assertHeaders(r)
    }

    @Test
    fun `HEAD works with headers`() = testApplication {
        application { module(testServices()) }
        val r = client.head("/api/health")
        assertEquals(HttpStatusCode.OK, r.status)
        assertHeaders(r)
    }
}
