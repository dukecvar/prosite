package dev.dukecvar.prosite.db

import dev.dukecvar.prosite.AppConfig
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContentRepositoryTest {
    companion object {
        private val container = PostgreSQLContainer("postgres:16-alpine").also { it.start() }
        private val db = connectAndMigrate(
            AppConfig(
                port = 0,
                dbUrl = container.jdbcUrl,
                dbUser = container.username,
                dbPassword = container.password,
                staticDir = "",
                siteUrl = "",
            ),
        )
        private val repo = ExposedContentRepository(db)
    }

    @AfterTest
    fun cleanup() {
        transaction(db) {
            exec("delete from resumes where type = 'master' or content_md like 'stale%'")
        }
    }

    @Test
    fun `profile returns seeded Duke Cvar with three-part location`() {
        val p = assertNotNull(repo.profile())
        assertEquals("Duke Cvar", p.name)
        assertEquals(3, p.location.split("·").size)
        assertTrue(p.titles.isNotEmpty())
        assertEquals("hidden@example.invalid", p.email)
        assertTrue(p.phone.isNotBlank())
    }

    @Test
    fun `projects are ordered by sort_order with BridgeSpeak dot ai first then DinkyLink`() {
        val ps = repo.projects()
        assertEquals(listOf("bridgespeak", "dinkylink"), ps.map { it.slug })
        assertEquals("https://bridgespeak.ai", ps[0].url)
    }

    @Test
    fun `DinkyLink url is null because it is not public yet`() {
        assertNull(repo.projects().first { it.slug == "dinkylink" }.url)
    }

    @Test
    fun `currentResume returns brief and full but ignores rows with is_current false`() {
        assertNotNull(repo.currentResume(ResumeType.brief))
        assertNotNull(repo.currentResume(ResumeType.full))
        transaction(db) {
            exec("insert into resumes (type, content_md, is_current) values ('brief', 'stale brief', false)")
        }
        assertTrue(!repo.currentResume(ResumeType.brief)!!.contentMd.startsWith("stale"))
    }

    @Test
    fun `currentResume master returns null until inserted`() {
        assertNull(repo.currentResume(ResumeType.master))
        transaction(db) {
            exec("insert into resumes (type, content_md, is_current) values ('master', 'm', true)")
        }
        assertEquals("m", repo.currentResume(ResumeType.master)?.contentMd)
    }
}
