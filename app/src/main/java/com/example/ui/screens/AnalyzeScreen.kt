package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.icons.AccessibilityNew
import com.example.ui.icons.AccountTree
import com.example.ui.icons.AppIcons
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.Backup
import com.example.ui.icons.CalendarToday
import com.example.ui.icons.Cancel
import com.example.ui.icons.CloudUpload
import com.example.ui.icons.DataObject
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.RemoveCircleOutline
import com.example.ui.icons.SaveAlt
import com.example.ui.icons.UploadFile
import com.example.ui.icons.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.PdfDocumentPayload
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.MarkStatus
import com.example.data.local.TestDateParser
import com.example.ui.components.AutoSizeText
import com.example.ui.components.ChatGptVectorIcon
import com.example.ui.components.ErrorBanner
import com.example.ui.components.GlowingGradientCard
import com.example.ui.components.OverallScoreLineChart
import com.example.ui.components.rememberNeonBorderBrush
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenBorder
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.GlowAmberFill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.SkippedBorder
import com.example.ui.theme.SkippedContainer
import com.example.ui.theme.SkippedSlate
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WeakAmberContainer
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedBorder
import com.example.ui.theme.WrongRedContainer
import com.example.ui.viewmodel.AnalyzeUiState
import com.example.ui.viewmodel.AnalyzeViewModel
import com.example.ui.viewmodel.MarkingPairMode

