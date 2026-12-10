package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.testServices
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal fun captureAppLogs(): ListAppender<ILoggingEvent> {
    val logger = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger
    return ListAppender<ILoggingEvent>().also {
        it.start()
        logger.addAppender(it)
    }
}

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

    @Test
    fun `500 handler logs the cause server-side but does not leak it to the client`() = testApplication {
        val logs = captureAppLogs()
        application {
            module(testServices())
            routing { get("/boom") { error("secret-cause-text") } }
        }
        val response = client.get("/boom")
        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertFalse(response.bodyAsText().contains("secret-cause-text"))
        val event = logs.list.single { it.level == Level.ERROR }
        assertTrue(event.formattedMessage.contains("GET /boom"), event.formattedMessage)
        assertEquals("secret-cause-text", event.throwableProxy?.message)
    }

    @Test
    fun `coroutine cancellation is not turned into a 500 json body`() = testApplication {
        application {
            module(testServices())
            routing { get("/cancel") { throw CancellationException("cancelled") } }
        }
        val body = runCatching { client.get("/cancel") }.getOrNull()?.let { it.status to it.bodyAsText() }
        assertFalse(
            body != null && body.second.contains("Something went wrong"),
            "cancellation must not be mapped to the 500 body: $body",
        )
    }
}
