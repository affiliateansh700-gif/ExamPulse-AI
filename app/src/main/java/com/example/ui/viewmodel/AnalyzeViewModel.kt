package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.ai.AiOrchestrator
import com.example.ai.PdfDocumentPayload
import com.example.automation.AutoPilotCoordinator
import com.example.automation.AutoPilotStatus
import com.example.automation.GeminiAutomationBridge
import com.example.automation.TARGET_JSON_FILE_NAME
import com.example.backup.AppBackupManager
import com.example.data.local.MarkStatus
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.effectiveTestDateMillis
import com.example.data.repository.ExamRepository
import com.example.queue.AnalysisQueueManager
import com.example.ui.components.OverallScoreTrendData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AnalyzeViewModel"

enum class MarkingPairMode(val label: String) {
    ALL_THREE("All 3 Boxes"),
    CORRECT_AND_INCORRECT("Correct + Incorrect"),
    CORRECT_AND_SKIPPED("Correct + Skipped"),
    INCORRECT_AND_SKIPPED("Incorrect + Skipped")
}

data class AnalyzeUiState(
    val questionPaper: PdfDocumentPayload? = null,
    val answerKey: PdfDocumentPayload? = null,
    val promptTemplate: String = GeminiAutomationBridge.defaultChatGptPromptTemplate(),
    val selectedAiEngine: String = "ChatGPT",
    val isEditPromptVisible: Boolean = false,
    val isBackupDialogVisible: Boolean = false,
    val isBackupBusy: Boolean = false,
    val backupFeedbackMessage: String? = null,
    val awaitingJsonUpload: Boolean = false,
    val showUploadJsonDialog: Boolean = false,
    val isImportingJson: Boolean = false,
    val parsedPreview: GeminiAutomationBridge.ParsedJsonTestPreview? = null,
    val markedCorrectQuestions: Set<Int> = emptySet(),
    val markedIncorrectQuestions: Set<Int> = emptySet(),
    val markedSkippedQuestions: Set<Int> = emptySet(),
    val markingPairMode: MarkingPairMode = MarkingPairMode.ALL_THREE,
    val isSavingMarkedReport: Boolean = false,
    val selectedTestDateMillis: Long? = null,
    val pendingDiagramsMap: Map<Int, String> = emptyMap(),
    val loadedDiagramsMatchedCount: Int = 0,
    val diagramsFeedbackMessage: String? = null,
    val duplicateCandidateReport: TestReportEntity? = null,
    val errorMessage: String? = null,
    val shouldAutoLaunchChatGpt: Boolean = false
) {
    val totalPreviewQuestions: Int
        get() = parsedPreview?.questions?.size ?: 0

    val unmarkedPreviewCount: Int
        get() = (totalPreviewQuestions - markedCorrectQuestions.size - markedIncorrectQuestions.size - markedSkippedQuestions.size)
            .coerceAtLeast(0)

    val autoAssignTarget: MarkStatus
        get() = when (markingPairMode) {
            MarkingPairMode.CORRECT_AND_INCORRECT -> MarkStatus.UNMARKED
            MarkingPairMode.CORRECT_AND_SKIPPED -> MarkStatus.WRONG
            MarkingPairMode.INCORRECT_AND_SKIPPED -> MarkStatus.CORRECT
            MarkingPairMode.ALL_THREE -> {
                val hasC = markedCorrectQuestions.isNotEmpty()
                val hasI = markedIncorrectQuestions.isNotEmpty()
                val hasS = markedSkippedQuestions.isNotEmpty()
                when {
                    hasC && hasS && !hasI -> MarkStatus.WRONG
                    hasI && hasS && !hasC -> MarkStatus.CORRECT
                    !hasC && hasI && !hasS -> MarkStatus.CORRECT
                    !hasC && !hasI && hasS -> MarkStatus.CORRECT
                    else -> MarkStatus.UNMARKED
                }
            }
        }

    val effectiveCorrectCount: Int
        get() = markedCorrectQuestions.size + if (autoAssignTarget == MarkStatus.CORRECT) unmarkedPreviewCount else 0

    val effectiveIncorrectCount: Int
        get() = markedIncorrectQuestions.size + if (autoAssignTarget == MarkStatus.WRONG) unmarkedPreviewCount else 0

    val effectiveSkippedCount: Int
        get() = markedSkippedQuestions.size + if (autoAssignTarget == MarkStatus.UNMARKED) unmarkedPreviewCount else 0

    val skippedPreviewCount: Int
        get() = effectiveSkippedCount

    val isSubScreenActive: Boolean
        get() = parsedPreview != null ||
            isEditPromptVisible ||
            isBackupDialogVisible ||
            awaitingJsonUpload ||
            isImportingJson
}

