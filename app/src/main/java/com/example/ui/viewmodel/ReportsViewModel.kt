package com.example.ui.viewmodel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.StudyPlanStep
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.data.local.effectiveTestDateMillis
import com.example.data.repository.ExamRepository
import com.example.export.PdfExportScope
import com.example.export.PdfExportUiState
import com.example.export.WeaknessReportPdfGenerator
import com.example.export.WeaknessSummaryCloudGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class QuestionFilter(val label: String) {
    ALL("All"),
    WRONG("Wrong"),
    SKIPPED("Skipped"),
    CORRECT("Correct")
}

data class ReportListItem(
    val report: TestReportEntity,
    val effectiveDateMillis: Long,
    val formattedDate: String,
    val topWeakTopicName: String?,
    val topWeakAccuracy: Int?,
    val searchHaystackLower: String
)

data class ReportDetailUiState(
    val report: TestReportEntity? = null,
    val weakTopics: List<WeakTopicItem> = emptyList(),
    val studyPlan: List<StudyPlanStep> = emptyList(),
    val questions: List<QuestionAnalysisEntity> = emptyList(),
    val selectedFilter: QuestionFilter = QuestionFilter.ALL,
    val selectedQuestionNumber: Int? = null,
    val effectiveDateMillis: Long = 0L,
    val formattedTestDate: String = "",
    val precomputedFilteredQuestions: List<QuestionAnalysisEntity>? = null,
    val precomputedSelectedQuestion: QuestionAnalysisEntity? = null
) {
    val filteredQuestions: List<QuestionAnalysisEntity>
        get() = precomputedFilteredQuestions ?: when (selectedFilter) {
            QuestionFilter.ALL -> questions
            QuestionFilter.WRONG -> questions.filter { it.markStatus == MarkStatus.WRONG }
            QuestionFilter.SKIPPED -> questions.filter { it.markStatus == MarkStatus.UNMARKED }
            QuestionFilter.CORRECT -> questions.filter { it.markStatus == MarkStatus.CORRECT }
        }

    val selectedQuestion: QuestionAnalysisEntity?
        get() = precomputedSelectedQuestion ?: (selectedQuestionNumber?.let { qNum ->
            questions.find { it.questionNumber == qNum }
        } ?: questions.firstOrNull { it.markStatus == MarkStatus.WRONG } ?: questions.firstOrNull())
}

private data class DecodedReportHeader(
    val report: TestReportEntity?,
    val weakTopics: List<WeakTopicItem>,
    val studyPlan: List<StudyPlanStep>,
    val effectiveDateMillis: Long,
    val formattedTestDate: String
)

