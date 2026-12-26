package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class GitHubUserDto(
    val id: Long,
    val login: String,
    val name: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    val email: String? = null,
    @Json(name = "public_repos") val publicRepos: Int = 0,
    @Json(name = "total_private_repos") val totalPrivateRepos: Int? = null
)

@JsonClass(generateAdapter = true)
data class GitHubOwnerDto(
    val login: String
)

@JsonClass(generateAdapter = true)
data class GitHubRepoPermissionsDto(
    val admin: Boolean = false,
    val push: Boolean = false,
    val pull: Boolean = true
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    val id: Long,
    val name: String,
    @Json(name = "full_name") val fullName: String,
    val owner: GitHubOwnerDto,
    val description: String? = null,
    @Json(name = "private") val isPrivate: Boolean = false,
    @Json(name = "default_branch") val defaultBranch: String = "main",
    val language: String? = null,
    @Json(name = "stargazers_count") val stargazersCount: Int = 0,
    val size: Long = 0L,
    @Json(name = "updated_at") val updatedAt: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    val permissions: GitHubRepoPermissionsDto? = null
)

@JsonClass(generateAdapter = true)
data class CreateRepoRequest(
    val name: String,
    val description: String? = null,
    @Json(name = "private") val isPrivate: Boolean = false,
    @Json(name = "auto_init") val autoInit: Boolean = true
)

@JsonClass(generateAdapter = true)
data class UpdateRepoRequest(
    val name: String? = null,
    @Json(name = "private") val isPrivate: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class RenameBranchRequest(
    @Json(name = "new_name") val newName: String
)

@JsonClass(generateAdapter = true)
data class GitHubBranchCommitDto(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitHubBranchDto(
    val name: String,
    val commit: GitHubBranchCommitDto
)

@JsonClass(generateAdapter = true)
data class GitRefObjectDto(
    val sha: String,
    val type: String? = null
)

@JsonClass(generateAdapter = true)
data class GitRefDto(
    val ref: String,
    @Json(name = "object") val refObject: GitRefObjectDto
)

@JsonClass(generateAdapter = true)
data class GitCommitTreeRefDto(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitCommitDto(
    val sha: String,
    val tree: GitCommitTreeRefDto,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class GitTreeEntryDto(
    val path: String,
    val mode: String = "100644",
    val type: String,
    val sha: String? = null,
    val size: Long? = null
)

@JsonClass(generateAdapter = true)
data class GitTreeResponseDto(
    val sha: String,
    val tree: List<GitTreeEntryDto> = emptyList(),
    val truncated: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CreateBlobRequest(
    val content: String,
    val encoding: String = "base64"
)

@JsonClass(generateAdapter = true)
data class CreateBlobResponse(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class CreateTreeEntryRequest(
    val path: String,
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String?
)

@JsonClass(generateAdapter = true)
data class CreateTreeRequest(
    @Json(name = "base_tree") val baseTree: String? = null,
    val tree: List<CreateTreeEntryRequest>
)

@JsonClass(generateAdapter = true)
data class CreateTreeResponse(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class CreateCommitRequest(
    val message: String,
    val tree: String,
    val parents: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class CreateCommitResponse(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class UpdateRefRequest(
    val sha: String,
    val force: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CreateRefRequest(
    val ref: String,
    val sha: String
)

@JsonClass(generateAdapter = true)
data class RepoContentDto(
    val name: String,
    val path: String,
    val sha: String,
    val size: Long = 0L,
    val type: String,
    val content: String? = null,
    val encoding: String? = null
)

@JsonClass(generateAdapter = true)
data class PutContentRequest(
    val message: String,
    val content: String,
    val branch: String,
    val sha: String? = null
)

@JsonClass(generateAdapter = true)
data class DeleteContentRequest(
    val message: String,
    val sha: String,
    val branch: String
)

@JsonClass(generateAdapter = true)
data class ContentCommitWrapperDto(
    val commit: GitCommitTreeRefDto? = null
)

@JsonClass(generateAdapter = true)
data class OAuthProxyRequest(
    val code: String,
    @Json(name = "redirect_uri") val redirectUri: String,
    @Json(name = "client_id") val clientId: String
)

@JsonClass(generateAdapter = true)
data class OAuthRefreshProxyRequest(
    @Json(name = "grant_type") val grantType: String = "refresh_token",
    @Json(name = "refresh_token") val refreshToken: String,
    @Json(name = "client_id") val clientId: String
)

@JsonClass(generateAdapter = true)
data class OAuthProxyResponse(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    @Json(name = "expires_in") val expiresIn: Long? = null,
    @Json(name = "refresh_token_expires_in") val refreshTokenExpiresIn: Long? = null,
    val error: String? = null,
    @Json(name = "error_description") val errorDescription: String? = null
)
