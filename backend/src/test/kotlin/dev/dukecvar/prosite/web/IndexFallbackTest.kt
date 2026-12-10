package dev.dukecvar.prosite.web

import ch.qos.logback.classic.Level
import dev.dukecvar.prosite.testConfig
import dev.dukecvar.prosite.testServices
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class IndexFallbackTest {
    @Test
    fun `missing index html logs a warning and still serves the built-in shell`() {
        val logs = captureAppLogs()
        val empty = Files.createTempDirectory("noindex")
        testApplication {
            val cfg = testConfig(mapOf("STATIC_DIR" to empty.toString()))
            application { module(testServices(config = cfg)) }
            val r = client.get("/about")
            assertEquals(HttpStatusCode.OK, r.status)
            assertContains(r.bodyAsText(), "<div id=\"root\">")
        }
        val warn = logs.list.single { it.level == Level.WARN }
        assertContains(warn.formattedMessage, "index.html not found at")
        assertContains(warn.formattedMessage, empty.toString())
    }
}
