package dev.dukecvar.prosite.web

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorHandlingTest {
    @Test
    fun `unhandled exception returns 500 with error and message keys`() = testApplication {
        application {
            module(testServices())
            routing { get("/boom") { error("boom") } }
        }
        val response = client.get("/boom")
        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertEquals("""{"error":"internal","message":"Something went wrong"}""", response.bodyAsText())
    }
}
