package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.util.JsonWriter
import com.example.AppJson
import com.example.ai.PdfDocumentPayload
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.ChapterReviewEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DataDeduplicator
import com.example.data.local.ExamPulseDao
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.StudyPlanStep
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.data.local.effectiveTestDateMillis
import com.example.data.remote.CloudSyncRepository
import com.example.data.review.ChapterCatalog
import com.example.data.review.ChapterCatalogOverrides
import com.example.data.review.ChapterCatalogOverridesCodec
import com.example.data.review.ChapterReviewJsonParser
import com.example.data.review.SyllabusChapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.io.Writer
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DeduplicationSummary(
    val mergedReportsCount: Int = 0,
    val removedReportsCount: Int = 0,
    val removedChatsCount: Int = 0,
    val removedCloudIds: List<String> = emptyList(),
    val removedChatCloudIds: List<String> = emptyList()
)

data class DiagramMergeResult(
    val totalDiagramsInFile: Int,
    val matchedCount: Int,
    val updatedCount: Int,
    val unmatchedQuestionNumbers: List<Int>
)

class ExamRepository(
    context: Context,
    private val dao: ExamPulseDao,
    moshi: Moshi = AppJson.moshi,
    private val cloudSync: CloudSyncRepository? = null
) {
    private val appContext = context.applicationContext
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val catalogPrefs = appContext.getSharedPreferences(PREFS_CHAPTER_CATALOG, Context.MODE_PRIVATE)
    private val _chapterCatalogOverrides = MutableStateFlow(ChapterCatalogOverrides())
    private val initialCatalogLoaded = CompletableDeferred<Unit>()
    private val catalogPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_CHAPTER_CATALOG_OVERRIDES || key == null) {
            repoScope.launch {
                _chapterCatalogOverrides.value = readChapterCatalogOverrides(appContext)
            }
        }
    }

    init {
        cloudSync?.onRemoteCatalogOverridesApplied = { overrides ->
            _chapterCatalogOverrides.value = overrides
        }
        cloudSync?.onLocalDataWiped = {
            _chapterCatalogOverrides.value = ChapterCatalogOverrides()
        }
        catalogPrefs.registerOnSharedPreferenceChangeListener(catalogPrefsListener)
        repoScope.launch {
            try {
                _chapterCatalogOverrides.value = readChapterCatalogOverrides(appContext)
            } finally {
                initialCatalogLoaded.complete(Unit)
            }
        }
    }

    private val weakTopicsType = Types.newParameterizedType(List::class.java, WeakTopicItem::class.java)
    private val weakTopicsAdapter = moshi.adapter<List<WeakTopicItem>>(weakTopicsType)

    private val studyPlanType = Types.newParameterizedType(List::class.java, StudyPlanStep::class.java)
    private val studyPlanAdapter = moshi.adapter<List<StudyPlanStep>>(studyPlanType)

    val allReports: Flow<List<TestReportEntity>> = dao.getAllReports()
    val allChatMessages: Flow<List<ChatMessageEntity>> = dao.getAllChatMessages()
    val allChapterReviews: Flow<List<ChapterReviewEntity>> = dao.getAllChapterReviews()
    val chapterCatalogOverrides: StateFlow<ChapterCatalogOverrides> = _chapterCatalogOverrides.asStateFlow()

    fun observeReport(reportId: Long): Flow<TestReportEntity?> = dao.getReportById(reportId)

    fun observeQuestions(reportId: Long): Flow<List<QuestionAnalysisEntity>> =
        dao.getQuestionsForReport(reportId)

    suspend fun getReportOnce(reportId: Long): TestReportEntity? = dao.getReportByIdOnce(reportId)

    suspend fun getAllReportsOnce(): List<TestReportEntity> = dao.getAllReportsOnce()

    suspend fun getQuestionsOnce(reportId: Long): List<QuestionAnalysisEntity> =
        dao.getQuestionsForReportOnce(reportId)

    suspend fun buildAllSavedReportsFullJson(focusedReportId: Long? = null): String = withContext(Dispatchers.IO) {
        val sw = StringWriter(4096)
        writeAllSavedReportsFullJson(sw, focusedReportId)
        sw.toString()
    }

    suspend fun writeAllSavedReportsFullJsonToFile(
        targetFile: File,
        focusedReportId: Long? = null
    ) = withContext(Dispatchers.IO) {
        BufferedWriter(
            OutputStreamWriter(FileOutputStream(targetFile), StandardCharsets.UTF_8),
            16 * 1024
        ).use { writer ->
            writeAllSavedReportsFullJson(writer, focusedReportId)
        }
    }

    private suspend fun writeAllSavedReportsFullJson(
        out: Writer,
        focusedReportId: Long? = null
    ) {
        val reports = dao.getAllReportsOnce()
        val questionsByReport = dao.getAllQuestionsOnce().groupBy { it.reportId }
        val json = JsonWriter(out)
        json.beginObject()
        json.name("generatedBy").value("ExamPulse AI")
        json.name("purpose").value("Combined JSON file containing ALL saved test reports, questions, answers, explanations, diagrams, weak topics, and study plans")
        json.name("totalSavedReports").value(reports.size)
        if (focusedReportId != null) {
            json.name("focusedReportId").value(focusedReportId)
        }
        json.name("savedReports")
        json.beginArray()
        reports.forEachIndexed { index, report ->
            val weakTopics = decodeWeakTopics(report.weakTopicsJson)
            val studyPlan = decodeStudyPlan(report.studyPlanJson)
            val questions = questionsByReport[report.id].orEmpty()

            json.beginObject()
            json.name("testNumber").value(index + 1)
            json.name("reportId").value(report.id)
            json.name("title").value(report.title)
            json.name("subject").value(report.subject)
            val effectiveDate = report.effectiveTestDateMillis()
            json.name("testDate").value(TestDateParser.formatIsoDate(effectiveDate))
            json.name("testDateIso").value(TestDateParser.formatIsoDate(effectiveDate))
            json.name("testDateFormatted").value(TestDateParser.formatMediumDate(effectiveDate))
            json.name("testDateEpochMs").value(effectiveDate)
            json.name("createdAtEpochMs").value(report.createdAt)
            json.name("questionPaperFile").value(report.questionPaperName)
            json.name("answerKeyFile").value(report.answerKeyName)
            json.name("totalQuestions").value(report.totalQuestions)
            json.name("correctCount").value(report.correctCount)
            json.name("wrongCount").value(report.wrongCount)
            json.name("skippedCount").value(report.skippedCount)
            json.name("accuracyPercent").value(report.accuracyPercent.takeIf { it.isFinite() } ?: 0.0)
            json.name("summaryInsight").value(report.summaryInsight)
            json.name("aiEngineUsed").value(report.aiEngineUsed)

            json.name("weakTopics")
            json.beginArray()
            weakTopics.forEach { wt ->
                json.beginObject()
                json.name("topic").value(wt.topic)
                json.name("totalQuestions").value(wt.totalQuestions)
                json.name("correctCount").value(wt.correctCount)
                json.name("wrongCount").value(wt.wrongCount)
                json.name("skippedCount").value(wt.skippedCount)
                json.name("accuracyPercent").value(wt.accuracyPercent)
                json.name("severity").value(wt.severity)
                json.name("mistakePattern").value(wt.mistakePattern)
                json.name("recommendation").value(wt.recommendation)
                json.endObject()
            }
            json.endArray()

            json.name("studyPlan")
            json.beginArray()
            studyPlan.forEach { step ->
                json.beginObject()
                json.name("priority").value(step.priority)
                json.name("title").value(step.title)
                json.name("actionDetail").value(step.actionDetail)
                json.name("estimatedMinutes").value(step.estimatedMinutes)
                json.endObject()
            }
            json.endArray()

            json.name("questions")
            json.beginArray()
            questions.forEach { q ->
                json.beginObject()
                json.name("questionNumber").value(q.questionNumber)
                json.name("questionText").value(q.questionSummary)
                json.name("question").value(q.questionSummary)
                json.name("questionSummary").value(q.questionSummary)
                json.name("topic").value(q.topic)
                json.name("difficulty").value(q.difficulty)
                json.name("officialAnswer").value(q.officialAnswer)
                json.name("markStatus").value(q.markStatus.name)
                json.name("explanation").value(q.explanation)
                if (q.diagramSpec.isNotBlank()) {
                    json.name("diagram").value(q.diagramSpec)
                }
                json.endObject()
            }
            json.endArray()

            json.endObject()
        }
        json.endArray()
        json.endObject()
        json.flush()
    }

    /**
     * Generates a dedicated single JSON payload containing ALL student answer markings
     * (Correct, Wrong/Incorrect, and Skipped questions with complete question summary,
     * topic, difficulty, official answer, explanation, and diagram) across EVERY saved test.
     */
    suspend fun buildStudentMarkedAnswersJson(): String = withContext(Dispatchers.IO) {
        val sw = StringWriter(4096)
        writeStudentMarkedAnswersJson(sw)
        sw.toString()
    }

    suspend fun writeStudentMarkedAnswersJsonToFile(targetFile: File) = withContext(Dispatchers.IO) {
        BufferedWriter(
            OutputStreamWriter(FileOutputStream(targetFile), StandardCharsets.UTF_8),
            16 * 1024
        ).use { writer ->
            writeStudentMarkedAnswersJson(writer)
        }
    }

    private suspend fun writeStudentMarkedAnswersJson(out: Writer) {
        val reports = dao.getAllReportsOnce()
        val questionsByReport = dao.getAllQuestionsOnce().groupBy { it.reportId }
        val json = JsonWriter(out)
        json.beginObject()
        json.name("generatedBy").value("ExamPulse AI")
        json.name("purpose").value("Complete collection of student marked answers (Correct, Incorrect/Wrong, and Skipped) with full question and answer details across ALL saved tests")
        json.name("totalTests").value(reports.size)
        json.name("tests")
        json.beginArray()

        reports.forEachIndexed { index, report ->
            val questions = questionsByReport[report.id].orEmpty()
            val correctList = ArrayList<QuestionAnalysisEntity>(questions.size)
            val wrongList = ArrayList<QuestionAnalysisEntity>(questions.size)
            val skippedList = ArrayList<QuestionAnalysisEntity>(questions.size)

            questions.forEach { q ->
                when (q.markStatus) {
                    MarkStatus.CORRECT -> correctList.add(q)
                    MarkStatus.WRONG -> wrongList.add(q)
                    MarkStatus.UNMARKED -> skippedList.add(q)
                }
            }

            fun writeQuestionAnswerDetail(q: QuestionAnalysisEntity, statusLabel: String) {
                json.beginObject()
                json.name("questionNumber").value(q.questionNumber)
                json.name("markStatus").value(q.markStatus.name)
                json.name("studentResult").value(statusLabel)
                json.name("topic").value(q.topic)
                json.name("difficulty").value(q.difficulty)
                json.name("questionText").value(q.questionSummary)
                json.name("question").value(q.questionSummary)
                json.name("questionSummary").value(q.questionSummary)
                json.name("officialAnswer").value(q.officialAnswer)
                json.name("explanation").value(q.explanation)
                if (q.diagramSpec.isNotBlank()) {
                    json.name("diagram").value(q.diagramSpec)
                }
                json.endObject()
            }

            json.beginObject()
            json.name("testNumber").value(index + 1)
            json.name("reportId").value(report.id)
            json.name("title").value(report.title)
            json.name("subject").value(report.subject)
            val effectiveDate = report.effectiveTestDateMillis()
            json.name("testDate").value(TestDateParser.formatIsoDate(effectiveDate))
            json.name("testDateIso").value(TestDateParser.formatIsoDate(effectiveDate))
            json.name("testDateFormatted").value(TestDateParser.formatMediumDate(effectiveDate))
            json.name("testDateEpochMs").value(effectiveDate)
            json.name("createdAtEpochMs").value(report.createdAt)
            json.name("questionPaperFile").value(report.questionPaperName)
            json.name("answerKeyFile").value(report.answerKeyName)
            json.name("totalQuestions").value(report.totalQuestions)
            json.name("correctCount").value(report.correctCount)
            json.name("wrongCount").value(report.wrongCount)
            json.name("skippedCount").value(report.skippedCount)
            json.name("accuracyPercent").value(report.accuracyPercent.takeIf { it.isFinite() } ?: 0.0)

            json.name("correctQuestionNumbers")
            json.beginArray()
            correctList.forEach { json.value(it.questionNumber) }
            json.endArray()

            json.name("wrongQuestionNumbers")
            json.beginArray()
            wrongList.forEach { json.value(it.questionNumber) }
            json.endArray()

            json.name("skippedQuestionNumbers")
            json.beginArray()
            skippedList.forEach { json.value(it.questionNumber) }
            json.endArray()

            json.name("correctQuestions")
            json.beginArray()
            correctList.forEach { writeQuestionAnswerDetail(it, "Correct") }
            json.endArray()

            json.name("wrongQuestions")
            json.beginArray()
            wrongList.forEach { writeQuestionAnswerDetail(it, "Incorrect/Wrong") }
            json.endArray()

            json.name("skippedQuestions")
            json.beginArray()
            skippedList.forEach { writeQuestionAnswerDetail(it, "Skipped") }
            json.endArray()

            json.endObject()
        }

        json.endArray()
        json.endObject()
        json.flush()
    }

    suspend fun upsertChapterReview(review: ChapterReviewEntity) {
        dao.upsertChapterReview(review)
        cloudSync?.let { sync ->
            repoScope.launch { sync.syncChapterReview(review) }
        }
    }

    suspend fun deleteChapterReview(chapterId: String) {
        dao.deleteChapterReview(chapterId)
        cloudSync?.let { sync ->
            repoScope.launch { sync.deleteRemoteChapterReview(chapterId) }
        }
    }

    suspend fun addOrUpdateChapter(
        existingChapterId: String?,
        name: String,
        classLevel: String,
        subject: String,
        weakTopics: List<String>? = null,
        reviseTopics: List<String>? = null,
        practiceQuestionsCount: Int? = null
    ): SyllabusChapter = withContext(Dispatchers.IO) {
        initialCatalogLoaded.await()
        val cleanName = name.trim().ifBlank { "Untitled Chapter" }
        val cleanClass = classLevel.trim().ifBlank { "11th" }
        val cleanSubject = subject.trim().ifBlank { "Physics" }
        val targetId = existingChapterId?.trim()?.takeIf { it.isNotBlank() } ?: run {
            val slug = cleanName.lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(24)
                .ifBlank { "chapter" }
            "custom_${System.currentTimeMillis()}_$slug"
        }

        val updatedChapter = SyllabusChapter(
            id = targetId,
            name = cleanName,
            classLevel = cleanClass,
            subject = cleanSubject
        )

        val existingReview = dao.getChapterReviewByIdOnce(targetId)
        val hasEditedNotes = weakTopics != null || reviseTopics != null || practiceQuestionsCount != null
        if (hasEditedNotes) {
            val finalWeak = weakTopics ?: existingReview?.let {
                ChapterReviewJsonParser.decodeStringList(it.weakTopicsJson)
            }.orEmpty()
            val finalRevise = reviseTopics ?: existingReview?.let {
                ChapterReviewJsonParser.decodeStringList(it.reviseTopicsJson)
            }.orEmpty()
            val finalCount = (practiceQuestionsCount ?: existingReview?.practiceQuestionsCount ?: 0).coerceAtLeast(0)

            if (finalWeak.isNotEmpty() || finalRevise.isNotEmpty() || finalCount > 0 || existingReview != null) {
                val rawJson = JSONObject().apply {
                    put("chapter", cleanName)
                    put("weakTopics", JSONArray(finalWeak))
                    put("whatToRevise", JSONArray(finalRevise))
                    put("practiceQuestionsCount", finalCount)
                }.toString(2)

                dao.upsertChapterReview(
                    ChapterReviewEntity(
                        chapterId = targetId,
                        chapterName = cleanName,
                        classLevel = cleanClass,
                        subject = cleanSubject,
                        weakTopicsJson = ChapterReviewJsonParser.encodeStringList(finalWeak),
                        reviseTopicsJson = ChapterReviewJsonParser.encodeStringList(finalRevise),
                        practiceQuestionsCount = finalCount,
                        rawJson = rawJson,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        } else if (existingReview != null) {
            dao.upsertChapterReview(
                existingReview.copy(
                    chapterName = cleanName,
                    classLevel = cleanClass,
                    subject = cleanSubject,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        val current = _chapterCatalogOverrides.value
        val nextMap = LinkedHashMap(current.customAndEditedChapters).apply {
            put(targetId, updatedChapter)
        }
        val nextDeleted = current.deletedChapterIds - targetId
        val nextOverrides = ChapterCatalogOverrides(
            customAndEditedChapters = nextMap,
            deletedChapterIds = nextDeleted
        )
        saveChapterCatalogOverrides(appContext, nextOverrides)
        _chapterCatalogOverrides.value = nextOverrides
        cloudSync?.let { sync ->
            repoScope.launch {
                sync.syncChapterCatalogOverrides(nextOverrides)
                dao.getChapterReviewByIdOnce(targetId)?.let { sync.syncChapterReview(it) }
            }
        }

        updatedChapter
    }

    suspend fun deleteChapter(chapterId: String) = withContext(Dispatchers.IO) {
        initialCatalogLoaded.await()
        val cleanId = chapterId.trim()
        if (cleanId.isBlank()) return@withContext
        dao.deleteChapterReview(cleanId)
        val isBuiltIn = ChapterCatalog.chapters.any { it.id == cleanId }
        val current = _chapterCatalogOverrides.value
        val nextMap = LinkedHashMap(current.customAndEditedChapters).apply {
            remove(cleanId)
        }
        val nextDeleted = if (isBuiltIn) current.deletedChapterIds + cleanId else current.deletedChapterIds - cleanId
        val nextOverrides = ChapterCatalogOverrides(
            customAndEditedChapters = nextMap,
            deletedChapterIds = nextDeleted
        )
        saveChapterCatalogOverrides(appContext, nextOverrides)
        _chapterCatalogOverrides.value = nextOverrides
        cloudSync?.let { sync ->
            repoScope.launch {
                sync.deleteRemoteChapterReview(cleanId)
                sync.syncChapterCatalogOverrides(nextOverrides)
            }
        }
    }

    fun reloadChapterCatalogOverrides() {
        _chapterCatalogOverrides.value = readChapterCatalogOverrides(appContext)
    }

    suspend fun updateReportTestDate(reportId: Long, testDateMillis: Long) {
        dao.updateReportTestDate(reportId, testDateMillis)
        cloudSync?.let { sync ->
            repoScope.launch {
                dao.getReportByIdOnce(reportId)?.let { sync.syncReportTestDate(it, testDateMillis) }
            }
        }
    }

    suspend fun deduplicateLocalDatabase(syncRemoteCleanup: Boolean = true): DeduplicationSummary =
        withContext(Dispatchers.IO) {
            val allReports = dao.getAllReportsOnce()
            val questionsByReport = dao.getAllQuestionsOnce().groupBy { it.reportId }
            val reportPlans = DataDeduplicator.planReportDeduplication(allReports, questionsByReport)

            val removedCloudIds = mutableListOf<String>()
            var removedReportsCount = 0
            val canonicalReportsToSync = mutableListOf<Pair<TestReportEntity, List<QuestionAnalysisEntity>>>()

            for (plan in reportPlans) {
                if (plan.canonicalChanged) {
                    dao.replaceFullReport(plan.canonicalReport.id, plan.canonicalReport, plan.mergedQuestions)
                    canonicalReportsToSync.add(plan.canonicalReport to plan.mergedQuestions)
                }
                if (plan.redundantReportIds.isNotEmpty()) {
                    dao.deleteReportsByIds(plan.redundantReportIds)
                    removedReportsCount += plan.redundantReportIds.size
                }
                removedCloudIds.addAll(plan.redundantCloudIds)
            }

            val allChats = dao.getAllChatMessagesOnce()
            val (dupChatIds, dupChatCloudIds) = DataDeduplicator.planChatDeduplication(allChats)
            if (dupChatIds.isNotEmpty()) {
                dao.deleteChatMessagesByIds(dupChatIds)
            }

            if (syncRemoteCleanup) {
                cloudSync?.let { sync ->
                    canonicalReportsToSync.forEach { (rep, qs) ->
                        runCatching { sync.syncFullReport(rep, qs) }
                    }
                    removedCloudIds.distinct().forEach { cid ->
                        runCatching { sync.deleteRemoteReport(cid) }
                    }
                    if (dupChatCloudIds.isNotEmpty()) {
                        runCatching { sync.deleteRemoteChatMessages(dupChatCloudIds) }
                    }
                }
            }

            DeduplicationSummary(
                mergedReportsCount = reportPlans.size,
                removedReportsCount = removedReportsCount,
                removedChatsCount = dupChatIds.size,
                removedCloudIds = removedCloudIds.distinct(),
                removedChatCloudIds = dupChatCloudIds.distinct()
            )
        }

    suspend fun findDuplicateReportForPreview(
        preview: GeminiAutomationBridge.ParsedJsonTestPreview
    ): TestReportEntity? = withContext(Dispatchers.IO) {
        val reports = dao.getAllReportsOnce()
        val qsById = dao.getAllQuestionsOnce().groupBy { it.reportId }
        DataDeduplicator.findMatchingReportForReimport(
            existingReports = reports,
            questionsByReportId = qsById,
            candidateTitle = preview.title,
            candidateSubject = preview.subject,
            candidateTotalQuestions = preview.questions.size,
            candidateFirstQuestionSummary = preview.questions.firstOrNull()?.questionSummary
        )
    }

    suspend fun saveFullReport(
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>,
        dedupeSemantic: Boolean = true
    ): Long {
        if (dedupeSemantic) {
            val existingByCloud = if (report.cloudId.isNotBlank()) {
                dao.getReportByCloudIdOnce(report.cloudId)
            } else {
                null
            }
            if (existingByCloud != null) {
                return replaceFullReport(existingByCloud.id, report, questions)
            }
            val existingReports = dao.getAllReportsOnce()
            for (existing in existingReports) {
                val existingQs = dao.getQuestionsForReportOnce(existing.id)
                if (DataDeduplicator.areReportsDuplicates(existing, report, existingQs, questions)) {
                    val mergedQs = DataDeduplicator.mergeQuestionLists(existingQs, questions, existing.id)
                    val preservedReport = report.copy(
                        id = existing.id,
                        cloudId = existing.cloudId,
                        createdAt = existing.createdAt,
                        testDate = if (report.testDate > 0L) report.testDate else existing.testDate
                    )
                    val savedId = dao.replaceFullReport(existing.id, preservedReport, mergedQs)
                    cloudSync?.let { sync ->
                        repoScope.launch {
                            val savedReport = dao.getReportByIdOnce(savedId) ?: preservedReport
                            val savedQuestions = dao.getQuestionsForReportOnce(savedId)
                            sync.syncFullReport(savedReport, savedQuestions)
                        }
                    }
                    return savedId
                }
            }
        }

        val reportId = dao.saveFullReport(report, questions)
        cloudSync?.let { sync ->
            repoScope.launch {
                val savedReport = dao.getReportByIdOnce(reportId) ?: report.copy(id = reportId)
                val savedQuestions = dao.getQuestionsForReportOnce(reportId)
                sync.syncFullReport(savedReport, savedQuestions)
            }
        }
        return reportId
    }

    suspend fun replaceFullReport(
        existingReportId: Long,
        updatedReport: TestReportEntity,
        questions: List<QuestionAnalysisEntity>
    ): Long = withContext(Dispatchers.IO) {
        val existing = dao.getReportByIdOnce(existingReportId)
            ?: return@withContext saveFullReport(updatedReport, questions, dedupeSemantic = false)

        val existingQuestionsByNum = dao.getQuestionsForReportOnce(existingReportId)
            .associateBy { it.questionNumber }

        val enrichedQuestions = questions.distinctBy { it.questionNumber }.map { incoming ->
            val oldDiagram = existingQuestionsByNum[incoming.questionNumber]?.diagramSpec.orEmpty()
            if (incoming.diagramSpec.isBlank() && oldDiagram.isNotBlank()) {
                incoming.copy(diagramSpec = oldDiagram)
            } else {
                incoming
            }
        }

        val canonicalReport = updatedReport.copy(
            id = existing.id,
            cloudId = existing.cloudId,
            createdAt = existing.createdAt,
            testDate = if (updatedReport.testDate > 0L) updatedReport.testDate else existing.testDate
        )
        dao.replaceFullReport(existing.id, canonicalReport, enrichedQuestions)
        cloudSync?.let { sync ->
            repoScope.launch {
                val savedReport = dao.getReportByIdOnce(existing.id) ?: canonicalReport
                val savedQuestions = dao.getQuestionsForReportOnce(existing.id)
                sync.syncFullReport(savedReport, savedQuestions)
            }
        }
        existing.id
    }

    suspend fun updateReportDiagrams(
        reportId: Long,
        diagramsByQuestionNumber: Map<Int, String>
    ): Result<DiagramMergeResult> = withContext(Dispatchers.IO) {
        runCatching {
            val report = dao.getReportByIdOnce(reportId)
                ?: throw IllegalStateException("Report not found.")
            val questions = dao.getQuestionsForReportOnce(reportId)
            val questionNumbers = questions.mapTo(HashSet()) { it.questionNumber }
            val updatedEntities = mutableListOf<QuestionAnalysisEntity>()

            questions.forEach { q ->
                val rawDiagram = diagramsByQuestionNumber[q.questionNumber]?.trim()
                if (!rawDiagram.isNullOrBlank()) {
                    updatedEntities.add(q.copy(diagramSpec = rawDiagram))
                }
            }

            if (updatedEntities.isNotEmpty()) {
                dao.updateQuestions(updatedEntities)
                cloudSync?.let { sync ->
                    repoScope.launch {
                        sync.syncQuestionDiagrams(report, updatedEntities)
                    }
                }
            }

            val matchedKeys = diagramsByQuestionNumber.keys.intersect(questionNumbers)
            val unmatchedKeys = (diagramsByQuestionNumber.keys - questionNumbers).sorted()
            DiagramMergeResult(
                totalDiagramsInFile = diagramsByQuestionNumber.size,
                matchedCount = matchedKeys.size,
                updatedCount = updatedEntities.size,
                unmatchedQuestionNumbers = unmatchedKeys
            )
        }
    }

    suspend fun cycleQuestionStatusAndRecalculate(reportId: Long, questionNumber: Int) = withContext(Dispatchers.IO) {
        val report = dao.getReportByIdOnce(reportId) ?: return@withContext
        val questions = dao.getQuestionsForReportOnce(reportId)
        val target = questions.find { it.questionNumber == questionNumber } ?: return@withContext

        val nextStatus = when (target.markStatus) {
            MarkStatus.UNMARKED -> MarkStatus.CORRECT
            MarkStatus.CORRECT -> MarkStatus.WRONG
            MarkStatus.WRONG -> MarkStatus.UNMARKED
        }
        val updatedTarget = target.copy(markStatus = nextStatus)
        val updatedQuestions = questions.map { if (it.id == target.id) updatedTarget else it }
        val totalQ = updatedQuestions.size.coerceAtLeast(1)
        val correctCount = updatedQuestions.count { it.markStatus == MarkStatus.CORRECT }
        val wrongCount = updatedQuestions.count { it.markStatus == MarkStatus.WRONG }
        val skippedCount = (totalQ - correctCount - wrongCount).coerceAtLeast(0)
        val accuracy = (correctCount * 100.0) / totalQ

        val existingMap = decodeWeakTopics(report.weakTopicsJson).associateBy { it.topic.lowercase().trim() }
        val recalculatedTopics = updatedQuestions
            .groupBy { it.topic.ifBlank { "General" } }
            .map { (topic, qs) ->
                val tTotal = qs.size
                val tCorrect = qs.count { it.markStatus == MarkStatus.CORRECT }
                val tWrong = qs.count { it.markStatus == MarkStatus.WRONG }
                val tSkipped = (tTotal - tCorrect - tWrong).coerceAtLeast(0)
                val tAcc = if (tTotal > 0) ((tCorrect * 100.0) / tTotal).toInt() else 0
                val prev = existingMap[topic.lowercase().trim()]
                val sev = when {
                    tAcc < 40 || (tWrong >= 2 && tAcc < 50) -> "CRITICAL"
                    tAcc < 70 -> "NEEDS_WORK"
                    tAcc < 85 -> "MODERATE"
                    else -> "STRONG"
                }
                WeakTopicItem(
                    topic = topic,
                    totalQuestions = tTotal,
                    correctCount = tCorrect,
                    wrongCount = tWrong,
                    skippedCount = tSkipped,
                    accuracyPercent = tAcc,
                    severity = sev,
                    mistakePattern = prev?.mistakePattern ?: "Reviewed $tWrong wrong and $tSkipped skipped out of $tTotal questions.",
                    recommendation = prev?.recommendation ?: "Practice targeted problems on $topic."
                )
            }
            .sortedWith(compareBy<WeakTopicItem> { it.accuracyPercent }.thenByDescending { it.wrongCount })

        val updatedReport = report.copy(
            totalQuestions = totalQ,
            correctCount = correctCount,
            wrongCount = wrongCount,
            skippedCount = skippedCount,
            accuracyPercent = accuracy,
            weakTopicsJson = encodeWeakTopics(recalculatedTopics)
        )
        dao.updateQuestionAndReport(
            question = updatedTarget,
            report = updatedReport
        )
        cloudSync?.let { sync ->
            repoScope.launch {
                sync.syncQuestionMarkAndReportStats(updatedReport, updatedTarget)
            }
        }
    }

    suspend fun deleteReport(reportId: Long) {
        val cloudId = dao.getReportByIdOnce(reportId)?.cloudId
        dao.deleteReport(reportId)
        if (!cloudId.isNullOrBlank()) {
            cloudSync?.let { sync ->
                repoScope.launch { sync.deleteRemoteReport(cloudId) }
            }
        }
    }

    suspend fun insertChatMessage(message: ChatMessageEntity): Long {
        if (message.cloudId.isNotBlank()) {
            val existingByCloud = dao.getChatMessageByCloudIdOnce(message.cloudId)
            if (existingByCloud != null) {
                return existingByCloud.id
            }
        }
        val normContent = DataDeduplicator.normalizeText(message.content)
        val existingSemantic = dao.getAllChatMessagesOnce().firstOrNull { prev ->
            prev.role == message.role &&
                DataDeduplicator.normalizeText(prev.content) == normContent &&
                kotlin.math.abs(prev.timestamp - message.timestamp) <= 120_000L
        }
        if (existingSemantic != null) {
            return existingSemantic.id
        }

        val insertedId = dao.insertChatMessage(message)
        cloudSync?.let { sync ->
            repoScope.launch {
                val reportCloudId = message.reportId?.let { rid ->
                    dao.getReportByIdOnce(rid)?.cloudId
                }.orEmpty()
                sync.syncChatMessage(message.copy(id = insertedId), reportCloudId)
            }
        }
        return insertedId
    }

    suspend fun clearChatHistory() {
        dao.clearChatHistory()
        cloudSync?.let { sync ->
            repoScope.launch { sync.clearRemoteChats() }
        }
    }

    fun encodeWeakTopics(items: List<WeakTopicItem>): String = weakTopicsAdapter.toJson(items)

    fun decodeWeakTopics(json: String): List<WeakTopicItem> =
        runCatching { weakTopicsAdapter.fromJson(json) }.getOrNull().orEmpty()

    fun encodeStudyPlan(steps: List<StudyPlanStep>): String = studyPlanAdapter.toJson(steps)

    fun decodeStudyPlan(json: String): List<StudyPlanStep> =
        runCatching { studyPlanAdapter.fromJson(json) }.getOrNull().orEmpty()

    /**
     * Streams the picked PDF URI in 8 KB chunks straight into cacheDir/shared_pdfs/
     * instead of allocating up to 18 MB x 2 ByteArrays on the JVM heap.
     */
    suspend fun readPdfFromUri(uri: Uri): Result<PdfDocumentPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            var displayName = "document.pdf"
            var reportedSize = -1L

            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx != -1) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            if (reportedSize > MAX_PDF_BYTES) {
                throw IllegalArgumentException(
                    "$displayName is larger than 18 MB. Please upload a smaller PDF."
                )
            }

            val sharedDir = File(appContext.cacheDir, "shared_pdfs").apply { mkdirs() }
            val rawSafe = displayName.replace(SAFE_FILE_NAME_REGEX, "_").ifBlank { "document.pdf" }
            val safeName = if (rawSafe.lowercase().endsWith(".pdf")) rawSafe else "$rawSafe.pdf"
            val cachedFile = File(sharedDir, "picked_${System.currentTimeMillis()}_$safeName")

            var totalBytes = 0L
            try {
                val input = resolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open selected PDF file.")
                input.use { stream ->
                    FileOutputStream(cachedFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            val read = stream.read(buffer)
                            if (read == -1) break
                            totalBytes += read
                            if (totalBytes > MAX_PDF_BYTES) {
                                throw IllegalArgumentException(
                                    "$displayName (${totalBytes / (1024 * 1024)} MB) exceeds the 18 MB inline AI limit."
                                )
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                runCatching { cachedFile.delete() }
                throw t
            }

            if (totalBytes <= 0L) {
                runCatching { cachedFile.delete() }
                throw IllegalStateException("Selected PDF file is empty.")
            }

            PdfDocumentPayload(
                uriString = uri.toString(),
                fileName = displayName,
                sizeBytes = totalBytes,
                bytes = ByteArray(0),
                cachedFilePath = cachedFile.absolutePath
            )
        }
    }

    fun releaseCachedPdf(payload: PdfDocumentPayload?) {
        val path = payload?.cachedFilePath ?: return
        runCatching { File(path).delete() }
    }

    suspend fun cleanupStaleTempCaches(maxAgeMs: Long = 2 * 60 * 60 * 1000L) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        listOf("shared_pdfs", "shared_json").forEach { dirName ->
            val dir = File(appContext.cacheDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.lastModified() < cutoff) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    suspend fun readTextFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            resolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader().use { it.readText() }
            } ?: throw IllegalStateException("Could not open selected text file.")
        }
    }

    companion object {
        private const val MAX_PDF_BYTES = 18 * 1024 * 1024 // Safe margin under 20MB Gemini inline limit
        private val SAFE_FILE_NAME_REGEX = Regex("[^A-Za-z0-9._-]")
        const val PREFS_CHAPTER_CATALOG = "exampulse_chapter_catalog"
        const val KEY_CHAPTER_CATALOG_OVERRIDES = "chapter_catalog_overrides_json"

        fun readChapterCatalogOverrides(context: Context): ChapterCatalogOverrides {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_CHAPTER_CATALOG, Context.MODE_PRIVATE)
                .getString(KEY_CHAPTER_CATALOG_OVERRIDES, null)
            return ChapterCatalogOverridesCodec.decode(raw)
        }

        fun saveChapterCatalogOverrides(context: Context, overrides: ChapterCatalogOverrides) {
            val encoded = ChapterCatalogOverridesCodec.encode(overrides)
            context.applicationContext
                .getSharedPreferences(PREFS_CHAPTER_CATALOG, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CHAPTER_CATALOG_OVERRIDES, encoded)
                .apply()
        }
    }
}

