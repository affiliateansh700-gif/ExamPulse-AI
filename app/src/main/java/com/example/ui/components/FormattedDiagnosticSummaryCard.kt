package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.ui.icons.AppIcons
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.Bolt
import com.example.ui.icons.Calculate
import com.example.ui.icons.CalendarMonth
import com.example.ui.icons.ExpandLess
import com.example.ui.icons.ExpandMore
import com.example.ui.icons.MenuBookFilled
import com.example.ui.icons.Science
import com.example.ui.icons.WarningAmber
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.SkippedContainer
import com.example.ui.theme.SkippedSlate
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WeakAmberContainer
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedContainer

data class ParsedDiagnosticOverview(
    val scoreLine: String? = null,
    val scoreCorrect: Int? = null,
    val scoreTotal: Int? = null,
    val accuracyPercent: Double? = null,
    val wrongCount: Int? = null,
    val skippedCount: Int? = null,
    val priorityWeakTopics: List<String> = emptyList(),
    val paperContext: String? = null,
    val subjectBreakdowns: List<SubjectDiagnosticSection> = emptyList(),
    val additionalInsight: String? = null
)

data class SubjectDiagnosticSection(
    val subject: String,
    val icon: ImageVector,
    val accentColor: Color,
    val containerColor: Color,
    val summary: String,
    val keyConcepts: List<String> = emptyList()
)

object DiagnosticSummaryParser {

