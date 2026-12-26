package com.example.data

import com.example.config.AppStrings
import retrofit2.HttpException
import java.io.IOException

class ZipSecurityException(val reason: ZipErrorReason) : Exception(reason.name)

enum class ZipErrorReason {
    ZIP_SLIP,
    ZIP_BOMB,
    EMPTY
}

class BinaryOrLargeFileException(val isTooLarge: Boolean) : Exception(
    if (isTooLarge) "FILE_TOO_LARGE" else "BINARY_FILE"
)

object GitHubErrorMapper {

    fun map(
        error: Throwable,
        strings: AppStrings,
        isDeleteRepoContext: Boolean = false,
        isRenameRepoContext: Boolean = false
    ): String {
        return when (error) {
            is ZipSecurityException -> when (error.reason) {
                ZipErrorReason.ZIP_SLIP -> strings.uploadZipSlipError
                ZipErrorReason.ZIP_BOMB -> strings.uploadZipBombError
                ZipErrorReason.EMPTY -> strings.uploadZipEmptyError
            }
            is BinaryOrLargeFileException -> {
                if (error.isTooLarge) strings.editorTooLargeError else strings.editorBinaryError
            }
            is HttpException -> {
                val code = error.code()
                val remaining = error.response()?.headers()?.get("X-RateLimit-Remaining")
                val apiDetail = extractGitHubErrorMessage(error)
                when (code) {
                    401 -> strings.errUnauthorized
                    403 -> when {
                        remaining == "0" -> strings.errRateLimit
                        isDeleteRepoContext -> strings.errForbiddenDelete
                        isRenameRepoContext -> strings.renameRepoNoPermission
                        !apiDetail.isNullOrBlank() -> "${strings.errForbiddenGeneric}\n$apiDetail"
                        else -> strings.errForbiddenGeneric
                    }
                    429 -> strings.errRateLimit
                    404 -> if (isDeleteRepoContext) strings.errForbiddenDelete else strings.errNotFound
                    409 -> strings.errConflict
                    422 -> if (!apiDetail.isNullOrBlank()) "${strings.errValidation}\n$apiDetail" else strings.errValidation
                    else -> "${strings.errGeneric} HTTP $code"
                }
            }
            is IOException -> strings.errNetwork
            else -> error.message?.takeIf { it.isNotBlank() }?.let { "${strings.errGeneric} $it" }
                ?: strings.errGeneric
        }
    }

    private fun extractGitHubErrorMessage(error: HttpException): String? {
        return runCatching {
            val raw = error.response()?.errorBody()?.string()?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val json = org.json.JSONObject(raw)
            json.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
