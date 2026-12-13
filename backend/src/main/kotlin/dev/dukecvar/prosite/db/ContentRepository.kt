package dev.dukecvar.prosite.db

import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant

@Suppress("EnumEntryName")
enum class ResumeType { master, brief, full }

data class ProfileRow(
    val name: String,
    val titles: List<String>,
    val location: String,
    val bioMd: String,
    val summaryMd: String,
    val linkedinUrl: String,
    val githubUrl: String,
    val email: String,
    val phone: String,
)

data class ProjectRow(val slug: String, val name: String, val url: String?, val description: String)

data class ResumeRow(val type: ResumeType, val contentMd: String, val updatedAt: Instant)

/** Profile columns to change; null leaves the column as it is. */
data class ProfilePatch(
    val name: String? = null,
    val titles: List<String>? = null,
    val location: String? = null,
    val bioMd: String? = null,
    val summaryMd: String? = null,
    val linkedinUrl: String? = null,
    val githubUrl: String? = null,
    val email: String? = null,
    val phone: String? = null,
) {
    val isEmpty: Boolean
        get() = listOf(name, titles, location, bioMd, summaryMd, linkedinUrl, githubUrl, email, phone).all { it == null }
}

/** One admin save. [projects] null keeps the projects; non-null replaces them all. Each resume becomes a new current row. */
data class ContentUpdate(val profile: ProfilePatch, val projects: List<ProjectRow>?, val resumes: Map<ResumeType, String>)

interface ContentRepository {
    fun profile(): ProfileRow?
    fun projects(): List<ProjectRow>
    fun currentResume(type: ResumeType): ResumeRow?

    /** Applies [update] in a single transaction: any failure leaves the stored content unchanged. */
    fun apply(update: ContentUpdate)
}

class ExposedContentRepository(private val db: Database) : ContentRepository {
    override fun profile(): ProfileRow? = transaction(db) {
        ProfileTable.selectAll().where { ProfileTable.id eq 1.toShort() }.singleOrNull()?.let {
            ProfileRow(
                name = it[ProfileTable.name],
                titles = it[ProfileTable.titles],
                location = it[ProfileTable.location],
                bioMd = it[ProfileTable.bioMd],
                summaryMd = it[ProfileTable.summaryMd],
                linkedinUrl = it[ProfileTable.linkedinUrl],
                githubUrl = it[ProfileTable.githubUrl],
                email = it[ProfileTable.email],
                phone = it[ProfileTable.phone],
            )
        }
    }

    override fun projects(): List<ProjectRow> = transaction(db) {
        ProjectsTable.selectAll().orderBy(ProjectsTable.sortOrder to SortOrder.ASC).map {
            ProjectRow(it[ProjectsTable.slug], it[ProjectsTable.name], it[ProjectsTable.url], it[ProjectsTable.description])
        }
    }

    override fun currentResume(type: ResumeType): ResumeRow? = transaction(db) {
        ResumesTable.selectAll()
            .where { (ResumesTable.type eq type.name) and (ResumesTable.isCurrent eq true) }
            .orderBy(ResumesTable.createdAt to SortOrder.DESC)
            .limit(1)
            .singleOrNull()
            ?.let { ResumeRow(type, it[ResumesTable.contentMd], it[ResumesTable.createdAt]) }
    }

    override fun apply(update: ContentUpdate): Unit = transaction(db) {
        val p = update.profile
        if (!p.isEmpty) {
            ProfileTable.update({ ProfileTable.id eq 1.toShort() }) {
                p.name?.let { v -> it[name] = v }
                p.titles?.let { v -> it[titles] = v }
                p.location?.let { v -> it[location] = v }
                p.bioMd?.let { v -> it[bioMd] = v }
                p.summaryMd?.let { v -> it[summaryMd] = v }
                p.linkedinUrl?.let { v -> it[linkedinUrl] = v }
                p.githubUrl?.let { v -> it[githubUrl] = v }
                p.email?.let { v -> it[email] = v }
                p.phone?.let { v -> it[phone] = v }
            }
        }
        for ((type, md) in update.resumes) {
            ResumesTable.update({ (ResumesTable.type eq type.name) and (ResumesTable.isCurrent eq true) }) {
                it[isCurrent] = false
            }
            ResumesTable.insert {
                it[ResumesTable.type] = type.name
                it[contentMd] = md
                it[isCurrent] = true
            }
        }
        update.projects?.let { rows ->
            ProjectsTable.deleteAll()
            rows.forEachIndexed { i, row ->
                ProjectsTable.insert {
                    it[slug] = row.slug
                    it[name] = row.name
                    it[url] = row.url
                    it[description] = row.description
                    it[sortOrder] = i
                }
            }
        }
    }
}
