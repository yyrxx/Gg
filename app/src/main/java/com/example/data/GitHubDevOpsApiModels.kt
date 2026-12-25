package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// --- GitHub Pages DTOs ---

@JsonClass(generateAdapter = true)
data class PagesSourceDto(
    @Json(name = "branch") val branch: String,
    @Json(name = "path") val path: String = "/"
)

@JsonClass(generateAdapter = true)
data class HttpsCertificateDto(
    @Json(name = "state") val state: String? = null,
    @Json(name = "description") val description: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubPagesDto(
    @Json(name = "url") val url: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "cname") val cname: String? = null,
    @Json(name = "custom_404") val custom404: Boolean? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "build_type") val buildType: String? = null,
    @Json(name = "source") val source: PagesSourceDto? = null,
    @Json(name = "https_enforced") val httpsEnforced: Boolean? = null,
    @Json(name = "https_certificate") val httpsCertificate: HttpsCertificateDto? = null,
    @Json(name = "protected_domain_state") val protectedDomainState: String? = null,
    @Json(name = "pending_domain_unverified_at") val pendingDomainUnverifiedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class CreatePagesRequestDto(
    @Json(name = "build_type") val buildType: String = "legacy",
    @Json(name = "source") val source: PagesSourceDto? = null
)

@JsonClass(generateAdapter = true)
data class UpdatePagesRequestDto(
    @Json(name = "cname") val cname: String? = null,
    @Json(name = "https_enforced") val httpsEnforced: Boolean? = null,
    @Json(name = "build_type") val buildType: String? = null,
    @Json(name = "source") val source: PagesSourceDto? = null
)

@JsonClass(generateAdapter = true)
data class PagesBuildErrorDto(
    @Json(name = "message") val message: String? = null
)

@JsonClass(generateAdapter = true)
data class PagesBuildDto(
    @Json(name = "status") val status: String? = null,
    @Json(name = "error") val error: PagesBuildErrorDto? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

// --- GitHub Actions DTOs ---

@JsonClass(generateAdapter = true)
data class DispatchWorkflowRequestDto(
    @Json(name = "ref") val ref: String,
    @Json(name = "inputs") val inputs: Map<String, String>? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowRunsResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "workflow_runs") val workflowRuns: List<WorkflowRunDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WorkflowRunDto(
    @Json(name = "id") val id: Long,
    @Json(name = "name") val name: String? = null,
    @Json(name = "run_number") val runNumber: Int = 0,
    @Json(name = "status") val status: String? = null,
    @Json(name = "conclusion") val conclusion: String? = null,
    @Json(name = "event") val event: String? = null,
    @Json(name = "head_branch") val headBranch: String? = null,
    @Json(name = "head_sha") val headSha: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "run_started_at") val runStartedAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowJobsResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "jobs") val jobs: List<WorkflowJobDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WorkflowJobDto(
    @Json(name = "id") val id: Long,
    @Json(name = "name") val name: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "conclusion") val conclusion: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "started_at") val startedAt: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null,
    @Json(name = "steps") val steps: List<WorkflowStepDto>? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowStepDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "conclusion") val conclusion: String? = null,
    @Json(name = "number") val number: Int = 0,
    @Json(name = "started_at") val startedAt: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ArtifactsResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "artifacts") val artifacts: List<ArtifactDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ArtifactDto(
    @Json(name = "id") val id: Long,
    @Json(name = "name") val name: String? = null,
    @Json(name = "size_in_bytes") val sizeInBytes: Long = 0L,
    @Json(name = "expired") val expired: Boolean = false,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "expires_at") val expiresAt: String? = null,
    @Json(name = "workflow_run") val workflowRun: ArtifactRunRefDto? = null
)

@JsonClass(generateAdapter = true)
data class ArtifactRunRefDto(
    @Json(name = "id") val id: Long? = null
)

// --- Actions Secrets & Variables DTOs ---

@JsonClass(generateAdapter = true)
data class RepoPublicKeyDto(
    @Json(name = "key_id") val keyId: String,
    @Json(name = "key") val key: String
)

@JsonClass(generateAdapter = true)
data class SecretsListResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "secrets") val secrets: List<SecretSummaryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SecretSummaryDto(
    @Json(name = "name") val name: String,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class UpsertSecretRequestDto(
    @Json(name = "encrypted_value") val encryptedValue: String,
    @Json(name = "key_id") val keyId: String
)

@JsonClass(generateAdapter = true)
data class VariablesListResponseDto(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "variables") val variables: List<VariableItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class VariableItemDto(
    @Json(name = "name") val name: String,
    @Json(name = "value") val value: String,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateVariableRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "value") val value: String
)

@JsonClass(generateAdapter = true)
data class UpdateVariableRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "value") val value: String
)
