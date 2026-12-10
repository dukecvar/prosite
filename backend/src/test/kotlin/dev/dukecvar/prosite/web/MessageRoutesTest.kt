package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.Services
import dev.dukecvar.prosite.newAdminToken
import dev.dukecvar.prosite.newCaptchaCookie
import dev.dukecvar.prosite.sameOrigin
import dev.dukecvar.prosite.testServices
import dev.dukecvar.prosite.withCookies
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MessageRoutesTest {
    private fun json(
        name: String = "Ann",
        email: String = "ann@example.com",
        subject: String = "Hi",
        body: String = "Hello there",
    ): String = Json.encodeToString(
        kotlinx.serialization.json.JsonObject.serializer(),
        kotlinx.serialization.json.buildJsonObject {
            put("fromName", kotlinx.serialization.json.JsonPrimitive(name))
            put("fromEmail", kotlinx.serialization.json.JsonPrimitive(email))
            put("subject", kotlinx.serialization.json.JsonPrimitive(subject))
            put("body", kotlinx.serialization.json.JsonPrimitive(body))
        },
    )

    private suspend fun HttpClient.send(
        s: Services,
        payload: String,
        cookies: Array<Pair<String, String>> = arrayOf(CAPTCHA_COOKIE to s.newCaptchaCookie()),
        ip: String = "203.0.113.9",
        origin: Boolean = true,
    ): HttpResponse = post("/api/messages") {
        if (origin) sameOrigin(s.config)
        withCookies(*cookies)
        header("X-Forwarded-For", ip)
        header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        setBody(payload)
    }

    private fun ApplicationTestBuilder.app(s: Services) = application { module(s) }

    @Test
    fun `unverified post is 403 and stores nothing`() = testApplication {
        val s = testServices()
        app(s)
        val r = client.send(s, json(), cookies = emptyArray())
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertTrue(r.bodyAsText().contains("captcha_required"))
        assertEquals(0, s.messages.list().size)
    }

    @Test
    fun `unverified post does not consume the rate limit even when invalid or repeated`() = testApplication {
        val s = testServices()
        app(s)
        repeat(10) { client.send(s, json(), cookies = emptyArray()) }
        repeat(5) { assertEquals(HttpStatusCode.Created, client.send(s, json()).status) }
    }

    @Test
    fun `captcha cookie and admin session can post`() = testApplication {
        val s = testServices()
        app(s)
        val r = client.send(s, json())
        assertEquals(HttpStatusCode.Created, r.status)
        assertTrue(r.bodyAsText().contains("sent"))
        assertEquals(1, s.messages.list().size)
        val r2 = client.send(s, json(), cookies = arrayOf(SESSION_COOKIE to s.newAdminToken()), ip = "198.51.100.1")
        assertEquals(HttpStatusCode.Created, r2.status)
        assertEquals(2, s.messages.list().size)
    }

    @Test
    fun `fields are trimmed on store`() = testApplication {
        val s = testServices()
        app(s)
        assertEquals(HttpStatusCode.Created, client.send(s, json(name = "  Ann  ", body = "\n hi \n")).status)
        val row = s.messages.list().single()
        assertEquals("Ann", row.fromName)
        assertEquals("hi", row.body)
    }

    @Test
    fun `invalid input is 422 with field key, stores nothing, consumes no limit`() = testApplication {
        val s = testServices()
        app(s)
        val cases = listOf(
            "fromName" to json(name = "  "),
            "subject" to json(subject = ""),
            "body" to json(body = " "),
            "fromEmail" to json(email = "not-an-email"),
            "fromEmail" to json(email = "a@b"),
            "subject" to json(subject = "x".repeat(201)),
            "body" to json(body = "x".repeat(5001)),
            "fromName" to json(name = "x".repeat(201)),
            "fromEmail" to json(email = "a".repeat(250) + "@b.cc"),
        )
        for ((field, payload) in cases) {
            val r = client.send(s, payload)
            assertEquals(HttpStatusCode.UnprocessableEntity, r.status, payload.take(80))
            val fields = Json.parseToJsonElement(r.bodyAsText()).jsonObject["fields"]!!.jsonObject
            assertTrue(field in fields.keys, "$field in $fields")
        }
        assertEquals(0, s.messages.list().size)
        repeat(5) { assertEquals(HttpStatusCode.Created, client.send(s, json()).status) }
    }

    @Test
    fun `boundary lengths are accepted`() = testApplication {
        val s = testServices()
        app(s)
        val r = client.send(s, json(name = "n".repeat(200), subject = "s".repeat(200), body = "b".repeat(5000)))
        assertEquals(HttpStatusCode.Created, r.status)
    }

    @Test
    fun `malformed json is 400 not 500`() = testApplication {
        val s = testServices()
        app(s)
        val r = client.send(s, "{nope")
        assertTrue(r.status.value in 400..499, r.status.toString())
    }

    @Test
    fun `rate limit per ip and window`() = testApplication {
        val s = testServices()
        app(s)
        repeat(5) { assertEquals(HttpStatusCode.Created, client.send(s, json()).status) }
        val r = client.send(s, json())
        assertEquals(HttpStatusCode.TooManyRequests, r.status)
        assertTrue(r.bodyAsText().contains("rate_limited"))
        assertEquals(HttpStatusCode.Created, client.send(s, json(), ip = "198.51.100.7").status)
        val c = s.clock as dev.dukecvar.prosite.MutableClock
        c.instant = c.instant.plus(Duration.ofMinutes(61))
        assertEquals(HttpStatusCode.Created, client.send(s, json()).status)
    }

    @Test
    fun `text is stored and returned verbatim`() = testApplication {
        val s = testServices()
        app(s)
        val name = "<b>x</b>"
        val subject = "<script>alert(1)</script>"
        val body = "**bold** <img src=x onerror=alert(1)>"
        assertEquals(HttpStatusCode.Created, client.send(s, json(name = name, subject = subject, body = body)).status)
        val id = s.messages.list().single().id
        val r = client.get("/api/messages/$id") { withCookies(SESSION_COOKIE to s.newAdminToken()) }
        assertEquals(HttpStatusCode.OK, r.status)
        val o = Json.parseToJsonElement(r.bodyAsText()).jsonObject
        assertEquals(name, o["fromName"]!!.jsonPrimitive.content)
        assertEquals(subject, o["subject"]!!.jsonPrimitive.content)
        assertEquals(body, o["body"]!!.jsonPrimitive.content)
    }

    @Test
    fun `admin endpoints reject non admins`() = testApplication {
        val s = testServices()
        app(s)
        s.messages.add("a", "a@b.cc", "s", "b", s.clock.instant())
        val variants = listOf(
            emptyArray(),
            arrayOf(SESSION_COOKIE to "garbage"),
            arrayOf(CAPTCHA_COOKIE to s.newCaptchaCookie()),
        )
        for (cookies in variants) {
            suspend fun check(r: HttpResponse) = assertEquals(HttpStatusCode.Unauthorized, r.status)
            check(client.get("/api/messages") { withCookies(*cookies) })
            check(client.get("/api/messages/1") { withCookies(*cookies) })
            check(
                client.post("/api/messages/1") {
                    sameOrigin(s.config); withCookies(*cookies)
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"read":true}""")
                },
            )
            check(client.delete("/api/messages/1") { sameOrigin(s.config); withCookies(*cookies) })
        }
        assertEquals(1, s.messages.list().size)
        assertEquals(false, s.messages.get(1)!!.read)
    }

    @Test
    fun `admin list read toggle delete`() = testApplication {
        val s = testServices()
        app(s)
        val t = s.clock.instant()
        val a = s.messages.add("a", "a@b.cc", "s1", "b", t)
        s.messages.add("b", "b@b.cc", "s2", "b", t.plusSeconds(5))
        s.messages.add("c", "c@b.cc", "s3", "b", t.plusSeconds(9))
        val admin = SESSION_COOKIE to s.newAdminToken()
        val list = Json.parseToJsonElement(client.get("/api/messages") { withCookies(admin) }.bodyAsText()).jsonObject
        assertEquals(3, list["unread"]!!.jsonPrimitive.int)
        assertEquals("s3", list["messages"]!!.jsonArray[0].jsonObject["subject"]!!.jsonPrimitive.content)

        val up = client.post("/api/messages/${a.id}") {
            sameOrigin(s.config); withCookies(admin)
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody("""{"read":true}""")
        }
        assertEquals(HttpStatusCode.OK, up.status)
        assertEquals(true, Json.parseToJsonElement(up.bodyAsText()).jsonObject["read"]!!.jsonPrimitive.boolean)
        val list2 = Json.parseToJsonElement(client.get("/api/messages") { withCookies(admin) }.bodyAsText()).jsonObject
        assertEquals(2, list2["unread"]!!.jsonPrimitive.int)

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/messages/${a.id}") { sameOrigin(s.config); withCookies(admin) }.status)
        assertEquals(HttpStatusCode.NotFound, client.delete("/api/messages/${a.id}") { sameOrigin(s.config); withCookies(admin) }.status)
    }

    @Test
    fun `bad ids are 404 for every admin verb`() = testApplication {
        val s = testServices()
        app(s)
        val admin = SESSION_COOKIE to s.newAdminToken()
        for (id in listOf("abc", "9999", "99999999999", "-1", "0", "1.5")) {
            val g = client.get("/api/messages/$id") { withCookies(admin) }
            assertEquals(HttpStatusCode.NotFound, g.status, id)
            assertTrue(g.bodyAsText().contains("not_found"))
            assertEquals(
                HttpStatusCode.NotFound,
                client.post("/api/messages/$id") {
                    sameOrigin(s.config); withCookies(admin)
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"read":true}""")
                }.status,
                id,
            )
            assertEquals(
                HttpStatusCode.NotFound,
                client.delete("/api/messages/$id") { sameOrigin(s.config); withCookies(admin) }.status,
                id,
            )
        }
    }

    @Test
    fun `writes without origin are 403`() = testApplication {
        val s = testServices()
        app(s)
        assertEquals(HttpStatusCode.Forbidden, client.send(s, json(), origin = false).status)
        val admin = SESSION_COOKIE to s.newAdminToken()
        assertEquals(HttpStatusCode.Forbidden, client.delete("/api/messages/1") { withCookies(admin) }.status)
        assertEquals(0, s.messages.list().size)
    }

    @Test
    fun `admin reads are private no-store including the 401`() = testApplication {
        val s = testServices()
        app(s)
        val token = s.newAdminToken()
        for (cookies in listOf(emptyArray(), arrayOf(SESSION_COOKIE to token))) {
            for (path in listOf("/api/messages", "/api/messages/1", "/api/messages/abc")) {
                val r = client.get(path) { withCookies(*cookies) }
                assertEquals("private, no-store", r.headers[HttpHeaders.CacheControl], path)
                assertEquals("Cookie", r.headers[HttpHeaders.Vary], path)
            }
        }
    }

    @Test
    fun `oversized message bodies are 413 and nothing is stored`() = testApplication {
        val s = testServices()
        app(s)
        val big = client.send(s, json(body = "x".repeat(20_000)))
        assertEquals(HttpStatusCode.PayloadTooLarge, big.status)
        assertTrue(big.bodyAsText().contains("payload_too_large"))
        val chunked = client.post("/api/messages") {
            sameOrigin(s.config)
            withCookies(CAPTCHA_COOKIE to s.newCaptchaCookie())
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(object : io.ktor.http.content.OutgoingContent.ReadChannelContent() {
                override fun readFrom() = io.ktor.utils.io.ByteReadChannel(json(body = "x".repeat(20_000)).toByteArray())
            })
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, chunked.status)
        assertEquals(0, s.messages.list().size)
        assertEquals(HttpStatusCode.Created, client.send(s, json()).status)
    }
}
