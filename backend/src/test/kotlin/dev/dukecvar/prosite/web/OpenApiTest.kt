package dev.dukecvar.prosite.web

import dev.dukecvar.prosite.testServices
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val prettyJson = Json { prettyPrint = true }

private fun JsonElement.sorted(): JsonElement = when (this) {
    is JsonObject -> JsonObject(entries.sortedBy { it.key }.associate { it.key to it.value.sorted() })
    is JsonArray -> JsonArray(map { it.sorted() })
    else -> this
}

class OpenApiTest {
    private fun doc(): JsonObject {
        var out: JsonObject? = null
        testApplication {
            application { module(testServices()) }
            val r = client.get("/api/openapi.json")
            assertEquals(HttpStatusCode.OK, r.status)
            assertContains(r.headers[HttpHeaders.ContentType]!!, "application/json")
            out = Json.parseToJsonElement(r.bodyAsText()).jsonObject
        }
        return out!!
    }

    @Test
    fun `lists the four api paths and the UserInfoDto schema`() {
        val d = doc()
        val paths = d["paths"]!!.jsonObject
        for (p in listOf("/api/health", "/api/userinfo", "/api/resumes/current/brief", "/api/resumes/current/full")) {
            assertTrue(paths.containsKey(p), "missing $p in ${paths.keys}")
        }
        val schemas = d["components"]!!.jsonObject["schemas"]!!.jsonObject
        assertTrue(schemas.keys.any { it.endsWith("UserInfoDto") }, "schemas: ${schemas.keys}")
        val text = d.toString()
        assertContains(text, "ErrorDto")
        assertContains(text, "\"404\"")
        assertContains(text, "\"500\"")
    }

    @Test
    fun `url is nullable and fields are required`() {
        val schemas = doc()["components"]!!.jsonObject["schemas"]!!.jsonObject
        val project = schemas.entries.first { it.key.endsWith("ProjectDto") }.value.jsonObject
        val url = project["properties"]!!.jsonObject["url"]!!.toString()
        assertTrue(url.contains("null"), "url schema: $url")
        val req = project["required"]!!.jsonArray.map { (it as JsonPrimitive).content }
        assertTrue(req.containsAll(listOf("slug", "name", "url", "description")), "required: $req")
        val resume = schemas.entries.first { it.key.endsWith("ResumeDto") }.value.jsonObject
        val rr = resume["required"]!!.jsonArray.map { (it as JsonPrimitive).content }
        assertTrue(rr.containsAll(listOf("type", "contentMd", "updatedAt")), "required: $rr")
    }

    @Test
    fun `served document matches the committed frontend snapshot`() {
        val actual = prettyJson.encodeToString(JsonElement.serializer(), doc().sorted()) + "\n"
        val snapshot = File(System.getProperty("openapi.snapshot") ?: "../frontend/src/api/openapi.json")
        if (System.getenv("UPDATE_OPENAPI_SNAPSHOT") == "1") {
            snapshot.writeText(actual)
            return
        }
        assertTrue(snapshot.isFile, "Missing ${snapshot.path}. Run the backend tests with UPDATE_OPENAPI_SNAPSHOT=1, then `npm run gen:api` in frontend/.")
        assertEquals(
            snapshot.readText(),
            actual,
            "The API contract changed. Run the backend tests with UPDATE_OPENAPI_SNAPSHOT=1 " +
                "(./gradlew test --tests '*OpenApiTest'), then `npm run gen:api` in frontend/, and commit both files.",
        )
    }
}
