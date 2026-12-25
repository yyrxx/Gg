package com.example.data

import android.util.Log
import com.example.model.AppLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAiService"

/**
 * Provides streaming Gemini inference via Firebase AI Logic with explicit thinkingConfig
 * and split-timeout failover from gemini-4-hydrogen to gemini-3.5-flash-lite.
 */
class GeminiAiService {

    companion object {
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val MAX_CONTEXT_FILE_CHARS = 18_000

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        private const val CHAT_SYSTEM_INSTRUCTION =
            "You are a concise, expert software engineering assistant embedded inside Giti App, " +
                "an Android GitHub repository manager. Help users with source code, Git/GitHub workflows, " +
                "branching, GitHub Pages DNS records, and GitHub Actions YAML troubleshooting. " +
                "Reply in the user's language (Arabic or English), keeping code blocks and technical identifiers clear."

        private const val COMMIT_SYSTEM_INSTRUCTION =
            "You generate a single concise Conventional Commit message (max 72 characters, English, no quotes, " +
                "no markdown fences, no trailing period) describing the code change accurately."

        fun isTransientServerErrorMessage(rawMessage: String?): Boolean {
            val message = rawMessage.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }

        fun isTransientAiFailure(e: Exception): Boolean {
            if (e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is ServerException) {
                return isTransientServerErrorMessage(e.message)
            }
            return false
        }

        fun truncateContextSnippet(text: String, maxChars: Int = MAX_CONTEXT_FILE_CHARS): String {
            return if (text.length <= maxChars) text else text.take(maxChars) + "\n... [truncated]"
        }

        fun buildCommitPrompt(
            filePath: String,
            originalContent: String,
            updatedContent: String,
            isNewFile: Boolean
        ): String {
            val action = if (isNewFile) "Create new file" else "Update existing file"
            val sb = StringBuilder()
            sb.append("$action: $filePath\n")
            if (!isNewFile && originalContent.isNotEmpty()) {
                sb.append("Original snippet:\n")
                sb.append(truncateContextSnippet(originalContent, 4_000))
                sb.append("\n\n")
            }
            sb.append("Updated snippet:\n")
            sb.append(truncateContextSnippet(updatedContent, 4_000))
            return sb.toString()
        }

        fun sanitizeCommitMessage(raw: String, fallbackPath: String, isNewFile: Boolean): String {
            val firstLine = raw.lineSequence()
                .map { it.trim().trim('`', '"', '\'') }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
                .trimEnd('.')
            return if (firstLine.isBlank()) {
                if (isNewFile) "feat: add $fallbackPath" else "chore: update $fallbackPath"
            } else {
                firstLine.take(72)
            }
        }
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(CHAT_SYSTEM_INSTRUCTION) },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createCommitModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(COMMIT_SYSTEM_INSTRUCTION) },
            generationConfig = generationConfig {
                maxOutputTokens = 256
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    // Lazy initialization prevents eager Firebase.ai evaluation before App Check is configured.
    private val primaryChatModel by lazy {
        // gemini-4-hydrogen rejects ThinkingLevel.MINIMAL with HTTP 400; use LOW.
        createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val primaryCommitModel by lazy {
        createCommitModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackCommitModel by lazy {
        createCommitModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun sendChatMessageStream(
        history: List<Content>,
        prompt: String,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun generateCommitMessage(
        filePath: String,
        originalContent: String,
        updatedContent: String,
        isNewFile: Boolean,
        language: AppLanguage
    ): String {
        val basePrompt = buildCommitPrompt(filePath, originalContent, updatedContent, isNewFile)
        val raw = runWithFallback(primaryCommitModel, fallbackCommitModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(basePrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                }
            }
            accumulated.toString()
        }
        if (raw.isBlank()) {
            throw IllegalStateException(
                if (language == AppLanguage.AR) "لم يُرجع النموذج أي نص." else "Empty model response."
            )
        }
        return sanitizeCommitMessage(raw, filePath, isNewFile)
    }
}