class AnalyzeViewModel(
    private val examRepository: ExamRepository,
    @Suppress("UNUSED_PARAMETER") private val aiOrchestrator: AiOrchestrator? = null,
    @Suppress("UNUSED_PARAMETER") private val queueManager: AnalysisQueueManager? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(AnalyzeUiState())
    val uiState: StateFlow<AnalyzeUiState> = _uiState.asStateFlow()

    val autoPilotStatus: StateFlow<AutoPilotStatus> = AutoPilotCoordinator.status

    private val _isScoreGraphEnabled = MutableStateFlow(false)

    fun setScoreGraphEnabled(enabled: Boolean) {
        _isScoreGraphEnabled.value = enabled
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val scoreTrendReports: StateFlow<List<TestReportEntity>> = _isScoreGraphEnabled
        .flatMapLatest { enabled ->
            if (!enabled) {
                flowOf(emptyList())
            } else {
                examRepository.allReports
                    .distinctUntilChanged()
                    .map { list ->
                        list.sortedWith(
                            compareBy<TestReportEntity> { it.effectiveTestDateMillis() }
                                .thenBy { it.createdAt }
                        )
                    }
                    .flowOn(Dispatchers.Default)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0L),
            initialValue = emptyList()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val scoreTrendData: StateFlow<OverallScoreTrendData> = _isScoreGraphEnabled
        .flatMapLatest { enabled ->
            if (!enabled) {
                flowOf(OverallScoreTrendData())
            } else {
                scoreTrendReports
                    .map { sortedReports -> OverallScoreTrendData.fromReports(sortedReports) }
                    .flowOn(Dispatchers.Default)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0L),
            initialValue = OverallScoreTrendData()
        )

    private var hasLoadedSavedPrompt = false

    fun loadSavedPrompt(context: Context) {
        if (hasLoadedSavedPrompt) return
        hasLoadedSavedPrompt = true
        val appCtx = context.applicationContext
        viewModelScope.launch {
            val (saved, engine) = withContext(Dispatchers.IO) {
                GeminiAutomationBridge.getSavedChatGptPromptTemplate(appCtx) to
                    GeminiAutomationBridge.getSavedAiEngine(appCtx)
            }
            _uiState.update { it.copy(promptTemplate = saved, selectedAiEngine = engine) }
        }
    }

    fun setAiEngine(context: Context, engine: String) {
        _uiState.update { it.copy(selectedAiEngine = engine) }
        val appCtx = context.applicationContext
        val promptSnapshot = _uiState.value.promptTemplate
        viewModelScope.launch(Dispatchers.IO) {
            GeminiAutomationBridge.saveAiEngine(appCtx, engine)
            runCatching {
                AppContainer.getInstance(appCtx).cloudSyncRepository.syncPreferences(engine, promptSnapshot)
            }
        }
    }

    fun openEditPrompt() {
        _uiState.update { it.copy(isEditPromptVisible = true, errorMessage = null) }
    }

    fun dismissEditPrompt() {
        _uiState.update { it.copy(isEditPromptVisible = false) }
    }

    fun saveEditedPrompt(context: Context, updatedPrompt: String) {
        val clean = updatedPrompt.trim().ifBlank { GeminiAutomationBridge.defaultChatGptPromptTemplate() }
        _uiState.update {
            it.copy(
                promptTemplate = clean,
                isEditPromptVisible = false
            )
        }
        val appCtx = context.applicationContext
        val engineSnapshot = _uiState.value.selectedAiEngine
        viewModelScope.launch(Dispatchers.IO) {
            GeminiAutomationBridge.saveChatGptPromptTemplate(appCtx, clean)
            runCatching {
                AppContainer.getInstance(appCtx).cloudSyncRepository.syncPreferences(engineSnapshot, clean)
            }
        }
    }

    fun resetPromptToDefault(context: Context): String {
        val defaultPrompt = GeminiAutomationBridge.defaultChatGptPromptTemplate()
        _uiState.update { it.copy(promptTemplate = defaultPrompt) }
        val appCtx = context.applicationContext
        val engineSnapshot = _uiState.value.selectedAiEngine
        viewModelScope.launch(Dispatchers.IO) {
            GeminiAutomationBridge.resetChatGptPromptTemplate(appCtx)
            runCatching {
                AppContainer.getInstance(appCtx).cloudSyncRepository.syncPreferences(engineSnapshot, defaultPrompt)
            }
        }
        return defaultPrompt
    }

    fun onQuestionPaperSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            val previousQp = _uiState.value.questionPaper
            examRepository.readPdfFromUri(uri)
                .onSuccess { payload ->
                    if (previousQp != null && previousQp.cachedFilePath != payload.cachedFilePath) {
                        examRepository.releaseCachedPdf(previousQp)
                    }
                    _uiState.update { state ->
                        val bothReady = state.answerKey != null
                        state.copy(
                            questionPaper = payload,
                            shouldAutoLaunchChatGpt = bothReady
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.localizedMessage ?: "Failed to read Question Paper PDF.")
                    }
                }
        }
    }

    fun onAnswerKeySelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            val previousAk = _uiState.value.answerKey
            examRepository.readPdfFromUri(uri)
                .onSuccess { payload ->
                    if (previousAk != null && previousAk.cachedFilePath != payload.cachedFilePath) {
                        examRepository.releaseCachedPdf(previousAk)
                    }
                    _uiState.update { state ->
                        val bothReady = state.questionPaper != null
                        state.copy(
                            answerKey = payload,
                            shouldAutoLaunchChatGpt = bothReady
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.localizedMessage ?: "Failed to read Answer Key PDF.")
                    }
                }
        }
    }

    fun consumeAutoLaunchAndOpenChatGpt(context: Context) {
        val state = _uiState.value
        if (!state.shouldAutoLaunchChatGpt) return
        _uiState.update { it.copy(shouldAutoLaunchChatGpt = false) }
        launchChatGptWithBothPdfs(context)
    }

    fun launchChatGptWithBothPdfs(context: Context) {
        val state = _uiState.value
        val qp = state.questionPaper ?: return
        val ak = state.answerKey ?: return

        val resolvedPrompt = GeminiAutomationBridge.resolveChatGptPrompt(
            template = state.promptTemplate,
            questionPaperName = qp.fileName,
            answerKeyName = ak.fileName
        )
        val title = qp.fileName.removeSuffix(".pdf").replace('_', ' ').replace('-', ' ').ifBlank {
            "${state.selectedAiEngine} Test Analysis"
        }

        if (state.selectedAiEngine.equals("Gemini", ignoreCase = true)) {
            AutoPilotCoordinator.startAutoPilotSession(
                context = context,
                testTitle = title,
                prompt = resolvedPrompt,
                expectedPdfNames = listOf(qp.fileName, ak.fileName)
            )
        } else {
            AutoPilotCoordinator.startChatGptAutoPilotSession(
                context = context,
                testTitle = title,
                prompt = resolvedPrompt,
                expectedPdfNames = listOf(qp.fileName, ak.fileName)
            )
        }

        _uiState.update {
            it.copy(
                awaitingJsonUpload = true,
                showUploadJsonDialog = false,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            GeminiAutomationBridge.launchAiEngineWithPdfsAndPromptAsync(
                context = context,
                engine = state.selectedAiEngine,
                prompt = resolvedPrompt,
                questionPaper = qp,
                answerKey = ak
            )
        }
    }

    fun onReturnedFromChatGpt(context: Context) {
        AutoPilotCoordinator.refreshAccessibilityStatusAsync(context)
        _uiState.update { state ->
            if (state.awaitingJsonUpload && !state.isImportingJson && state.parsedPreview == null) {
                state.copy(showUploadJsonDialog = true)
            } else {
                state
            }
        }
    }

    fun dismissUploadJsonDialog() {
        _uiState.update { it.copy(showUploadJsonDialog = false) }
    }

    fun cancelAwaitingJsonUpload() {
        AutoPilotCoordinator.resetSession()
        _uiState.update {
            it.copy(
                awaitingJsonUpload = false,
                showUploadJsonDialog = false,
                isImportingJson = false,
                errorMessage = null
            )
        }
    }

    fun importDownloadedJsonFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingJson = true,
                    showUploadJsonDialog = false,
                    errorMessage = null
                )
            }
            examRepository.readTextFromUri(uri)
                .onSuccess { content ->
                    val fallbackTitle = _uiState.value.questionPaper?.fileName
                        ?.removeSuffix(".pdf")
                        ?.replace('_', ' ')
                        ?.replace('-', ' ')
                        ?.ifBlank { "Test Analysis" }
                        ?: "Test Analysis"

                    GeminiAutomationBridge.parseJsonPreview(
                        rawOutput = content,
                        fallbackTitle = fallbackTitle
                    ).onSuccess { parsed ->
                        AutoPilotCoordinator.resetSession()
                        val currentState = _uiState.value
                        val (mergedPreview, matchedDiagrams) = if (currentState.pendingDiagramsMap.isNotEmpty()) {
                            GeminiAutomationBridge.mergeDiagramsIntoPreview(parsed, currentState.pendingDiagramsMap)
                        } else {
                            parsed to parsed.questions.count { it.diagramSpec.isNotBlank() }
                        }
                        val detectedDate = mergedPreview.testDateMillis
                            ?: TestDateParser.extractBestDateMillis(
                                currentState.questionPaper?.fileName,
                                currentState.answerKey?.fileName
                            )
                        val feedback = if (currentState.pendingDiagramsMap.isNotEmpty()) {
                            "$matchedDiagrams of ${currentState.pendingDiagramsMap.size} uploaded diagrams matched"
                        } else {
                            currentState.diagramsFeedbackMessage
                        }
                        _uiState.update {
                            it.copy(
                                isImportingJson = false,
                                awaitingJsonUpload = false,
                                parsedPreview = mergedPreview,
                                markedCorrectQuestions = emptySet(),
                                markedIncorrectQuestions = emptySet(),
                                markedSkippedQuestions = emptySet(),
                                markingPairMode = MarkingPairMode.ALL_THREE,
                                selectedTestDateMillis = detectedDate,
                                loadedDiagramsMatchedCount = matchedDiagrams,
                                diagramsFeedbackMessage = feedback,
                                duplicateCandidateReport = null,
                                errorMessage = null
                            )
                        }
                    }.onFailure { err ->
                        Log.e(TAG, "Failed parsing uploaded JSON file", err)
                        _uiState.update {
                            it.copy(
                                isImportingJson = false,
                                errorMessage = err.localizedMessage ?: "Invalid JSON format. Please upload the downloadable .json file generated by ChatGPT."
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isImportingJson = false,
                            errorMessage = "Could not read JSON file: ${err.localizedMessage ?: "File read error"}"
                        )
                    }
                }
        }
    }

    fun importDiagramsJsonFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            examRepository.readTextFromUri(uri)
                .onSuccess { content ->
                    GeminiAutomationBridge.parseDiagramsJsonFile(content)
                        .onSuccess { map ->
                            _uiState.update { current ->
                                val preview = current.parsedPreview
                                if (preview != null) {
                                    val (merged, matchedCount) = GeminiAutomationBridge.mergeDiagramsIntoPreview(preview, map)
                                    current.copy(
                                        pendingDiagramsMap = map,
                                        parsedPreview = merged,
                                        loadedDiagramsMatchedCount = matchedCount,
                                        diagramsFeedbackMessage = "$matchedCount of ${map.size} diagrams matched to questions"
                                    )
                                } else {
                                    current.copy(
                                        pendingDiagramsMap = map,
                                        loadedDiagramsMatchedCount = map.size,
                                        diagramsFeedbackMessage = "${map.size} diagrams ready — upload $TARGET_JSON_FILE_NAME to apply"
                                    )
                                }
                            }
                        }
                        .onFailure { err ->
                            Log.e(TAG, "Failed parsing diagrams JSON file", err)
                            _uiState.update {
                                it.copy(
                                    errorMessage = err.localizedMessage ?: "Invalid diagrams JSON format."
                                )
                            }
                        }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            errorMessage = "Could not read diagrams file: ${err.localizedMessage ?: "File read error"}"
                        )
                    }
                }
        }
    }

    fun clearDiagramsFeedback() {
        _uiState.update { it.copy(diagramsFeedbackMessage = null) }
    }

    fun setMarkingPairMode(mode: MarkingPairMode) {
        _uiState.update { state ->
            when (mode) {
                MarkingPairMode.ALL_THREE -> state.copy(markingPairMode = mode)
                MarkingPairMode.CORRECT_AND_INCORRECT -> state.copy(
                    markingPairMode = mode,
                    markedSkippedQuestions = emptySet()
                )
                MarkingPairMode.CORRECT_AND_SKIPPED -> state.copy(
                    markingPairMode = mode,
                    markedIncorrectQuestions = emptySet()
                )
                MarkingPairMode.INCORRECT_AND_SKIPPED -> state.copy(
                    markingPairMode = mode,
                    markedCorrectQuestions = emptySet()
                )
            }
        }
    }

    /**
     * Marks/unmarks a question in the Correct section.
     * Any question marked Correct is automatically removed from Incorrect and Skipped.
     */
    fun toggleCorrectQuestion(questionNumber: Int) {
        _uiState.update { state ->
            val nextCorrect = if (state.markedCorrectQuestions.contains(questionNumber)) {
                state.markedCorrectQuestions - questionNumber
            } else {
                state.markedCorrectQuestions + questionNumber
            }
            val nextIncorrect = state.markedIncorrectQuestions - nextCorrect
            val nextSkipped = state.markedSkippedQuestions - nextCorrect
            state.copy(
                markedCorrectQuestions = nextCorrect,
                markedIncorrectQuestions = nextIncorrect,
                markedSkippedQuestions = nextSkipped
            )
        }
    }

    /**
     * Marks/unmarks a question in the Incorrect section.
     * Any question marked Incorrect is automatically removed from Correct and Skipped.
     */
    fun toggleIncorrectQuestion(questionNumber: Int) {
        _uiState.update { state ->
            val nextIncorrect = if (state.markedIncorrectQuestions.contains(questionNumber)) {
                state.markedIncorrectQuestions - questionNumber
            } else {
                state.markedIncorrectQuestions + questionNumber
            }
            val nextCorrect = state.markedCorrectQuestions - nextIncorrect
            val nextSkipped = state.markedSkippedQuestions - nextIncorrect
            state.copy(
                markedCorrectQuestions = nextCorrect,
                markedIncorrectQuestions = nextIncorrect,
                markedSkippedQuestions = nextSkipped
            )
        }
    }

    /**
     * Marks/unmarks a question in the Skipped section.
     * Any question marked Skipped is automatically removed from Correct and Incorrect.
     */
    fun toggleSkippedQuestion(questionNumber: Int) {
        _uiState.update { state ->
            val nextSkipped = if (state.markedSkippedQuestions.contains(questionNumber)) {
                state.markedSkippedQuestions - questionNumber
            } else {
                state.markedSkippedQuestions + questionNumber
            }
            val nextCorrect = state.markedCorrectQuestions - nextSkipped
            val nextIncorrect = state.markedIncorrectQuestions - nextSkipped
            state.copy(
                markedCorrectQuestions = nextCorrect,
                markedIncorrectQuestions = nextIncorrect,
                markedSkippedQuestions = nextSkipped
            )
        }
    }

    fun setSelectedTestDate(testDateMillis: Long?) {
        _uiState.update { it.copy(selectedTestDateMillis = testDateMillis) }
    }

    fun cancelMarkedPreview() {
        _uiState.update {
            it.copy(
                parsedPreview = null,
                markedCorrectQuestions = emptySet(),
                markedIncorrectQuestions = emptySet(),
                markedSkippedQuestions = emptySet(),
                markingPairMode = MarkingPairMode.ALL_THREE,
                isSavingMarkedReport = false,
                selectedTestDateMillis = null,
                pendingDiagramsMap = emptyMap(),
                loadedDiagramsMatchedCount = 0,
                diagramsFeedbackMessage = null,
                duplicateCandidateReport = null,
                errorMessage = null
            )
        }
    }

    fun saveMarkedAnalysisReport(onSaved: (Long) -> Unit) {
        val state = _uiState.value
        val preview = state.parsedPreview ?: return
        if (state.isSavingMarkedReport) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingMarkedReport = true, errorMessage = null) }
            val duplicate = runCatching {
                examRepository.findDuplicateReportForPreview(preview)
            }.getOrNull()
            if (duplicate != null) {
                _uiState.update {
                    it.copy(
                        isSavingMarkedReport = false,
                        duplicateCandidateReport = duplicate
                    )
                }
                return@launch
            }
            performSaveMarkedReport(
                replaceExistingReportId = null,
                dedupeSemantic = true,
                onSaved = onSaved
            )
        }
    }

    fun confirmReplaceExistingReport(onSaved: (Long) -> Unit) {
        val duplicateId = _uiState.value.duplicateCandidateReport?.id ?: return
        _uiState.update { it.copy(duplicateCandidateReport = null) }
        viewModelScope.launch {
            performSaveMarkedReport(
                replaceExistingReportId = duplicateId,
                dedupeSemantic = true,
                onSaved = onSaved
            )
        }
    }

    fun confirmSaveAsNewCopy(onSaved: (Long) -> Unit) {
        _uiState.update { it.copy(duplicateCandidateReport = null) }
        viewModelScope.launch {
            performSaveMarkedReport(
                replaceExistingReportId = null,
                dedupeSemantic = false,
                onSaved = onSaved
            )
        }
    }

    fun dismissDuplicateReportDialog() {
        _uiState.update { it.copy(duplicateCandidateReport = null) }
    }

    private suspend fun performSaveMarkedReport(
        replaceExistingReportId: Long?,
        dedupeSemantic: Boolean,
        onSaved: (Long) -> Unit
    ) {
        val state = _uiState.value
        val preview = state.parsedPreview ?: return
        val allQNums = preview.questions.map { it.questionNumber }.toSet()
        val unmarkedQNums = allQNums -
            state.markedCorrectQuestions -
            state.markedIncorrectQuestions -
            state.markedSkippedQuestions

        val finalCorrect = state.markedCorrectQuestions +
            if (state.autoAssignTarget == MarkStatus.CORRECT) unmarkedQNums else emptySet()
        val finalIncorrect = state.markedIncorrectQuestions +
            if (state.autoAssignTarget == MarkStatus.WRONG) unmarkedQNums else emptySet()

        _uiState.update { it.copy(isSavingMarkedReport = true, errorMessage = null) }
        GeminiAutomationBridge.saveMarkedPreviewToRepository(
            preview = preview,
            correctQuestions = finalCorrect,
            incorrectQuestions = finalIncorrect,
            examRepository = examRepository,
            questionPaperName = state.questionPaper?.fileName ?: "Direct JSON Upload",
            answerKeyName = state.answerKey?.fileName ?: "JSON Analysis",
            engineUsedLabel = "${state.selectedAiEngine} (.json Import)",
            testDateMillis = state.selectedTestDateMillis ?: preview.testDateMillis,
            replaceExistingReportId = replaceExistingReportId,
            dedupeSemantic = dedupeSemantic
        ).onSuccess { reportId ->
            examRepository.releaseCachedPdf(state.questionPaper)
            examRepository.releaseCachedPdf(state.answerKey)
            _uiState.update { current ->
                AnalyzeUiState(
                    promptTemplate = current.promptTemplate,
                    selectedAiEngine = current.selectedAiEngine
                )
            }
            onSaved(reportId)
        }.onFailure { err ->
            Log.e(TAG, "Failed saving marked analysis report", err)
            _uiState.update {
                it.copy(
                    isSavingMarkedReport = false,
                    errorMessage = err.localizedMessage ?: "Failed saving report."
                )
            }
        }
    }

    fun handleIncomingSharedText(text: String) {
        if (GeminiAutomationBridge.containsCompleteStructuredPayload(text)) {
            viewModelScope.launch {
                _uiState.update { it.copy(isImportingJson = true, errorMessage = null) }
                GeminiAutomationBridge.parseJsonPreview(
                    rawOutput = text,
                    fallbackTitle = "Shared Analysis Report"
                ).onSuccess { preview ->
                    _uiState.update {
                        it.copy(
                            isImportingJson = false,
                            awaitingJsonUpload = false,
                            parsedPreview = preview,
                            markedCorrectQuestions = emptySet(),
                            markedIncorrectQuestions = emptySet(),
                            markedSkippedQuestions = emptySet(),
                            markingPairMode = MarkingPairMode.ALL_THREE,
                            selectedTestDateMillis = preview.testDateMillis
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isImportingJson = false,
                            errorMessage = err.localizedMessage ?: "Could not parse shared JSON."
                        )
                    }
                }
            }
        }
    }

    fun openAccessibilitySettings(context: Context) {
        AutoPilotCoordinator.openAccessibilitySettings(context)
    }

    fun resetSelection() {
        AutoPilotCoordinator.resetSession()
        val currentState = _uiState.value
        examRepository.releaseCachedPdf(currentState.questionPaper)
        examRepository.releaseCachedPdf(currentState.answerKey)
        _uiState.update { current ->
            AnalyzeUiState(
                promptTemplate = current.promptTemplate,
                selectedAiEngine = current.selectedAiEngine
            )
        }
    }

    fun openBackupDialog() {
        _uiState.update {
            it.copy(
                isBackupDialogVisible = true,
                backupFeedbackMessage = null,
                errorMessage = null
            )
        }
    }

    fun dismissBackupDialog() {
        if (_uiState.value.isBackupBusy) return
        _uiState.update {
            it.copy(
                isBackupDialogVisible = false,
                backupFeedbackMessage = null
            )
        }
    }

    fun clearBackupFeedback() {
        _uiState.update { it.copy(backupFeedbackMessage = null) }
    }

    fun exportFullBackupToUri(context: Context, uri: Uri) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBackupBusy = true, backupFeedbackMessage = null, errorMessage = null)
            }
            val appCtx = context.applicationContext
            val container = AppContainer.getInstance(appCtx)
            AppBackupManager.writeBackupToUri(
                context = appCtx,
                uri = uri,
                database = container.database
            ).onSuccess { summary ->
                _uiState.update {
                    it.copy(
                        isBackupBusy = false,
                        backupFeedbackMessage = "Backup saved! (${summary.reportsCount} tests, ${summary.questionsCount} questions, ${summary.chapterReviewsCount} chapter reviews, ${summary.chatMessagesCount} chats)"
                    )
                }
            }.onFailure { err ->
                Log.e(TAG, "Full backup export failed", err)
                _uiState.update {
                    it.copy(
                        isBackupBusy = false,
                        errorMessage = err.localizedMessage ?: "Failed saving backup file."
                    )
                }
            }
        }
    }

    fun restoreFullBackupFromUri(context: Context, uri: Uri) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBackupBusy = true, backupFeedbackMessage = null, errorMessage = null)
            }
            examRepository.readTextFromUri(uri)
                .onSuccess { rawJson ->
                    val appCtx = context.applicationContext
                    val container = AppContainer.getInstance(appCtx)
                    AppBackupManager.restoreFullBackupJson(
                        context = appCtx,
                        rawJson = rawJson,
                        database = container.database
                    ).onSuccess { summary ->
                        val (reloadedPrompt, reloadedEngine) = withContext(Dispatchers.IO) {
                            examRepository.reloadChapterCatalogOverrides()
                            val p = GeminiAutomationBridge.getSavedChatGptPromptTemplate(appCtx)
                            val e = GeminiAutomationBridge.getSavedAiEngine(appCtx)
                            runCatching {
                                if (container.cloudSyncRepository.currentUid() != null) {
                                    container.cloudSyncRepository.reconcileAfterBackupRestore()
                                }
                            }
                            p to e
                        }
                        _uiState.update {
                            it.copy(
                                isBackupBusy = false,
                                promptTemplate = reloadedPrompt,
                                selectedAiEngine = reloadedEngine,
                                backupFeedbackMessage = "Loaded full backup! (${summary.reportsCount} tests, ${summary.questionsCount} questions, ${summary.chapterReviewsCount} chapter reviews, ${summary.chatMessagesCount} chats)"
                            )
                        }
                    }.onFailure { err ->
                        Log.e(TAG, "Full backup restore failed", err)
                        _uiState.update {
                            it.copy(
                                isBackupBusy = false,
                                errorMessage = err.localizedMessage ?: "Invalid backup JSON file."
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBackupBusy = false,
                            errorMessage = err.localizedMessage ?: "Could not read selected backup file."
                        )
                    }
                }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    class Factory(
        private val examRepository: ExamRepository,
        private val aiOrchestrator: AiOrchestrator? = null,
        private val queueManager: AnalysisQueueManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AnalyzeViewModel(examRepository, aiOrchestrator, queueManager) as T
        }
    }
}
