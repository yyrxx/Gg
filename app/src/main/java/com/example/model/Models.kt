package com.example.model

enum class AppLanguage(val code: String) {
    AR("ar"),
    EN("en")
}

enum class ThemeMode(val code: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system")
}

enum class AuthMethod(val code: String) {
    OAUTH("oauth"),
    PAT("pat")
}

enum class RepoFilter {
    ALL,
    PUBLIC,
    PRIVATE
}

enum class RepoSort {
    UPDATED,
    NAME,
    STARS,
    SIZE
}

data class AppSettings(
    val language: AppLanguage = AppLanguage.AR,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val oauthProxyUrl: String = ""
)

data class GitHubUser(
    val id: Long,
    val login: String,
    val name: String?,
    val avatarUrl: String?,
    val email: String?,
    val publicRepos: Int,
    val totalPrivateRepos: Int?,
    val authMethod: AuthMethod
)

data class GitHubRepo(
    val id: Long,
    val name: String,
    val fullName: String,
    val ownerLogin: String,
    val description: String?,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val language: String?,
    val stargazersCount: Int,
    val sizeKb: Long,
    val updatedAt: String?,
    val htmlUrl: String? = null,
    val canAdmin: Boolean = false
)

data class GitHubBranch(
    val name: String,
    val commitSha: String
)

enum class RepoItemType {
    FILE,
    DIR
}

data class RepoTreeItem(
    val path: String,
    val name: String,
    val type: RepoItemType,
    val sizeBytes: Long,
    val sha: String
)

data class UploadLocalFile(
    val normalizedPath: String,
    val absoluteTempPath: String?,
    val contentUriString: String?,
    val sizeBytes: Long,
    val mimeType: String? = null
)

data class PreparedUploadPlan(
    val sourceLabel: String,
    val files: List<UploadLocalFile>,
    val ignoredCount: Int,
    val strippedRootFolder: String?,
    val totalBytes: Long,
    val tempDirToClean: String? = null
)

enum class UploadStage {
    IDLE,
    VALIDATING_ZIP,
    NORMALIZING,
    PREPARING_BRANCH,
    UPLOADING_BLOBS,
    CREATING_TREE,
    CREATING_COMMIT,
    UPDATING_REF,
    CLEANING_UP,
    SUCCESS,
    ERROR
}

enum class FileUploadItemStatus {
    PENDING,
    UPLOADING,
    DONE,
    FAILED
}

data class FailedUploadFile(
    val path: String,
    val errorMessage: String
)

data class UploadProgressState(
    val stage: UploadStage = UploadStage.IDLE,
    val isLocked: Boolean = false,
    val uploadedFiles: Int = 0,
    val totalFiles: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val remainingCount: Int = 0,
    val failedFiles: List<FailedUploadFile> = emptyList(),
    val canRetryFailed: Boolean = false,
    val currentFileName: String = "",
    val progressFraction: Float = 0f,
    val ignoredCount: Int = 0,
    val strippedRootFolder: String? = null,
    val commitSha: String? = null,
    val errorMessage: String? = null,
    val elapsedMs: Long = 0L
)

data class RepoActionResult(
    val message: String,
    val isError: Boolean = false
)

data class EditorDocument(
    val repoOwner: String,
    val repoName: String,
    val branch: String,
    val path: String,
    val fileName: String,
    val originalContent: String,
    val currentContent: String,
    val sha: String?,
    val isNewFile: Boolean,
    val sizeBytes: Long
) {
    val isDirty: Boolean get() = currentContent != originalContent
}
