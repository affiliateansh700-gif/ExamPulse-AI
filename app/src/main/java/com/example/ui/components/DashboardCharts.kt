package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import com.example.ui.icons.AppIcons
import com.example.ui.icons.BarChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.data.local.effectiveTestDateMillis
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.SkippedSlate
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WrongRed

private val CHART_LABEL_STYLE = TextStyle(
    color = Color(0xFFF8FAFC),
    fontSize = 11.sp,
    fontFamily = JetBrainsMonoFamily,
    fontWeight = FontWeight.SemiBold
)

private val CHART_X_AXIS_STYLE = TextStyle(
    color = Color(0xFF93A8D1),
    fontSize = 9.5.sp,
    fontFamily = JetBrainsMonoFamily
)

private val DASHED_GRID_EFFECT = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
private val CHART_GRID_COLOR = Color(0xFF1F3160).copy(alpha = 0.55f)
private val DOT_COLOR_PRACTICE = Color(0xFF66BB6A)
private val DOT_COLOR_MAINS = Color(0xFF29B6F6)
private val DOT_COLOR_ADVANCED = Color(0xFFFF8A65)
private val DOT_COLOR_AITS = Color(0xFFC06CFF)

@Composable
fun ScoreDistributionDonutChart(
    correctCount: Int,
    wrongCount: Int,
    skippedCount: Int,
    modifier: Modifier = Modifier
) {
    val total = (correctCount + wrongCount + skippedCount).coerceAtLeast(1)
    val correctRatio = correctCount.toFloat() / total
    val wrongRatio = wrongCount.toFloat() / total
    val skippedRatio = skippedCount.toFloat() / total

    val animCorrect = correctRatio * 360f
    val animWrong = wrongRatio * 360f
    val animSkipped = skippedRatio * 360f

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Score Distribution Chart",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.size(112.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Spacer(
                        modifier = Modifier
                            .size(104.dp)
                            .drawWithCache {
                                val strokePx = 14.dp.toPx()
                                val inset = strokePx / 2f
                                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                                val topLeft = Offset(inset, inset)
                                val trackStroke = Stroke(width = strokePx)
                                val arcStroke = Stroke(width = strokePx, cap = StrokeCap.Butt)

                                val correctStart = -90f
                                val wrongStart = correctStart + if (animCorrect > 0.5f) animCorrect else 0f
                                val skippedStart = wrongStart + if (animWrong > 0.5f) animWrong else 0f

                                onDrawBehind {
                                    drawArc(
                                        color = MidnightElevated,
                                        startAngle = 0f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = trackStroke
                                    )
                                    if (animCorrect > 0.5f) {
                                        drawArc(
                                            color = CorrectGreen,
                                            startAngle = correctStart,
                                            sweepAngle = animCorrect,
                                            useCenter = false,
                                            topLeft = topLeft,
                                            size = arcSize,
                                            style = arcStroke
                                        )
                                    }
                                    if (animWrong > 0.5f) {
                                        drawArc(
                                            color = WrongRed,
                                            startAngle = wrongStart,
                                            sweepAngle = animWrong,
                                            useCenter = false,
                                            topLeft = topLeft,
                                            size = arcSize,
                                            style = arcStroke
                                        )
                                    }
                                    if (animSkipped > 0.5f) {
                                        drawArc(
                                            color = SkippedSlate,
                                            startAngle = skippedStart,
                                            sweepAngle = animSkipped,
                                            useCenter = false,
                                            topLeft = topLeft,
                                            size = arcSize,
                                            style = arcStroke
                                        )
                                    }
                                }
                            }
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${(correctRatio * 100).toInt()}%",
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Accuracy",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.width(18.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DonutLegendRow("Correct", correctCount, (correctRatio * 100).toInt(), CorrectGreen)
                    DonutLegendRow("Wrong", wrongCount, (wrongRatio * 100).toInt(), WrongRed)
                    DonutLegendRow("Skipped", skippedCount, (skippedRatio * 100).toInt(), SkippedSlate)
                }
            }
        }
    }
}

