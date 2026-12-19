package com.example.data.local

import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

data class ReportDedupePlan(
    val canonicalReport: TestReportEntity,
    val mergedQuestions: List<QuestionAnalysisEntity>,
    val canonicalChanged: Boolean,
    val redundantReportIds: List<Long>,
    val redundantCloudIds: List<String>
)

object DataDeduplicator {

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun normalizeText(raw: String): String =
        raw.trim().replace(WHITESPACE_REGEX, " ").lowercase(Locale.US)

    fun calendarDayKey(epochMs: Long): String {
        if (epochMs <= 0L) return "0"
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(epochMs))
    }

    fun deterministicUuid(seed: String): String =
        UUID.nameUUIDFromBytes(seed.toByteArray(StandardCharsets.UTF_8)).toString()

    fun reportBucketKey(report: TestReportEntity): String = buildString {
        append(normalizeText(report.title).ifBlank { "test" })
        append('|')
        append(normalizeText(report.subject).ifBlank { "general" })
        append('|')
        append(report.totalQuestions)
        append('|')
        append(report.correctCount)
        append('|')
        append(report.wrongCount)
        append('|')
        append(report.skippedCount)
    }

    fun questionsMatch(
        a: List<QuestionAnalysisEntity>,
        b: List<QuestionAnalysisEntity>
    ): Boolean {
        if (a.isEmpty() || b.isEmpty()) return true
        val mapA = a.associateBy { it.questionNumber }
        val mapB = b.associateBy { it.questionNumber }
        val commonNums = mapA.keys.intersect(mapB.keys)
        if (commonNums.isEmpty()) return false
        var matches = 0
        for (qNum in commonNums) {
            val sA = normalizeText(mapA[qNum]?.questionSummary.orEmpty())
            val sB = normalizeText(mapB[qNum]?.questionSummary.orEmpty())
            if (sA.isNotBlank() && sA == sB) {
                matches++
            }
        }
        return matches >= ((commonNums.size + 1) / 2).coerceAtLeast(1)
    }

    fun areReportsDuplicates(
        a: TestReportEntity,
        b: TestReportEntity,
        questionsA: List<QuestionAnalysisEntity>,
        questionsB: List<QuestionAnalysisEntity>
    ): Boolean {
        if (a.cloudId.isNotBlank() && a.cloudId == b.cloudId) return true
        if (reportBucketKey(a) != reportBucketKey(b)) return false
        val sameDay = calendarDayKey(a.effectiveTestDateMillis()) == calendarDayKey(b.effectiveTestDateMillis())
        return sameDay || questionsMatch(questionsA, questionsB)
    }

    fun diagramRichnessScore(diagramSpec: String): Int {
        val clean = diagramSpec.trim()
        if (clean.isBlank()) return 0
        return when {
            clean.contains("<svg", ignoreCase = true) -> 10_000 + clean.length.coerceAtMost(5_000)
            clean.contains("TYPE:", ignoreCase = true) -> 2_000 + clean.length.coerceAtMost(2_000)
            else -> 500 + clean.length.coerceAtMost(1_000)
        }
    }

    fun reportQualityScore(
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>
    ): Long {
        val qsScore = if (questions.isNotEmpty() && questions.size >= report.totalQuestions) {
            100_000L + questions.size
        } else {
            questions.size * 500L
        }
        val diagramScore = questions.sumOf { q ->
            when {
                q.diagramSpec.contains("<svg", ignoreCase = true) -> 2_000L
                q.diagramSpec.isNotBlank() -> 600L
                else -> 0L
            }
        }
        val weakScore = if (report.weakTopicsJson.length > 4) 300L else 0L
        val planScore = if (report.studyPlanJson.length > 4) 150L else 0L
        val dateScore = if (report.testDate > 0L) 80L else 0L
        return qsScore + diagramScore + weakScore + planScore + dateScore
    }

    fun mergeQuestionLists(
        canonicalQuestions: List<QuestionAnalysisEntity>,
        allDuplicateQuestions: List<QuestionAnalysisEntity>,
        targetReportId: Long
    ): List<QuestionAnalysisEntity> {
        val byQNum = LinkedHashMap<Int, QuestionAnalysisEntity>()
        fun absorb(q: QuestionAnalysisEntity) {
            val existing = byQNum[q.questionNumber]
            if (existing == null) {
                byQNum[q.questionNumber] = q.copy(id = 0L, reportId = targetReportId)
            } else {
                val keepIncomingDiagram =
                    diagramRichnessScore(q.diagramSpec) > diagramRichnessScore(existing.diagramSpec)
                val betterDiagram = if (keepIncomingDiagram) q.diagramSpec else existing.diagramSpec
                val betterExplanation =
                    if (q.explanation.length > existing.explanation.length) q.explanation else existing.explanation
                val betterSummary =
                    if (q.questionSummary.length > existing.questionSummary.length) q.questionSummary else existing.questionSummary
                val betterTopic =
                    if (existing.topic.isBlank() || existing.topic.equals("General", ignoreCase = true)) {
                        q.topic.ifBlank { existing.topic }
                    } else {
                        existing.topic
                    }
                val betterAnswer =
                    if (existing.officialAnswer.isBlank() || existing.officialAnswer == "-") {
                        q.officialAnswer.ifBlank { existing.officialAnswer }
                    } else {
                        existing.officialAnswer
                    }
                byQNum[q.questionNumber] = existing.copy(
                    questionSummary = betterSummary,
                    topic = betterTopic,
                    officialAnswer = betterAnswer,
                    explanation = betterExplanation,
                    diagramSpec = betterDiagram
                )
            }
        }
        canonicalQuestions.forEach(::absorb)
        allDuplicateQuestions.forEach(::absorb)
        return byQNum.values.sortedBy { it.questionNumber }
    }

    fun planReportDeduplication(
        reports: List<TestReportEntity>,
        questionsByReportId: Map<Long, List<QuestionAnalysisEntity>>
    ): List<ReportDedupePlan> {
        if (reports.size <= 1) return emptyList()

        // Cluster into duplicate groups (using bucket key + semantic pairwise match)
        val clusters = mutableListOf<MutableList<TestReportEntity>>()
        for (report in reports) {
            val rQs = questionsByReportId[report.id].orEmpty()
            val matchingCluster = clusters.firstOrNull { group ->
                val rep = group.first()
                areReportsDuplicates(
                    rep,
                    report,
                    questionsByReportId[rep.id].orEmpty(),
                    rQs
                )
            }
            if (matchingCluster != null) {
                matchingCluster.add(report)
            } else {
                clusters.add(mutableListOf(report))
            }
        }

        val plans = mutableListOf<ReportDedupePlan>()
        for (group in clusters) {
            if (group.size <= 1) continue
            val sortedByBest = group.sortedWith(
                compareByDescending<TestReportEntity> { r ->
                    reportQualityScore(r, questionsByReportId[r.id].orEmpty())
                }.thenBy { it.createdAt }.thenBy { it.id }
            )
            val canonical = sortedByBest.first()
            val canonicalQs = questionsByReportId[canonical.id].orEmpty()
            val redundant = sortedByBest.drop(1)
            val redundantQs = redundant.flatMap { questionsByReportId[it.id].orEmpty() }
            val mergedQs = mergeQuestionLists(canonicalQs, redundantQs, canonical.id)

            val bestWeakJson = if (canonical.weakTopicsJson.length > 4) {
                canonical.weakTopicsJson
            } else {
                redundant.firstOrNull { it.weakTopicsJson.length > 4 }?.weakTopicsJson ?: canonical.weakTopicsJson
            }
            val bestPlanJson = if (canonical.studyPlanJson.length > 4) {
                canonical.studyPlanJson
            } else {
                redundant.firstOrNull { it.studyPlanJson.length > 4 }?.studyPlanJson ?: canonical.studyPlanJson
            }
            val bestDate = if (canonical.testDate > 0L) {
                canonical.testDate
            } else {
                redundant.firstOrNull { it.testDate > 0L }?.testDate ?: canonical.testDate
            }
            val updatedCanonical = canonical.copy(
                weakTopicsJson = bestWeakJson,
                studyPlanJson = bestPlanJson,
                testDate = bestDate,
                totalQuestions = if (mergedQs.isNotEmpty()) mergedQs.size else canonical.totalQuestions
            )
            val diagramsAddedOrChanged = mergedQs.map { it.questionNumber to it.diagramSpec } !=
                canonicalQs.sortedBy { it.questionNumber }.map { it.questionNumber to it.diagramSpec }
            val canonicalChanged = updatedCanonical != canonical ||
                mergedQs.size != canonicalQs.size ||
                diagramsAddedOrChanged

            plans.add(
                ReportDedupePlan(
                    canonicalReport = updatedCanonical,
                    mergedQuestions = mergedQs,
                    canonicalChanged = canonicalChanged,
                    redundantReportIds = redundant.map { it.id },
                    redundantCloudIds = redundant.map { it.cloudId }.filter { it.isNotBlank() && it != canonical.cloudId }
                )
            )
        }
        return plans
    }

    fun findMatchingReportForReimport(
        existingReports: List<TestReportEntity>,
        questionsByReportId: Map<Long, List<QuestionAnalysisEntity>>,
        candidateTitle: String,
        candidateSubject: String,
        candidateTotalQuestions: Int,
        candidateFirstQuestionSummary: String?
    ): TestReportEntity? {
        val normTitle = normalizeText(candidateTitle)
        val normSubject = normalizeText(candidateSubject)
        val normFirstQ = candidateFirstQuestionSummary?.let(::normalizeText)?.takeIf { it.isNotBlank() }

        return existingReports.firstOrNull { existing ->
            val titleMatch = normalizeText(existing.title) == normTitle
            if (!titleMatch) return@firstOrNull false
            val subjectMatch = normalizeText(existing.subject) == normSubject ||
                normSubject == "general test" ||
                normalizeText(existing.subject) == "general"
            val countMatch = existing.totalQuestions == candidateTotalQuestions
            val firstQMatch = if (normFirstQ != null) {
                val existingFirst = questionsByReportId[existing.id]?.firstOrNull()?.questionSummary
                existingFirst != null && normalizeText(existingFirst) == normFirstQ
            } else {
                false
            }
            (subjectMatch && countMatch) || firstQMatch
        }
    }

    fun planChatDeduplication(messages: List<ChatMessageEntity>): Pair<List<Long>, List<String>> {
        if (messages.size <= 1) return emptyList<Long>() to emptyList()
        val kept = mutableListOf<ChatMessageEntity>()
        val seenCloudIds = HashSet<String>()
        val duplicateIds = mutableListOf<Long>()
        val duplicateCloudIds = mutableListOf<String>()

        for (msg in messages.sortedWith(compareBy<ChatMessageEntity> { it.timestamp }.thenBy { it.id })) {
            val cid = msg.cloudId.trim()
            if (cid.isNotBlank() && !seenCloudIds.add(cid)) {
                duplicateIds.add(msg.id)
                continue
            }
            val normContent = normalizeText(msg.content)
            val isSemanticDup = kept.any { prev ->
                prev.role == msg.role &&
                    normalizeText(prev.content) == normContent &&
                    abs(prev.timestamp - msg.timestamp) <= 120_000L
            }
            if (isSemanticDup) {
                duplicateIds.add(msg.id)
                if (cid.isNotBlank() && kept.none { it.cloudId == cid }) {
                    duplicateCloudIds.add(cid)
                }
            } else {
                kept.add(msg)
            }
        }
        return duplicateIds to duplicateCloudIds
    }
}
