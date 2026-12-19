package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.AiOrchestrator
import com.example.ai.ChatStreamEvent
import com.example.automation.AutoPilotCoordinator
import com.example.automation.AutoPilotStatus
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.ChatMessageEntity
import com.example.data.local.TestReportEntity
import com.example.data.repository.ExamRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "StudyChatViewModel"

data class StudyChatUiState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val availableReports: List<TestReportEntity> = emptyList(),
    val selectedReport: TestReportEntity? = null,
    val streamingText: String = "",
    val streamingEngineLabel: String? = null,
    val isStreaming: Boolean = false,
    val isPreparingAutoPilot: Boolean = false,
    val fallbackBanner: String? = null,
    val errorMessage: String? = null
)

class StudyChatViewModel(
    private val examRepository: ExamRepository,
    private val aiOrchestrator: AiOrchestrator
) : ViewModel() {

    private val _selectedReportId = MutableStateFlow<Long?>(null)
    private val _streamingState = MutableStateFlow(StreamingStatus())

    val autoPilotStatus: StateFlow<AutoPilotStatus> = AutoPilotCoordinator.status

    private data class StreamingStatus(
        val streamingText: String = "",
        val streamingEngineLabel: String? = null,
        val isStreaming: Boolean = false,
        val isPreparingAutoPilot: Boolean = false,
        val fallbackBanner: String? = null,
        val errorMessage: String? = null
    )

    val uiState: StateFlow<StudyChatUiState> = combine(
        examRepository.allChatMessages,
        examRepository.allReports,
        _selectedReportId,
        _streamingState
    ) { messages, reports, selectedId, streaming ->
        val attached = reports.find { it.id == selectedId }
        StudyChatUiState(
            messages = messages,
            availableReports = reports,
            selectedReport = attached,
            streamingText = streaming.streamingText,
            streamingEngineLabel = streaming.streamingEngineLabel,
            isStreaming = streaming.isStreaming,
            isPreparingAutoPilot = streaming.isPreparingAutoPilot,
            fallbackBanner = streaming.fallbackBanner,
            errorMessage = streaming.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(0L),
        initialValue = StudyChatUiState()
    )

    fun attachReport(reportId: Long?) {
        _selectedReportId.value = reportId
    }

    /**
     * Sends the exact user question via Inbuilt AI (+ multi-key failover), automatically
     * converting ALL saved reports in Room into full JSON on a background coroutine every time.
     */
    fun sendMessage(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank() || _streamingState.value.isStreaming) return

        viewModelScope.launch {
            val currentState = uiState.value
            val attachedId = currentState.selectedReport?.id
            val focusedTitle = currentState.selectedReport?.title

            _streamingState.update {
                StreamingStatus(
                    isStreaming = true,
                    streamingText = "",
                    streamingEngineLabel = "Bundling all reports JSON…",
                    fallbackBanner = null,
                    errorMessage = null
                )
            }

            try {
                examRepository.insertChatMessage(
                    ChatMessageEntity(
                        reportId = attachedId,
                        role = "USER",
                        content = cleanPrompt,
                        engineUsed = "User"
                    )
                )

                val allReportsJson = examRepository.buildAllSavedReportsFullJson(focusedReportId = attachedId)
                val studentMarkedAnswersJson = examRepository.buildStudentMarkedAnswersJson()

                _streamingState.update { it.copy(streamingEngineLabel = "Connecting AI…") }

                val streamBuffer = StringBuilder()
                var lastEmitTimeMs = 0L
                var lastEngineLabel: String? = null
                var lastUsedFallback = false

                fun flushStreamingBuffer() {
                    if (streamBuffer.isEmpty()) return
                    val currentText = streamBuffer.toString()
                    val engineLbl = lastEngineLabel
                    val fallbackUsed = lastUsedFallback
                    _streamingState.update { st ->
                        st.copy(
                            streamingText = currentText,
                            streamingEngineLabel = engineLbl,
                            fallbackBanner = if (fallbackUsed) {
                                "Inbuilt AI limit reached — answered via $engineLbl"
                            } else null
                        )
                    }
                    lastEmitTimeMs = System.currentTimeMillis()
                }

                aiOrchestrator.streamStudyChat(
                    userPrompt = cleanPrompt,
                    history = currentState.messages,
                    allSavedReportsJson = allReportsJson,
                    studentMarkedAnswersJson = studentMarkedAnswersJson,
                    focusedReportTitle = focusedTitle
                ).collect { event ->
                    when (event) {
                        is ChatStreamEvent.Chunk -> {
                            streamBuffer.append(event.delta)
                            lastEngineLabel = event.engineLabel
                            lastUsedFallback = event.usedFallback
                            val now = System.currentTimeMillis()
                            if (lastEmitTimeMs == 0L || now - lastEmitTimeMs >= 80L) {
                                flushStreamingBuffer()
                            }
                        }
                        is ChatStreamEvent.Completed -> {
                            streamBuffer.clear()
                            examRepository.insertChatMessage(
                                ChatMessageEntity(
                                    reportId = attachedId,
                                    role = "MODEL",
                                    content = event.fullText,
                                    engineUsed = event.engineLabel
                                )
                            )
                            _streamingState.value = StreamingStatus(
                                isStreaming = false,
                                fallbackBanner = if (event.usedFallback) {
                                    "Inbuilt AI limit reached — answered via ${event.engineLabel}"
                                } else null
                            )
                        }
                        is ChatStreamEvent.Error -> {
                            streamBuffer.clear()
                            _streamingState.value = StreamingStatus(
                                isStreaming = false,
                                errorMessage = event.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                _streamingState.value = StreamingStatus(isStreaming = false)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study chat failed", e)
                _streamingState.value = StreamingStatus(
                    isStreaming = false,
                    errorMessage = e.localizedMessage ?: "AI chat failed."
                )
            }
        }
    }

    /**
     * Converts ALL saved test reports in Room into full JSON on Dispatchers.IO,
     * explains "This is my saved test reports data in JSON...", appends the exact user question,
     * and launches Gemini App Auto-Pilot to capture the full formatted text output back into Ask AI.
     */
    fun sendMessageViaGeminiAutoPilot(context: Context, prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank() || _streamingState.value.isPreparingAutoPilot) return

        viewModelScope.launch {
            val currentState = uiState.value
            val attachedId = currentState.selectedReport?.id

            _streamingState.update {
                it.copy(
                    isPreparingAutoPilot = true,
                    errorMessage = null
                )
            }

            try {
                examRepository.insertChatMessage(
                    ChatMessageEntity(
                        reportId = attachedId,
                        role = "USER",
                        content = cleanPrompt,
                        engineUsed = "User"
                    )
                )

                val appCtx = context.applicationContext
                val engine = withContext(Dispatchers.IO) {
                    GeminiAutomationBridge.getSavedAiEngine(appCtx)
                }
                GeminiAutomationBridge.launchAiEngineWithAllStoredJsonReports(
                    context = context,
                    examRepository = examRepository,
                    engine = engine,
                    customQuestion = cleanPrompt
                )

                _streamingState.update { it.copy(isPreparingAutoPilot = false) }
            } catch (e: CancellationException) {
                _streamingState.update { it.copy(isPreparingAutoPilot = false) }
                throw e
            } catch (e: Exception) {
                val engine = withContext(Dispatchers.IO) {
                    runCatching { GeminiAutomationBridge.getSavedAiEngine(context.applicationContext) }.getOrDefault("AI")
                }
                Log.e(TAG, "$engine Ask AI failed", e)
                _streamingState.update {
                    it.copy(
                        isPreparingAutoPilot = false,
                        errorMessage = e.localizedMessage ?: "Failed launching $engine."
                    )
                }
            }
        }
    }

    fun openAccessibilitySettings(context: Context) {
        AutoPilotCoordinator.openAccessibilitySettings(context)
    }

    fun dismissAutoPilotError() {
        AutoPilotCoordinator.resetSession()
    }

    fun consumeAutoPilotSavedChat() {
        AutoPilotCoordinator.consumeSavedChatMessageId()
    }

    fun clearHistory() {
        viewModelScope.launch {
            examRepository.clearChatHistory()
            _streamingState.update { it.copy(errorMessage = null, fallbackBanner = null) }
        }
    }

    fun dismissError() {
        _streamingState.update { it.copy(errorMessage = null) }
    }

    class Factory(
        private val examRepository: ExamRepository,
        private val aiOrchestrator: AiOrchestrator
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StudyChatViewModel(examRepository, aiOrchestrator) as T
        }
    }
}