@Composable
private fun DonutLegendRow(label: String, count: Int, percent: Int, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
        Text(
            text = "$count ($percent%)",
            fontFamily = JetBrainsMonoFamily,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
fun TopicWeaknessBarChart(
    weakTopics: List<WeakTopicItem>,
    modifier: Modifier = Modifier
) {
    if (weakTopics.isEmpty()) return

    val topTopics = remember(weakTopics) { weakTopics.take(8) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Topic Accuracy Chart",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Weakest → Strongest",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            topTopics.forEach { topic ->
                val barColor = when (topic.severity) {
                    "CRITICAL" -> WrongRed
                    "NEEDS_WORK" -> WeakAmber
                    "MODERATE" -> PulseCyan
                    else -> CorrectGreen
                }
                val fraction = (topic.accuracyPercent.coerceIn(0, 100) / 100f).coerceAtLeast(0.04f)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AutoSizeText(
                            text = topic.topic,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            minFontSize = 9.5.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${topic.accuracyPercent}% (${topic.correctCount}/${topic.totalQuestions})",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = barColor
                        )
                    }
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .drawWithCache {
                                val radiusPx = 6.dp.toPx()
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
            }
        }
    }
}

@Composable
fun DifficultyBreakdownChart(
    questions: List<QuestionAnalysisEntity>,
    modifier: Modifier = Modifier
) {
    if (questions.isEmpty()) return

    val tiers = remember(questions) {
        var easyTotal = 0; var easyCorrect = 0
        var medTotal = 0; var medCorrect = 0
        var hardTotal = 0; var hardCorrect = 0
        for (q in questions) {
            when {
                q.difficulty.equals("Easy", ignoreCase = true) -> {
                    easyTotal++
                    if (q.markStatus == MarkStatus.CORRECT) easyCorrect++
                }
                q.difficulty.equals("Medium", ignoreCase = true) -> {
                    medTotal++
                    if (q.markStatus == MarkStatus.CORRECT) medCorrect++
                }
                q.difficulty.equals("Hard", ignoreCase = true) -> {
                    hardTotal++
                    if (q.markStatus == MarkStatus.CORRECT) hardCorrect++
                }
            }
        }
        buildList(3) {
            if (easyTotal > 0) add(Triple("Easy", easyCorrect to easyTotal, (easyCorrect * 100) / easyTotal))
            if (medTotal > 0) add(Triple("Medium", medCorrect to medTotal, (medCorrect * 100) / medTotal))
            if (hardTotal > 0) add(Triple("Hard", hardCorrect to hardTotal, (hardCorrect * 100) / hardTotal))
        }
    }

    if (tiers.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Difficulty Breakdown",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                tiers.forEach { (tier, counts, acc) ->
                    val color = when {
                        acc >= 75 -> CorrectGreen
                        acc >= 45 -> WeakAmber
                        else -> WrongRed
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevated,
                        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AutoSizeText(
                                text = tier,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                minFontSize = 8.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                            AutoSizeText(
                                text = "$acc%",
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                color = color,
                                minFontSize = 11.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                            AutoSizeText(
                                text = "${counts.first}/${counts.second}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                minFontSize = 8.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }
                }
            }
        }
    }
}

enum class ScoreTrendDotKind {
    PRACTICE,
    MAINS,
    ADVANCED,
    AITS_MAINS,
    AITS_ADVANCED,
    DEFAULT
}

data class ScoreTrendPoint(
    val report: TestReportEntity,
    val effectiveDateMillis: Long,
    val axisDateLabel: String,
    val scorePercentText: String,
    val dotKind: ScoreTrendDotKind = ScoreTrendDotKind.DEFAULT
)

data class OverallScoreTrendData(
    val points: List<ScoreTrendPoint> = emptyList(),
    val rangeLabel: String = "",
    val avgPercent: Int = 0
) {
    companion object {
        fun fromReports(reports: List<TestReportEntity>): OverallScoreTrendData {
            if (reports.isEmpty()) return OverallScoreTrendData()
            val dated = reports
                .map { it to it.effectiveTestDateMillis() }
                .sortedWith(compareBy<Pair<TestReportEntity, Long>> { it.second }.thenBy { it.first.createdAt })

            val includeYearInAxis = if (dated.size < 2) {
                false
            } else {
                val firstYear = TestDateParser.yearOf(dated.first().second)
                dated.any { TestDateParser.yearOf(it.second) != firstYear }
            }

            var sumPercent = 0.0
            val points = ArrayList<ScoreTrendPoint>(dated.size)
            for ((report, millis) in dated) {
                sumPercent += report.accuracyPercent
                val titleLower = report.title.lowercase()
                val isAits = titleLower.contains("aits")
                val isPractice = titleLower.contains("practice")
                val isAdvanced = titleLower.contains("advance") || titleLower.contains("adv")
                val isMains = titleLower.contains("main")
                val dotKind = when {
                    isAits && isAdvanced -> ScoreTrendDotKind.AITS_ADVANCED
                    isAits -> ScoreTrendDotKind.AITS_MAINS
                    isPractice -> ScoreTrendDotKind.PRACTICE
                    isAdvanced -> ScoreTrendDotKind.ADVANCED
                    isMains -> ScoreTrendDotKind.MAINS
                    else -> ScoreTrendDotKind.DEFAULT
                }
                points.add(
                    ScoreTrendPoint(
                        report = report,
                        effectiveDateMillis = millis,
                        axisDateLabel = TestDateParser.formatGraphAxisDate(millis, includeYearInAxis),
                        scorePercentText = "${report.accuracyPercent.toInt()}%",
                        dotKind = dotKind
                    )
                )
            }

            val rangeLabel = when (points.size) {
                0 -> ""
                1 -> TestDateParser.formatMediumDate(points.first().effectiveDateMillis)
                else -> "${points.first().axisDateLabel} – ${points.last().axisDateLabel}"
            }

            return OverallScoreTrendData(
                points = points,
                rangeLabel = rangeLabel,
                avgPercent = (sumPercent / points.size).toInt()
            )
        }
    }
}

@Composable
fun OverallScoreLineChart(
    reports: List<TestReportEntity>,
    modifier: Modifier = Modifier
) {
    val trendData = remember(reports) { OverallScoreTrendData.fromReports(reports) }
    OverallScoreLineChart(trendData = trendData, modifier = modifier)
}

@Composable
fun OverallScoreLineChart(
    trendData: OverallScoreTrendData,
    modifier: Modifier = Modifier
) {
    val trendPoints = trendData.points
    val latest = trendPoints.lastOrNull()?.report
    val textMeasurer = rememberTextMeasurer()
    var showInfoDialog by remember { mutableStateOf(false) }

    val measuredAxisLabels = remember(trendPoints, textMeasurer) {
        val count = trendPoints.size
        val step = (count / 6).coerceAtLeast(1)
        val lastIdx = trendPoints.lastIndex
        trendPoints.mapIndexed { idx, pt ->
            val shouldMeasure = count <= 8 || idx == 0 || idx == lastIdx || idx % step == 0
            if (shouldMeasure) textMeasurer.measure(pt.axisDateLabel, style = CHART_X_AXIS_STYLE) else null
        }
    }
    val measuredScoreLabels = remember(trendPoints, textMeasurer) {
        val lastIdx = trendPoints.lastIndex
        val count = trendPoints.size
        val step = (count / 6).coerceAtLeast(1)
        trendPoints.mapIndexed { idx, pt ->
            val shouldDraw = count <= 6 || idx == 0 || idx == lastIdx || idx % step == 0
            if (shouldDraw) textMeasurer.measure(pt.scorePercentText, style = CHART_LABEL_STYLE) else null
        }
    }
    val lineBrush = remember {
        Brush.horizontalGradient(
            listOf(
                PulseCyan,
                Color(0xFF249CFF),
                Color(0xFF7B61FF),
                Color(0xFFC06CFF)
            )
        )
    }
    val fillBrushColors = remember {
        listOf(
            PulseCyan.copy(alpha = 0.26f),
            Color(0xFF2563EB).copy(alpha = 0.14f),
            Color.Transparent
        )
    }

    GlowingGradientCard(
        cornerRadius = 24.dp,
        borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, PulseCyan.copy(alpha = 0.75f)),
        fillColors = listOf(Color(0xFF0E1D43), Color(0xFF081026)),
        glowAlpha = 0.22f,
        borderWidth = 1.3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.BarChart,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoSizeText(
                        text = "Overall Score Trend",
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    IconButton(
                        onClick = { showInfoDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chart_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Color Legend Info",
                            tint = PulseCyan.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (latest != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF08253F),
                        border = BorderStroke(1.2.dp, PulseCyan.copy(alpha = 0.85f))
                    ) {
                        AutoSizeText(
                            text = "${latest.correctCount}/${latest.totalQuestions} (${latest.accuracyPercent.toInt()}%)",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PulseCyan,
                            minFontSize = 9.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (trendPoints.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF09132C)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Your date-ordered line graph will appear here",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Transparent)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(158.dp)
                            .drawWithCache {
                                val topPad = 24.dp.toPx()
                                val bottomPad = 24.dp.toPx()
                                val leftPad = 14.dp.toPx()
                                val rightPad = 14.dp.toPx()
                                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                                val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                                val gridStrokePx = 0.9.dp.toPx()
                                val lineStroke = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                                val singleLineStrokePx = 2.dp.toPx()
                                val singleLineColor = PulseCyan.copy(alpha = 0.55f)

                                val gridY0 = topPad + plotH
                                val gridY1 = topPad + plotH * 0.5f
                                val gridY2 = topPad
                                val gridEndX = size.width - rightPad

                                val count = trendPoints.size
                                val points = ArrayList<Offset>(count)
                                for (idx in 0 until count) {
                                    val x = if (count == 1) {
                                        leftPad + plotW / 2f
                                    } else {
                                        leftPad + (idx.toFloat() / (count - 1)) * plotW
                                    }
                                    val pct = trendPoints[idx].report.accuracyPercent.toFloat().coerceIn(0f, 100f) / 100f
                                    val y = topPad + plotH * (1f - pct)
                                    points.add(Offset(x, y))
                                }

                                val verticalGridXs = if (count >= 2) {
                                    List(4) { i -> leftPad + (plotW * (i + 1) / 5f) }
                                } else emptyList()

                                val linePath = Path()
                                val fillPath = Path()
                                val fillBrush = if (points.size >= 2) {
                                    linePath.moveTo(points[0].x, points[0].y)
                                    for (i in 1 until points.size) {
                                        linePath.lineTo(points[i].x, points[i].y)
                                    }
                                    fillPath.addPath(linePath)
                                    fillPath.lineTo(points.last().x, topPad + plotH)
                                    fillPath.lineTo(points.first().x, topPad + plotH)
                                    fillPath.close()
                                    Brush.verticalGradient(
                                        colors = fillBrushColors,
                                        startY = topPad,
                                        endY = topPad + plotH
                                    )
                                } else null

                                val radius = 5.2.dp.toPx()
                                val diameter = radius * 2f
                                val dotArcSize = Size(diameter, diameter)
                                val glowRadius = radius + 4.dp.toPx()
                                val borderRadius = radius + 1.dp.toPx()
                                val scoreGapPx = 7.dp.toPx()
                                val minAxisGapPx = 6.dp.toPx()
                                val axisY = topPad + plotH + 6.dp.toPx()

                                val dotArcTopLefts = points.map { pt -> Offset(pt.x - radius, pt.y - radius) }
                                val dotGlowColors = points.indices.map { idx ->
                                    val t = if (count <= 1) 0f else idx.toFloat() / (count - 1)
                                    val base = lerp(PulseCyan, Color(0xFFC06CFF), t)
                                    base.copy(alpha = 0.28f)
                                }
                                val defaultDotColors = points.indices.map { idx ->
                                    val t = if (count <= 1) 0f else idx.toFloat() / (count - 1)
                                    lerp(PulseCyan, Color(0xFFC06CFF), t)
                                }
                                val scoreOffsets = points.mapIndexed { idx, pt ->
                                    val m = measuredScoreLabels[idx] ?: return@mapIndexed null
                                    val tx = (pt.x - m.size.width / 2f)
                                        .coerceIn(0f, (size.width - m.size.width).coerceAtLeast(0f))
                                    val ty = (pt.y - m.size.height - scoreGapPx).coerceAtLeast(0f)
                                    Offset(tx, ty)
                                }

                                var lastAxisTopLeft: Offset? = null
                                var reservedLastLeft = Float.MAX_VALUE
                                if (points.size > 1) {
                                    val lastIdx = points.lastIndex
                                    val lastMeasured = measuredAxisLabels[lastIdx]
                                    if (lastMeasured != null) {
                                        val lastX = (points[lastIdx].x - lastMeasured.size.width / 2f)
                                            .coerceIn(0f, (size.width - lastMeasured.size.width).coerceAtLeast(0f))
                                        reservedLastLeft = lastX - minAxisGapPx
                                        lastAxisTopLeft = Offset(lastX, axisY)
                                    }
                                }

                                var lastAxisRight = -Float.MAX_VALUE
                                val axisOffsets = points.mapIndexed { idx, pt ->
                                    val isLatest = idx == points.lastIndex
                                    if (isLatest && points.size > 1) return@mapIndexed null
                                    val xMeasured = measuredAxisLabels[idx] ?: return@mapIndexed null
                                    val xx = (pt.x - xMeasured.size.width / 2f)
                                        .coerceIn(0f, (size.width - xMeasured.size.width).coerceAtLeast(0f))
                                    val fitsStart = idx == 0 || xx >= lastAxisRight + minAxisGapPx
                                    val fitsEnd = points.size == 1 || (xx + xMeasured.size.width) <= reservedLastLeft
                                    if (fitsStart && fitsEnd) {
                                        lastAxisRight = xx + xMeasured.size.width
                                        Offset(xx, axisY)
                                    } else null
                                }

                                onDrawBehind {
                                    verticalGridXs.forEach { gx ->
                                        drawLine(
                                            color = CHART_GRID_COLOR.copy(alpha = 0.35f),
                                            start = Offset(gx, gridY2),
                                            end = Offset(gx, gridY0),
                                            strokeWidth = gridStrokePx
                                        )
                                    }
                                    drawLine(CHART_GRID_COLOR, Offset(leftPad, gridY0), Offset(gridEndX, gridY0), strokeWidth = gridStrokePx, pathEffect = DASHED_GRID_EFFECT)
                                    drawLine(CHART_GRID_COLOR, Offset(leftPad, gridY1), Offset(gridEndX, gridY1), strokeWidth = gridStrokePx)
                                    drawLine(CHART_GRID_COLOR, Offset(leftPad, gridY2), Offset(gridEndX, gridY2), strokeWidth = gridStrokePx)

                                    if (fillBrush != null) {
                                        drawPath(path = fillPath, brush = fillBrush)
                                        drawPath(path = linePath, brush = lineBrush, style = lineStroke)
                                    } else if (points.isNotEmpty()) {
                                        val single = points[0]
                                        drawLine(
                                            color = singleLineColor,
                                            start = Offset(leftPad, single.y),
                                            end = Offset(gridEndX, single.y),
                                            strokeWidth = singleLineStrokePx,
                                            pathEffect = DASHED_GRID_EFFECT
                                        )
                                    }

                                    if (lastAxisTopLeft != null) {
                                        val lastMeasured = measuredAxisLabels[points.lastIndex]
                                        if (lastMeasured != null) {
                                            drawText(lastMeasured, topLeft = lastAxisTopLeft)
                                        }
                                    }

                                    for (idx in points.indices) {
                                        val pt = points[idx]
                                        val dotKind = trendPoints[idx].dotKind
                                        val arcTopLeft = dotArcTopLefts[idx]

                                        drawCircle(color = dotGlowColors[idx], radius = glowRadius, center = pt)
                                        drawCircle(color = Color(0xFF0A142E), radius = borderRadius, center = pt)

                                        when (dotKind) {
                                            ScoreTrendDotKind.AITS_ADVANCED,
                                            ScoreTrendDotKind.AITS_MAINS -> {
                                                val halfColor1 = if (dotKind == ScoreTrendDotKind.AITS_ADVANCED) {
                                                    DOT_COLOR_ADVANCED
                                                } else {
                                                    DOT_COLOR_MAINS
                                                }
                                                drawArc(
                                                    color = halfColor1,
                                                    startAngle = 90f,
                                                    sweepAngle = 180f,
                                                    useCenter = true,
                                                    topLeft = arcTopLeft,
                                                    size = dotArcSize
                                                )
                                                drawArc(
                                                    color = DOT_COLOR_AITS,
                                                    startAngle = 270f,
                                                    sweepAngle = 180f,
                                                    useCenter = true,
                                                    topLeft = arcTopLeft,
                                                    size = dotArcSize
                                                )
                                            }
                                            ScoreTrendDotKind.PRACTICE -> {
                                                drawCircle(color = DOT_COLOR_PRACTICE, radius = radius, center = pt)
                                            }
                                            ScoreTrendDotKind.ADVANCED -> {
                                                drawCircle(color = DOT_COLOR_ADVANCED, radius = radius, center = pt)
                                            }
                                            ScoreTrendDotKind.MAINS -> {
                                                drawCircle(color = DOT_COLOR_MAINS, radius = radius, center = pt)
                                            }
                                            ScoreTrendDotKind.DEFAULT -> {
                                                drawCircle(color = defaultDotColors[idx], radius = radius, center = pt)
                                            }
                                        }

                                        val scoreOffset = scoreOffsets[idx]
                                        val measuredScore = measuredScoreLabels[idx]
                                        if (scoreOffset != null && measuredScore != null) {
                                            drawText(measuredScore, topLeft = scoreOffset)
                                        }

                                        val axisOffset = axisOffsets[idx]
                                        val xMeasured = measuredAxisLabels[idx]
                                        if (axisOffset != null && xMeasured != null) {
                                            drawText(xMeasured, topLeft = axisOffset)
                                        }
                                    }
                                }
                            }
                    )
                }
            }
        }
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            containerColor = MidnightCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Graph Color Coding Legend") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tests are categorized by their title keywords into distinct colors:")
                    LegendItemRow(color = Color(0xFF66BB6A), label = "Practice Test (Green)")
                    LegendItemRow(color = Color(0xFF29B6F6), label = "Mains Test (Blue)")
                    LegendItemRow(color = Color(0xFFFF8A65), label = "Advanced Test (Orange)")
                    LegendItemRow(color = Color(0xFFAB47BC), label = "AITS Test (Half Purple + Half Mains/Advanced)")
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text("Got It", color = PulseCyan)
                }
            }
        )
    }
}

@Composable
private fun LegendItemRow(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )
    }
}
