package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AiStrings
import com.example.data.GeminiAiService
import com.example.firebase.diagnoseAppCheckFailure
import com.example.model.AppLanguage
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AiAssistantViewModel"

data class AiChatContext(
    val repoFullName: String? = null,
    val branch: String? = null,
    val filePath: String? = null,
    val fileContent: String? = null
)

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

sealed interface AiRequestState {
    data object Idle : AiRequestState
    data object Loading : AiRequestState
    data class Streaming(val text: String) : AiRequestState
    data class Success(val text: String) : AiRequestState
    data class Error(val message: String, val failedPrompt: String? = null) : AiRequestState
}

data class AiAssistantUiState(
    val messages: List<AiChatMessage> = emptyList(),
    val requestState: AiRequestState = AiRequestState.Idle,
    val context: AiChatContext? = null,
    val isGeneratingCommitMsg: Boolean = false
) {
    val isBusy: Boolean
        get() = requestState is AiRequestState.Loading || requestState is AiRequestState.Streaming
}

class AiAssistantViewModel(
    private val aiService: GeminiAiService = GeminiAiService()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private val conversationHistory = mutableListOf<Content>()
    private var messageCounter = 0L
    private var activeJob: Job? = null

    fun setContext(context: AiChatContext?) {
        _uiState.update { it.copy(context = context) }
    }

    fun clearContext() {
        _uiState.update { it.copy(context = null) }
    }

    fun clearConversation() {
        activeJob?.cancel()
        conversationHistory.clear()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                requestState = AiRequestState.Idle
            )
        }
    }

    fun sendMessage(
        rawPrompt: String,
        aiStrings: AiStrings,
        includeContextOnce: Boolean = true
    ) {
        val displayPrompt = rawPrompt.trim()
        if (displayPrompt.isEmpty() || _uiState.value.isBusy) return

        val ctx = _uiState.value.context
        val enrichedPrompt = if (includeContextOnce && ctx != null) {
            buildContextEnrichedPrompt(displayPrompt, ctx)
        } else {
            displayPrompt
        }

        val userMsgId = nextId("u")
        val modelMsgId = nextId("m")
        val historySnapshot = conversationHistory.toList()

        _uiState.update { state ->
            state.copy(
                messages = state.messages + AiChatMessage(
                    id = userMsgId,
                    isUser = true,
                    text = displayPrompt
                ),
                requestState = AiRequestState.Loading
            )
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                var assistantAdded = false
                val replyText = aiService.sendChatMessageStream(
                    history = historySnapshot,
                    prompt = enrichedPrompt
                ) { accumulated ->
                    if (accumulated.isNotEmpty()) {
                        _uiState.update { state ->
                            val updatedMessages = if (!assistantAdded) {
                                assistantAdded = true
                                state.messages + AiChatMessage(
                                    id = modelMsgId,
                                    isUser = false,
                                    text = accumulated,
                                    isStreaming = true
                                )
                            } else {
                                state.messages.map { msg ->
                                    if (msg.id == modelMsgId) {
                                        msg.copy(text = accumulated, isStreaming = true)
                                    } else {
                                        msg
                                    }
                                }
                            }
                            state.copy(
                                messages = updatedMessages,
                                requestState = AiRequestState.Streaming(accumulated)
                            )
                        }
                    }
                }

                if (replyText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(enrichedPrompt) })
                    conversationHistory.add(content("model") { text(replyText) })
                    _uiState.update { state ->
                        val finalMessages = if (assistantAdded) {
                            state.messages.map { msg ->
                                if (msg.id == modelMsgId) {
                                    msg.copy(text = replyText, isStreaming = false)
                                } else {
                                    msg
                                }
                            }
                        } else {
                            state.messages + AiChatMessage(
                                id = modelMsgId,
                                isUser = false,
                                text = replyText,
                                isStreaming = false
                            )
                        }
                        state.copy(
                            messages = finalMessages,
                            requestState = AiRequestState.Success(replyText)
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            requestState = AiRequestState.Error(
                                message = aiStrings.emptyResponseError,
                                failedPrompt = displayPrompt
                            )
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini chat request timed out after fallback", e)
                finalizePartialMessage(modelMsgId)
                _uiState.update {
                    it.copy(
                        requestState = AiRequestState.Error(
                            message = aiStrings.timeoutError,
                            failedPrompt = displayPrompt
                        )
                    )
                }
            } catch (e: CancellationException) {
                finalizePartialMessage(modelMsgId)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini chat request failed", e)
                finalizePartialMessage(modelMsgId)
                val rawMessage = e.localizedMessage?.takeIf { msg -> msg.isNotBlank() }
                    ?: aiStrings.genericError
                val displayMessage = if ("app check" in rawMessage.lowercase()) {
                    "$rawMessage\n${diagnoseAppCheckFailure()}"
                } else {
                    rawMessage
                }
                _uiState.update {
                    it.copy(
                        requestState = AiRequestState.Error(
                            message = displayMessage,
                            failedPrompt = displayPrompt
                        )
                    )
                }
            }
        }
    }

    fun retryLastFailed(aiStrings: AiStrings) {
        val err = _uiState.value.requestState as? AiRequestState.Error ?: return
        val prompt = err.failedPrompt ?: return
        _uiState.update { state ->
            val trimmed = if (state.messages.lastOrNull()?.let { it.isUser && it.text == prompt } == true) {
                state.messages.dropLast(1)
            } else {
                state.messages
            }
            state.copy(messages = trimmed, requestState = AiRequestState.Idle)
        }
        sendMessage(prompt, aiStrings)
    }

    fun suggestCommitMessage(
        filePath: String,
        originalContent: String,
        updatedContent: String,
        isNewFile: Boolean,
        language: AppLanguage,
        aiStrings: AiStrings,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_uiState.value.isGeneratingCommitMsg) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingCommitMsg = true) }
            try {
                val message = aiService.generateCommitMessage(
                    filePath = filePath,
                    originalContent = originalContent,
                    updatedContent = updatedContent,
                    isNewFile = isNewFile,
                    language = language
                )
                _uiState.update { it.copy(isGeneratingCommitMsg = false) }
                onSuccess(message)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Commit message generation timed out", e)
                _uiState.update { it.copy(isGeneratingCommitMsg = false) }
                onError(aiStrings.timeoutError)
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isGeneratingCommitMsg = false) }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Commit message generation failed", e)
                val rawMessage = e.localizedMessage?.takeIf { it.isNotBlank() } ?: aiStrings.genericError
                val displayMessage = if ("app check" in rawMessage.lowercase()) {
                    "$rawMessage\n${diagnoseAppCheckFailure()}"
                } else {
                    rawMessage
                }
                _uiState.update { it.copy(isGeneratingCommitMsg = false) }
                onError(displayMessage)
            }
        }
    }

    private fun finalizePartialMessage(modelMsgId: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == modelMsgId && msg.isStreaming) msg.copy(isStreaming = false) else msg
                }
            )
        }
    }

    private fun buildContextEnrichedPrompt(userPrompt: String, ctx: AiChatContext): String {
        val parts = mutableListOf<String>()
        if (!ctx.repoFullName.isNullOrBlank()) {
            val branchSuffix = ctx.branch?.takeIf { it.isNotBlank() }?.let { " (branch: $it)" }.orEmpty()
            parts.add("Repository: ${ctx.repoFullName}$branchSuffix")
        }
        if (!ctx.filePath.isNullOrBlank()) {
            parts.add("File: ${ctx.filePath}")
        }
        if (!ctx.fileContent.isNullOrBlank()) {
            parts.add("File content:\n```\n${GeminiAiService.truncateContextSnippet(ctx.fileContent)}\n```")
        }
        return if (parts.isEmpty()) {
            userPrompt
        } else {
            "${parts.joinToString("\n")}\n\nUser request:\n$userPrompt"
        }
    }

    private fun nextId(prefix: String): String {
        messageCounter += 1
        return "${prefix}_$messageCounter"
    }
}