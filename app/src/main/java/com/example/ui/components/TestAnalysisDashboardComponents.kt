package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.ui.icons.AppIcons
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.BarChart
import com.example.ui.icons.Bolt
import com.example.ui.icons.CalendarToday
import com.example.ui.icons.Cancel
import com.example.ui.icons.MenuBook
import com.example.ui.icons.RemoveCircleOutline
import com.example.ui.icons.WarningAmber
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WrongRed
import kotlin.math.roundToInt

data class TopicStatRow(
    val topic: String,
    val correctCount: Int,
    val totalCount: Int,
    val accuracyPercent: Int
)

fun computeLiveTopicStats(
    questions: List<QuestionAnalysisEntity>,
    weakTopics: List<WeakTopicItem>
): List<TopicStatRow> {
    if (questions.isNotEmpty()) {
        return questions
            .groupBy { it.topic.ifBlank { "General" } }
            .map { (topic, qs) ->
                val correct = qs.count { it.markStatus == MarkStatus.CORRECT }
                val total = qs.size
                val acc = if (total > 0) ((correct * 100.0) / total).roundToInt() else 0
                TopicStatRow(
                    topic = topic,
                    correctCount = correct,
                    totalCount = total,
                    accuracyPercent = acc
                )
            }
            .sortedWith(compareBy<TopicStatRow> { it.accuracyPercent }.thenByDescending { it.totalCount })
    }
    return weakTopics
        .map {
            TopicStatRow(
                topic = it.topic,
                correctCount = it.correctCount,
                totalCount = it.totalQuestions.coerceAtLeast(1),
                accuracyPercent = it.accuracyPercent.coerceIn(0, 100)
            )
        }
        .sortedBy { it.accuracyPercent }
}

