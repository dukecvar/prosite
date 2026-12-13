package dev.dukecvar.prosite.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestamp

object ProfileTable : Table("profile") {
    val id = short("id")
    val name = text("name")
    val titles = array<String>("titles")
    val location = text("location")
    val bioMd = text("bio_md")
    val summaryMd = text("summary_md")
    val linkedinUrl = text("linkedin_url")
    val githubUrl = text("github_url")
    val email = text("email")
    val phone = text("phone")
    override val primaryKey = PrimaryKey(id)
}

object ProjectsTable : Table("projects") {
    val id = integer("id").autoIncrement()
    val slug = text("slug")
    val name = text("name")
    val url = text("url").nullable()
    val description = text("description")
    val sortOrder = integer("sort_order")
    override val primaryKey = PrimaryKey(id)
}

object ResumesTable : Table("resumes") {
    val id = integer("id").autoIncrement()
    val type = text("type")
    val contentMd = text("content_md")
    val isCurrent = bool("is_current")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object AdminSessionsTable : Table("admin_sessions") {
    val tokenHash = text("token_hash")
    val createdAt = timestamp("created_at")
    val lastSeenAt = timestamp("last_seen_at")
    val expiresAt = timestamp("expires_at")
    override val primaryKey = PrimaryKey(tokenHash)
}

object MessagesTable : Table("messages") {
    val id = integer("id").autoIncrement()
    val fromName = text("from_name")
    val fromEmail = text("from_email")
    val subject = text("subject")
    val body = text("body")
    val read = bool("read")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}
