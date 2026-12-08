package dev.dukecvar.prosite.db

import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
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

interface ContentRepository {
    fun profile(): ProfileRow?
    fun projects(): List<ProjectRow>
    fun currentResume(type: ResumeType): ResumeRow?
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
}