@Composable
fun TestAnalysisTopHeader(
    testTitle: String,
    subject: String,
    dateLabel: String,
    onBack: () -> Unit,
    onDateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateBorderBrush = rememberNeonBorderBrush()
    val dateFillBrush = remember {
        Brush.horizontalGradient(listOf(Color(0xFF0B1F42), Color(0xFF171C4B)))
    }
    val titleStyled = remember {
        buildAnnotatedString {
            withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold)) {
                append("Test ")
            }
            withStyle(SpanStyle(color = PulseCyan, fontWeight = FontWeight.Bold)) {
                append("Analysis")
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        GlowingCircleBackButton(
            onClick = onBack,
            contentDescription = "Back to reports",
            modifier = Modifier.testTag("report_detail_back_button")
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            AutoSizeText(
                text = titleStyled,
                fontFamily = SpaceGroteskFamily,
                fontSize = 21.sp,
                minFontSize = 13.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
            AutoSizeText(
                text = if (subject.isNotBlank() && !testTitle.contains(subject, ignoreCase = true)) {
                    "$subject – $testTitle"
                } else {
                    testTitle
                },
                style = MaterialTheme.typography.bodySmall,
                fontSize = 12.5.sp,
                color = TextSecondary,
                minFontSize = 9.5.sp,
                preferredMaxLines = 2,
                allowWrapFallback = true
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = onDateClick)
                .testTag("edit_report_test_date_chip")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(dateFillBrush, RoundedCornerShape(18.dp))
                    .border(1.25.dp, dateBorderBrush, RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = AppIcons.CalendarToday,
                    contentDescription = "Change Test Date",
                    tint = PulseCyan,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                AutoSizeText(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    minFontSize = 8.5.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }
        }
    }
}

@Composable
fun TestAnalysisHeroScoreCard(
    report: TestReportEntity,
    modifier: Modifier = Modifier
) {
    val accuracyInt = report.accuracyPercent.roundToInt().coerceIn(0, 100)
    GlowingGradientCard(
        cornerRadius = 22.dp,
        borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple),
        fillColors = listOf(Color(0xFF10244D), Color(0xFF0A122B)),
        glowAlpha = 0.25f,
        borderWidth = 1.4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("test_analysis_hero_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            AccuracyRing(
                accuracyPercent = report.accuracyPercent,
                size = 86.dp,
                strokeWidth = 8.5.dp
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1.05f)
            ) {
                AutoSizeText(
                    text = "Overall Score",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    minFontSize = 9.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
                AutoSizeText(
                    text = "$accuracyInt%",
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    minFontSize = 18.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
                val marksText = remember(report.correctCount, report.totalQuestions) {
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = CorrectGreen, fontWeight = FontWeight.Bold)) {
                            append("${report.correctCount}")
                        }
                        withStyle(SpanStyle(color = TextSecondary)) {
                            append(" / ${report.totalQuestions} Qs")
                        }
                    }
                }
                AutoSizeText(
                    text = marksText,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 13.sp,
                    minFontSize = 9.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MidnightBorder)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.weight(1.35f)
            ) {
                HeroStatusMiniColumn(
                    icon = Icons.Filled.CheckCircle,
                    count = report.correctCount,
                    label = "Correct",
                    tint = CorrectGreen,
                    modifier = Modifier.weight(1f)
                )
                HeroStatusMiniColumn(
                    icon = AppIcons.Cancel,
                    count = report.wrongCount,
                    label = "Wrong",
                    tint = WrongRed,
                    modifier = Modifier.weight(1f)
                )
                HeroStatusMiniColumn(
                    icon = AppIcons.RemoveCircleOutline,
                    count = report.skippedCount,
                    label = "Skipped",
                    tint = Color(0xFF8C97FF),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun HeroStatusMiniColumn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Int,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.padding(horizontal = 2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        AutoSizeText(
            text = count.toString(),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            minFontSize = 11.sp,
            preferredMaxLines = 1,
            allowWrapFallback = false
        )
        AutoSizeText(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.5.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            minFontSize = 7.5.sp,
            preferredMaxLines = 1,
            allowWrapFallback = false
        )
    }
}

@Composable
fun PerformanceOverviewCurveCard(
    yourScorePercent: Int,
    attemptedAccuracyPercent: Int,
    bestTopicAccuracyPercent: Int,
    onViewDetailsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = remember {
        TextStyle(
            color = Color(0xFF93A8D1),
            fontSize = 10.sp,
            fontFamily = JetBrainsMonoFamily
        )
    }
    val valueStyle = remember {
        TextStyle(
            color = Color.White,
            fontSize = 11.sp,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold
        )
    }
    val pillTextStyle = remember {
        TextStyle(
            color = PulseCyan,
            fontSize = 11.5.sp,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold
        )
    }

    val p1 = yourScorePercent.coerceIn(0, 100)
    val p2 = attemptedAccuracyPercent.coerceIn(0, 100)
    val p3 = bestTopicAccuracyPercent.coerceIn(0, 100)

    GlowingGradientCard(
        cornerRadius = 22.dp,
        borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple),
        fillColors = listOf(Color(0xFF0E1D42), Color(0xFF080F25)),
        glowAlpha = 0.22f,
        borderWidth = 1.3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("performance_overview_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = AppIcons.BarChart,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoSizeText(
                        text = "Performance Overview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onViewDetailsClick)
                        .padding(horizontal = 6.dp)
                        .testTag("performance_view_details_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AutoSizeText(
                            text = "View Details",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = PulseCyan,
                            minFontSize = 9.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "View Question Boxes",
                            tint = PulseCyan,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .drawWithCache {
                        val leftPad = 38.dp.toPx()
                        val rightPad = 18.dp.toPx()
                        val topPad = 32.dp.toPx()
                        val bottomPad = 24.dp.toPx()
                        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                        val baselineY = topPad + chartH

                        fun yFor(pct: Int): Float = topPad + chartH * (1f - pct.coerceIn(0, 100) / 100f)

                        val pt1 = Offset(leftPad + chartW * 0.14f, yFor(p1))
                        val pt2 = Offset(leftPad + chartW * 0.50f, yFor(p2))
                        val pt3 = Offset(leftPad + chartW * 0.86f, yFor(p3))

                        val linePath = Path().apply {
                            moveTo(leftPad, pt1.y)
                            cubicTo(
                                leftPad + (pt1.x - leftPad) * 0.5f, pt1.y,
                                leftPad + (pt1.x - leftPad) * 0.5f, pt1.y,
                                pt1.x, pt1.y
                            )
                            val dx12 = (pt2.x - pt1.x) * 0.45f
                            cubicTo(pt1.x + dx12, pt1.y, pt2.x - dx12, pt2.y, pt2.x, pt2.y)
                            val dx23 = (pt3.x - pt2.x) * 0.45f
                            cubicTo(pt2.x + dx23, pt2.y, pt3.x - dx23, pt3.y, pt3.x, pt3.y)
                            lineTo(leftPad + chartW, pt3.y)
                        }

                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(leftPad + chartW, baselineY)
                            lineTo(leftPad, baselineY)
                            close()
                        }

                        val curveBrush = Brush.horizontalGradient(
                            colors = listOf(PulseCyan, Color(0xFF4AC6FF), VividPurple)
                        )
                        val fillBrush = Brush.verticalGradient(
                            colors = listOf(
                                PulseCyan.copy(alpha = 0.28f),
                                VividPurple.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            startY = topPad,
                            endY = baselineY
                        )
                        val glowStroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                        val mainStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        val gridColor = Color(0xFF283D74).copy(alpha = 0.65f)

                        val lbl100 = textMeasurer.measure("100%", axisStyle)
                        val lbl50 = textMeasurer.measure("50%", axisStyle)
                        val lbl0 = textMeasurer.measure("0%", axisStyle)
                        val x1Lbl = textMeasurer.measure("This Test", axisStyle)
                        val x2Lbl = textMeasurer.measure("Attempted", axisStyle)
                        val x3Lbl = textMeasurer.measure("Best Topic", axisStyle)
                        val v1Lbl = textMeasurer.measure("$p1%", pillTextStyle)
                        val v2Lbl = textMeasurer.measure("$p2%", valueStyle)
                        val v3Lbl = textMeasurer.measure("$p3%", valueStyle)

                        onDrawBehind {
                            // Vertical and bottom axis hairlines
                            drawLine(
                                color = gridColor,
                                start = Offset(leftPad, topPad - 8.dp.toPx()),
                                end = Offset(leftPad, baselineY),
                                strokeWidth = 1.dp.toPx()
                            )
                            drawLine(
                                color = gridColor,
                                start = Offset(leftPad, baselineY),
                                end = Offset(leftPad + chartW, baselineY),
                                strokeWidth = 1.dp.toPx()
                            )

                            listOf(
                                100 to lbl100,
                                50 to lbl50,
                                0 to lbl0
                            ).forEach { (pct, measured) ->
                                val y = yFor(pct)
                                if (pct > 0) {
                                    drawLine(
                                        color = gridColor.copy(alpha = 0.55f),
                                        start = Offset(leftPad, y),
                                        end = Offset(leftPad + chartW, y),
                                        strokeWidth = 0.8.dp.toPx()
                                    )
                                }
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(
                                        (leftPad - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f),
                                        y - measured.size.height / 2f
                                    )
                                )
                            }

                            drawPath(path = fillPath, brush = fillBrush)
                            drawPath(
                                path = linePath,
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        PulseCyan.copy(alpha = 0.25f),
                                        VividPurple.copy(alpha = 0.25f)
                                    )
                                ),
                                style = glowStroke
                            )
                            drawPath(path = linePath, brush = curveBrush, style = mainStroke)

                            // Vertical drop hairlines under points
                            listOf(pt1 to PulseCyan, pt2 to Color(0xFF9AC8FF), pt3 to VividPurple).forEach { (pt, col) ->
                                drawLine(
                                    color = col.copy(alpha = 0.35f),
                                    start = pt,
                                    end = Offset(pt.x, baselineY),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }

                            // Node 1 floating glowing pill
                            val pillW = v1Lbl.size.width + 16.dp.toPx()
                            val pillH = v1Lbl.size.height + 6.dp.toPx()
                            val pillTop = (pt1.y - pillH - 12.dp.toPx()).coerceAtLeast(2.dp.toPx())
                            val pillLeft = (pt1.x - pillW / 2f).coerceAtLeast(leftPad)
                            drawRoundRect(
                                color = Color(0xFF0A2444),
                                topLeft = Offset(pillLeft, pillTop),
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                            )
                            drawRoundRect(
                                color = PulseCyan,
                                topLeft = Offset(pillLeft, pillTop),
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                                style = Stroke(width = 1.25.dp.toPx())
                            )
                            drawText(
                                textLayoutResult = v1Lbl,
                                topLeft = Offset(
                                    pillLeft + (pillW - v1Lbl.size.width) / 2f,
                                    pillTop + (pillH - v1Lbl.size.height) / 2f
                                )
                            )

                            // Node 2 & 3 labels
                            drawText(
                                textLayoutResult = v2Lbl,
                                topLeft = Offset(
                                    pt2.x - v2Lbl.size.width / 2f,
                                    (pt2.y - v2Lbl.size.height - 9.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                )
                            )
                            drawText(
                                textLayoutResult = v3Lbl,
                                topLeft = Offset(
                                    (pt3.x - v3Lbl.size.width / 2f).coerceAtMost(size.width - v3Lbl.size.width - 2.dp.toPx()),
                                    (pt3.y - v3Lbl.size.height - 9.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                )
                            )

                            // Glowing dots
                            listOf(pt1 to PulseCyan, pt2 to Color(0xFF9AC8FF), pt3 to VividPurple).forEach { (pt, col) ->
                                drawCircle(color = col.copy(alpha = 0.28f), radius = 10.dp.toPx(), center = pt)
                                drawCircle(color = col, radius = 5.5.dp.toPx(), center = pt)
                                drawCircle(color = Color.White, radius = 2.dp.toPx(), center = pt)
                            }

                            // X-axis captions
                            listOf(pt1.x to x1Lbl, pt2.x to x2Lbl, pt3.x to x3Lbl).forEach { (cx, lbl) ->
                                drawText(
                                    textLayoutResult = lbl,
                                    topLeft = Offset(
                                        (cx - lbl.size.width / 2f).coerceIn(leftPad, size.width - lbl.size.width - 2.dp.toPx()),
                                        baselineY + 6.dp.toPx()
                                    )
                                )
                            }
                        }
                    }
            )
        }
    }
}

@Composable
fun TopicWiseAnalysisCard(
    topics: List<TopicStatRow>,
    modifier: Modifier = Modifier
) {
    GlowingGradientCard(
        cornerRadius = 22.dp,
        borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple),
        fillColors = listOf(Color(0xFF0E1E46), Color(0xFF081028)),
        glowAlpha = 0.22f,
        borderWidth = 1.3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("topic_wise_analysis_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = AppIcons.MenuBook,
                    contentDescription = null,
                    tint = PulseCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = "Topic-wise Analysis",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    minFontSize = 11.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = true
                )
            }

            topics.forEachIndexed { index, row ->
                val gradientColors = when (index % 3) {
                    0 -> listOf(PulseCyan, Color(0xFF28B5FF))
                    1 -> listOf(Color(0xFF33B9FF), NeonBlue)
                    else -> listOf(VividPurple, Color(0xFF8368FF))
                }
                TopicProgressRowItem(row = row, barColors = gradientColors)
            }
        }
    }
}

