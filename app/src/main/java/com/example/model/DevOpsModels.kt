package com.example.model

enum class DevOpsTab {
    PAGES,
    ACTIONS,
    SECRETS
}

enum class DomainKind {
    APEX,
    SUBDOMAIN,
    INVALID
}

data class DnsRecordSpec(
    val type: String,
    val host: String,
    val value: String,
    val note: String
)

data class PagesSource(
    val branch: String,
    val path: String = "/"
)

data class PagesBuildInfo(
    val status: String?,
    val errorMessage: String?,
    val updatedAt: String?
)

data class GitHubPagesInfo(
    val isEnabled: Boolean,
    val url: String? = null,
    val status: String? = null,
    val cname: String? = null,
    val custom404: Boolean = false,
    val htmlUrl: String? = null,
    val buildType: String = "legacy",
    val source: PagesSource? = null,
    val httpsEnforced: Boolean = false,
    val httpsCertificateState: String? = null,
    val httpsCertificateDescription: String? = null,
    val protectedDomainState: String? = null,
    val pendingDomainUnverifiedAt: String? = null,
    val latestBuild: PagesBuildInfo? = null,
    val hasNoJekyll: Boolean = false,
    val hasCnameFile: Boolean = false,
    val cnameFileContent: String? = null,
    val cnameFileSha: String? = null
)

data class CnameCheckResult(
    val exists: Boolean,
    val existingValue: String?,
    val sha: String?
)

data class WorkflowValidationIssue(
    val severity: IssueSeverity,
    val message: String,
    val suggestion: String? = null
)

enum class IssueSeverity {
    ERROR,
    WARNING,
    INFO
}

data class WorkflowValidationReport(
    val workflowPath: String = "",
    val availableWorkflowPaths: List<String> = emptyList(),
    val existsInCorrectLocation: Boolean = false,
    val workflowContent: String? = null,
    val workflowSha: String? = null,
    val misplacedWorkflowPaths: List<String> = emptyList(),
    val hasGradleWrapper: Boolean = false,
    val hasGradleBuildFiles: Boolean = false,
    val hasWorkflowDispatch: Boolean = false,
    val hasPushTrigger: Boolean = false,
    val hasUploadArtifactStep: Boolean = false,
    val issues: List<WorkflowValidationIssue> = emptyList()
) {
    val canDispatch: Boolean
        get() = existsInCorrectLocation && workflowPath.isNotBlank() && hasWorkflowDispatch && issues.none { it.severity == IssueSeverity.ERROR }
}

data class WorkflowStepInfo(
    val name: String,
    val status: String,
    val conclusion: String?,
    val number: Int,
    val startedAt: String?,
    val completedAt: String?
)

data class WorkflowJobInfo(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val htmlUrl: String?,
    val startedAt: String?,
    val completedAt: String?,
    val steps: List<WorkflowStepInfo>
)

data class WorkflowRunInfo(
    val id: Long,
    val name: String,
    val runNumber: Int,
    val status: String,
    val conclusion: String?,
    val event: String?,
    val headBranch: String?,
    val headSha: String?,
    val htmlUrl: String?,
    val createdAt: String?,
    val runStartedAt: String?,
    val updatedAt: String?
) {
    val isActive: Boolean
        get() = status == "queued" || status == "in_progress" || status == "waiting" || status == "requested" || status == "pending"

    val isSuccess: Boolean
        get() = status == "completed" && conclusion == "success"

    val isFailure: Boolean
        get() = status == "completed" && (conclusion == "failure" || conclusion == "timed_out" || conclusion == "action_required")

    val isCancelled: Boolean
        get() = status == "completed" && conclusion == "cancelled"
}

data class ArtifactInfo(
    val id: Long,
    val name: String,
    val sizeInBytes: Long,
    val expired: Boolean,
    val createdAt: String?,
    val expiresAt: String?,
    val workflowRunId: Long?
)

data class ExtractedApkInfo(
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long
)

sealed class ArtifactDownloadState {
    data object Idle : ArtifactDownloadState()
    data class Downloading(val artifactId: Long, val bytesRead: Long, val totalBytes: Long) : ArtifactDownloadState()
    data class Extracting(val artifactId: Long) : ArtifactDownloadState()
    data class Ready(
        val artifactId: Long,
        val artifactName: String,
        val zipPath: String,
        val apkFiles: List<ExtractedApkInfo>,
        val errorNote: String? = null
    ) : ArtifactDownloadState()
    data class Error(val artifactId: Long, val message: String) : ArtifactDownloadState()
}

data class RepoSecretItem(
    val name: String,
    val updatedAt: String?
)

data class RepoVariableItem(
    val name: String,
    val value: String,
    val updatedAt: String?
)

data class SigningPreset(
    val name: String,
    val descriptionKey: String,
    val isMultiline: Boolean = false
)
