package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.AppConfig
import dev.dukecvar.prosite.ContentService
import dev.dukecvar.prosite.Services
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val INDEX =
    "<html><head><!--app-head--></head><body><div id=\"root\"><!--app-body--></div></body></html>"

private fun ApplicationTestBuilder.spa() {
    val root = Files.createTempDirectory("spa")
    val dir = root.resolve("static").createDirectories()
    dir.resolve("index.html").writeText(INDEX)
    dir.resolve("assets").createDirectories().resolve("app.js").writeText("console.log('app')")
    dir.resolve("img").createDirectories().resolve("profile.jpg").writeText("JPEG")
    root.resolve("outside.txt").writeText("TOP-SECRET")
    val cfg = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:unused", "STATIC_DIR" to dir.toString(), "SITE_URL" to "https://site.example"))
    application { module(Services(ContentService(FakeRepo()), cfg)) }
}

class SpaRoutesTest {
    @Test
    fun `GET about returns shell with meta`() = testApplication {
        spa()
        val r = client.get("/about")
        assertEquals(HttpStatusCode.OK, r.status)
        assertContains(r.headers[HttpHeaders.ContentType]!!, "text/html")
        val body = r.bodyAsText()
        assertContains(body, "<title>About | Duke Cvar</title>")
        assertContains(body, "summary")
    }

    @Test
    fun `GET nope returns the shell with 200`() = testApplication {
        spa()
        val r = client.get("/nope")
        assertEquals(HttpStatusCode.OK, r.status)
        assertContains(r.bodyAsText(), "<div id=\"root\"></div>")
    }

    @Test
    fun `GET api nope stays json 404`() = testApplication {
        spa()
        val r = client.get("/api/nope")
        assertEquals(HttpStatusCode.NotFound, r.status)
        assertContains(r.headers[HttpHeaders.ContentType]!!, "application/json")
        assertContains(r.bodyAsText(), "not_found")
        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
    }

    @Test
    fun `traversal attempts never return outside file contents`() = testApplication {
        spa()
        val paths = listOf(
            "/..%2f..%2fetc%2fpasswd", "/%2e%2e/%2e%2e/etc/passwd", "/..%2foutside.txt",
            "/%2e%2e/outside.txt", "/assets/..%2f..%2foutside.txt", "/assets/../../outside.txt",
        )
        for (p in paths) {
            val r = client.get(p)
            val body = r.bodyAsText()
            assertFalse(body.contains("TOP-SECRET"), p)
            assertFalse(body.contains("root:"), p)
            assertTrue(
                r.status == HttpStatusCode.OK || r.status == HttpStatusCode.NotFound || r.status == HttpStatusCode.BadRequest,
                p,
            )
        }
    }

    @Test
    fun `GET assets app js returns file with immutable cache header`() = testApplication {
        spa()
        val r = client.get("/assets/app.js")
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals("console.log('app')", r.bodyAsText())
        assertEquals("public, max-age=31536000, immutable", r.headers[HttpHeaders.CacheControl])
        assertEquals("JPEG", client.get("/img/profile.jpg").bodyAsText())
    }

    @Test
    fun `missing profile still serves shell`() = testApplication {
        val dir = Files.createTempDirectory("spa2")
        dir.resolve("index.html").writeText(INDEX)
        val cfg = AppConfig.fromEnv(mapOf("DB_URL" to "jdbc:unused", "STATIC_DIR" to dir.toString()))
        application { module(Services(ContentService(FakeRepo(profile = null)), cfg)) }
        assertEquals(HttpStatusCode.OK, client.get("/about").status)
    }
}
