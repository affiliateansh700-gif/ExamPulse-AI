package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.StudyPlanStep
import com.example.data.local.TestDateParser
import com.example.data.local.effectiveTestDateMillis
import com.example.ui.components.AutoSizeText
import com.example.ui.components.DiagramCanvasCard
import com.example.ui.components.FormattedStudyResponse
import com.example.ui.components.GlowingGradientCard
import com.example.ui.components.KeyInsightsCard
import com.example.ui.components.MathFormattedText
import com.example.ui.components.NeonBorderColors
import com.example.ui.components.PerformanceOverviewCurveCard
import com.example.ui.components.QuestionNumberBox
import com.example.ui.components.RecommendedActionsSection
import com.example.ui.components.ReportExportPdfSheet
import com.example.ui.components.TestAnalysisHeroScoreCard
import com.example.ui.components.TestAnalysisTopHeader
import com.example.ui.components.TopicWiseAnalysisCard
import com.example.ui.components.computeLiveTopicStats
import com.example.ui.icons.AccountTree
import com.example.ui.icons.AppIcons
import com.example.ui.icons.Code
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.ExpandLess
import com.example.ui.icons.ExpandMore
import com.example.ui.icons.GridView
import com.example.ui.icons.Schedule
import com.example.ui.icons.TouchApp
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.SkippedContainer
import com.example.ui.theme.SkippedSlate
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedContainer
import com.example.ui.viewmodel.QuestionFilter
import com.example.ui.viewmodel.ReportDetailUiState
import com.example.ui.viewmodel.ReportsViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportDetailScreen(
    reportId: Long,
    viewModel: ReportsViewModel,
    onBack: () -> Unit,
    onAskAiAboutReport: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val detailFlow = remember(reportId) { viewModel.observeReportDetail(reportId) }
    val uiState by detailFlow.collectAsStateWithLifecycle(initialValue = ReportDetailUiState())
    val diagramFeedback by viewModel.diagramUpdateFeedback.collectAsStateWithLifecycle()
    val showPdfExportSheet by viewModel.showPdfExportSheet.collectAsStateWithLifecycle()
    val pdfExportState by viewModel.pdfExportState.collectAsStateWithLifecycle()
    val report = uiState.report
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var showDatePicker by remember { mutableStateOf(false) }

    val diagramsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.uploadDiagramsForSavedReport(reportId, it) }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (report == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading report…", color = TextSecondary)
            }
            return@BoxWithConstraints
        }

        val gridCols = ((minOf(maxWidth, 680.dp) - 64.dp) / 56.dp).toInt().coerceIn(5, 10)
        val gridRows = remember(uiState.questions, gridCols) { uiState.questions.chunked(gridCols) }
        val topicStats = remember(uiState.questions, uiState.weakTopics) {
            computeLiveTopicStats(uiState.questions, uiState.weakTopics)
        }
        val dateLabel = uiState.formattedTestDate.ifBlank {
            TestDateParser.formatMediumDate(report.effectiveTestDateMillis())
        }
        val yourScorePercent = report.accuracyPercent.roundToInt().coerceIn(0, 100)
        val attempted = report.correctCount + report.wrongCount
        val attemptedAccuracyPercent = if (attempted > 0) {
            ((report.correctCount * 100.0) / attempted).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        val bestTopicAccuracyPercent = (topicStats.maxOfOrNull { it.accuracyPercent } ?: yourScorePercent)
            .coerceIn(0, 100)
        val weakestTopic = topicStats.firstOrNull()

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("report_detail_lazy_list")
        ) {
            // 1. Midnight Cosmic Top Header
            item(key = "nav_header", contentType = "nav_header") {
                TestAnalysisTopHeader(
                    testTitle = report.title,
                    subject = report.subject,
                    dateLabel = dateLabel,
                    onBack = onBack,
                    onDateClick = { showDatePicker = true }
                )
            }

            // 2. Hero Overall Score Card
            item(key = "hero_card", contentType = "hero_card") {
                TestAnalysisHeroScoreCard(report = report)
            }

            // 3. Performance Overview Smooth Curve Card
            item(key = "performance_overview", contentType = "performance_overview") {
                PerformanceOverviewCurveCard(
                    yourScorePercent = yourScorePercent,
                    attemptedAccuracyPercent = attemptedAccuracyPercent,
                    bestTopicAccuracyPercent = bestTopicAccuracyPercent,
                    onViewDetailsClick = {
                        coroutineScope.launch {
                            listState.animateScrollToItem(index = 3)
                        }
                    }
                )
            }

            // 4. Interactive Question Boxes + Performance Inspector
            if (uiState.questions.isNotEmpty()) {
                item(key = "box_grid_header", contentType = "section_header") {
                    DashboardBoxGridHeaderCard()
                }
                items(
                    items = gridRows,
                    key = { row -> "report_grid_row_${row.first().questionNumber}" },
                    contentType = { "question_grid_row" }
                ) { rowQuestions ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowQuestions.forEach { q ->
                            val isSelected = uiState.selectedQuestion?.questionNumber == q.questionNumber
                            val onBoxClick = remember(q.questionNumber, viewModel) {
                                { viewModel.selectQuestion(q.questionNumber) }
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                QuestionNumberBox(
                                    questionNumber = q.questionNumber,
                                    status = q.markStatus,
                                    isSelected = isSelected,
                                    onClick = onBoxClick,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("question_box_${q.questionNumber}")
                                )
                            }
                        }
                        repeat((gridCols - rowQuestions.size).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
                uiState.selectedQuestion?.let { sel ->
                    item(key = "selected_question_inspector", contentType = "question_inspector") {
                        SelectedQuestionInspectorCard(
                            sel = sel,
                            onCycleMark = { qNum -> viewModel.cycleQuestionStatus(report.id, qNum) }
                        )
                    }
                }
            }

            // 5. Topic-wise Analysis Progress Bars Card
            if (topicStats.isNotEmpty()) {
                item(key = "topic_wise_analysis", contentType = "topic_wise_analysis") {
                    TopicWiseAnalysisCard(topics = topicStats)
                }
            }

            // 6. Key Insights Card
            item(key = "key_insights", contentType = "key_insights") {
                KeyInsightsCard(
                    report = report,
                    weakestTopic = weakestTopic,
                    attemptedAccuracyPercent = attemptedAccuracyPercent
                )
            }

            // 7. Recommended Actions Row
            item(key = "recommended_actions", contentType = "recommended_actions") {
                RecommendedActionsSection(
                    weakestTopicLabel = weakestTopic?.topic.orEmpty(),
                    wrongCount = report.wrongCount,
                    onReviseWeakTopics = {
                        viewModel.setQuestionFilter(QuestionFilter.WRONG)
                        uiState.questions.firstOrNull { it.markStatus == MarkStatus.WRONG }?.let { firstWrong ->
                            viewModel.selectQuestion(firstWrong.questionNumber)
                        }
                        coroutineScope.launch {
                            listState.animateScrollToItem(index = 3)
                        }
                    },
                    onAskAiTutor = { onAskAiAboutReport(report.id) }
                )
            }

            // 8. Report Tools (Diagrams JSON & Export)
            item(key = "report_tools", contentType = "report_tools") {
                ReportToolsCard(
                    diagramFeedback = diagramFeedback,
                    onClearDiagramFeedback = viewModel::clearDiagramFeedback,
                    onUploadDiagrams = {
                        diagramsPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onExportCloudPdf = { viewModel.openPdfExportSheet() },
                    onExportJson = { viewModel.copyOrShareStructuredExport(context, uiState, asBase64 = false) },
                    onExportBase64 = { viewModel.copyOrShareStructuredExport(context, uiState, asBase64 = true) }
                )
            }

            // 9. Personalized Study Plan Steps
            if (uiState.studyPlan.isNotEmpty()) {
                item(key = "study_plan_header", contentType = "section_header") {
                    AutoSizeText(
                        text = "Study Plan Steps",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 13.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                }
                items(
                    items = uiState.studyPlan,
                    key = { "plan_${it.priority}_${it.title}" },
                    contentType = { "study_plan" }
                ) { step ->
                    StudyPlanCard(step)
                }
            }

            // 10. Question-by-Question Solutions
            item(key = "questions_filter_header", contentType = "questions_filter_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoSizeText(
                        text = "Question-by-Question Solutions",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 13.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QuestionFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = uiState.selectedFilter == filter,
                                onClick = { viewModel.setQuestionFilter(filter) },
                                label = {
                                    AutoSizeText(
                                        text = filter.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        minFontSize = 8.5.sp,
                                        preferredMaxLines = 1,
                                        allowWrapFallback = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricIndigo.copy(alpha = 0.25f),
                                    selectedLabelColor = PulseCyan,
                                    containerColor = MidnightCard,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = uiState.selectedFilter == filter,
                                    borderColor = MidnightBorder,
                                    selectedBorderColor = PulseCyan
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }
            }

            items(
                items = uiState.filteredQuestions,
                key = { it.id },
                contentType = { "question_review" }
            ) { question ->
                QuestionReviewCard(
                    question = question,
                    isHighlighted = uiState.selectedQuestion?.questionNumber == question.questionNumber
                )
            }
        }
    }

    if (showDatePicker && report != null) {
        val currentMillis = uiState.effectiveDateMillis.takeIf { it > 0L } ?: report.effectiveTestDateMillis()
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = TestDateParser.localMillisToUtcPickerMillis(currentMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedUtc = datePickerState.selectedDateMillis
                        if (pickedUtc != null) {
                            val normalized = TestDateParser.utcPickerMillisToLocalNoon(pickedUtc)
                            viewModel.updateReportTestDate(report.id, normalized)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Save Date", color = PulseCyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showPdfExportSheet && report != null) {
        val weakCount = remember(uiState.questions) {
            uiState.questions.count { it.markStatus != MarkStatus.CORRECT }
        }
        ReportExportPdfSheet(
            reportTitle = report.title,
            weakQuestionsCount = weakCount,
            totalQuestionsCount = uiState.questions.size,
            state = pdfExportState,
            onGenerate = { scope -> viewModel.generatePdfReport(context, uiState, scope) },
            onShare = { ready -> viewModel.shareGeneratedPdf(context, ready, report.title) },
            onPrint = { ready -> viewModel.printGeneratedPdf(context, ready, report.title) },
            onReset = { viewModel.resetPdfExportState() },
            onDismiss = { viewModel.dismissPdfExportSheet() }
        )
    }
}

@Composable
private fun DashboardBoxGridHeaderCard() {
    GlowingGradientCard(
        cornerRadius = 18.dp,
        borderColors = NeonBorderColors,
        fillColors = listOf(Color(0xFF0E2048), Color(0xFF081028)),
        glowAlpha = 0.2f,
        borderWidth = 1.2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_box_grid_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(AppIcons.GridView, contentDescription = null, tint = PulseCyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = "Question Performance Boxes",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    minFontSize = 10.5.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = true
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            AutoSizeText(
                text = "Tap any box",
                style = MaterialTheme.typography.labelSmall,
                color = PulseCyan,
                minFontSize = 8.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
        }
    }
}

@Composable
private fun SelectedQuestionInspectorCard(
    sel: QuestionAnalysisEntity,
    onCycleMark: (Int) -> Unit
) {
    val (statusLabel, statusColor, statusBg) = when (sel.markStatus) {
        MarkStatus.CORRECT -> Triple("CORRECT", CorrectGreen, CorrectGreenContainer)
        MarkStatus.WRONG -> Triple("WRONG", WrongRed, WrongRedContainer)
        MarkStatus.UNMARKED -> Triple("SKIPPED", SkippedSlate, SkippedContainer)
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MidnightElevated,
        border = BorderStroke(1.25.dp, statusColor.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selected_question_inspector_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusBg
                    ) {
                        Text(
                            text = "Q${sel.questionNumber} • $statusLabel",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoSizeText(
                        text = "${sel.topic} • ${sel.difficulty}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        minFontSize = 9.5.sp,
                        preferredMaxLines = 2,
                        allowWrapFallback = true,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                TextButton(
                    onClick = { onCycleMark(sel.questionNumber) },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("re_mark_selected_question_button")
                ) {
                    Icon(AppIcons.TouchApp, contentDescription = null, tint = PulseCyan, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Re-Mark", style = MaterialTheme.typography.labelSmall, color = PulseCyan)
                }
            }

            FormattedStudyResponse(
                text = sel.questionSummary,
                baseColor = TextSecondary,
                baseStyle = MaterialTheme.typography.bodyMedium
            )

            if (sel.diagramSpec.isNotBlank()) {
                DiagramCanvasCard(diagramSpec = sel.diagramSpec)
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElectricIndigoSoft
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Official Answer: ${sel.officialAnswer}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = PulseCyan
                    )
                    FormattedStudyResponse(
                        text = sel.explanation,
                        baseColor = TextPrimary,
                        baseStyle = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportToolsCard(
    diagramFeedback: String?,
    onClearDiagramFeedback: () -> Unit,
    onUploadDiagrams: () -> Unit,
    onExportCloudPdf: () -> Unit,
    onExportJson: () -> Unit,
    onExportBase64: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onExportCloudPdf,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.25.dp, PulseCyan.copy(alpha = 0.85f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("export_cloud_pdf_button")
            ) {
                Icon(
                    imageVector = AppIcons.PictureAsPdf,
                    contentDescription = "Export Cloud PDF Weakness Report",
                    tint = PulseCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = "Export Cloud PDF (Share / Print)",
                    style = MaterialTheme.typography.labelLarge,
                    color = PulseCyan,
                    fontWeight = FontWeight.Bold,
                    minFontSize = 10.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportJson,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MidnightBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, tint = PulseCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoSizeText(
                        text = "Export JSON",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        minFontSize = 9.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false
                    )
                }
                OutlinedButton(
                    onClick = onExportBase64,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MidnightBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(AppIcons.Code, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoSizeText(
                        text = "Export Base64",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        minFontSize = 9.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false
                    )
                }
            }

            OutlinedButton(
                onClick = onUploadDiagrams,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("upload_diagrams_saved_report_button")
            ) {
                Icon(
                    imageVector = AppIcons.AccountTree,
                    contentDescription = "Upload Diagrams JSON",
                    tint = PulseCyan,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = "Upload Diagrams (.json)",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    minFontSize = 9.5.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }

            AnimatedVisibility(visible = !diagramFeedback.isNullOrBlank()) {
                diagramFeedback?.let { msg ->
                    Surface(
                        onClick = onClearDiagramFeedback,
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevated,
                        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AutoSizeText(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = PulseCyan,
                            minFontSize = 9.5.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyPlanCard(step: StudyPlanStep) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElectricIndigo.copy(alpha = 0.22f),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "#${step.priority}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = PulseCyan,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = step.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            AppIcons.Schedule,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${step.estimatedMinutes}m",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                MathFormattedText(
                    text = step.actionDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun QuestionReviewCard(
    question: QuestionAnalysisEntity,
    isHighlighted: Boolean = false
) {
    var expanded by remember(question.id, isHighlighted) {
        mutableStateOf(question.markStatus == MarkStatus.WRONG || isHighlighted)
    }

    val (statusLabel, statusColor, statusBg) = when (question.markStatus) {
        MarkStatus.CORRECT -> Triple("CORRECT", CorrectGreen, CorrectGreenContainer)
        MarkStatus.WRONG -> Triple("WRONG", WrongRed, WrongRedContainer)
        MarkStatus.UNMARKED -> Triple("SKIPPED", SkippedSlate, SkippedContainer)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(16.dp),
        color = MidnightCard,
        border = BorderStroke(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = if (isHighlighted) PulseCyan else MidnightBorder
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = statusBg,
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "Q${question.questionNumber}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AutoSizeText(
                        text = question.topic,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                    AutoSizeText(
                        text = "$statusLabel • Answer: ${question.officialAnswer} • ${question.difficulty}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        minFontSize = 9.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                }
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = if (expanded) "Collapse explanation" else "Expand explanation",
                    tint = TextSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FormattedStudyResponse(
                        text = question.questionSummary,
                        baseColor = TextSecondary,
                        baseStyle = MaterialTheme.typography.bodyMedium
                    )
                    if (question.diagramSpec.isNotBlank()) {
                        DiagramCanvasCard(diagramSpec = question.diagramSpec)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevated
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = PulseCyan,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Official Answer: ${question.officialAnswer}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PulseCyan
                                )
                                FormattedStudyResponse(
                                    text = question.explanation,
                                    baseColor = TextPrimary,
                                    baseStyle = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
