package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import com.example.ui.icons.AppIcons
import com.example.ui.icons.Code
import com.example.ui.icons.ContentCopy
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.Description
import com.example.ui.icons.ExpandLess
import com.example.ui.icons.ExpandMore
import com.example.ui.icons.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.review.ChapterCatalog
import com.example.data.review.SyllabusChapter
import com.example.ui.components.AutoSizeText
import com.example.ui.components.ErrorBanner
import com.example.ui.components.GlowingCircleBackButton
import com.example.ui.components.GlowingGradientCard
import com.example.ui.components.GlowingSearchField
import com.example.ui.components.NeonBorderColors
import com.example.ui.components.rememberNeonBorderBrush
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedContainer
import com.example.ui.viewmodel.ChapterReviewDisplayItem
import com.example.ui.viewmodel.ReviewFilter
import com.example.ui.viewmodel.ReviewViewModel

@Composable
fun ReviewScreen(
    viewModel: ReviewViewModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showSampleDialog by remember { mutableStateOf(false) }
    var showAddChapterDialog by remember { mutableStateOf(false) }
    var editingChapterItem by remember { mutableStateOf<ChapterReviewDisplayItem?>(null) }
    var deletingChapterItem by remember { mutableStateOf<ChapterReviewDisplayItem?>(null) }
    var pendingChapterForUpload by remember { mutableStateOf<SyllabusChapter?>(null) }
    var expandedChapterIds by remember { mutableStateOf(setOf<String>()) }

    val jsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetChapter = pendingChapterForUpload
        pendingChapterForUpload = null
        if (uri != null && targetChapter != null) {
            viewModel.importChapterJson(targetChapter, uri)
            expandedChapterIds = expandedChapterIds + targetChapter.id
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .padding(top = 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Glowing Top Bar with Back, "+ Add" and "Sample" pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 14.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                GlowingCircleBackButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("review_back_button")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    AutoSizeText(
                        text = "Review",
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 12.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false
                    )
                    AutoSizeText(
                        text = "${uiState.items.size} Chapters • ${uiState.uploadedCount} Saved",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        minFontSize = 8.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                }

                val addBorderBrush = rememberNeonBorderBrush()
                val addFillBrush = remember {
                    Brush.horizontalGradient(listOf(Color(0xFF0A2A4E), Color(0xFF132152)))
                }
                val sampleBorderBrush = remember {
                    Brush.horizontalGradient(listOf(NeonBlue, ElectricIndigo, VividPurple))
                }
                val sampleFillBrush = remember {
                    Brush.horizontalGradient(listOf(Color(0xFF101C45), Color(0xFF1B194D)))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button) { showAddChapterDialog = true }
                            .testTag("add_chapter_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(addFillBrush, RoundedCornerShape(19.dp))
                                .border(1.25.dp, addBorderBrush, RoundedCornerShape(19.dp))
                                .padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add Chapter",
                                tint = PulseCyan,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            AutoSizeText(
                                text = "Add",
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                minFontSize = 9.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button) { showSampleDialog = true }
                            .testTag("review_sample_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(sampleFillBrush, RoundedCornerShape(19.dp))
                                .border(1.25.dp, sampleBorderBrush, RoundedCornerShape(19.dp))
                                .padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Code,
                                contentDescription = "Sample JSON Format",
                                tint = PulseCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            AutoSizeText(
                                text = "Sample",
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                minFontSize = 9.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }
                }
            }

            // Glowing Search Bar
            GlowingSearchField(
                query = uiState.searchQuery,
                onQueryChange = viewModel::onSearchQueryChanged,
                placeholder = "Search Class 11 & 12 chapters…",
                inputTestTag = "review_search_field",
                modifier = Modifier.padding(horizontal = 14.dp)
            )

            // Sleek Glowing Filter Pills
            val selectedChipFill = remember {
                Brush.horizontalGradient(listOf(Color(0xFF0A3758), Color(0xFF102252)))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewFilter.entries.forEach { filter ->
                    val selected = uiState.selectedFilter == filter
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(role = Role.Tab) { viewModel.setFilter(filter) }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .then(
                                    if (selected) {
                                        Modifier.background(selectedChipFill, RoundedCornerShape(18.dp))
                                    } else {
                                        Modifier.background(Color(0xFF0B1531), RoundedCornerShape(18.dp))
                                    }
                                )
                                .border(
                                    width = if (selected) 1.35.dp else 1.dp,
                                    color = if (selected) PulseCyan else Color(0xFF283D74),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .padding(horizontal = 16.dp)
                        ) {
                            AutoSizeText(
                                text = filter.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 13.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) TextPrimary else TextSecondary,
                                minFontSize = 9.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.errorMessage != null) {
                uiState.errorMessage?.let { msg ->
                    ErrorBanner(
                        message = msg,
                        onDismiss = viewModel::dismissError,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }

            if (uiState.items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching chapters",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            } else {
                val chapterRows = remember(uiState.items) { uiState.items.chunked(2) }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = chapterRows,
                        key = { row -> row.first().chapter.id },
                        contentType = { "chapter_row_pair" }
                    ) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            rowItems.forEach { item ->
                                val isExpanded = expandedChapterIds.contains(item.chapter.id)
                                val onUploadClick = remember(item.chapter) {
                                    {
                                        pendingChapterForUpload = item.chapter
                                        jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    }
                                }
                                val onToggleClick = remember(item.chapter, item.hasUploadedJson) {
                                    {
                                        if (item.hasUploadedJson) {
                                            val id = item.chapter.id
                                            expandedChapterIds = if (expandedChapterIds.contains(id)) {
                                                expandedChapterIds - id
                                            } else {
                                                expandedChapterIds + id
                                            }
                                        } else {
                                            pendingChapterForUpload = item.chapter
                                            jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        }
                                    }
                                }
                                val onEditClick = remember(item) { { editingChapterItem = item } }
                                val onDeleteClick = remember(item) { { deletingChapterItem = item } }
                                ChapterReviewRowCard(
                                    item = item,
                                    expanded = isExpanded,
                                    onToggleExpand = onToggleClick,
                                    onUploadJson = onUploadClick,
                                    onEditChapter = onEditClick,
                                    onDeleteChapter = onDeleteClick,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSampleDialog) {
        SampleChapterJsonDialog(
            context = context,
            onDismiss = { showSampleDialog = false }
        )
    }

    if (showAddChapterDialog || editingChapterItem != null) {
        val target = editingChapterItem
        AddEditChapterDialog(
            existingItem = target,
            onDismiss = {
                showAddChapterDialog = false
                editingChapterItem = null
            },
            onSave = { name, classLevel, subject, weakRaw, reviseRaw, countRaw ->
                viewModel.addOrUpdateChapter(
                    existingChapterId = target?.chapter?.id,
                    name = name,
                    classLevel = classLevel,
                    subject = subject,
                    weakTopicsRaw = weakRaw,
                    reviseTopicsRaw = reviseRaw,
                    practiceCountRaw = countRaw
                )
                showAddChapterDialog = false
                editingChapterItem = null
            }
        )
    }

    deletingChapterItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingChapterItem = null },
            containerColor = MidnightCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = {
                Text(
                    text = "Delete Chapter?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (target.hasUploadedJson) {
                        "Remove \"${target.chapter.name}\" completely from the Review list, or clear only its saved JSON review notes?"
                    } else {
                        "Remove \"${target.chapter.name}\" from the Review list?"
                    }
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (target.hasUploadedJson) {
                        TextButton(
                            onClick = {
                                viewModel.deleteChapterReview(target.chapter.id)
                                expandedChapterIds = expandedChapterIds - target.chapter.id
                                deletingChapterItem = null
                            }
                        ) {
                            Text("Clear JSON", color = PulseCyan)
                        }
                    }
                    TextButton(
                        onClick = {
                            viewModel.deleteChapter(target.chapter.id)
                            expandedChapterIds = expandedChapterIds - target.chapter.id
                            deletingChapterItem = null
                        },
                        modifier = Modifier.testTag("confirm_delete_chapter_button")
                    ) {
                        Text("Delete", color = WrongRed, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingChapterItem = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChapterReviewRowCard(
    item: ChapterReviewDisplayItem,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onUploadJson: () -> Unit,
    onEditChapter: () -> Unit,
    onDeleteChapter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val review = item.review
    val jsonBorderBrush = rememberNeonBorderBrush()
    val jsonFillBrush = remember {
        Brush.horizontalGradient(listOf(Color(0xFF0D284D), Color(0xFF171E52)))
    }
    val qsBorderBrush = remember {
        Brush.horizontalGradient(listOf(NeonBlue, VividPurple))
    }

    GlowingGradientCard(
        cornerRadius = 18.dp,
        borderColors = NeonBorderColors,
        fillColors = listOf(Color(0xFF102046), Color(0xFF091128)),
        glowAlpha = if (item.hasUploadedJson) 0.24f else 0.16f,
        borderWidth = 1.25.dp,
        onClick = onToggleExpand,
        modifier = modifier.testTag("chapter_card_${item.chapter.id}")
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, end = 10.dp, top = 12.dp, bottom = 8.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                AutoSizeText(
                    text = item.chapter.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    minFontSize = 10.sp,
                    preferredMaxLines = 3,
                    allowWrapFallback = true,
                    modifier = Modifier.weight(1f)
                )

                if (item.hasUploadedJson) {
                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            tint = PulseCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            AutoSizeText(
                text = "${item.chapter.classLevel}  •  ${item.chapter.subject}",
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.5.sp,
                color = TextSecondary,
                minFontSize = 9.sp,
                preferredMaxLines = 2,
                allowWrapFallback = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (review != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF191D52),
                    border = BorderStroke(1.dp, qsBorderBrush)
                ) {
                    AutoSizeText(
                        text = "${review.practiceQuestionsCount} Qs Saved",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = PulseCyan,
                        minFontSize = 8.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(role = Role.Button, onClick = onUploadJson)
                        .testTag("upload_chapter_json_${item.chapter.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(jsonFillBrush, RoundedCornerShape(18.dp))
                            .border(1.2.dp, jsonBorderBrush, RoundedCornerShape(18.dp))
                            .padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Description,
                            contentDescription = "Upload Chapter JSON",
                            tint = PulseCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoSizeText(
                            text = "Upload JSON",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            minFontSize = 9.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded && review != null) {
                if (review != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.weakTopics.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Weak Topics",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = WrongRed
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    item.weakTopics.forEach { topic ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = WrongRedContainer,
                                            border = BorderStroke(1.dp, WrongRed.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = topic,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (item.reviseTopics.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "What to Revise",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PulseCyan
                                )
                                item.reviseTopics.forEach { line ->
                                    Text(
                                        text = "• $line",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MidnightElevated,
                            border = BorderStroke(1.dp, CorrectGreen.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                AutoSizeText(
                                    text = "Practice Qs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    minFontSize = 9.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${review.practiceQuestionsCount}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CorrectGreen
                                )
                            }
                        }

                        TextButton(
                            onClick = onUploadJson,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.UploadFile,
                                contentDescription = null,
                                tint = PulseCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            AutoSizeText(
                                text = "Replace JSON",
                                style = MaterialTheme.typography.labelMedium,
                                color = PulseCyan,
                                minFontSize = 9.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onEditChapter,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("edit_chapter_${item.chapter.id}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0D2349))
                            .border(1.dp, PulseCyan.copy(alpha = 0.65f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit Chapter",
                            tint = PulseCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDeleteChapter,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_chapter_${item.chapter.id}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF161A46))
                            .border(1.dp, VividPurple.copy(alpha = 0.65f), CircleShape)
                    ) {
                        Icon(
                            imageVector = AppIcons.DeleteOutline,
                            contentDescription = "Delete Chapter",
                            tint = Color(0xFF9F8CFF),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddEditChapterDialog(
    existingItem: ChapterReviewDisplayItem?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        classLevel: String,
        subject: String,
        weakTopicsRaw: String?,
        reviseTopicsRaw: String?,
        practiceCountRaw: String?
    ) -> Unit
) {
    val isEdit = existingItem != null
    var name by remember(existingItem) { mutableStateOf(existingItem?.chapter?.name.orEmpty()) }
    var classLevel by remember(existingItem) {
        mutableStateOf(existingItem?.chapter?.classLevel ?: "11th")
    }
    var subject by remember(existingItem) {
        mutableStateOf(existingItem?.chapter?.subject ?: "Physics")
    }
    var weakTopicsText by remember(existingItem) {
        mutableStateOf(existingItem?.weakTopics?.joinToString(", ").orEmpty())
    }
    var reviseTopicsText by remember(existingItem) {
        mutableStateOf(existingItem?.reviseTopics?.joinToString("\n").orEmpty())
    }
    var practiceCountText by remember(existingItem) {
        mutableStateOf(
            existingItem?.review?.practiceQuestionsCount?.takeIf { it > 0 }?.toString().orEmpty()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightCard,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = if (isEdit) "Edit Chapter" else "Add New Chapter",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Chapter Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PulseCyan,
                        unfocusedBorderColor = MidnightBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_chapter_name_input")
                )

                Text(
                    text = "Class",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChapterCatalog.defaultClassOptions.forEach { cls ->
                        val selected = classLevel == cls
                        Surface(
                            onClick = { classLevel = cls },
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) PulseCyanContainer else MidnightElevated,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) PulseCyan else MidnightBorder
                            ),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("dialog_class_$cls")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = cls,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) PulseCyan else TextSecondary
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Subject",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChapterCatalog.defaultSubjectOptions.forEach { subj ->
                        val selected = subject.equals(subj, ignoreCase = true)
                        Surface(
                            onClick = { subject = subj },
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) PulseCyanContainer else MidnightElevated,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) PulseCyan else MidnightBorder
                            ),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("dialog_subject_$subj")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            ) {
                                AutoSizeText(
                                    text = subj,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) PulseCyan else TextSecondary,
                                    minFontSize = 8.5.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = false
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = weakTopicsText,
                    onValueChange = { weakTopicsText = it },
                    label = { Text("Weak Topics (optional, comma separated)") },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PulseCyan,
                        unfocusedBorderColor = MidnightBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_weak_topics_input")
                )

                OutlinedTextField(
                    value = reviseTopicsText,
                    onValueChange = { reviseTopicsText = it },
                    label = { Text("What to Revise (optional, one per line)") },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PulseCyan,
                        unfocusedBorderColor = MidnightBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_revise_topics_input")
                )

                OutlinedTextField(
                    value = practiceCountText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() } && input.length <= 4) {
                            practiceCountText = input
                        }
                    },
                    label = { Text("Practice Questions Target (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PulseCyan,
                        unfocusedBorderColor = MidnightBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_practice_count_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val hasAnyNotes = weakTopicsText.isNotBlank() ||
                        reviseTopicsText.isNotBlank() ||
                        practiceCountText.isNotBlank() ||
                        existingItem?.hasUploadedJson == true
                    onSave(
                        name,
                        classLevel,
                        subject,
                        if (hasAnyNotes) weakTopicsText else null,
                        if (hasAnyNotes) reviseTopicsText else null,
                        if (hasAnyNotes) practiceCountText else null
                    )
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PulseCyan,
                    contentColor = MidnightBg
                ),
                modifier = Modifier.testTag("save_chapter_button")
            ) {
                Text(if (isEdit) "Save Changes" else "Add Chapter", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun SampleChapterJsonDialog(
    context: Context,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightCard,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "Chapter JSON Sample",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MidnightBg,
                    border = BorderStroke(1.dp, MidnightBorder)
                ) {
                    Text(
                        text = ChapterCatalog.sampleJson,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Button(
                    onClick = {
                        copyText(context, "Sample Chapter JSON", ChapterCatalog.sampleJson)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricIndigo,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copy_sample_json_button")
                ) {
                    Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copy Sample JSON", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = {
                        copyText(context, "ChatGPT Chapter Prompt", ChapterCatalog.sampleChatGptPrompt)
                    },
                    border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copy_sample_prompt_button")
                ) {
                    Icon(AppIcons.ContentCopy, contentDescription = null, tint = PulseCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copy ChatGPT Prompt", color = PulseCyan, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = PulseCyan)
            }
        }
    )
}

private fun copyText(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

