package dev.dukecvar.prosite.web

import kotlinx.serialization.Serializable

@Serializable
data class ProjectDto(val slug: String, val name: String, val url: String?, val description: String)

@Serializable
data class LinkDto(val label: String, val url: String)

@Serializable
data class ContactDto(val email: String, val phone: String)

@Serializable
data class UserInfoDto(
    val name: String,
    val titles: List<String>,
    val location: String,
    val bioMd: String,
    val summaryMd: String,
    val projects: List<ProjectDto>,
    val links: List<LinkDto>,
    val contact: ContactDto? = null,
    val captchaSiteKey: String? = null,
)

@Serializable
data class ResumeDto(val type: String, val contentMd: String, val updatedAt: String)

@Serializable
data class ErrorDto(val error: String, val message: String)

@Serializable
data class StatusDto(val status: String)

@Serializable
data class MeDto(val loggedIn: Boolean, val loginEnabled: Boolean)

@Serializable
data class ValidationErrorDto(val error: String, val message: String, val fields: Map<String, String>)

@Serializable
data class CaptchaVerifyDto(val token: String)

@Serializable
data class MessageInputDto(val fromName: String, val fromEmail: String, val subject: String, val body: String)

@Serializable
data class MessageDto(
    val id: Int,
    val fromName: String,
    val fromEmail: String,
    val subject: String,
    val body: String,
    val read: Boolean,
    val createdAt: String,
)

@Serializable
data class MessagesDto(val messages: List<MessageDto>, val unread: Int)

@Serializable
data class MessageReadDto(val read: Boolean)

/** Admin view of all editable content: placeholders unfilled, real email and phone. */
@Serializable
data class AdminContentDto(
    val name: String,
    val titles: List<String>,
    val location: String,
    val bioMd: String,
    val summaryMd: String,
    val linkedinUrl: String,
    val githubUrl: String,
    val email: String,
    val phone: String,
    val projects: List<ProjectDto>,
    val masterResumeMd: String,
    val briefResumeMd: String,
    val fullResumeMd: String,
)

/** Partial update: absent or null fields are left unchanged; `projects` replaces the whole list. */
@Serializable
data class UserInfoUpdateDto(
    val name: String? = null,
    val titles: List<String>? = null,
    val location: String? = null,
    val bioMd: String? = null,
    val summaryMd: String? = null,
    val linkedinUrl: String? = null,
    val githubUrl: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val projects: List<ProjectDto>? = null,
    val masterResumeMd: String? = null,
    val briefResumeMd: String? = null,
    val fullResumeMd: String? = null,
)