@Composable
fun AnalyzeScreen(
    viewModel: AnalyzeViewModel,
    onReportSaved: (Long) -> Unit,
    showScoreGraph: Boolean = true,
    homeTopBar: @Composable () -> Unit = {},
    homeBottomBar: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val autoPilotStatus by viewModel.autoPilotStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(showScoreGraph) {
        viewModel.setScoreGraphEnabled(showScoreGraph)
    }

    LaunchedEffect(Unit) {
        viewModel.loadSavedPrompt(context)
    }

    LaunchedEffect(uiState.shouldAutoLaunchChatGpt) {
        if (uiState.shouldAutoLaunchChatGpt) {
            viewModel.consumeAutoLaunchAndOpenChatGpt(context)
        }
    }

    val awaitingUpload by rememberUpdatedState(uiState.awaitingJsonUpload)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingUpload) {
                viewModel.onReturnedFromChatGpt(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val questionPaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.onQuestionPaperSelected(it) }
    }

    val answerKeyPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.onAnswerKeySelected(it) }
    }

    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importDownloadedJsonFile(it) }
    }

    val diagramsFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importDiagramsJsonFile(it) }
    }

    val backupSavePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportFullBackupToUri(context, it) }
    }

    val backupRestorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.restoreFullBackupFromUri(context, it) }
    }

    val preview = uiState.parsedPreview
    if (preview != null) {
        BackHandler { viewModel.cancelMarkedPreview() }
        MarkJsonQuestionsStep(
            preview = preview,
            uiState = uiState,
            onBack = viewModel::cancelMarkedPreview,
            onToggleCorrect = viewModel::toggleCorrectQuestion,
            onToggleIncorrect = viewModel::toggleIncorrectQuestion,
            onToggleSkipped = viewModel::toggleSkippedQuestion,
            onSelectMarkingMode = viewModel::setMarkingPairMode,
            onSelectTestDate = viewModel::setSelectedTestDate,
            onUploadDiagrams = {
                diagramsFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onSaveAnalysis = { viewModel.saveMarkedAnalysisReport(onReportSaved) },
            onDismissError = viewModel::dismissError,
            modifier = modifier.windowInsetsPadding(WindowInsets.navigationBars)
        )

        val dupReport = uiState.duplicateCandidateReport
        if (dupReport != null) {
            AlertDialog(
                onDismissRequest = viewModel::dismissDuplicateReportDialog,
                containerColor = MidnightCard,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                title = {
                    AutoSizeText(
                        text = "Duplicate Test Detected",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 13.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "A report matching \"${dupReport.title}\" (${dupReport.totalQuestions} Qs, ${dupReport.correctCount} Correct / ${dupReport.wrongCount} Wrong) is already saved.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = "Replace Existing updates the saved report in-place without creating a duplicate copy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PulseCyan
                        )
                    }
                },
                confirmButton = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { viewModel.confirmReplaceExistingReport(onReportSaved) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PulseCyan,
                                contentColor = MidnightBg
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("duplicate_replace_existing_button")
                        ) {
                            AutoSizeText(
                                text = "Replace Existing Report",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                minFontSize = 10.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.confirmSaveAsNewCopy(onReportSaved) },
                            border = BorderStroke(1.dp, MidnightBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("duplicate_save_copy_button")
                        ) {
                            AutoSizeText(
                                text = "Save as Separate Copy",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                minFontSize = 10.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                        TextButton(
                            onClick = viewModel::dismissDuplicateReportDialog,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("duplicate_cancel_button")
                        ) {
                            Text("Cancel", color = TextSecondary)
                        }
                    }
                }
            )
        }
        return
    }

    if (uiState.isEditPromptVisible) {
        BackHandler { viewModel.dismissEditPrompt() }
        EditPromptSubScreen(
            selectedEngine = uiState.selectedAiEngine,
            initialPrompt = uiState.promptTemplate,
            onResetDefault = { viewModel.resetPromptToDefault(context) },
            onSave = { edited -> viewModel.saveEditedPrompt(context, edited) },
            onBack = viewModel::dismissEditPrompt,
            modifier = modifier.windowInsetsPadding(WindowInsets.navigationBars)
        )
        return
    }

    if (uiState.isBackupDialogVisible) {
        val backupStampFormat = remember {
            java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US)
        }
        BackHandler(enabled = !uiState.isBackupBusy) { viewModel.dismissBackupDialog() }
        BackupRestoreSubScreen(
            isBusy = uiState.isBackupBusy,
            feedbackMessage = uiState.backupFeedbackMessage,
            errorMessage = uiState.errorMessage,
            onDismissError = viewModel::dismissError,
            onExportBackup = {
                val stamp = backupStampFormat.format(java.util.Date())
                backupSavePicker.launch("exampulse_full_backup_$stamp.json")
            },
            onLoadBackup = {
                backupRestorePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onBack = viewModel::dismissBackupDialog,
            modifier = modifier.windowInsetsPadding(WindowInsets.navigationBars)
        )
        return
    }

    if (uiState.awaitingJsonUpload || uiState.isImportingJson) {
        BackHandler(enabled = !uiState.isImportingJson) { viewModel.cancelAwaitingJsonUpload() }
        AwaitingJsonUploadSubScreen(
            selectedEngine = uiState.selectedAiEngine,
            isImportingJson = uiState.isImportingJson,
            diagramsFeedbackMessage = uiState.diagramsFeedbackMessage,
            errorMessage = uiState.errorMessage,
            onDismissError = viewModel::dismissError,
            onUploadJson = {
                jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onUploadDiagrams = {
                diagramsFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onResendToAi = { viewModel.launchChatGptWithBothPdfs(context) },
            onClearAll = viewModel::resetSelection,
            onBack = viewModel::cancelAwaitingJsonUpload,
            modifier = modifier.windowInsetsPadding(WindowInsets.navigationBars)
        )

        if (uiState.showUploadJsonDialog && !uiState.isImportingJson) {
            AlertDialog(
                onDismissRequest = viewModel::dismissUploadJsonDialog,
                containerColor = MidnightCard,
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                title = {
                    Text(
                        text = "Upload Downloaded JSON File",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "Have you downloaded the .json file from ${uiState.selectedAiEngine}? Upload it now to mark Correct & Incorrect answers and view your full analysis."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.dismissUploadJsonDialog()
                            jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = MidnightBg
                        ),
                        modifier = Modifier.testTag("dialog_upload_json_button")
                    ) {
                        Text("Upload JSON File", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissUploadJsonDialog) {
                        Text("Later", color = TextSecondary)
                    }
                }
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        homeTopBar()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // AI Engine Segmented Toggle Capsule at Top
                AiEngineToggleSelector(
                    selectedEngine = uiState.selectedAiEngine,
                    onEngineSelected = { engine -> viewModel.setAiEngine(context, engine) },
                    modifier = Modifier.testTag("home_ai_engine_toggle")
                )

                // Overall Score Line Graph Card (neither loaded nor collected when disallowed)
                if (showScoreGraph) {
                    val scoreTrendData by viewModel.scoreTrendData.collectAsStateWithLifecycle()
                    OverallScoreLineChart(
                        trendData = scoreTrendData,
                        modifier = Modifier.testTag("home_score_line_graph")
                    )
                }

                // 2x2 Action Pill Grid: Edit Prompt | Backup  //  Upload JSON | Auto-Paste Status
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HomeActionPillButton(
                            label = "Edit Prompt",
                            icon = Icons.Filled.Edit,
                            iconTint = PulseCyan,
                            textColor = TextPrimary,
                            borderColors = listOf(PulseCyan, NeonBlue),
                            fillColors = listOf(Color(0xFF0E2954), Color(0xFF0A1738)),
                            onClick = viewModel::openEditPrompt,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_prompt_button")
                        )

                        HomeActionPillButton(
                            label = "Backup",
                            icon = AppIcons.CloudUpload,
                            iconTint = Color(0xFF8B7CFF),
                            textColor = TextPrimary,
                            borderColors = listOf(ElectricIndigo, VividPurple),
                            fillColors = listOf(Color(0xFF1F1C5E), Color(0xFF10133C)),
                            onClick = viewModel::openBackupDialog,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_backup_button")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HomeActionPillButton(
                            label = if (uiState.isImportingJson) "Loading JSON…" else "Upload JSON",
                            icon = AppIcons.UploadFile,
                            iconTint = Color(0xFF2EE5B5),
                            textColor = TextPrimary,
                            borderColors = listOf(PulseCyan, Color(0xFF1D4ED8)),
                            fillColors = listOf(Color(0xFF0B274C), Color(0xFF091636)),
                            enabled = !uiState.isImportingJson,
                            onClick = {
                                jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("direct_upload_json_button")
                        )

                        val autoPasteOn = autoPilotStatus.isAccessibilityEnabled
                        HomeActionPillButton(
                            label = if (autoPasteOn) "Auto-Paste ON" else "Auto-Paste OFF",
                            icon = AppIcons.AccessibilityNew,
                            iconTint = if (autoPasteOn) CorrectGreen else Color(0xFFFBBF24),
                            textColor = if (autoPasteOn) CorrectGreen else Color(0xFFFBBF24),
                            borderColors = if (autoPasteOn) {
                                listOf(CorrectGreen, PulseCyan)
                            } else {
                                listOf(Color(0xFFF59E0B), Color(0xFFD97706))
                            },
                            fillColors = if (autoPasteOn) {
                                listOf(Color(0xFF0D3324), Color(0xFF081F17))
                            } else {
                                listOf(Color(0xFF422804), GlowAmberFill)
                            },
                            onClick = { viewModel.openAccessibilitySettings(context) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("enable_accessibility_autopilot_button")
                        )
                    }
                }

                AnimatedVisibility(visible = uiState.errorMessage != null) {
                    uiState.errorMessage?.let { msg ->
                        ErrorBanner(message = msg, onDismiss = viewModel::dismissError)
                    }
                }

                // Question Paper & Answer Key Upload PDF Cards
                PdfUploadCard(
                    title = "Upload Question Paper PDF",
                    subtitle = "Tap to choose your question paper PDF",
                    icon = AppIcons.PictureAsPdf,
                    iconBoxColor = Color(0xFF272765),
                    accent = Color(0xFF8B88FF),
                    borderColors = listOf(PulseCyan.copy(alpha = 0.85f), NeonBlue, VividPurple),
                    selectedFile = uiState.questionPaper,
                    onClick = { questionPaperPicker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.testTag("pick_question_paper_card")
                )

                PdfUploadCard(
                    title = "Upload Answer Key PDF",
                    subtitle = "Tap to choose your official answer key PDF",
                    icon = AppIcons.VpnKey,
                    iconBoxColor = Color(0xFF09364E),
                    accent = PulseCyan,
                    borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo),
                    selectedFile = uiState.answerKey,
                    onClick = { answerKeyPicker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.testTag("pick_answer_key_card")
                )
            }
        }
        homeBottomBar()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarkJsonQuestionsStep(
    preview: GeminiAutomationBridge.ParsedJsonTestPreview,
    uiState: AnalyzeUiState,
    onBack: () -> Unit,
    onToggleCorrect: (Int) -> Unit,
    onToggleIncorrect: (Int) -> Unit,
    onToggleSkipped: (Int) -> Unit,
    onSelectMarkingMode: (MarkingPairMode) -> Unit,
    onSelectTestDate: (Long) -> Unit,
    onUploadDiagrams: () -> Unit,
    onSaveAnalysis: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val allQuestionNumbers = remember(preview) {
        preview.questions.map { it.questionNumber }
    }
    val visibleForCorrect = remember(
        allQuestionNumbers,
        uiState.markedIncorrectQuestions,
        uiState.markedSkippedQuestions
    ) {
        val inc = uiState.markedIncorrectQuestions
        val skp = uiState.markedSkippedQuestions
        allQuestionNumbers.filterTo(ArrayList(allQuestionNumbers.size)) { q ->
            !inc.contains(q) && !skp.contains(q)
        }
    }
    val visibleForIncorrect = remember(
        allQuestionNumbers,
        uiState.markedCorrectQuestions,
        uiState.markedSkippedQuestions
    ) {
        val cor = uiState.markedCorrectQuestions
        val skp = uiState.markedSkippedQuestions
        allQuestionNumbers.filterTo(ArrayList(allQuestionNumbers.size)) { q ->
            !cor.contains(q) && !skp.contains(q)
        }
    }
    val visibleForSkipped = remember(
        allQuestionNumbers,
        uiState.markedCorrectQuestions,
        uiState.markedIncorrectQuestions
    ) {
        val cor = uiState.markedCorrectQuestions
        val inc = uiState.markedIncorrectQuestions
        allQuestionNumbers.filterTo(ArrayList(allQuestionNumbers.size)) { q ->
            !cor.contains(q) && !inc.contains(q)
        }
    }

    val showCorrectSection = uiState.markingPairMode != MarkingPairMode.INCORRECT_AND_SKIPPED
    val showIncorrectSection = uiState.markingPairMode != MarkingPairMode.CORRECT_AND_SKIPPED
    val showSkippedSection = uiState.markingPairMode != MarkingPairMode.CORRECT_AND_INCORRECT

    val autoTargetLabel = when (uiState.autoAssignTarget) {
        MarkStatus.CORRECT -> "Correct"
        MarkStatus.WRONG -> "Incorrect"
        MarkStatus.UNMARKED -> "Skipped"
    }

    val listState = rememberLazyListState()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            // Compact Top Summary & Mode Bar (maximizes question grid space)
            Surface(
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder),
                shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = TextPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            AutoSizeText(
                                text = preview.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                minFontSize = 10.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = true
                            )
                            AutoSizeText(
                                text = "${preview.subject} • ${preview.questions.size} Qs",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                minFontSize = 8.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = true
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        val displayDateMillis = uiState.selectedTestDateMillis ?: preview.testDateMillis ?: System.currentTimeMillis()
                        Surface(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(10.dp),
                            color = MidnightElevated,
                            border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("pick_test_date_chip")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.CalendarToday,
                                    contentDescription = "Test Date",
                                    tint = PulseCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                AutoSizeText(
                                    text = TestDateParser.formatMediumDate(displayDateMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PulseCyan,
                                    fontWeight = FontWeight.SemiBold,
                                    minFontSize = 8.5.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = false
                                )
                            }
                        }
                    }

                    // Ultra-compact 1-line counts strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactStatPill(
                            label = "Correct",
                            count = uiState.effectiveCorrectCount,
                            color = CorrectGreen,
                            containerColor = CorrectGreenContainer,
                            borderColor = CorrectGreenBorder,
                            modifier = Modifier.weight(1f)
                        )
                        CompactStatPill(
                            label = "Incorrect",
                            count = uiState.effectiveIncorrectCount,
                            color = WrongRed,
                            containerColor = WrongRedContainer,
                            borderColor = WrongRedBorder,
                            modifier = Modifier.weight(1f)
                        )
                        CompactStatPill(
                            label = "Skipped",
                            count = uiState.effectiveSkippedCount,
                            color = SkippedSlate,
                            containerColor = SkippedContainer,
                            borderColor = SkippedBorder,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Compact single-line marking mode chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MarkingPairMode.entries.forEach { mode ->
                            val selected = uiState.markingPairMode == mode
                            Surface(
                                onClick = { onSelectMarkingMode(mode) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) PulseCyanContainer else MidnightElevated,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) PulseCyan else MidnightBorder
                                ),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("marking_mode_${mode.name}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    AutoSizeText(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) PulseCyan else TextSecondary,
                                        minFontSize = 8.5.sp,
                                        preferredMaxLines = 1,
                                        allowWrapFallback = false
                                    )
                                }
                            }
                        }
                    }

                    // Optional Diagrams (.json) Upload Row + Matched Badge
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val hasDiagrams = uiState.loadedDiagramsMatchedCount > 0 ||
                            preview.questions.any { it.diagramSpec.isNotBlank() }
                        OutlinedButton(
                            onClick = onUploadDiagrams,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (hasDiagrams) CorrectGreenBorder else PulseCyan.copy(alpha = 0.55f)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("marking_upload_diagrams_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.AccountTree,
                                contentDescription = "Upload Diagrams JSON",
                                tint = if (hasDiagrams) CorrectGreen else PulseCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            AutoSizeText(
                                text = if (hasDiagrams) {
                                    "Update Diagrams (.json)"
                                } else {
                                    "Upload Diagrams (.json) • Optional"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hasDiagrams) CorrectGreen else TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                minFontSize = 9.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = true
                            )
                        }
                        if (!uiState.diagramsFeedbackMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CorrectGreenContainer,
                                border = BorderStroke(1.dp, CorrectGreenBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                AutoSizeText(
                                    text = uiState.diagramsFeedbackMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CorrectGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    minFontSize = 8.5.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = true,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.errorMessage != null) {
                uiState.errorMessage?.let { msg ->
                    ErrorBanner(
                        message = msg,
                        onDismiss = onDismissError,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Virtualized Scrollable Marking Area (stable index keys + lightweight cells + scroll-safe tap guard)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val cols = ((maxWidth - 52.dp) / 52.dp).toInt().coerceIn(5, 8)
                val correctRows = remember(visibleForCorrect, cols) { visibleForCorrect.chunked(cols) }
                val incorrectRows = remember(visibleForIncorrect, cols) { visibleForIncorrect.chunked(cols) }
                val skippedRows = remember(visibleForSkipped, cols) { visibleForSkipped.chunked(cols) }
                val correctRowMasks = remember(correctRows, uiState.markedCorrectQuestions) {
                    IntArray(correctRows.size) { r -> buildSelectionMask(correctRows[r], uiState.markedCorrectQuestions) }
                }
                val incorrectRowMasks = remember(incorrectRows, uiState.markedIncorrectQuestions) {
                    IntArray(incorrectRows.size) { r -> buildSelectionMask(incorrectRows[r], uiState.markedIncorrectQuestions) }
                }
                val skippedRowMasks = remember(skippedRows, uiState.markedSkippedQuestions) {
                    IntArray(skippedRows.size) { r -> buildSelectionMask(skippedRows[r], uiState.markedSkippedQuestions) }
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // SECTION 1: Mark Correct Questions
                    if (showCorrectSection) {
                        item(key = "header_correct_section", contentType = "section_header") {
                            MarkingSectionHeaderCard(
                                title = "1. Mark Correct Questions (${uiState.effectiveCorrectCount})",
                                emptyMessage = if (visibleForCorrect.isEmpty()) "All questions marked in Incorrect or Skipped below." else null,
                                icon = Icons.Filled.CheckCircle,
                                accent = CorrectGreen,
                                borderColor = CorrectGreenBorder,
                                autoRestCount = if (uiState.autoAssignTarget == MarkStatus.CORRECT) uiState.unmarkedPreviewCount else 0,
                                sectionTag = "correct_questions_section"
                            )
                        }
                        if (correctRows.isNotEmpty()) {
                            itemsIndexed(
                                items = correctRows,
                                key = { idx, _ -> "correct_row_$idx" },
                                contentType = { _, _ -> "question_row" }
                            ) { idx, rowNums ->
                                QuestionNumberSelectRow(
                                    rowNums = rowNums,
                                    cols = cols,
                                    listState = listState,
                                    selectedMask = correctRowMasks[idx],
                                    activeColor = CorrectGreen,
                                    activeContainer = CorrectGreenContainer,
                                    activeBorder = CorrectGreenBorder,
                                    tagPrefix = "correct_q_box",
                                    onToggle = onToggleCorrect
                                )
                            }
                        }
                        item(key = "spacer_after_correct", contentType = "spacer") {
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }

                    // SECTION 2: Mark Incorrect Questions
                    if (showIncorrectSection) {
                        item(key = "header_incorrect_section", contentType = "section_header") {
                            MarkingSectionHeaderCard(
                                title = "2. Mark Incorrect Questions (${uiState.effectiveIncorrectCount})",
                                emptyMessage = if (visibleForIncorrect.isEmpty()) "All questions marked in Correct or Skipped." else null,
                                icon = AppIcons.Cancel,
                                accent = WrongRed,
                                borderColor = WrongRedBorder,
                                autoRestCount = if (uiState.autoAssignTarget == MarkStatus.WRONG) uiState.unmarkedPreviewCount else 0,
                                sectionTag = "incorrect_questions_section"
                            )
                        }
                        if (incorrectRows.isNotEmpty()) {
                            itemsIndexed(
                                items = incorrectRows,
                                key = { idx, _ -> "incorrect_row_$idx" },
                                contentType = { _, _ -> "question_row" }
                            ) { idx, rowNums ->
                                QuestionNumberSelectRow(
                                    rowNums = rowNums,
                                    cols = cols,
                                    listState = listState,
                                    selectedMask = incorrectRowMasks[idx],
                                    activeColor = WrongRed,
                                    activeContainer = WrongRedContainer,
                                    activeBorder = WrongRedBorder,
                                    tagPrefix = "incorrect_q_box",
                                    onToggle = onToggleIncorrect
                                )
                            }
                        }
                        item(key = "spacer_after_incorrect", contentType = "spacer") {
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }

                    // SECTION 3: Mark Skipped Questions
                    if (showSkippedSection) {
                        item(key = "header_skipped_section", contentType = "section_header") {
                            MarkingSectionHeaderCard(
                                title = "3. Mark Skipped Questions (${uiState.effectiveSkippedCount})",
                                emptyMessage = if (visibleForSkipped.isEmpty()) "All questions marked in Correct or Incorrect above." else null,
                                icon = AppIcons.RemoveCircleOutline,
                                accent = SkippedSlate,
                                borderColor = SkippedBorder,
                                autoRestCount = if (uiState.autoAssignTarget == MarkStatus.UNMARKED) uiState.unmarkedPreviewCount else 0,
                                sectionTag = "skipped_questions_section"
                            )
                        }
                        if (skippedRows.isNotEmpty()) {
                            itemsIndexed(
                                items = skippedRows,
                                key = { idx, _ -> "skipped_row_$idx" },
                                contentType = { _, _ -> "question_row" }
                            ) { idx, rowNums ->
                                QuestionNumberSelectRow(
                                    rowNums = rowNums,
                                    cols = cols,
                                    listState = listState,
                                    selectedMask = skippedRowMasks[idx],
                                    activeColor = SkippedSlate,
                                    activeContainer = SkippedContainer,
                                    activeBorder = SkippedBorder,
                                    tagPrefix = "skipped_q_box",
                                    onToggle = onToggleSkipped
                                )
                            }
                        }
                    }
                }
            }

            // Compact Bottom Save Footer
            Surface(
                color = MidnightBg,
                border = BorderStroke(1.dp, MidnightBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AutoSizeText(
                        text = if (uiState.unmarkedPreviewCount == 0) {
                            "All ${allQuestionNumbers.size} assigned • ${uiState.effectiveCorrectCount} Correct, ${uiState.effectiveIncorrectCount} Incorrect, ${uiState.effectiveSkippedCount} Skipped"
                        } else {
                            "${uiState.unmarkedPreviewCount} remaining unmarked → $autoTargetLabel"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = PulseCyan,
                        minFontSize = 9.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                    Button(
                        onClick = onSaveAnalysis,
                        enabled = !uiState.isSavingMarkedReport,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = MidnightBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_marked_report_button")
                    ) {
                        if (uiState.isSavingMarkedReport) {
                            CircularProgressIndicator(
                                color = MidnightBg,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        AutoSizeText(
                            text = if (uiState.isSavingMarkedReport) {
                                "Saving Analysis…"
                            } else {
                                "Save & Open Analysis Dashboard"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val currentMillis = uiState.selectedTestDateMillis ?: System.currentTimeMillis()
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
                            onSelectTestDate(TestDateParser.utcPickerMillisToLocalNoon(pickedUtc))
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Set Date", color = PulseCyan, fontWeight = FontWeight.Bold)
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
}

@Composable
private fun CompactStatPill(
    label: String,
    count: Int,
    color: Color,
    containerColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    val styled = remember(label, count, color) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = color.copy(alpha = 0.85f))) {
                append("$label ")
            }
            withStyle(
                SpanStyle(
                    color = color,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold
                )
            ) {
                append("$count")
            }
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp)
    ) {
        AutoSizeText(
            text = styled,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.5.sp,
            minFontSize = 7.sp,
            preferredMaxLines = 1,
            allowWrapFallback = false
        )
    }
}

@Composable
private fun MarkingSectionHeaderCard(
    title: String,
    emptyMessage: String?,
    icon: ImageVector,
    accent: Color,
    borderColor: Color,
    autoRestCount: Int,
    sectionTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(sectionTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    minFontSize = 10.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = true,
                    modifier = Modifier.weight(1f)
                )
                if (autoRestCount > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoRestPill(count = autoRestCount, accent = accent)
                }
            }
            if (!emptyMessage.isNullOrBlank()) {
                Text(
                    text = emptyMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun AutoRestPill(
    count: Int,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        AutoSizeText(
            text = "Auto +$count",
            fontFamily = JetBrainsMonoFamily,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
            fontSize = 10.sp,
            minFontSize = 7.5.sp,
            preferredMaxLines = 1,
            allowWrapFallback = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private val QuestionCellShape = RoundedCornerShape(10.dp)

private fun buildSelectionMask(rowNums: List<Int>, selectedNumbers: Set<Int>): Int {
    if (selectedNumbers.isEmpty()) return 0
    var mask = 0
    for (i in rowNums.indices) {
        if (selectedNumbers.contains(rowNums[i])) {
            mask = mask or (1 shl i)
        }
    }
    return mask
}

@Composable
private fun QuestionNumberSelectRow(
    rowNums: List<Int>,
    cols: Int,
    listState: LazyListState,
    selectedMask: Int,
    activeColor: Color,
    activeContainer: Color,
    activeBorder: Color,
    tagPrefix: String,
    onToggle: (Int) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        for (i in rowNums.indices) {
            val qNum = rowNums[i]
            val isSelected = (selectedMask and (1 shl i)) != 0
            QuestionMarkCell(
                qNum = qNum,
                isSelected = isSelected,
                listState = listState,
                activeColor = activeColor,
                activeContainer = activeContainer,
                activeBorder = activeBorder,
                tagPrefix = tagPrefix,
                onToggle = onToggle,
                modifier = Modifier.weight(1f)
            )
        }
        repeat((cols - rowNums.size).coerceAtLeast(0)) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuestionMarkCell(
    qNum: Int,
    isSelected: Boolean,
    listState: LazyListState,
    activeColor: Color,
    activeContainer: Color,
    activeBorder: Color,
    tagPrefix: String,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val fontSize = when {
        qNum < 100 -> 14.sp
        qNum < 1000 -> 12.sp
        else -> 10.sp
    }

    val onCellClick = remember(qNum, onToggle) {
        {
            if (!listState.isScrollInProgress) {
                onToggle(qNum)
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .clip(QuestionCellShape)
            .background(if (isSelected) activeContainer else MidnightElevated)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) activeBorder else MidnightBorder,
                shape = QuestionCellShape
            )
            .clickable(onClick = onCellClick)
            .testTag("${tagPrefix}_$qNum")
    ) {
        Text(
            text = "$qNum",
            fontFamily = JetBrainsMonoFamily,
            fontSize = fontSize,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) activeColor else TextPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun HomeActionPillButton(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    textColor: Color,
    borderColors: List<Color>,
    fillColors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val borderBrush = remember(borderColors) { Brush.horizontalGradient(borderColors) }
    val fillBrush = remember(fillColors) { Brush.horizontalGradient(fillColors) }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(25.dp),
        color = Color.Transparent,
        border = BorderStroke(1.3.dp, borderBrush),
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(brush = fillBrush, shape = RoundedCornerShape(25.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            AutoSizeText(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                minFontSize = 8.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@Composable
private fun PdfUploadCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBoxColor: Color,
    accent: Color,
    borderColors: List<Color>,
    selectedFile: PdfDocumentPayload?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSelected = selectedFile != null
    val cardBorderColors = if (isSelected) {
        listOf(CorrectGreen, PulseCyan)
    } else {
        borderColors
    }
    val cardFillColors = if (isSelected) {
        listOf(Color(0xFF103728), Color(0xFF0B2219))
    } else {
        listOf(Color(0xFF132248), Color(0xFF0C142D))
    }

    GlowingGradientCard(
        cornerRadius = 22.dp,
        borderColors = cardBorderColors,
        fillColors = cardFillColors,
        glowAlpha = 0.2f,
        borderWidth = if (isSelected) 1.5.dp else 1.25.dp,
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (isSelected) CorrectGreenContainer else iconBoxColor)
            ) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.CheckCircle else icon,
                    contentDescription = title,
                    tint = if (isSelected) CorrectGreen else accent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                AutoSizeText(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    minFontSize = 11.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = true
                )
                Spacer(modifier = Modifier.height(3.dp))
                if (selectedFile != null) {
                    AutoSizeText(
                        text = "${selectedFile.fileName} • ${selectedFile.sizeLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CorrectGreen,
                        minFontSize = 9.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                } else {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = TextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1A2952))
                    .border(
                        width = 1.dp,
                        color = if (isSelected) CorrectGreenBorder else Color(0xFF334785),
                        shape = CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Select PDF",
                    tint = if (isSelected) CorrectGreen else TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun EditPromptSubScreen(
    selectedEngine: String,
    initialPrompt: String,
    onResetDefault: () -> String,
    onSave: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draftPrompt by remember(initialPrompt) { mutableStateOf(initialPrompt) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            Surface(
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    AutoSizeText(
                        text = "Edit $selectedEngine Prompt",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { draftPrompt = onResetDefault() },
                        modifier = Modifier.testTag("reset_default_prompt_button")
                    ) {
                        AutoSizeText(
                            text = "Reset Default",
                            color = PulseCyan,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge,
                            minFontSize = 9.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Auto-pasted on $selectedEngine. Keep {question_paper}, {answer_key} and downloadable .json format instructions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = draftPrompt,
                    onValueChange = { draftPrompt = it },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        color = TextPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PulseCyan,
                        unfocusedBorderColor = MidnightBorder,
                        focusedContainerColor = MidnightCard,
                        unfocusedContainerColor = MidnightCard
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("edit_prompt_textfield")
                )
            }

            Surface(
                color = MidnightBg,
                border = BorderStroke(1.dp, MidnightBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MidnightBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Button(
                        onClick = { onSave(draftPrompt) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = MidnightBg
                        ),
                        modifier = Modifier
                            .weight(2f)
                            .height(48.dp)
                            .testTag("save_prompt_button")
                    ) {
                        Text("Save Prompt", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiEngineToggleSelector(
    selectedEngine: String,
    onEngineSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val containerBorder = rememberNeonBorderBrush()
    val containerFill = remember {
        Brush.horizontalGradient(listOf(Color(0xFF0A142E), Color(0xFF0F1638)))
    }
    val activePillFill = remember {
        Brush.horizontalGradient(listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple))
    }
    val activePillBorder = remember {
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.65f), PulseCyan, VividPurple))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(containerFill)
            .border(1.25.dp, containerBorder, RoundedCornerShape(25.dp))
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val engines = listOf("ChatGPT", "Gemini")
            engines.forEachIndexed { index, eng ->
                val selected = selectedEngine.equals(eng, ignoreCase = true)
                val iconTint = if (selected) Color.White else TextSecondary

                Surface(
                    onClick = { onEngineSelected(eng) },
                    shape = RoundedCornerShape(25.dp),
                    color = Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, activePillBorder) else null,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .then(
                            if (selected) {
                                Modifier.background(activePillFill, RoundedCornerShape(25.dp))
                            } else {
                                Modifier
                            }
                        )
                        .testTag("ai_engine_toggle_$eng")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (eng == "ChatGPT") {
                            ChatGptVectorIcon(tint = iconTint, size = 20.dp)
                        } else {
                            Icon(
                                imageVector = AppIcons.AutoAwesome,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        AutoSizeText(
                            text = eng,
                            style = MaterialTheme.typography.titleSmall,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else TextSecondary,
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }

                if (index == 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(22.dp)
                            .background(Color(0xFF283C74))
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupRestoreSubScreen(
    isBusy: Boolean,
    feedbackMessage: String?,
    errorMessage: String?,
    onDismissError: () -> Unit,
    onExportBackup: () -> Unit,
    onLoadBackup: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            Surface(
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        enabled = !isBusy,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    Icon(
                        imageVector = AppIcons.Backup,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoSizeText(
                        text = "Full App Backup & Load",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AnimatedVisibility(visible = errorMessage != null) {
                    errorMessage?.let { msg ->
                        ErrorBanner(message = msg, onDismiss = onDismissError)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MidnightCard,
                    border = BorderStroke(1.dp, MidnightBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Save every detail of ExamPulse AI into a single .json file (all test reports, question markings, diagrams, Ask AI chats, Chapter Reviews & custom chapters, prompt template & settings) or load a saved backup file to restore everything.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                if (isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        CircularProgressIndicator(
                            color = PulseCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Processing full app backup…",
                            style = MaterialTheme.typography.bodySmall,
                            color = PulseCyan
                        )
                    }
                }

                if (!feedbackMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CorrectGreenContainer,
                        border = BorderStroke(1.dp, CorrectGreenBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = CorrectGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = feedbackMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = CorrectGreen
                            )
                        }
                    }
                }

                Button(
                    onClick = onExportBackup,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PulseCyan,
                        contentColor = MidnightBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("export_full_backup_button")
                ) {
                    Icon(
                        imageVector = AppIcons.SaveAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Save Full Backup (.json)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onLoadBackup,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ElectricIndigo),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("load_full_backup_button")
                ) {
                    Icon(
                        imageVector = AppIcons.UploadFile,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Load Backup File (.json)",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun AwaitingJsonUploadSubScreen(
    selectedEngine: String,
    isImportingJson: Boolean,
    diagramsFeedbackMessage: String?,
    errorMessage: String?,
    onDismissError: () -> Unit,
    onUploadJson: () -> Unit,
    onUploadDiagrams: () -> Unit,
    onResendToAi: () -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            Surface(
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        enabled = !isImportingJson,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    AutoSizeText(
                        text = "Upload Downloaded JSON",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AnimatedVisibility(visible = errorMessage != null) {
                    errorMessage?.let { msg ->
                        ErrorBanner(message = msg, onDismiss = onDismissError)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MidnightCard,
                    border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("awaiting_json_upload_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ElectricIndigoSoft,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isImportingJson) {
                                        CircularProgressIndicator(
                                            color = PulseCyan,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = AppIcons.DataObject,
                                            contentDescription = "Upload JSON File",
                                            tint = PulseCyan,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isImportingJson) {
                                        "Loading Questions from JSON…"
                                    } else {
                                        "Upload Downloaded JSON File"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "After downloading exampulse_analysis_report.json from $selectedEngine, upload it to mark your answers. If diagrams were exported separately, attach exampulse_diagrams.json (optional).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        if (!diagramsFeedbackMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CorrectGreenContainer,
                                border = BorderStroke(1.dp, CorrectGreenBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = CorrectGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    AutoSizeText(
                                        text = diagramsFeedbackMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CorrectGreen,
                                        minFontSize = 9.5.sp,
                                        preferredMaxLines = 1,
                                        allowWrapFallback = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onUploadJson,
                            enabled = !isImportingJson,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PulseCyan,
                                contentColor = MidnightBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("upload_json_file_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoSizeText(
                                text = "Upload JSON File",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                minFontSize = 10.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }

                        OutlinedButton(
                            onClick = onUploadDiagrams,
                            enabled = !isImportingJson,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.8f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("awaiting_upload_diagrams_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.AccountTree,
                                contentDescription = "Upload Diagrams JSON",
                                tint = PulseCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoSizeText(
                                text = "Upload Diagrams (.json) — Optional",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                minFontSize = 9.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = true
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = onResendToAi,
                                enabled = !isImportingJson
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Re-send to $selectedEngine", color = TextSecondary)
                            }
                            TextButton(
                                onClick = onClearAll,
                                enabled = !isImportingJson
                            ) {
                                Text("Clear", color = TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

