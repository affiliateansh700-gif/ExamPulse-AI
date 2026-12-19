package com.example.backup

import android.content.Context
import android.net.Uri
import android.util.JsonWriter
import androidx.room.withTransaction
import com.example.automation.AutoPilotCoordinator
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.AnalysisQueueEntity
import com.example.data.local.AppDatabase
import com.example.data.local.ChapterReviewEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DataDeduplicator
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.QueueStatus
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.effectiveTestDateMillis
import com.example.data.repository.ExamRepository
import com.example.data.review.ChapterCatalogOverrides
import com.example.data.review.ChapterCatalogOverridesCodec
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.io.Writer
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val BACKUP_FORMAT_TAG = "EXAMPULSE_FULL_BACKUP"
private const val BACKUP_VERSION = 1
private const val PREFS_PROMPT = "exampulse_chatgpt_prompt_prefs"
private const val KEY_CUSTOM_PROMPT = "custom_chatgpt_prompt_template"
private const val PREFS_AUTOPILOT = "exampulse_autopilot_prefs"
private const val KEY_WATCHED_TREE_URI = "watched_folder_tree_uri"
private const val KEY_PROCESSED_FILES = "processed_saf_file_keys"

data class BackupRestoreSummary(
    val reportsCount: Int,
    val questionsCount: Int,
    val chatMessagesCount: Int,
    val chapterReviewsCount: Int,
    val queueItemsCount: Int
)

object AppBackupManager {