@Composable
private fun TopicProgressRowItem(
    row: TopicStatRow,
    barColors: List<Color>
) {
    val barBrush = remember(barColors) { Brush.horizontalGradient(barColors) }
    val pillBorderBrush = remember {
        Brush.horizontalGradient(listOf(NeonBlue, VividPurple))
    }
    val fraction = (row.accuracyPercent.coerceIn(0, 100) / 100f).coerceAtLeast(0.05f)
    val countAnnotated = remember(row.correctCount, row.totalCount) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = CorrectGreen, fontWeight = FontWeight.Bold)) {
                append("${row.correctCount}")
            }
            withStyle(SpanStyle(color = TextSecondary)) {
                append(" / ${row.totalCount}")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            AutoSizeText(
                text = row.topic,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                minFontSize = 10.sp,
                preferredMaxLines = 2,
                allowWrapFallback = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            AutoSizeText(
                text = countAnnotated,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.5.sp,
                minFontSize = 9.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF151C4C), RoundedCornerShape(999.dp))
                    .border(1.dp, pillBorderBrush, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${row.accuracyPercent}%",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .drawWithCache {
                    val radiusPx = size.height / 2f
                    val corner = CornerRadius(radiusPx, radiusPx)
                    val fillWidth = (size.width * fraction).coerceAtLeast(radiusPx * 2f)
                    onDrawBehind {
                        drawRoundRect(
                            color = Color(0xFF182851),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            brush = barBrush,
                            size = Size(fillWidth.coerceAtMost(size.width), size.height),
                            cornerRadius = corner
                        )
                    }
                }
        )
    }
}

