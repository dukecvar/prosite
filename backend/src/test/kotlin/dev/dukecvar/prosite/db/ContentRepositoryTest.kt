package dev.dukecvar.prosite.db

import dev.dukecvar.prosite.AppConfig
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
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

        // Seeded state from the V2 migration, captured once so every test can restore it.
        private val seededProfile = transaction(db) { ProfileTable.selectAll().single() }
        private val seededProjects: List<ResultRow> = transaction(db) {
            ProjectsTable.selectAll().orderBy(ProjectsTable.sortOrder to SortOrder.ASC).toList()
        }
        private val seededResumeIds: List<Int> = transaction(db) { ResumesTable.selectAll().map { it[ResumesTable.id] } }
    }

    @AfterTest
    fun cleanup() {
        transaction(db) {
            ResumesTable.deleteWhere { ResumesTable.id notInList seededResumeIds }
            ResumesTable.update({ ResumesTable.id inList seededResumeIds }) { it[isCurrent] = true }
            ProfileTable.update({ ProfileTable.id eq 1.toShort() }) {
                for (c in listOf(name, location, bioMd, summaryMd, linkedinUrl, githubUrl, email, phone)) it[c] = seededProfile[c]
                it[titles] = seededProfile[titles]
            }
            ProjectsTable.deleteAll()
            for (row in seededProjects) {
                ProjectsTable.insert {
                    it[slug] = row[ProjectsTable.slug]
                    it[name] = row[ProjectsTable.name]
                    it[url] = row[ProjectsTable.url]
                    it[description] = row[ProjectsTable.description]
                    it[sortOrder] = row[ProjectsTable.sortOrder]
                }
            }
        }
    }

    private fun currentCount(type: ResumeType): Long = transaction(db) {
        ResumesTable.selectAll().where { (ResumesTable.type eq type.name) and (ResumesTable.isCurrent eq true) }.count()
    }

    private fun emptyPatch() = ProfilePatch(null, null, null, null, null, null, null, null, null)

    @Test
    fun `apply resume save flips the previous current row and leaves exactly one current`() {
        val oldId = transaction(db) {
            ResumesTable.selectAll().where { (ResumesTable.type eq "brief") and (ResumesTable.isCurrent eq true) }
                .single()[ResumesTable.id]
        }
        repo.apply(ContentUpdate(emptyPatch(), null, mapOf(ResumeType.brief to "# New brief")))
        assertEquals("# New brief", repo.currentResume(ResumeType.brief)?.contentMd)
        assertEquals(1, currentCount(ResumeType.brief))
        val oldCurrent = transaction(db) { ResumesTable.selectAll().where { ResumesTable.id eq oldId }.single()[ResumesTable.isCurrent] }
        assertFalse(oldCurrent)
        assertEquals(1, currentCount(ResumeType.full))
        repo.apply(ContentUpdate(emptyPatch(), null, mapOf(ResumeType.brief to "# Newer", ResumeType.master to "# Master")))
        assertEquals("# Newer", repo.currentResume(ResumeType.brief)?.contentMd)
        assertEquals("# Master", repo.currentResume(ResumeType.master)?.contentMd)
        assertEquals(1, currentCount(ResumeType.brief))
        assertEquals(1, currentCount(ResumeType.master))
    }

    @Test
    fun `apply replaces projects ordered by list index and removes old ones`() {
        val rows = listOf(ProjectRow("zeta", "Zeta", null, "z"), ProjectRow("alpha", "Alpha", "https://a.example", "a"))
        repo.apply(ContentUpdate(emptyPatch(), rows, emptyMap()))
        assertEquals(rows, repo.projects())
        repo.apply(ContentUpdate(emptyPatch(), emptyList(), emptyMap()))
        assertEquals(emptyList(), repo.projects())
    }

    @Test
    fun `apply profile patch with only location leaves other columns untouched`() {
        val before = assertNotNull(repo.profile())
        repo.apply(ContentUpdate(emptyPatch().copy(location = "Denver"), null, emptyMap()))
        assertEquals(before.copy(location = "Denver"), repo.profile())
        assertEquals(listOf("bridgespeak", "dinkylink"), repo.projects().map { it.slug })
    }

    @Test
    fun `apply rolls back everything when the project insert fails`() {
        val before = assertNotNull(repo.profile())
        val beforeProjects = repo.projects()
        val beforeBrief = repo.currentResume(ResumeType.brief)
        val dup = listOf(ProjectRow("same", "A", null, "a"), ProjectRow("same", "B", null, "b"))
        assertFails {
            repo.apply(ContentUpdate(emptyPatch().copy(location = "Denver"), dup, mapOf(ResumeType.brief to "# Lost")))
        }
        assertEquals(before, repo.profile())
        assertEquals(beforeProjects, repo.projects())
        assertEquals(beforeBrief?.contentMd, repo.currentResume(ResumeType.brief)?.contentMd)
        assertEquals(1, currentCount(ResumeType.brief))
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