    suspend fun exportFullBackupJson(
        context: Context,
        database: AppDatabase
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sw = StringWriter(8192)
            writeFullBackupToWriter(context.applicationContext, sw, database)
            sw.toString()
        }
    }

    suspend fun writeBackupToUri(
        context: Context,
        uri: Uri,
        database: AppDatabase
    ): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            appCtx.contentResolver.openOutputStream(uri)?.use { stream ->
                BufferedWriter(OutputStreamWriter(stream, StandardCharsets.UTF_8), 16 * 1024).use { writer ->
                    val summary = writeFullBackupToWriter(appCtx, writer, database)
                    writer.flush()
                    summary
                }
            } ?: throw IllegalStateException("Could not open backup destination file for writing.")
        }
    }

    private suspend fun writeFullBackupToWriter(
        appCtx: Context,
        out: Writer,
        database: AppDatabase
    ): BackupRestoreSummary {
        val dao = database.examPulseDao()
        val reports = dao.getAllReportsOnce()
        val questionsByReport = dao.getAllQuestionsOnce().groupBy { it.reportId }
        val chatMessages = dao.getAllChatMessagesOnce()
        val queueItems = dao.getAllQueueItemsOnce()
        val chapterReviews = dao.getAllChapterReviewsOnce()

        val promptPrefs = appCtx.getSharedPreferences(PREFS_PROMPT, Context.MODE_PRIVATE)
        val autopilotPrefs = appCtx.getSharedPreferences(PREFS_AUTOPILOT, Context.MODE_PRIVATE)

        var totalQuestionsExported = 0
        val json = JsonWriter(out)
        json.beginObject()
        json.name("backupFormat").value(BACKUP_FORMAT_TAG)
        json.name("backupVersion").value(BACKUP_VERSION)
        json.name("appName").value("ExamPulse AI")
        json.name("exportedAtEpochMs").value(System.currentTimeMillis())

        json.name("reports")
        json.beginArray()
        reports.forEach { report ->
            val questions = questionsByReport[report.id].orEmpty()
            totalQuestionsExported += questions.size
            val effectiveTestDate = report.effectiveTestDateMillis()
            json.beginObject()
            json.name("id").value(report.id)
            json.name("cloudId").value(report.cloudId)
            json.name("title").value(report.title)
            json.name("subject").value(report.subject)
            json.name("createdAt").value(report.createdAt)
            json.name("testDate").value(effectiveTestDate)
            json.name("testDateIso").value(TestDateParser.formatIsoDate(effectiveTestDate))
            json.name("testDateFormatted").value(TestDateParser.formatMediumDate(effectiveTestDate))
            json.name("testDateEpochMs").value(effectiveTestDate)
            json.name("questionPaperName").value(report.questionPaperName)
            json.name("answerKeyName").value(report.answerKeyName)
            json.name("totalQuestions").value(report.totalQuestions)
            json.name("correctCount").value(report.correctCount)
            json.name("wrongCount").value(report.wrongCount)
            json.name("skippedCount").value(report.skippedCount)
            json.name("accuracyPercent").value(report.accuracyPercent.takeIf { it.isFinite() } ?: 0.0)
            json.name("summaryInsight").value(report.summaryInsight)
            json.name("weakTopicsJson").value(report.weakTopicsJson)
            json.name("studyPlanJson").value(report.studyPlanJson)
            json.name("aiEngineUsed").value(report.aiEngineUsed)
            json.name("questions")
            json.beginArray()
            questions.forEach { q ->
                json.beginObject()
                json.name("id").value(q.id)
                json.name("questionNumber").value(q.questionNumber)
                json.name("questionText").value(q.questionSummary)
                json.name("question").value(q.questionSummary)
                json.name("questionSummary").value(q.questionSummary)
                json.name("topic").value(q.topic)
                json.name("difficulty").value(q.difficulty)
                json.name("officialAnswer").value(q.officialAnswer)
                json.name("markStatus").value(q.markStatus.name)
                json.name("explanation").value(q.explanation)
                json.name("diagramSpec").value(q.diagramSpec)
                json.endObject()
            }
            json.endArray()
            json.endObject()
        }
        json.endArray()

        json.name("chatMessages")
        json.beginArray()
        chatMessages.forEach { msg ->
            json.beginObject()
            json.name("id").value(msg.id)
            json.name("cloudId").value(msg.cloudId)
            if (msg.reportId != null) json.name("reportId").value(msg.reportId) else json.name("reportId").nullValue()
            json.name("role").value(msg.role)
            json.name("content").value(msg.content)
            json.name("engineUsed").value(msg.engineUsed)
            json.name("timestamp").value(msg.timestamp)
            json.endObject()
        }
        json.endArray()

        json.name("analysisQueue")
        json.beginArray()
        queueItems.forEach { item ->
            json.beginObject()
            json.name("id").value(item.id)
            json.name("title").value(item.title)
            json.name("subject").value(item.subject)
            json.name("questionPaperFileName").value(item.questionPaperFileName)
            json.name("questionPaperFilePath").value(item.questionPaperFilePath)
            json.name("answerKeyFileName").value(item.answerKeyFileName)
            json.name("answerKeyFilePath").value(item.answerKeyFilePath)
            json.name("status").value(item.status.name)
            if (item.userMarksJson != null) json.name("userMarksJson").value(item.userMarksJson) else json.name("userMarksJson").nullValue()
            json.name("totalQuestions").value(item.totalQuestions)
            json.name("retryCount").value(item.retryCount)
            json.name("statusDetail").value(item.statusDetail)
            json.name("queuedAt").value(item.queuedAt)
            if (item.completedAt != null) json.name("completedAt").value(item.completedAt) else json.name("completedAt").nullValue()
            if (item.generatedReportId != null) json.name("generatedReportId").value(item.generatedReportId) else json.name("generatedReportId").nullValue()
            json.endObject()
        }
        json.endArray()

        json.name("chapterReviews")
        json.beginArray()
        chapterReviews.forEach { rev ->
            json.beginObject()
            json.name("chapterId").value(rev.chapterId)
            json.name("chapterName").value(rev.chapterName)
            json.name("classLevel").value(rev.classLevel)
            json.name("subject").value(rev.subject)
            json.name("weakTopicsJson").value(rev.weakTopicsJson)
            json.name("reviseTopicsJson").value(rev.reviseTopicsJson)
            json.name("practiceQuestionsCount").value(rev.practiceQuestionsCount)
            json.name("rawJson").value(rev.rawJson)
            json.name("updatedAt").value(rev.updatedAt)
            json.endObject()
        }
        json.endArray()

        json.name("preferences")
        json.beginObject()
        json.name("selectedAiEngine").value(GeminiAutomationBridge.getSavedAiEngine(appCtx))
        val customPrompt = promptPrefs.getString(KEY_CUSTOM_PROMPT, null)
        if (customPrompt != null) json.name("customPromptTemplate").value(customPrompt) else json.name("customPromptTemplate").nullValue()
        val watchedUri = autopilotPrefs.getString(KEY_WATCHED_TREE_URI, null)
        if (watchedUri != null) json.name("watchedFolderTreeUri").value(watchedUri) else json.name("watchedFolderTreeUri").nullValue()
        val processedKeys = autopilotPrefs.getStringSet(KEY_PROCESSED_FILES, emptySet()).orEmpty()
        json.name("processedSafFileKeys")
        json.beginArray()
        processedKeys.forEach { json.value(it) }
        json.endArray()
        val catalogOverrides = ExamRepository.readChapterCatalogOverrides(appCtx)
        json.name("chapterCatalogOverrides")
        writeJsonObject(json, ChapterCatalogOverridesCodec.encodeToJsonObject(catalogOverrides))
        json.endObject()

        json.endObject()
        json.flush()

        return BackupRestoreSummary(
            reportsCount = reports.size,
            questionsCount = totalQuestionsExported,
            chatMessagesCount = chatMessages.size,
            chapterReviewsCount = chapterReviews.size,
            queueItemsCount = queueItems.size
        )
    }

    private fun writeJsonObject(writer: JsonWriter, obj: JSONObject) {
        writer.beginObject()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            writer.name(key)
            writeJsonValue(writer, obj.opt(key))
        }
        writer.endObject()
    }

    private fun writeJsonArray(writer: JsonWriter, arr: JSONArray) {
        writer.beginArray()
        for (i in 0 until arr.length()) {
            writeJsonValue(writer, arr.opt(i))
        }
        writer.endArray()
    }

    private fun writeJsonValue(writer: JsonWriter, value: Any?) {
        when (value) {
            null, JSONObject.NULL -> writer.nullValue()
            is JSONObject -> writeJsonObject(writer, value)
            is JSONArray -> writeJsonArray(writer, value)
            is Boolean -> writer.value(value)
            is Int -> writer.value(value)
            is Long -> writer.value(value)
            is Double -> writer.value(value)
            is Float -> writer.value(value.toDouble())
            is Number -> writer.value(value)
            else -> writer.value(value.toString())
        }
    }

    suspend fun restoreFullBackupJson(
        context: Context,
        rawJson: String,
        database: AppDatabase
    ): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = rawJson.trim()
            if (clean.isBlank()) {
                throw IllegalArgumentException("Backup file is empty.")
            }
            val root = JSONObject(clean)
            val format = root.optString("backupFormat")
            val hasKnownSections = format == BACKUP_FORMAT_TAG ||
                root.has("reports") ||
                root.has("chapterReviews")
            if (!hasKnownSections) {
                throw IllegalArgumentException("Selected file is not a valid ExamPulse full backup JSON.")
            }

            val dao = database.examPulseDao()
            val reportIdMap = mutableMapOf<Long, Long>()
            var restoredReports = 0
            var restoredQuestions = 0
            var restoredChats = 0
            var restoredReviews = 0
            var restoredQueue = 0

            val reportsArr = root.optJSONArray("reports") ?: JSONArray()
            val chatArr = root.optJSONArray("chatMessages") ?: JSONArray()
            val queueArr = root.optJSONArray("analysisQueue") ?: JSONArray()
            val reviewsArr = root.optJSONArray("chapterReviews") ?: JSONArray()

            val parsedReports = mutableListOf<Triple<Long, TestReportEntity, List<QuestionAnalysisEntity>>>()
            for (i in 0 until reportsArr.length()) {
                val rObj = reportsArr.getJSONObject(i)
                val oldId = rObj.optLong("id", 0L)
                val title = rObj.optString("title", "Restored Test")
                val createdAt = rObj.optLong("createdAt", System.currentTimeMillis())
                val testDateVal = rObj.optLong("testDate", 0L).takeIf { it > 0L }
                    ?: TestDateParser.extractDateFromJson(rObj)
                    ?: createdAt
                val totalQ = rObj.optInt("totalQuestions", 0)
                val rawCloudId = rObj.optString("cloudId").trim()
                val effectiveCloudId = rawCloudId.ifBlank {
                    DataDeduplicator.deterministicUuid("backup_rep|$title|$createdAt|$totalQ")
                }
                val entity = TestReportEntity(
                    id = (i + 1).toLong(),
                    title = title,
                    subject = rObj.optString("subject", "General"),
                    createdAt = createdAt,
                    questionPaperName = rObj.optString("questionPaperName", "Question Paper.pdf"),
                    answerKeyName = rObj.optString("answerKeyName", "Answer Key.pdf"),
                    totalQuestions = totalQ,
                    correctCount = rObj.optInt("correctCount", 0),
                    wrongCount = rObj.optInt("wrongCount", 0),
                    skippedCount = rObj.optInt("skippedCount", 0),
                    accuracyPercent = rObj.optDouble("accuracyPercent", 0.0),
                    summaryInsight = rObj.optString("summaryInsight", ""),
                    weakTopicsJson = rObj.optString("weakTopicsJson", "[]"),
                    studyPlanJson = rObj.optString("studyPlanJson", "[]"),
                    aiEngineUsed = rObj.optString("aiEngineUsed", "Backup Restore"),
                    testDate = testDateVal,
                    cloudId = effectiveCloudId
                )

                val qList = mutableListOf<QuestionAnalysisEntity>()
                val qArr = rObj.optJSONArray("questions") ?: JSONArray()
                for (j in 0 until qArr.length()) {
                    val qObj = qArr.getJSONObject(j)
                    val statusStr = qObj.optString("markStatus", MarkStatus.UNMARKED.name)
                    val markStatus = runCatching { MarkStatus.valueOf(statusStr) }
                        .getOrDefault(MarkStatus.UNMARKED)
                    qList.add(
                        QuestionAnalysisEntity(
                            id = 0L,
                            reportId = entity.id,
                            questionNumber = qObj.optInt("questionNumber", j + 1),
                            questionSummary = qObj.optString("questionText")
                                .ifBlank { qObj.optString("question") }
                                .ifBlank { qObj.optString("questionSummary", "") },
                            topic = qObj.optString("topic", "General"),
                            difficulty = qObj.optString("difficulty", "Medium"),
                            officialAnswer = qObj.optString("officialAnswer", "-"),
                            markStatus = markStatus,
                            explanation = qObj.optString("explanation", ""),
                            diagramSpec = qObj.optString("diagramSpec", "")
                        )
                    )
                }
                parsedReports.add(Triple(oldId, entity, qList.distinctBy { it.questionNumber }))
            }

            // Deduplicate parsed reports before writing into Room
            val tempQsMap = parsedReports.associate { it.second.id to it.third }
            val tempReports = parsedReports.map { it.second }
            val dedupePlans = DataDeduplicator.planReportDeduplication(tempReports, tempQsMap)
            val removedTempIds = dedupePlans.flatMap { it.redundantReportIds }.toSet()
            val mergedQsByTempId = dedupePlans.associate { it.canonicalReport.id to it.mergedQuestions }
            val canonicalByTempId = dedupePlans.associate { it.canonicalReport.id to it.canonicalReport }
            val aliasOldIdsByTempId = mutableMapOf<Long, MutableList<Long>>()
            parsedReports.forEach { (oldId, entity, _) ->
                if (oldId > 0L) {
                    aliasOldIdsByTempId.getOrPut(entity.id) { mutableListOf() }.add(oldId)
                }
            }
            dedupePlans.forEach { plan ->
                val list = aliasOldIdsByTempId.getOrPut(plan.canonicalReport.id) { mutableListOf() }
                plan.redundantReportIds.forEach { dupTempId ->
                    list.addAll(aliasOldIdsByTempId[dupTempId].orEmpty())
                }
            }

            val parsedChats = mutableListOf<ChatMessageEntity>()
            for (i in 0 until chatArr.length()) {
                val cObj = chatArr.getJSONObject(i)
                val oldReportId = if (cObj.isNull("reportId")) null else cObj.optLong("reportId")
                val role = cObj.optString("role", "USER")
                val content = cObj.optString("content", "")
                val ts = cObj.optLong("timestamp", System.currentTimeMillis())
                val rawCloudId = cObj.optString("cloudId").trim()
                val effectiveChatCloudId = rawCloudId.ifBlank {
                    DataDeduplicator.deterministicUuid("backup_msg|$role|$ts|${content.take(120)}")
                }
                parsedChats.add(
                    ChatMessageEntity(
                        id = (i + 1).toLong(),
                        reportId = oldReportId,
                        role = role,
                        content = content,
                        engineUsed = cObj.optString("engineUsed", "User"),
                        timestamp = ts,
                        cloudId = effectiveChatCloudId
                    )
                )
            }
            val (dupChatTempIds, _) = DataDeduplicator.planChatDeduplication(parsedChats)
            val dupChatTempIdSet = dupChatTempIds.toSet()

            database.withTransaction {
                dao.deleteAllQuestions()
                dao.deleteAllReports()
                dao.clearChatHistory()
                dao.deleteAllQueueItems()
                dao.deleteAllChapterReviews()

                for ((oldId, rawEntity, rawQs) in parsedReports) {
                    if (rawEntity.id in removedTempIds) continue
                    val entityToSave = (canonicalByTempId[rawEntity.id] ?: rawEntity).copy(id = 0L)
                    val qsToSave = mergedQsByTempId[rawEntity.id] ?: rawQs
                    val newReportId = dao.saveFullReport(entityToSave, qsToSave)
                    if (oldId > 0L) {
                        reportIdMap[oldId] = newReportId
                    }
                    aliasOldIdsByTempId[rawEntity.id].orEmpty().forEach { aliasOldId ->
                        reportIdMap[aliasOldId] = newReportId
                    }
                    restoredReports++
                    restoredQuestions += qsToSave.size
                }

                for (chat in parsedChats) {
                    if (chat.id in dupChatTempIdSet) continue
                    val mappedReportId = chat.reportId?.let { reportIdMap[it] ?: it }
                    dao.insertChatMessage(
                        chat.copy(
                            id = 0L,
                            reportId = mappedReportId
                        )
                    )
                    restoredChats++
                }

                for (i in 0 until queueArr.length()) {
                    val qObj = queueArr.getJSONObject(i)
                    val statusStr = qObj.optString("status", QueueStatus.QUEUED.name)
                    val qStatus = runCatching { QueueStatus.valueOf(statusStr) }
                        .getOrDefault(QueueStatus.QUEUED)
                    val oldGenId = if (qObj.isNull("generatedReportId")) null else qObj.optLong("generatedReportId")
                    val mappedGenId = oldGenId?.let { reportIdMap[it] ?: it }
                    dao.insertQueueItem(
                        AnalysisQueueEntity(
                            id = 0L,
                            title = qObj.optString("title", "Queued Test"),
                            subject = qObj.optString("subject", "General"),
                            questionPaperFileName = qObj.optString("questionPaperFileName", ""),
                            questionPaperFilePath = qObj.optString("questionPaperFilePath", ""),
                            answerKeyFileName = qObj.optString("answerKeyFileName", ""),
                            answerKeyFilePath = qObj.optString("answerKeyFilePath", ""),
                            status = qStatus,
                            userMarksJson = if (qObj.isNull("userMarksJson")) null else qObj.optString("userMarksJson"),
                            totalQuestions = qObj.optInt("totalQuestions", 0),
                            retryCount = qObj.optInt("retryCount", 0),
                            statusDetail = qObj.optString("statusDetail", "Restored"),
                            queuedAt = qObj.optLong("queuedAt", System.currentTimeMillis()),
                            completedAt = if (qObj.isNull("completedAt")) null else qObj.optLong("completedAt"),
                            generatedReportId = mappedGenId
                        )
                    )
                    restoredQueue++
                }

                for (i in 0 until reviewsArr.length()) {
                    val revObj = reviewsArr.getJSONObject(i)
                    val chapterId = revObj.optString("chapterId").ifBlank { continue }
                    dao.upsertChapterReview(
                        ChapterReviewEntity(
                            chapterId = chapterId,
                            chapterName = revObj.optString("chapterName", chapterId),
                            classLevel = revObj.optString("classLevel", "11th"),
                            subject = revObj.optString("subject", "Physics"),
                            weakTopicsJson = revObj.optString("weakTopicsJson", "[]"),
                            reviseTopicsJson = revObj.optString("reviseTopicsJson", "[]"),
                            practiceQuestionsCount = revObj.optInt("practiceQuestionsCount", 0),
                            rawJson = revObj.optString("rawJson", ""),
                            updatedAt = revObj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                    restoredReviews++
                }
            }

            // Restore SharedPreferences (AI engine, Custom Prompt, AutoPilot Watched Folder & Processed Keys)
            val prefsObj = root.optJSONObject("preferences")
            if (prefsObj != null) {
                val engine = prefsObj.optString("selectedAiEngine").ifBlank { "ChatGPT" }
                GeminiAutomationBridge.saveAiEngine(context, engine)

                if (prefsObj.isNull("customPromptTemplate")) {
                    GeminiAutomationBridge.resetChatGptPromptTemplate(context)
                } else {
                    val customPrompt = prefsObj.optString("customPromptTemplate")
                    if (customPrompt.isNotBlank()) {
                        GeminiAutomationBridge.saveChatGptPromptTemplate(context, customPrompt)
                    } else {
                        GeminiAutomationBridge.resetChatGptPromptTemplate(context)
                    }
                }

                val autopilotPrefs = context.getSharedPreferences(PREFS_AUTOPILOT, Context.MODE_PRIVATE)
                val editor = autopilotPrefs.edit()
                if (prefsObj.isNull("watchedFolderTreeUri")) {
                    editor.remove(KEY_WATCHED_TREE_URI)
                } else {
                    val treeUri = prefsObj.optString("watchedFolderTreeUri")
                    if (treeUri.isNotBlank()) editor.putString(KEY_WATCHED_TREE_URI, treeUri)
                    else editor.remove(KEY_WATCHED_TREE_URI)
                }
                val processedArr = prefsObj.optJSONArray("processedSafFileKeys")
                if (processedArr != null) {
                    val keySet = mutableSetOf<String>()
                    for (i in 0 until processedArr.length()) {
                        val k = processedArr.optString(i)
                        if (k.isNotBlank()) keySet.add(k)
                    }
                    editor.putStringSet(KEY_PROCESSED_FILES, keySet)
                }
                editor.apply()
                AutoPilotCoordinator.initialize(context)

                val catalogObj = prefsObj.optJSONObject("chapterCatalogOverrides")
                val overrides = if (catalogObj != null) {
                    ChapterCatalogOverridesCodec.decodeFromJsonObject(catalogObj)
                } else {
                    ChapterCatalogOverrides()
                }
                ExamRepository.saveChapterCatalogOverrides(context, overrides)
            }

            BackupRestoreSummary(
                reportsCount = restoredReports,
                questionsCount = restoredQuestions,
                chatMessagesCount = restoredChats,
                chapterReviewsCount = restoredReviews,
                queueItemsCount = restoredQueue
            )
        }
    }
}
