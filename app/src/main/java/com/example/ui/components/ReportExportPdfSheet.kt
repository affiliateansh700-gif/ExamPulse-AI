package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.export.PdfExportScope
import com.example.export.PdfExportUiState
import com.example.ui.icons.AppIcons
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.Print
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenBorder
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WeakAmberContainer
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedBorder
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportExportPdfSheet(
    reportTitle: String,
    weakQuestionsCount: Int,
    totalQuestionsCount: Int,
    state: PdfExportUiState,
    onGenerate: (PdfExportScope) -> Unit,
    onShare: (PdfExportUiState.Ready) -> Unit,
    onPrint: (PdfExportUiState.Ready) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedScope by remember(weakQuestionsCount) {
        mutableStateOf(
            if (weakQuestionsCount > 0) PdfExportScope.WEAK_ONLY else PdfExportScope.ALL_QUESTIONS
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MidnightSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PulseCyanContainer,
                    border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.PictureAsPdf,
                            contentDescription = null,
                            tint = PulseCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AutoSizeText(
                        text = "Cloud PDF Report Export",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 12.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                    AutoSizeText(
                        text = reportTitle.ifBlank { "Test Weakness Summary" },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        minFontSize = 9.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ElectricIndigo.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.7f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.AutoAwesome,
                            contentDescription = null,
                            tint = PulseCyan,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        AutoSizeText(
                            text = "Cloud AI",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = PulseCyan,
                            minFontSize = 8.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }
            }

            // Scope selector (editable when Idle / Error / Ready)
            if (state !is PdfExportUiState.Generating) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoSizeText(
                        text = "Choose Export Scope",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        minFontSize = 10.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ScopeOptionCard(
                            scope = PdfExportScope.WEAK_ONLY,
                            count = weakQuestionsCount,
                            selected = selectedScope == PdfExportScope.WEAK_ONLY,
                            onClick = { selectedScope = PdfExportScope.WEAK_ONLY },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_scope_weak_only")
                        )
                        ScopeOptionCard(
                            scope = PdfExportScope.ALL_QUESTIONS,
                            count = totalQuestionsCount,
                            selected = selectedScope == PdfExportScope.ALL_QUESTIONS,
                            onClick = { selectedScope = PdfExportScope.ALL_QUESTIONS },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_scope_all_questions")
                        )
                    }
                }
            }

            when (state) {
                PdfExportUiState.Idle -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightCard,
                        border = BorderStroke(1.dp, MidnightBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AutoSizeText(
                                text = "What's included in your printable A4 PDF:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                minFontSize = 10.sp,
                                preferredMaxLines = 2,
                                allowWrapFallback = true
                            )
                            Text(
                                text = "• Score snapshot & distribution bar\n• Cloud AI executive summary & focus priorities\n• Question-by-question diagnosis & concrete study tips\n• Clean high-contrast pages ready to share or print",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    val ctaBrush = remember {
                        Brush.horizontalGradient(listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple))
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ctaBrush)
                            .clickable(role = Role.Button) { onGenerate(selectedScope) }
                            .testTag("generate_cloud_pdf_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AppIcons.AutoAwesome,
                                contentDescription = null,
                                tint = MidnightBg,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoSizeText(
                                text = "Generate Cloud PDF",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MidnightBg,
                                minFontSize = 11.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }
                }

                is PdfExportUiState.Generating -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MidnightCard,
                        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp)
                        ) {
                            CircularProgressIndicator(
                                color = PulseCyan,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(34.dp)
                            )
                            AutoSizeText(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                minFontSize = 10.sp,
                                preferredMaxLines = 2,
                                allowWrapFallback = true
                            )
                            Text(
                                text = "Building ${state.scope.label.lowercase(Locale.getDefault())} summary via Cloud AI…",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                is PdfExportUiState.Ready -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CorrectGreenContainer,
                        border = BorderStroke(1.dp, CorrectGreenBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AutoSizeText(
                                    text = "PDF Ready to Share or Print",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CorrectGreen,
                                    minFontSize = 10.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = true
                                )
                                AutoSizeText(
                                    text = formatKb(state.fileSizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CorrectGreen,
                                    minFontSize = 8.5.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = false
                                )
                            }
                            Text(
                                text = "${state.questionCount} questions • ${state.pageCount} page(s) • ${state.scope.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }

                    // Concise Cloud AI Executive Summary preview
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightCard,
                        border = BorderStroke(1.dp, MidnightBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AutoSizeText(
                                text = "Cloud AI Summary Preview",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = PulseCyan,
                                minFontSize = 9.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                            Text(
                                text = state.summary.executiveSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                lineHeight = 18.sp
                            )
                            if (state.summary.topFocusAreas.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Focus first: ${state.summary.topFocusAreas.take(3).joinToString(" • ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    // Share & Print Primary Actions
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onShare(state) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PulseCyan,
                                contentColor = MidnightBg
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("share_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Share PDF",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            AutoSizeText(
                                text = "Share PDF",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MidnightBg,
                                minFontSize = 9.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }

                        OutlinedButton(
                            onClick = { onPrint(state) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.2.dp, PulseCyan),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("print_pdf_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Print,
                                contentDescription = "Print or Save PDF",
                                tint = PulseCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            AutoSizeText(
                                text = "Print / Save",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = PulseCyan,
                                minFontSize = 9.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = {
                                onReset()
                                onGenerate(selectedScope)
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = if (selectedScope != state.scope) {
                                    "Regenerate for ${selectedScope.label}"
                                } else {
                                    "Regenerate Summary"
                                },
                                color = TextSecondary
                            )
                        }
                    }
                }

                is PdfExportUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = WeakAmberContainer,
                        border = BorderStroke(1.dp, WrongRedBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AutoSizeText(
                                text = "Could not generate PDF",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = WrongRed,
                                minFontSize = 10.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = WeakAmber
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onGenerate(selectedScope) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.2.dp, PulseCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("retry_cloud_pdf_button")
                    ) {
                        AutoSizeText(
                            text = "Retry Cloud PDF Export",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = PulseCyan,
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeOptionCard(
    scope: PdfExportScope,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) PulseCyanContainer else MidnightCard,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) PulseCyan else MidnightBorder
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AutoSizeText(
                text = scope.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) PulseCyan else TextPrimary,
                minFontSize = 9.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
            AutoSizeText(
                text = "$count question(s)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                minFontSize = 8.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
        }
    }
}

private fun formatKb(bytes: Long): String {
    if (bytes <= 0L) return "PDF"
    val kb = bytes / 1024.0
    return if (kb >= 1024.0) {
        String.format(Locale.US, "%.1f MB", kb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}
