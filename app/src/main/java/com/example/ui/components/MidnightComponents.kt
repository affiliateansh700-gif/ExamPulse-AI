package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import com.example.ui.icons.AppIcons
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MarkStatus
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenBorder
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.GlowRoseAccent
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.SkippedBorder
import com.example.ui.theme.SkippedContainer
import com.example.ui.theme.SkippedSlate
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WeakAmberContainer
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedBorder
import com.example.ui.theme.WrongRedContainer

@Composable
fun QuestionNumberBox(
    questionNumber: Int,
    status: MarkStatus,
    onClick: () -> Unit,
    isSelected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    val containerColor = when (status) {
        MarkStatus.CORRECT -> CorrectGreenContainer
        MarkStatus.WRONG -> WrongRedContainer
        MarkStatus.UNMARKED -> SkippedContainer
    }
    val borderColor = when {
        isSelected -> PulseCyan
        status == MarkStatus.CORRECT -> CorrectGreen
        status == MarkStatus.WRONG -> WrongRed
        else -> SkippedBorder
    }
    val textColor = when (status) {
        MarkStatus.CORRECT -> CorrectGreen
        MarkStatus.WRONG -> WrongRed
        MarkStatus.UNMARKED -> TextSecondary
    }
    val statusText = when (status) {
        MarkStatus.CORRECT -> "Correct"
        MarkStatus.WRONG -> "Wrong"
        MarkStatus.UNMARKED -> "Skipped"
    }
    val numFontSize = when {
        questionNumber < 100 -> 15.sp
        questionNumber < 1000 -> 13.sp
        else -> 10.sp
    }
    val borderWidth = when {
        isSelected -> 2.4.dp
        status == MarkStatus.UNMARKED -> 1.dp
        else -> 1.75.dp
    }

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .semantics {
                contentDescription = "Question $questionNumber, marked $statusText" +
                    if (isSelected) ", selected" else ""
            }
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(2.dp)) {
            Text(
                text = questionNumber.toString(),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = if (status == MarkStatus.UNMARKED && !isSelected) FontWeight.Medium else FontWeight.Bold,
                fontSize = numFontSize,
                color = if (isSelected && status == MarkStatus.UNMARKED) PulseCyan else textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AccuracyRing(
    accuracyPercent: Double,
    size: Dp = 84.dp,
    strokeWidth: Dp = 8.dp,
    animate: Boolean = true,
    modifier: Modifier = Modifier
) {
    val clamped = accuracyPercent.coerceIn(0.0, 100.0)
    val targetSweep = (clamped / 100.0 * 360.0).toFloat()
    val sweepAngle = if (animate) {
        animateFloatAsState(
            targetValue = targetSweep,
            animationSpec = spring(stiffness = Spring.StiffnessLow),
            label = "ring_sweep"
        ).value
    } else {
        targetSweep
    }
    val ringBrush = remember(clamped) {
        if (clamped >= 75.0) {
            Brush.sweepGradient(listOf(PulseCyan, CorrectGreen, PulseCyan))
        } else {
            Brush.sweepGradient(
                listOf(
                    PulseCyan,
                    VividPurple,
                    GlowRoseAccent,
                    PulseCyan
                )
            )
        }
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokePx = strokeWidth.toPx()
                    val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round)
                    onDrawBehind {
                        drawArc(
                            color = Color(0xFF162447),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = strokeStyle
                        )
                        drawArc(
                            brush = ringBrush,
                            startAngle = -90f,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            style = strokeStyle
                        )
                    }
                }
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${clamped.toInt()}%",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
fun TopicAccuracyBar(
    accuracyPercent: Int,
    severity: String,
    modifier: Modifier = Modifier
) {
    val fraction = (accuracyPercent.coerceIn(0, 100) / 100f).coerceAtLeast(0.03f)
    val barColor = when (severity) {
        "CRITICAL" -> WrongRed
        "NEEDS_WORK" -> WeakAmber
        "MODERATE" -> PulseCyan
        else -> CorrectGreen
    }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .drawWithCache {
                val radiusPx = size.height / 2f
                val corner = CornerRadius(radiusPx, radiusPx)
                val fillSize = Size((size.width * fraction).coerceAtLeast(radiusPx), size.height)
                onDrawBehind {
                    drawRoundRect(
                        color = MidnightElevated,
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = barColor,
                        size = fillSize,
                        cornerRadius = corner
                    )
                }
            }
    )
}

@Composable
fun SeverityPill(severity: String, modifier: Modifier = Modifier) {
    val (label, bg, fg) = when (severity) {
        "CRITICAL" -> Triple("Critical Weakling", WrongRedContainer, WrongRed)
        "NEEDS_WORK" -> Triple("Needs Work", WeakAmberContainer, WeakAmber)
        "MODERATE" -> Triple("Moderate", Color(0xFF103344), PulseCyan)
        else -> Triple("Strong", CorrectGreenContainer, CorrectGreen)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        AutoSizeText(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            minFontSize = 8.sp,
            preferredMaxLines = 1,
            allowWrapFallback = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EngineStatusChip(
    label: String,
    isFallback: Boolean,
    modifier: Modifier = Modifier
) {
    val fg = if (isFallback) WeakAmber else PulseCyan
    val bg = if (isFallback) WeakAmberContainer else Color(0xFF103344)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = AppIcons.AutoAwesome,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            AutoSizeText(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                minFontSize = 8.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = true
            )
        }
    }
}

@Composable
fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = WrongRedContainer,
        border = BorderStroke(1.dp, WrongRedBorder)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.ErrorOutline,
                contentDescription = "Error",
                tint = WrongRed,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss error",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun StatMiniBadge(
    label: String,
    count: Int,
    color: Color,
    containerColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = color,
                maxLines = 1,
                softWrap = false
            )
            AutoSizeText(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                minFontSize = 7.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
        }
    }
}
