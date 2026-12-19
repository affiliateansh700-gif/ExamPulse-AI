package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.ui.icons.AddCircleOutline
import com.example.ui.icons.AppIcons
import com.example.ui.icons.Assessment
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.TestReportEntity
import com.example.ui.components.AccuracyRing
import com.example.ui.components.AutoSizeText
import com.example.ui.components.GlowingCircleBackButton
import com.example.ui.components.GlowingGradientCard
import com.example.ui.components.GlowingSearchField
import com.example.ui.components.NeonBorderColors
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.SkippedSlate
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WrongRed
import com.example.ui.viewmodel.ReportsViewModel

@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    onOpenReport: (Long) -> Unit,
    onGoToAnalyze: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reportItems by viewModel.reportItems.collectAsStateWithLifecycle()
    val hasLoadedReports by viewModel.hasLoadedReports.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    var pendingDeleteReport by remember { mutableStateOf<TestReportEntity?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            // Glowing Header & Search Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlowingCircleBackButton(
                        onClick = onGoToAnalyze,
                        modifier = Modifier.testTag("reports_back_button")
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val headerTitle = remember {
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold)) {
                                    append("Saved ")
                                }
                                withStyle(SpanStyle(color = PulseCyan, fontWeight = FontWeight.Bold)) {
                                    append("Test Reports")
                                }
                            }
                        }
                        AutoSizeText(
                            text = headerTitle,
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 22.sp,
                            minFontSize = 13.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = true
                        )
                        AutoSizeText(
                            text = "${reportItems.size} diagnostic report${if (reportItems.size == 1) "" else "s"} • Sorted by test date",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 12.5.sp,
                            color = TextSecondary,
                            minFontSize = 9.5.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = true
                        )
                    }
                }

                GlowingSearchField(
                    query = searchQuery,
                    onQueryChange = viewModel::onSearchQueryChanged,
                    placeholder = "Search by test name or subject…",
                    inputTestTag = "reports_search_input",
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            if (reportItems.isEmpty()) {
                if (hasLoadedReports) {
                    EmptyReportsView(
                        hasQuery = searchQuery.isNotBlank(),
                        onGoToAnalyze = onGoToAnalyze,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            } else {
                val reportRows = remember(reportItems) { reportItems.chunked(2) }
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(
                        items = reportRows,
                        key = { row -> row.first().report.id },
                        contentType = { "report_row_pair" }
                    ) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            rowItems.forEach { item ->
                                val onCardClick = remember(item.report.id) { { onOpenReport(item.report.id) } }
                                val onCardDelete = remember(item.report) { { pendingDeleteReport = item.report } }
                                SavedReportCard(
                                    report = item.report,
                                    formattedDate = item.formattedDate,
                                    topWeakTopicName = item.topWeakTopicName,
                                    topWeakAccuracy = item.topWeakAccuracy,
                                    onClick = onCardClick,
                                    onDeleteClick = onCardDelete,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("report_card_${item.report.id}")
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

    pendingDeleteReport?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteReport = null },
            containerColor = MidnightCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Delete Saved Report?") },
            text = { Text("Remove \"${target.title}\" and all its question explanations from local storage?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteReport(target.id)
                        pendingDeleteReport = null
                    }
                ) {
                    Text("Delete", color = WrongRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteReport = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedReportCard(
    report: TestReportEntity,
    formattedDate: String,
    topWeakTopicName: String?,
    topWeakAccuracy: Int?,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateLabel = formattedDate

    GlowingGradientCard(
        cornerRadius = 20.dp,
        borderColors = NeonBorderColors,
        fillColors = listOf(Color(0xFF102046), Color(0xFF091128)),
        glowAlpha = 0.22f,
        borderWidth = 1.3.dp,
        onClick = onClick,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                AccuracyRing(
                    accuracyPercent = report.accuracyPercent,
                    size = 52.dp,
                    strokeWidth = 5.5.dp,
                    animate = false
                )
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.DeleteOutline,
                        contentDescription = "Delete report",
                        tint = Color(0xFF7B8EF5),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            AutoSizeText(
                text = report.title,
                style = MaterialTheme.typography.titleSmall,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                minFontSize = 10.sp,
                preferredMaxLines = 3,
                allowWrapFallback = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            AutoSizeText(
                text = "${report.subject} • $dateLabel",
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.5.sp,
                color = TextSecondary,
                minFontSize = 9.sp,
                preferredMaxLines = 2,
                allowWrapFallback = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "✓ ${report.correctCount}",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = CorrectGreen
                )
                Text(
                    text = "✕ ${report.wrongCount}",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = WrongRed
                )
                Text(
                    text = "– ${report.skippedCount}",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            if (!topWeakTopicName.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF352105),
                    border = BorderStroke(1.1.dp, Color(0xFFE69500).copy(alpha = 0.88f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = AppIcons.WarningAmber,
                            contentDescription = null,
                            tint = Color(0xFFFFB72B),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoSizeText(
                            text = "Weak: $topWeakTopicName (${topWeakAccuracy ?: 0}%)",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFFFB72B),
                            minFontSize = 9.sp,
                            preferredMaxLines = 3,
                            allowWrapFallback = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyReportsView(
    hasQuery: Boolean,
    onGoToAnalyze: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MidnightCard,
            border = BorderStroke(1.dp, MidnightBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!hasQuery) {
                    Image(
                        painter = painterResource(id = R.drawable.img_study_hero_1795963789720),
                        contentDescription = "No saved reports yet",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Icon(
                        imageVector = AppIcons.Assessment,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(44.dp)
                    )
                }

                Text(
                    text = if (hasQuery) "No Matching Reports" else "No Saved Reports Yet",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = if (hasQuery) {
                        "Try searching with a different test name or subject."
                    } else {
                        "Upload a Question Paper and Answer Key PDF to generate your first local diagnostic report."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                if (!hasQuery) {
                    Button(
                        onClick = onGoToAnalyze,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(AppIcons.AddCircleOutline, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyze First Test")
                    }
                }
            }
        }
    }
}