class ReportsViewModel(
    private val examRepository: ExamRepository,
    private val weaknessSummaryGenerator: WeaknessSummaryCloudGenerator? = null
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _hasLoadedReports = MutableStateFlow(false)
    val hasLoadedReports: StateFlow<Boolean> = _hasLoadedReports

    private val preparedReports: Flow<List<ReportListItem>> = examRepository.allReports
        .distinctUntilChanged()
        .map { all ->
            all.map { report ->
                val effectiveMillis = report.effectiveTestDateMillis()
                val topWeak = examRepository.decodeWeakTopics(report.weakTopicsJson).firstOrNull()
                ReportListItem(
                    report = report,
                    effectiveDateMillis = effectiveMillis,
                    formattedDate = TestDateParser.formatMediumDate(effectiveMillis),
                    topWeakTopicName = topWeak?.topic,
                    topWeakAccuracy = topWeak?.accuracyPercent,
                    searchHaystackLower = "${report.title}\n${report.subject}\n${report.questionPaperName}".lowercase()
                )
            }.sortedWith(
                compareByDescending<ReportListItem> { it.effectiveDateMillis }
                    .thenByDescending { it.report.createdAt }
            )
        }
        .onEach { _hasLoadedReports.value = true }
        .flowOn(Dispatchers.Default)

    val reportItems: StateFlow<List<ReportListItem>> = combine(
        preparedReports,
        _searchQuery
    ) { prepared, query ->
        val q = query.trim().lowercase()
        if (q.isBlank()) {
            prepared
        } else {
            prepared.filter { it.searchHaystackLower.contains(q) }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0L),
            initialValue = emptyList()
        )

    val reports: StateFlow<List<TestReportEntity>> = reportItems
        .map { items -> items.map { it.report } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0L),
            initialValue = emptyList()
        )

    private val _questionFilter = MutableStateFlow(QuestionFilter.ALL)
    private val _selectedQuestionNumber = MutableStateFlow<Int?>(null)
    private val _diagramUpdateFeedback = MutableStateFlow<String?>(null)
    val diagramUpdateFeedback: StateFlow<String?> = _diagramUpdateFeedback.asStateFlow()

    private val _showPdfExportSheet = MutableStateFlow(false)
    val showPdfExportSheet: StateFlow<Boolean> = _showPdfExportSheet.asStateFlow()

    private val _pdfExportState = MutableStateFlow<PdfExportUiState>(PdfExportUiState.Idle)
    val pdfExportState: StateFlow<PdfExportUiState> = _pdfExportState.asStateFlow()

    private var pdfGenerationJob: Job? = null

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun setQuestionFilter(filter: QuestionFilter) {
        _questionFilter.value = filter
    }

    fun selectQuestion(questionNumber: Int) {
        _selectedQuestionNumber.value = questionNumber
    }

    fun cycleQuestionStatus(reportId: Long, questionNumber: Int) {
        viewModelScope.launch {
            examRepository.cycleQuestionStatusAndRecalculate(reportId, questionNumber)
        }
    }

    fun copyOrShareStructuredExport(context: Context, detail: ReportDetailUiState, asBase64: Boolean) {
        val report = detail.report ?: return
        val json = GeminiAutomationBridge.exportReportToStructuredJson(
            report = report,
            weakTopics = detail.weakTopics,
            studyPlan = detail.studyPlan,
            questions = detail.questions
        )
        val payload = if (asBase64) GeminiAutomationBridge.encodeJsonToBase64Package(json) else json

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("${report.title} Analysis", payload))
        Toast.makeText(
            context,
            if (asBase64) "Copied Base64 package to clipboard" else "Copied structured JSON to clipboard",
            Toast.LENGTH_SHORT
        ).show()

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${report.title} — Structured Analysis")
            putExtra(Intent.EXTRA_TEXT, payload)
        }
        val chooser = Intent.createChooser(sendIntent, "Share Structured Analysis")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun observeReportDetail(reportId: Long): Flow<ReportDetailUiState> {
        val decodedHeaderFlow = examRepository.observeReport(reportId)
            .distinctUntilChanged()
            .map { report ->
                if (report == null) {
                    DecodedReportHeader(null, emptyList(), emptyList(), 0L, "")
                } else {
                    val effectiveMillis = report.effectiveTestDateMillis()
                    DecodedReportHeader(
                        report = report,
                        weakTopics = examRepository.decodeWeakTopics(report.weakTopicsJson),
                        studyPlan = examRepository.decodeStudyPlan(report.studyPlanJson),
                        effectiveDateMillis = effectiveMillis,
                        formattedTestDate = TestDateParser.formatMediumDate(effectiveMillis)
                    )
                }
            }
            .flowOn(Dispatchers.Default)

        return combine(
            decodedHeaderFlow,
            examRepository.observeQuestions(reportId).distinctUntilChanged(),
            _questionFilter,
            _selectedQuestionNumber
        ) { header, questions, filter, selectedQ ->
            val report = header.report
            if (report == null) {
                ReportDetailUiState()
            } else {
                val filtered = when (filter) {
                    QuestionFilter.ALL -> questions
                    QuestionFilter.WRONG -> questions.filter { it.markStatus == MarkStatus.WRONG }
                    QuestionFilter.SKIPPED -> questions.filter { it.markStatus == MarkStatus.UNMARKED }
                    QuestionFilter.CORRECT -> questions.filter { it.markStatus == MarkStatus.CORRECT }
                }
                val selectedQuestion = selectedQ?.let { qNum ->
                    questions.find { it.questionNumber == qNum }
                } ?: questions.firstOrNull { it.markStatus == MarkStatus.WRONG } ?: questions.firstOrNull()

                ReportDetailUiState(
                    report = report,
                    weakTopics = header.weakTopics,
                    studyPlan = header.studyPlan,
                    questions = questions,
                    selectedFilter = filter,
                    selectedQuestionNumber = selectedQ,
                    effectiveDateMillis = header.effectiveDateMillis,
                    formattedTestDate = header.formattedTestDate,
                    precomputedFilteredQuestions = filtered,
                    precomputedSelectedQuestion = selectedQuestion
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    fun getTopWeakTopic(report: TestReportEntity): WeakTopicItem? {
        return examRepository.decodeWeakTopics(report.weakTopicsJson).firstOrNull()
    }

    fun updateReportTestDate(reportId: Long, testDateMillis: Long) {
        viewModelScope.launch {
            examRepository.updateReportTestDate(reportId, testDateMillis)
        }
    }

    fun deleteReport(reportId: Long) {
        viewModelScope.launch {
            examRepository.deleteReport(reportId)
        }
    }

    fun uploadDiagramsForSavedReport(reportId: Long, uri: Uri) {
        viewModelScope.launch {
            _diagramUpdateFeedback.value = null
            examRepository.readTextFromUri(uri)
                .onSuccess { content ->
                    GeminiAutomationBridge.parseDiagramsJsonFile(content)
                        .onSuccess { diagramsMap ->
                            examRepository.updateReportDiagrams(reportId, diagramsMap)
                                .onSuccess { result ->
                                    _diagramUpdateFeedback.value = if (result.updatedCount > 0) {
                                        "Updated diagrams for ${result.updatedCount} of ${result.totalDiagramsInFile} question(s)."
                                    } else {
                                        "No question numbers in this report matched the uploaded diagrams file."
                                    }
                                }
                                .onFailure { err ->
                                    _diagramUpdateFeedback.value = err.localizedMessage ?: "Could not save diagrams to report."
                                }
                        }
                        .onFailure { err ->
                            _diagramUpdateFeedback.value = err.localizedMessage ?: "Invalid diagrams JSON file."
                        }
                }
                .onFailure { err ->
                    _diagramUpdateFeedback.value = err.localizedMessage ?: "Could not read selected diagrams file."
                }
        }
    }

    fun clearDiagramFeedback() {
        _diagramUpdateFeedback.value = null
    }

    fun openPdfExportSheet() {
        _showPdfExportSheet.value = true
    }

    fun dismissPdfExportSheet() {
        _showPdfExportSheet.value = false
    }

    fun resetPdfExportState() {
        pdfGenerationJob?.cancel()
        pdfGenerationJob = null
        _pdfExportState.value = PdfExportUiState.Idle
    }

    fun generatePdfReport(
        context: Context,
        detail: ReportDetailUiState,
        scope: PdfExportScope
    ) {
        val report = detail.report ?: return
        val generator = weaknessSummaryGenerator ?: run {
            _pdfExportState.value = PdfExportUiState.Error(
                scope = scope,
                message = "Cloud AI summary generator is unavailable."
            )
            return
        }
        val scopedCount = scope.filterQuestions(detail.questions).size
        if (scopedCount == 0) {
            _pdfExportState.value = PdfExportUiState.Error(
                scope = scope,
                message = if (scope == PdfExportScope.WEAK_ONLY) {
                    "No wrong or skipped questions found in this test. Try \"All Questions\" instead."
                } else {
                    "This report does not contain any questions to export."
                }
            )
            return
        }

        val appContext = context.applicationContext
        pdfGenerationJob?.cancel()
        pdfGenerationJob = viewModelScope.launch {
            _pdfExportState.value = PdfExportUiState.Generating(
                scope = scope,
                statusMessage = "Connecting to Cloud AI…"
            )
            try {
                val summaryResult = generator.generateWeaknessSummaryForPdf(
                    report = report,
                    questions = detail.questions,
                    scope = scope,
                    onStatusUpdate = { status ->
                        _pdfExportState.value = PdfExportUiState.Generating(
                            scope = scope,
                            statusMessage = status
                        )
                    }
                )
                val summary = summaryResult.getOrElse { err ->
                    _pdfExportState.value = PdfExportUiState.Error(
                        scope = scope,
                        message = err.localizedMessage ?: "Cloud AI failed to generate the weakness summary."
                    )
                    return@launch
                }

                _pdfExportState.value = PdfExportUiState.Generating(
                    scope = scope,
                    statusMessage = "Rendering printable A4 PDF…"
                )
                val pdfResult = withContext(Dispatchers.IO) {
                    WeaknessReportPdfGenerator.generatePdf(
                        context = appContext,
                        report = report,
                        questions = detail.questions,
                        scope = scope,
                        summary = summary
                    )
                }

                _pdfExportState.value = PdfExportUiState.Ready(
                    pdfFile = pdfResult.file,
                    scope = scope,
                    summary = summary,
                    questionCount = pdfResult.questionCount,
                    pageCount = pdfResult.pageCount,
                    fileSizeBytes = pdfResult.fileSizeBytes
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _pdfExportState.value = PdfExportUiState.Error(
                    scope = scope,
                    message = e.localizedMessage ?: "Failed to create PDF file. Please try again."
                )
            }
        }
    }

    fun shareGeneratedPdf(context: Context, state: PdfExportUiState.Ready, reportTitle: String) {
        runCatching {
            val intent = WeaknessReportPdfGenerator.buildSharePdfIntent(context, state.pdfFile, reportTitle)
            context.startActivity(intent)
        }.onFailure { err ->
            Toast.makeText(
                context,
                err.localizedMessage ?: "No app available to share this PDF.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun printGeneratedPdf(context: Context, state: PdfExportUiState.Ready, reportTitle: String) {
        WeaknessReportPdfGenerator.printPdfFile(context, state.pdfFile, "$reportTitle Weakness Summary")
            .onFailure { err ->
                Toast.makeText(
                    context,
                    err.localizedMessage ?: "Unable to open Android Print dialog.",
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    class Factory(
        private val examRepository: ExamRepository,
        private val weaknessSummaryGenerator: WeaknessSummaryCloudGenerator? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReportsViewModel(examRepository, weaknessSummaryGenerator) as T
        }
    }
}
