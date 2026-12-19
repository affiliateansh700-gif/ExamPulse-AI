package com.example.queue

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.AppJson
import com.example.ai.AiOrchestrator
import com.example.ai.PdfDocumentPayload
import com.example.data.local.AnalysisQueueEntity
import com.example.data.local.ExamPulseDao
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.QueueStatus
import com.example.data.local.StudyPlanStep
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.data.repository.ExamRepository
import com.example.reminder.SundayReminderManager
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "AnalysisQueueManager"

class AnalysisQueueManager(
    context: Context,
    private val dao: ExamPulseDao,
    private val examRepository: ExamRepository,
    private val aiOrchestrator: AiOrchestrator,
    moshi: Moshi = AppJson.moshi
) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val processMutex = Mutex()
    private var watcherJob: Job? = null

    private val marksType = Types.newParameterizedType(
        Map::class.java,
        Int::class.javaObjectType,
        String::class.java
    )
    private val marksAdapter = moshi.adapter<Map<Int, String>>(marksType)

    val allQueueItems: Flow<List<AnalysisQueueEntity>> = dao.getAllQueueItems()

    fun triggerIfPending(initialDelayMs: Long = 0L) {
        // Cloud-first mode: no idle background queue polling loops.
    }

    fun triggerProcessQueue(initialDelayMs: Long = 0L) {
        if (watcherJob?.isActive == true) return
        watcherJob = scope.launch {
            if (initialDelayMs > 0L) {
                delay(initialDelayMs)
            }
            try {
                processPendingItems()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error in on-demand queue run", e)
            }
        }
    }

    suspend fun enqueueTest(
        title: String,
        subject: String,
        questionPaper: PdfDocumentPayload,
        answerKey: PdfDocumentPayload,
        marks: Map<Int, MarkStatus> = emptyMap()
    ): Long = withContext(Dispatchers.IO) {
        val queueDir = File(context.filesDir, "queued_pdfs").apply { mkdirs() }
        val ts = System.currentTimeMillis()
        val qpFile = File(queueDir, "qp_${ts}.pdf").also { copyPayloadToFile(questionPaper, it) }
        val akFile = File(queueDir, "ak_${ts}.pdf").also { copyPayloadToFile(answerKey, it) }

        val serializedMarks = if (marks.isNotEmpty()) {
            marksAdapter.toJson(marks.mapKeys { it.key }.mapValues { it.value.name })
        } else null

        val entity = AnalysisQueueEntity(
            title = title.ifBlank { questionPaper.fileName.removeSuffix(".pdf") },
            subject = subject.ifBlank { "General Test" },
            questionPaperFileName = questionPaper.fileName,
            questionPaperFilePath = qpFile.absolutePath,
            answerKeyFileName = answerKey.fileName,
            answerKeyFilePath = akFile.absolutePath,
            status = QueueStatus.QUEUED,
            userMarksJson = serializedMarks,
            statusDetail = "Queued for background analysis"
        )
        val id = dao.insertQueueItem(entity)
        Log.d(TAG, "Queued test paper with id $id: $title")
        triggerProcessQueue()
        id
    }

    private fun copyPayloadToFile(payload: PdfDocumentPayload, dest: File) {
        val cachedPath = payload.cachedFilePath
        if (!cachedPath.isNullOrBlank()) {
            val cached = File(cachedPath)
            if (cached.exists() && cached.length() > 0L) {
                cached.inputStream().use { input ->
                    dest.outputStream().use { output -> input.copyTo(output, 8 * 1024) }
                }
                return
            }
        }
        if (payload.bytes.isNotEmpty()) {
            dest.writeBytes(payload.bytes)
            return
        }
        if (payload.uriString.isNotBlank()) {
            context.contentResolver.openInputStream(Uri.parse(payload.uriString))?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output, 8 * 1024) }
            }
        }
    }

    private suspend fun processPendingItems(): Boolean = processMutex.withLock {
        if (dao.countRetryableQueueItems() == 0) return false
        val pending = dao.getRetryableQueueItems()
        if (pending.isEmpty()) return false

        for (item in pending) {
            processQueueItem(item)
        }
        dao.countRetryableQueueItems() > 0
    }

    suspend fun processQueueItem(item: AnalysisQueueEntity) = withContext(Dispatchers.IO) {
        val qpFile = File(item.questionPaperFilePath)
        val akFile = File(item.answerKeyFilePath)

        if (!qpFile.exists() || !akFile.exists()) {
            dao.updateQueueStatus(item.id, QueueStatus.FAILED, "PDF files could not be located on disk.")
            return@withContext
        }

        dao.updateQueueStatus(item.id, QueueStatus.PROCESSING, "Reading PDFs and extracting questions with AI…")

        try {
            val qpPayload = PdfDocumentPayload(
                uriString = "file://${qpFile.absolutePath}",
                fileName = item.questionPaperFileName,
                sizeBytes = qpFile.length(),
                bytes = ByteArray(0),
                cachedFilePath = qpFile.absolutePath
            )
            val akPayload = PdfDocumentPayload(
                uriString = "file://${akFile.absolutePath}",
                fileName = item.answerKeyFileName,
                sizeBytes = akFile.length(),
                bytes = ByteArray(0),
                cachedFilePath = akFile.absolutePath
            )

            // Step 1: Extract questions (bytes streamed on demand without keeping both PDFs pinned)
            val extractResult = aiOrchestrator.extractTestPaper(qpPayload, akPayload)
            val paper = extractResult.data

            // Restore user marks or default
            val marks: Map<Int, MarkStatus> = if (!item.userMarksJson.isNullOrBlank()) {
                val rawMap = runCatching { marksAdapter.fromJson(item.userMarksJson) }.getOrNull().orEmpty()
                rawMap.mapKeys { it.key }.mapValues {
                    runCatching { MarkStatus.valueOf(it.value) }.getOrDefault(MarkStatus.UNMARKED)
                }
            } else {
                paper.questions.associate { it.questionNumber to MarkStatus.UNMARKED }
            }

            dao.updateQueueStatus(item.id, QueueStatus.PROCESSING, "Synthesizing weakling diagnostics and solutions…")

            // Step 2: Generate diagnostic report
            val diagnosticResult = aiOrchestrator.generateDiagnosticReport(
                title = item.title,
                subject = paper.detectedSubject.ifBlank { item.subject },
                extractedPaper = paper,
                marks = marks
            )
            val payload = diagnosticResult.data

            val totalQ = paper.questions.size
            val correctCount = paper.questions.count { marks[it.questionNumber] == MarkStatus.CORRECT }
            val wrongCount = paper.questions.count { marks[it.questionNumber] == MarkStatus.WRONG }
            val skippedCount = (totalQ - correctCount - wrongCount).coerceAtLeast(0)
            val accuracy = if (totalQ > 0) (correctCount * 100.0) / totalQ else 0.0

            val aiTopicMap = payload.weakTopics.associateBy { it.topic.lowercase().trim() }
            val groupedByTopic = paper.questions.groupBy { it.topic.ifBlank { "General" } }

            val weakTopicItems = groupedByTopic.map { (topic, topicQuestions) ->
                val tTotal = topicQuestions.size
                val tCorrect = topicQuestions.count { marks[it.questionNumber] == MarkStatus.CORRECT }
                val tWrong = topicQuestions.count { marks[it.questionNumber] == MarkStatus.WRONG }
                val tSkipped = tTotal - tCorrect - tWrong
                val tAcc = if (tTotal > 0) ((tCorrect * 100.0) / tTotal).toInt() else 0
                val aiTopic = aiTopicMap[topic.lowercase().trim()]
                val computedSeverity = when {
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
                    severity = aiTopic?.severity ?: computedSeverity,
                    mistakePattern = aiTopic?.mistakePattern ?: "Reviewed $tWrong wrong, $tSkipped skipped of $tTotal.",
                    recommendation = aiTopic?.recommendation ?: "Practice core problems in $topic."
                )
            }.sortedWith(compareBy<WeakTopicItem> { it.accuracyPercent }.thenByDescending { it.wrongCount })

            val studySteps = payload.studyPlan.sortedBy { it.priority }.map {
                StudyPlanStep(
                    priority = it.priority,
                    title = it.title,
                    actionDetail = it.actionDetail,
                    estimatedMinutes = it.estimatedMinutes.coerceAtLeast(5)
                )
            }

            val explanationMap = payload.questionExplanations.associateBy { it.questionNumber }

            val reportEntity = TestReportEntity(
                title = item.title,
                subject = paper.detectedSubject.ifBlank { item.subject },
                questionPaperName = item.questionPaperFileName,
                answerKeyName = item.answerKeyFileName,
                totalQuestions = totalQ,
                correctCount = correctCount,
                wrongCount = wrongCount,
                skippedCount = skippedCount,
                accuracyPercent = accuracy,
                summaryInsight = payload.summaryInsight,
                weakTopicsJson = examRepository.encodeWeakTopics(weakTopicItems),
                studyPlanJson = examRepository.encodeStudyPlan(studySteps),
                aiEngineUsed = diagnosticResult.engineLabel,
                testDate = TestDateParser.extractBestDateMillis(
                    item.title,
                    payload.summaryInsight,
                    item.questionPaperFileName,
                    item.answerKeyFileName
                ) ?: 0L
            )

            val questionEntities = paper.questions.map { q ->
                val status = marks[q.questionNumber] ?: MarkStatus.UNMARKED
                val explanationText = explanationMap[q.questionNumber]?.explanation
                    ?: "Official Answer: ${q.officialAnswer}. Review the key concept of ${q.topic}."
                QuestionAnalysisEntity(
                    reportId = 0,
                    questionNumber = q.questionNumber,
                    questionSummary = q.questionSummary,
                    topic = q.topic,
                    difficulty = q.difficulty,
                    officialAnswer = q.officialAnswer,
                    markStatus = status,
                    explanation = explanationText
                )
            }

            val savedReportId = examRepository.saveFullReport(reportEntity, questionEntities)

            // Mark complete in queue
            val updated = item.copy(
                status = QueueStatus.COMPLETED,
                totalQuestions = totalQ,
                statusDetail = "Completed with ${diagnosticResult.engineLabel}",
                completedAt = System.currentTimeMillis(),
                generatedReportId = savedReportId
            )
            dao.updateQueueItem(updated)

            // Clean up temporary queued files
            runCatching { qpFile.delete() }
            runCatching { akFile.delete() }

            // Notify user that queued test is done!
            SundayReminderManager.sendImmediateSundayNotification(
                context = context,
                customTitle = "✅ Test Analysis Complete!",
                customBody = "\"${item.title}\" has been analyzed. Tap to view your weaklings and report."
            )

            Log.i(TAG, "Queue item ${item.id} successfully processed into report $savedReportId")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: "Analysis failed"
            val isLimit = errMsg.contains("limit", ignoreCase = true) ||
                errMsg.contains("quota", ignoreCase = true) ||
                errMsg.contains("429") ||
                errMsg.contains("RESOURCE_EXHAUSTED")

            val newStatus = if (isLimit) QueueStatus.WAITING_FOR_LIMITS else QueueStatus.FAILED
            val detail = if (isLimit) {
                "Waiting for Cloud AI quota (will auto-retry in background)"
            } else {
                "Error: ${errMsg.take(80)}"
            }

            val updated = item.copy(
                status = newStatus,
                retryCount = item.retryCount + 1,
                statusDetail = detail
            )
            dao.updateQueueItem(updated)
            Log.w(TAG, "Queue item ${item.id} failed: $errMsg (Status: $newStatus)")
        }
    }

    suspend fun retryQueueItem(id: Long) = withContext(Dispatchers.IO) {
        val item = dao.getQueueItemById(id) ?: return@withContext
        val reset = item.copy(
            status = QueueStatus.QUEUED,
            statusDetail = "Manually retried by user"
        )
        dao.updateQueueItem(reset)
        triggerProcessQueue()
    }

    suspend fun deleteQueueItem(id: Long) = withContext(Dispatchers.IO) {
        val item = dao.getQueueItemById(id)
        if (item != null) {
            runCatching { File(item.questionPaperFilePath).delete() }
            runCatching { File(item.answerKeyFilePath).delete() }
            dao.deleteQueueItem(id)
        }
    }
}