    private val SCORE_REGEX = Regex(
        """Scored\s+(\d+)\s*/\s*(\d+)\s*\(([\d.]+)%\s*accuracy\)\s*with\s+(\d+)\s*wrong\s*and\s+(\d+)\s*skipped""",
        RegexOption.IGNORE_CASE
    )
    private val WEAK_TOPICS_REGEX = Regex("""Priority weak topics:\s*([^.]+)\.""", RegexOption.IGNORE_CASE)
    private val COMMA_AND_SPLIT_REGEX = Regex(""",\s*|\band\b""")
    private val PAPER_CONTEXT_REGEX = Regex("""(The paper is a [^.]+\.)""", RegexOption.IGNORE_CASE)
    private val SENTENCE_SPLIT_REGEX = Regex("""(?<=\.)\s+""")
    private val SUBJECT_VERB_REGEX = Regex(
        """^(Physics|Chemistry|Mathematics|Maths|Biology)\s+(focuses on|covers)\s+""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawText: String): ParsedDiagnosticOverview {
        val clean = rawText.trim()
        if (clean.isBlank()) return ParsedDiagnosticOverview()

        var scoreLine: String? = null
        var scoreCorrect: Int? = null
        var scoreTotal: Int? = null
        var accuracyPercent: Double? = null
        var wrongCount: Int? = null
        var skippedCount: Int? = null

        // Pattern 1: Scored 57/75 (76.0% accuracy) with 16 wrong and 2 skipped.
        val scoreMatch = SCORE_REGEX.find(clean)
        if (scoreMatch != null) {
            scoreLine = scoreMatch.value
            scoreCorrect = scoreMatch.groupValues[1].toIntOrNull()
            scoreTotal = scoreMatch.groupValues[2].toIntOrNull()
            accuracyPercent = scoreMatch.groupValues[3].toDoubleOrNull()
            wrongCount = scoreMatch.groupValues[4].toIntOrNull()
            skippedCount = scoreMatch.groupValues[5].toIntOrNull()
        }

        // Pattern 2: Priority weak topics: A, B, C.
        val weakTopics = mutableListOf<String>()
        val weakMatch = WEAK_TOPICS_REGEX.find(clean)
        if (weakMatch != null) {
            val rawList = weakMatch.groupValues[1]
            rawList.split(COMMA_AND_SPLIT_REGEX)
                .map { it.trim() }
                .filter { it.isNotBlank() && it.length >= 3 }
                .forEach { weakTopics.add(it) }
        }

        // Pattern 3: The paper is a 75-question...
        var paperContext: String? = null
        val paperMatch = PAPER_CONTEXT_REGEX.find(clean)
        if (paperMatch != null) {
            paperContext = paperMatch.groupValues[1].trim()
        }

        // Pattern 4: Subject breakdowns (exclude score, weak topics, and "The paper is a ..." overview lines)
        val subjects = mutableListOf<SubjectDiagnosticSection>()
        val allSentences = clean.split(SENTENCE_SPLIT_REGEX)
        val subjectSentences = allSentences.filterNot { s ->
            s.contains("Scored ", ignoreCase = true) ||
                s.contains("Priority weak topics:", ignoreCase = true) ||
                s.startsWith("The paper is", ignoreCase = true) ||
                s.contains("questions each in", ignoreCase = true)
        }

        val physicsSentences = subjectSentences.filter { it.contains("Physics", ignoreCase = true) }
        if (physicsSentences.isNotEmpty()) {
            val pText = physicsSentences.joinToString(" ")
            val concepts = extractConcepts(pText)
            subjects.add(
                SubjectDiagnosticSection(
                    subject = "Physics",
                    icon = AppIcons.Bolt,
                    accentColor = PulseCyan,
                    containerColor = PulseCyanContainer,
                    summary = pText,
                    keyConcepts = concepts
                )
            )
        }

        val chemSentences = subjectSentences.filter { it.contains("Chemistry", ignoreCase = true) }
        if (chemSentences.isNotEmpty()) {
            val cText = chemSentences.joinToString(" ")
            val concepts = extractConcepts(cText)
            subjects.add(
                SubjectDiagnosticSection(
                    subject = "Chemistry",
                    icon = AppIcons.Science,
                    accentColor = CorrectGreen,
                    containerColor = CorrectGreenContainer,
                    summary = cText,
                    keyConcepts = concepts
                )
            )
        }

        val mathSentences = subjectSentences.filter { it.contains("Mathematics", ignoreCase = true) || it.contains("Maths", ignoreCase = true) }
        if (mathSentences.isNotEmpty()) {
            val mText = mathSentences.joinToString(" ")
            val concepts = extractConcepts(mText)
            subjects.add(
                SubjectDiagnosticSection(
                    subject = "Mathematics",
                    icon = AppIcons.Calculate,
                    accentColor = Color(0xFFA78BFA),
                    containerColor = ElectricIndigoSoft,
                    summary = mText,
                    keyConcepts = concepts
                )
            )
        }

        val bioSentences = subjectSentences.filter { it.contains("Biology", ignoreCase = true) || it.contains("Botany", ignoreCase = true) || it.contains("Zoology", ignoreCase = true) }
        if (bioSentences.isNotEmpty()) {
            val bText = bioSentences.joinToString(" ")
            val concepts = extractConcepts(bText)
            subjects.add(
                SubjectDiagnosticSection(
                    subject = "Biology",
                    icon = AppIcons.MenuBookFilled,
                    accentColor = WeakAmber,
                    containerColor = WeakAmberContainer,
                    summary = bText,
                    keyConcepts = concepts
                )
            )
        }

        // Additional insights not covered by score, weak topics, paper context, or subject blocks
        val matchedSet = (physicsSentences + chemSentences + mathSentences + bioSentences).toSet()
        val remaining = subjectSentences
            .filterNot { it in matchedSet }
            .joinToString(" ")
            .trim()
            .takeIf { it.isNotBlank() }

        return ParsedDiagnosticOverview(
            scoreLine = scoreLine,
            scoreCorrect = scoreCorrect,
            scoreTotal = scoreTotal,
            accuracyPercent = accuracyPercent,
            wrongCount = wrongCount,
            skippedCount = skippedCount,
            priorityWeakTopics = weakTopics,
            paperContext = paperContext,
            subjectBreakdowns = subjects,
            additionalInsight = remaining
        )
    }

    private fun extractConcepts(sentence: String): List<String> {
        val colonIdx = sentence.indexOf(":")
        val afterColon = if (colonIdx >= 0) sentence.substring(colonIdx + 1) else sentence
        val cleanedPrefix = afterColon.replace(SUBJECT_VERB_REGEX, "")
        val includingIdx = cleanedPrefix.indexOf("including ", ignoreCase = true)
        val mainClause = if (includingIdx >= 0) cleanedPrefix.substring(includingIdx + 10) else cleanedPrefix
        val beforeSemicolon = mainClause.substringBefore(";")
        return beforeSemicolon.split(COMMA_AND_SPLIT_REGEX)
            .map { it.trim().removeSuffix(".").trim() }
            .filter {
                it.length in 3..42 &&
                    !it.contains("excluded", ignoreCase = true) &&
                    !it.contains("coverage note", ignoreCase = true)
            }
            .distinct()
            .take(6)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormattedDiagnosticSummaryCard(
    summaryInsight: String,
    modifier: Modifier = Modifier
) {
    val parsed = remember(summaryInsight) { DiagnosticSummaryParser.parse(summaryInsight) }
    var showRawText by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PulseCyanContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.AutoAwesome,
                                contentDescription = null,
                                tint = PulseCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        AutoSizeText(
                            text = "Diagnostic Overview",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            minFontSize = 11.sp,
                            preferredMaxLines = 1
                        )
                        AutoSizeText(
                            text = "Structured Exam & Syllabus Analysis",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            minFontSize = 8.5.sp,
                            preferredMaxLines = 1
                        )
                    }
                }

                TextButton(
                    onClick = { showRawText = !showRawText },
                    modifier = Modifier.testTag("toggle_raw_summary_button")
                ) {
                    Text(
                        text = if (showRawText) "Formatted" else "Raw Text",
                        style = MaterialTheme.typography.labelSmall,
                        color = PulseCyan
                    )
                }
            }

            if (showRawText) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MidnightElevated
                ) {
                    MathFormattedText(
                        text = summaryInsight,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                // Section 1: Score & Accuracy Banner
                if (parsed.scoreCorrect != null && parsed.scoreTotal != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightElevated,
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.35f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Column {
                                Text(
                                    text = "Score: ${parsed.scoreCorrect} / ${parsed.scoreTotal}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${parsed.accuracyPercent ?: 0.0}% Overall Accuracy",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PulseCyan
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = CorrectGreenContainer
                                ) {
                                    Text(
                                        text = "${parsed.scoreCorrect}✓",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = CorrectGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = WrongRedContainer
                                ) {
                                    Text(
                                        text = "${parsed.wrongCount ?: 0}✕",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = WrongRed,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SkippedContainer
                                ) {
                                    Text(
                                        text = "${parsed.skippedCount ?: 0}–",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = SkippedSlate,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Priority Weak Topics to Master
                if (parsed.priorityWeakTopics.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = AppIcons.WarningAmber,
                                    contentDescription = null,
                                    tint = WrongRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Priority Weak Topics",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                            Text(
                                text = "${parsed.priorityWeakTopics.size} critical",
                                style = MaterialTheme.typography.labelSmall,
                                color = WrongRed
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            parsed.priorityWeakTopics.forEach { topic ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = WrongRedContainer,
                                    border = BorderStroke(1.dp, WrongRed.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(WrongRed, RoundedCornerShape(3.dp))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = topic,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 3: Paper Context Note
                if (!parsed.paperContext.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevated
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.CalendarMonth,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = parsed.paperContext,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Section 4: Subject-by-Subject Syllabus Breakdown
                if (parsed.subjectBreakdowns.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Syllabus & Focus Areas",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )

                        parsed.subjectBreakdowns.forEach { sub ->
                            SubjectBreakdownCard(sub)
                        }
                    }
                }

                // Section 5: Any remaining additional insight
                if (!parsed.additionalInsight.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevated
                    ) {
                        FormattedStudyResponse(
                            text = parsed.additionalInsight,
                            baseColor = TextSecondary,
                            baseStyle = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectBreakdownCard(subject: SubjectDiagnosticSection) {
    var expanded by remember { mutableStateOf(true) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MidnightElevated,
        border = BorderStroke(1.dp, subject.accentColor.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = subject.containerColor,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = subject.icon,
                                contentDescription = null,
                                tint = subject.accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = subject.subject,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = subject.accentColor
                    )
                }

                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            if (expanded) {
                Text(
                    text = subject.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            } else {
                Text(
                    text = "Tap to expand full ${subject.subject} summary",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            if (subject.keyConcepts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    subject.keyConcepts.forEach { concept ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MidnightCard,
                            border = BorderStroke(1.dp, MidnightBorder)
                        ) {
                            Text(
                                text = concept,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