@Composable
fun KeyInsightsCard(
    report: TestReportEntity,
    weakestTopic: TopicStatRow?,
    attemptedAccuracyPercent: Int,
    modifier: Modifier = Modifier
) {
    val attempted = report.correctCount + report.wrongCount
    val summaryClean = remember(report.summaryInsight) {
        report.summaryInsight
            .lineSequence()
            .map { it.trim().trimStart('#', '*', '-', '•').trim() }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
    }

    GlowingGradientCard(
        cornerRadius = 22.dp,
        borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple),
        fillColors = listOf(Color(0xFF0E1D44), Color(0xFF081028)),
        glowAlpha = 0.22f,
        borderWidth = 1.3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("key_insights_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = AppIcons.AutoAwesome,
                    contentDescription = null,
                    tint = WeakAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = "Key Insights",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    minFontSize = 11.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = true
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MidnightElevated.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MidnightBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (weakestTopic != null) {
                        InsightBulletRow(
                            icon = AppIcons.WarningAmber,
                            tint = if (weakestTopic.accuracyPercent < 50) WrongRed else WeakAmber,
                            text = "${weakestTopic.topic} is your lowest-accuracy topic (${weakestTopic.accuracyPercent}%, ${weakestTopic.correctCount}/${weakestTopic.totalCount} Qs). Focus on concepts & targeted practice."
                        )
                    }
                    InsightBulletRow(
                        icon = AppIcons.BarChart,
                        tint = PulseCyan,
                        text = if (attempted > 0) {
                            "Attempted $attempted of ${report.totalQuestions} questions with $attemptedAccuracyPercent% accuracy (${report.skippedCount} skipped)."
                        } else {
                            "No questions marked as attempted yet — tap a question box above to mark & inspect performance."
                        }
                    )
                    if (summaryClean.isNotBlank()) {
                        InsightBulletRow(
                            icon = AppIcons.Bolt,
                            tint = VividPurple,
                            text = summaryClean
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightBulletRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    text: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        AutoSizeText(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 12.5.sp,
            color = TextPrimary,
            minFontSize = 9.5.sp,
            preferredMaxLines = 4,
            allowWrapFallback = true,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun RecommendedActionsSection(
    weakestTopicLabel: String,
    wrongCount: Int,
    onReviseWeakTopics: () -> Unit,
    onAskAiTutor: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = AppIcons.Bolt,
                contentDescription = null,
                tint = PulseCyan,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            AutoSizeText(
                text = "Recommended Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                minFontSize = 11.sp,
                preferredMaxLines = 1,
                allowWrapFallback = true
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            GlowingGradientCard(
                cornerRadius = 18.dp,
                borderColors = listOf(PulseCyan, NeonBlue),
                fillColors = listOf(Color(0xFF0E2954), Color(0xFF091532)),
                glowAlpha = 0.24f,
                borderWidth = 1.3.dp,
                onClick = onReviseWeakTopics,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 64.dp)
                    .testTag("revise_weak_topics_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoSizeText(
                            text = "Revise Weak Topics",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            minFontSize = 9.5.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true
                        )
                        AutoSizeText(
                            text = weakestTopicLabel.ifBlank { "$wrongCount wrong Qs" },
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            color = TextSecondary,
                            minFontSize = 8.5.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true
                        )
                    }
                }
            }

            GlowingGradientCard(
                cornerRadius = 18.dp,
                borderColors = listOf(NeonBlue, VividPurple),
                fillColors = listOf(Color(0xFF122354), Color(0xFF0C1438)),
                glowAlpha = 0.24f,
                borderWidth = 1.3.dp,
                onClick = onAskAiTutor,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 64.dp)
                    .testTag("ask_ai_about_report_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.AutoAwesome,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoSizeText(
                            text = "Ask AI Tutor",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            minFontSize = 9.5.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true
                        )
                        AutoSizeText(
                            text = "Improve Accuracy",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            color = TextSecondary,
                            minFontSize = 8.5.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true
                        )
                    }
                }
            }
        }
    }
}
