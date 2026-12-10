package dev.dukecvar.prosite.web

import kotlinx.serialization.Serializable

@Serializable
data class ProjectDto(val slug: String, val name: String, val url: String?, val description: String)

@Serializable
data class LinkDto(val label: String, val url: String)

@Serializable
data class UserInfoDto(
    val name: String,
    val titles: List<String>,
    val location: String,
    val bioMd: String,
    val summaryMd: String,
    val projects: List<ProjectDto>,
    val links: List<LinkDto>,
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
