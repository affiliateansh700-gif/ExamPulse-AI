package com.example.data.remote

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.AppJson
import com.example.R
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.AppDatabase
import com.example.data.local.ChapterReviewEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DataDeduplicator
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.StudyPlanStep
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.data.repository.ExamRepository
import com.example.data.review.ChapterCatalogOverrides
import com.example.data.review.ChapterReviewJsonParser
import com.example.data.review.SyllabusChapter
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "CloudSyncRepository"
private const val PREFS_CLOUD_SYNC = "exampulse_cloud_sync_meta"
private const val KEY_SEEDED_UID_PREFIX = "seeded_uid_"
private val VALID_DOC_ID_REGEX = Regex("[^a-zA-Z0-9._-]")

data class CloudSyncStatus(
    val activeUid: String? = null,
    val isSyncing: Boolean = false,
    val lastSyncedAt: Long = 0L,
    val errorMessage: String? = null
)

class CloudSyncRepository(
    context: Context,
    private val databaseProvider: () -> AppDatabase,
    private val moshiProvider: () -> Moshi = { AppJson.moshi }
) {
    constructor(
        context: Context,
        database: AppDatabase,
        moshi: Moshi = AppJson.moshi
    ) : this(context, { database }, { moshi })

    private val appContext = context.applicationContext
    private val database: AppDatabase by lazy { databaseProvider() }
    private val dao by lazy { database.examPulseDao() }
    private val moshi: Moshi by lazy { moshiProvider() }
    private val auth: FirebaseAuth by lazy { Firebase.auth }
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }
    private val metaPrefs by lazy {
        appContext.getSharedPreferences(PREFS_CLOUD_SYNC, Context.MODE_PRIVATE)
    }

    private val weakTopicsType = Types.newParameterizedType(List::class.java, WeakTopicItem::class.java)
    private val weakTopicsAdapter by lazy { moshi.adapter<List<WeakTopicItem>>(weakTopicsType) }
    private val studyPlanType = Types.newParameterizedType(List::class.java, StudyPlanStep::class.java)
    private val studyPlanAdapter by lazy { moshi.adapter<List<StudyPlanStep>>(studyPlanType) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val roomWriteMutex = Mutex()
    private val syncMutex = Mutex()
    private var activeSyncJob: Job? = null
    private val fetchedQuestionReportIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var activeSyncUid: String? = null

    @Volatile
    private var initialSeedCompletedUid: String? = null

    @Volatile
    private var lastCompletedSyncUid: String? = null

    @Volatile
    private var cleanupPerformedForUid: String? = null

    private val _syncStatus = MutableStateFlow(CloudSyncStatus())
    val syncStatus: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    var onRemoteCatalogOverridesApplied: ((ChapterCatalogOverrides) -> Unit)? = null
    var onLocalDataWiped: (() -> Unit)? = null

    fun currentUid(): String? = auth.currentUser?.uid

    /**
     * Performs a single one-shot cloud sync when the user opens the app (zero idle background listeners).
     */
    fun startSync(uid: String) {
        if (uid.isBlank()) return
        if (activeSyncUid == uid && (activeSyncJob?.isActive == true || lastCompletedSyncUid == uid)) {
            return
        }
        stopSync()
        activeSyncUid = uid
        cleanupPerformedForUid = null
        fetchedQuestionReportIds.clear()
        triggerOneShotSync(uid = uid, runSeedIfNeeded = true)
    }

    /**
     * Manually refreshes all user data from Firebase Firestore on demand (e.g. Sync Now button).
     */
    fun refreshNow(targetUid: String? = activeSyncUid ?: currentUid()) {
        val uid = targetUid?.takeIf { it.isNotBlank() } ?: return
        activeSyncUid = uid
        triggerOneShotSync(uid = uid, runSeedIfNeeded = false)
    }

    private fun triggerOneShotSync(uid: String, runSeedIfNeeded: Boolean) {
        if (activeSyncJob?.isActive == true && activeSyncUid == uid) return
        _syncStatus.update {
            it.copy(activeUid = uid, isSyncing = true, errorMessage = null)
        }
        activeSyncJob = scope.launch {
            syncMutex.withLock {
                try {
                    if (runSeedIfNeeded) {
                        try {
                            seedPreLoginLocalDataIfNeeded(uid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Initial pre-login seed skipped/deferred: ${e.message}", e)
                        } finally {
                            if (activeSyncUid == uid) {
                                initialSeedCompletedUid = uid
                            }
                        }
                    } else if (activeSyncUid == uid) {
                        initialSeedCompletedUid = uid
                    }

                    if (activeSyncUid == uid) {
                        performOneShotCloudFetch(uid)
                        lastCompletedSyncUid = uid
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e.cause is CancellationException) throw e.cause as CancellationException
                    handleFirestoreError(e, OperationType.LIST, "users/$uid", auth)
                    _syncStatus.update {
                        it.copy(
                            activeUid = uid,
                            isSyncing = false,
                            errorMessage = userFriendlyFirestoreMessage(e)
                        )
                    }
                }
            }
        }
    }

    fun stopSync() {
        activeSyncUid = null
        initialSeedCompletedUid = null
        lastCompletedSyncUid = null
        cleanupPerformedForUid = null
        fetchedQuestionReportIds.clear()
        activeSyncJob?.cancel()
        activeSyncJob = null
        _syncStatus.value = CloudSyncStatus()
    }

    suspend fun wipeAllLocalData() {
        withContext(NonCancellable + Dispatchers.IO) {
            stopSync()
            roomWriteMutex.withLock {
                database.withTransaction {
                    dao.deleteAllQuestions()
                    dao.deleteAllReports()
                    dao.clearChatHistory()
                    dao.deleteAllQueueItems()
                    dao.deleteAllChapterReviews()
                }
            }
            ExamRepository.saveChapterCatalogOverrides(appContext, ChapterCatalogOverrides())
            GeminiAutomationBridge.saveAiEngine(appContext, "Cloud AI")
            GeminiAutomationBridge.resetChatGptPromptTemplate(appContext)
            onLocalDataWiped?.invoke()
        }
    }

    private suspend fun seedPreLoginLocalDataIfNeeded(uid: String) {
        val alreadySeeded = metaPrefs.getBoolean("$KEY_SEEDED_UID_PREFIX$uid", false)
        if (alreadySeeded) return

        val localReports = dao.getAllReportsOnce()
        val localChats = dao.getAllChatMessagesOnce()
        val localReviews = dao.getAllChapterReviewsOnce()
        val localOverrides = ExamRepository.readChapterCatalogOverrides(appContext)

        if (localReports.isNotEmpty() || localChats.isNotEmpty()) {
            // Reconcile local unsynced items against existing remote documents to avoid duplicates on re-login
            val remoteReportDtos = runCatching {
                db.collection("users").document(uid).collection("reports").get().awaitResult()
                    .documents.mapNotNull { doc ->
                        doc.toObject(TestReportDto::class.java)?.copy(docId = doc.id)
                    }
            }.getOrDefault(emptyList())

            val remoteChatDtos = runCatching {
                db.collection("users").document(uid).collection("chats").get().awaitResult()
                    .documents.mapNotNull { doc ->
                        doc.toObject(ChatMessageDto::class.java)?.copy(docId = doc.id)
                    }
            }.getOrDefault(emptyList())

            val remoteByCloudId = remoteReportDtos.associateBy { sanitizeDocId(it.docId) }
            val usedRemoteCloudIds = HashSet<String>()

            for (local in localReports) {
                val localCid = sanitizeDocId(local.cloudId)
                if (localCid in remoteByCloudId) {
                    usedRemoteCloudIds.add(localCid)
                    continue
                }
                val localQs = dao.getQuestionsForReportOnce(local.id)
                val semanticMatch = remoteReportDtos.firstOrNull { dto ->
                    val rCid = sanitizeDocId(dto.docId)
                    rCid !in usedRemoteCloudIds &&
                        DataDeduplicator.areReportsDuplicates(
                            toPlaceholderReportEntity(dto, rCid),
                            local,
                            emptyList(),
                            localQs
                        )
                }
                if (semanticMatch != null) {
                    val matchedCid = sanitizeDocId(semanticMatch.docId)
                    usedRemoteCloudIds.add(matchedCid)
                    roomWriteMutex.withLock {
                        if (dao.getReportByCloudIdOnce(matchedCid) == null) {
                            dao.updateReport(local.copy(cloudId = matchedCid))
                        }
                    }
                    // Push any richer local diagrams up to the matched cloud report instead of creating a second report
                    val richDiagramQuestions = localQs.filter { it.diagramSpec.isNotBlank() }
                    if (richDiagramQuestions.isNotEmpty()) {
                        syncQuestionDiagramsInternal(uid, matchedCid, local.copy(cloudId = matchedCid), richDiagramQuestions)
                    }
                }
            }

            val remoteChatByCid = remoteChatDtos.associateBy { sanitizeDocId(it.docId) }
            val usedRemoteChatCids = HashSet<String>()
            for (localMsg in localChats) {
                val localCid = sanitizeDocId(localMsg.cloudId)
                if (localCid in remoteChatByCid) {
                    usedRemoteChatCids.add(localCid)
                    continue
                }
                val normContent = DataDeduplicator.normalizeText(localMsg.content)
                val matchedRemoteChat = remoteChatDtos.firstOrNull { dto ->
                    val rCid = sanitizeDocId(dto.docId)
                    val rTs = dto.clientTimestamp.takeIf { it > 0L } ?: dto.createdAt?.toDate()?.time ?: 0L
                    rCid !in usedRemoteChatCids &&
                        dto.role == localMsg.role &&
                        DataDeduplicator.normalizeText(dto.content) == normContent &&
                        kotlin.math.abs(rTs - localMsg.timestamp) <= 120_000L
                }
                if (matchedRemoteChat != null) {
                    val matchedCid = sanitizeDocId(matchedRemoteChat.docId)
                    usedRemoteChatCids.add(matchedCid)
                    roomWriteMutex.withLock {
                        if (dao.getChatMessageByCloudIdOnce(matchedCid) == null) {
                            dao.insertChatMessage(localMsg.copy(cloudId = matchedCid))
                        }
                    }
                }
            }
        }

        if (localReports.isNotEmpty() || localChats.isNotEmpty() || localReviews.isNotEmpty() ||
            localOverrides.customAndEditedChapters.isNotEmpty() || localOverrides.deletedChapterIds.isNotEmpty()
        ) {
            syncAllLocalToCloud(uid)
        }
        metaPrefs.edit().putBoolean("$KEY_SEEDED_UID_PREFIX$uid", true).apply()
    }

    suspend fun syncAllLocalToCloud(targetUid: String? = currentUid()): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = targetUid ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        try {
            val reports = dao.getAllReportsOnce()
            reports.forEach { report ->
                val qs = dao.getQuestionsForReportOnce(report.id)
                syncFullReportInternal(uid, report, qs)
            }
            val reportCloudById = reports.associate { it.id to sanitizeDocId(it.cloudId) }
            dao.getAllChatMessagesOnce().forEach { msg ->
                val reportCloudId = msg.reportId?.let { reportCloudById[it].orEmpty() }.orEmpty()
                syncChatMessageInternal(uid, msg, reportCloudId)
            }
            dao.getAllChapterReviewsOnce().forEach { review ->
                syncChapterReviewInternal(uid, review)
            }
            syncChapterCatalogOverridesInternal(uid, ExamRepository.readChapterCatalogOverrides(appContext))
            syncPreferencesInternal(
                uid = uid,
                selectedAiEngine = GeminiAutomationBridge.getSavedAiEngine(appContext),
                customPromptTemplate = GeminiAutomationBridge.getSavedChatGptPromptTemplate(appContext)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid", auth)
            Result.failure(e)
        }
    }

    /**
     * One-shot cloud pull (no persistent snapshot listeners held open while idle).
     */
    private suspend fun performOneShotCloudFetch(uid: String) {
        val userDoc = db.collection("users").document(uid)
        var firstError: String? = null

        // 1. Reports + missing questions
        try {
            val snap = userDoc.collection("reports").get().awaitResult()
            if (activeSyncUid != uid) return
            val remoteDtos = snap.documents.mapNotNull { doc ->
                doc.toObject(TestReportDto::class.java)?.copy(docId = doc.id)
            }
            applyRemoteReportsSnapshot(
                uid = uid,
                remoteReports = remoteDtos,
                isAuthoritativeServer = !snap.metadata.hasPendingWrites() && !snap.metadata.isFromCache
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.LIST, "users/$uid/reports", auth)
            if (firstError == null) firstError = userFriendlyFirestoreMessage(e)
        }

        if (activeSyncUid != uid) return

        // 2. Ask AI Chats
        try {
            val snap = userDoc.collection("chats").get().awaitResult()
            if (activeSyncUid != uid) return
            val remoteChats = snap.documents.mapNotNull { doc ->
                doc.toObject(ChatMessageDto::class.java)?.copy(docId = doc.id)
            }
            applyRemoteChatsSnapshot(
                remoteChats = remoteChats,
                isAuthoritativeServer = !snap.metadata.hasPendingWrites() && !snap.metadata.isFromCache
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.LIST, "users/$uid/chats", auth)
            if (firstError == null) firstError = userFriendlyFirestoreMessage(e)
        }

        if (activeSyncUid != uid) return

        // 3. Chapter Reviews
        try {
            val snap = userDoc.collection("chapter_reviews").get().awaitResult()
            if (activeSyncUid != uid) return
            val remoteReviews = snap.documents.mapNotNull { doc ->
                doc.toObject(ChapterReviewDto::class.java)?.copy(docId = doc.id)
            }
            applyRemoteChapterReviewsSnapshot(
                remoteReviews = remoteReviews,
                isAuthoritativeServer = !snap.metadata.hasPendingWrites() && !snap.metadata.isFromCache
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.LIST, "users/$uid/chapter_reviews", auth)
            if (firstError == null) firstError = userFriendlyFirestoreMessage(e)
        }

        if (activeSyncUid != uid) return

        // 4. Preferences
        try {
            val snap = userDoc.collection("settings").document("preferences").get().awaitResult()
            if (activeSyncUid == uid && snap.exists()) {
                val dto = snap.toObject(UserPreferencesDto::class.java)
                if (dto != null) {
                    if (dto.selectedAiEngine.isNotBlank()) {
                        GeminiAutomationBridge.saveAiEngine(appContext, dto.selectedAiEngine)
                    }
                    if (dto.customPromptTemplate.isNotBlank()) {
                        GeminiAutomationBridge.saveChatGptPromptTemplate(appContext, dto.customPromptTemplate)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.GET, "users/$uid/settings/preferences", auth)
        }

        if (activeSyncUid != uid) return

        // 5. Chapter Catalog Overrides
        try {
            val snap = userDoc.collection("settings").document("chapter_catalog").get().awaitResult()
            if (activeSyncUid == uid && snap.exists()) {
                val dto = snap.toObject(ChapterCatalogSettingsDto::class.java)
                if (dto != null) {
                    val customMap = LinkedHashMap<String, SyllabusChapter>()
                    dto.customChapters.forEach { raw ->
                        val id = (raw["id"] as? String)?.trim().orEmpty()
                        val name = (raw["name"] as? String)?.trim().orEmpty()
                        val classLevel = (raw["classLevel"] as? String)?.trim().orEmpty().ifBlank { "11th" }
                        val subject = (raw["subject"] as? String)?.trim().orEmpty().ifBlank { "Physics" }
                        if (id.isNotBlank() && name.isNotBlank()) {
                            customMap[id] = SyllabusChapter(
                                id = id,
                                name = name,
                                classLevel = classLevel,
                                subject = subject
                            )
                        }
                    }
                    val deletedIds = dto.deletedChapterIds
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .toCollection(LinkedHashSet())
                    val overrides = ChapterCatalogOverrides(
                        customAndEditedChapters = customMap,
                        deletedChapterIds = deletedIds
                    )
                    ExamRepository.saveChapterCatalogOverrides(appContext, overrides)
                    onRemoteCatalogOverridesApplied?.invoke(overrides)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.GET, "users/$uid/settings/chapter_catalog", auth)
        }

        _syncStatus.update {
            it.copy(
                activeUid = uid,
                isSyncing = false,
                lastSyncedAt = if (firstError == null) System.currentTimeMillis() else it.lastSyncedAt,
                errorMessage = firstError
            )
        }
    }

    private suspend fun applyRemoteReportsSnapshot(
        uid: String,
        remoteReports: List<TestReportDto>,
        isAuthoritativeServer: Boolean
    ) {
        val reportsNeedingQuestionFetch = mutableListOf<Pair<Long, String>>()
        roomWriteMutex.withLock {
            val localReports = dao.getAllReportsOnce()
            val localByCloudId = localReports.associateByTo(HashMap()) { sanitizeDocId(it.cloudId) }
            val remoteCloudIds = remoteReports.mapTo(HashSet()) { sanitizeDocId(it.docId) }
            val localUnsynced = localReports.filter { sanitizeDocId(it.cloudId) !in remoteCloudIds }.toMutableList()

            for (dto in remoteReports) {
                val cloudId = sanitizeDocId(dto.docId)
                if (cloudId.isBlank()) continue
                val weakTopicsJson = encodeWeakTopicsFromMap(dto.weakTopics)
                val studyPlanJson = encodeStudyPlanFromMap(dto.studyPlan)
                var existing = localByCloudId[cloudId]
                val effectiveAccuracy = dto.accuracyPercent.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0

                if (existing == null && localUnsynced.isNotEmpty()) {
                    val candidateEntity = toPlaceholderReportEntity(dto, cloudId)
                    val matchedIdx = localUnsynced.indexOfFirst { local ->
                        val localQs = dao.getQuestionsForReportOnce(local.id)
                        DataDeduplicator.areReportsDuplicates(candidateEntity, local, emptyList(), localQs)
                    }
                    if (matchedIdx != -1) {
                        val adopted = localUnsynced.removeAt(matchedIdx)
                        existing = adopted.copy(cloudId = cloudId)
                        dao.updateReport(existing)
                        localByCloudId[cloudId] = existing
                    }
                }

                if (existing == null) {
                    val entity = TestReportEntity(
                        id = 0L,
                        cloudId = cloudId,
                        title = dto.title.ifBlank { "Test Report" },
                        subject = dto.subject.ifBlank { "General" },
                        createdAt = dto.clientCreatedAtMillis.takeIf { it > 0L }
                            ?: dto.createdAt?.toDate()?.time
                            ?: System.currentTimeMillis(),
                        questionPaperName = dto.questionPaperName.ifBlank { "Question Paper.pdf" },
                        answerKeyName = dto.answerKeyName.ifBlank { "Answer Key.pdf" },
                        totalQuestions = dto.totalQuestions,
                        correctCount = dto.correctCount,
                        wrongCount = dto.wrongCount,
                        skippedCount = dto.skippedCount,
                        accuracyPercent = effectiveAccuracy,
                        summaryInsight = dto.summaryInsight,
                        weakTopicsJson = weakTopicsJson,
                        studyPlanJson = studyPlanJson,
                        aiEngineUsed = dto.aiEngineUsed.ifBlank { "Cloud Sync" },
                        testDate = dto.testDateMillis
                    )
                    val insertedId = dao.insertReport(entity)
                    reportsNeedingQuestionFetch.add(insertedId to cloudId)
                } else {
                    val changed = existing.title != dto.title ||
                        existing.subject != dto.subject ||
                        existing.totalQuestions != dto.totalQuestions ||
                        existing.correctCount != dto.correctCount ||
                        existing.wrongCount != dto.wrongCount ||
                        existing.skippedCount != dto.skippedCount ||
                        kotlin.math.abs(existing.accuracyPercent - effectiveAccuracy) > 0.001 ||
                        existing.summaryInsight != dto.summaryInsight ||
                        existing.weakTopicsJson != weakTopicsJson ||
                        existing.studyPlanJson != studyPlanJson ||
                        existing.testDate != dto.testDateMillis

                    if (changed) {
                        dao.updateReport(
                            existing.copy(
                                title = dto.title.ifBlank { existing.title },
                                subject = dto.subject.ifBlank { existing.subject },
                                questionPaperName = dto.questionPaperName.ifBlank { existing.questionPaperName },
                                answerKeyName = dto.answerKeyName.ifBlank { existing.answerKeyName },
                                totalQuestions = dto.totalQuestions,
                                correctCount = dto.correctCount,
                                wrongCount = dto.wrongCount,
                                skippedCount = dto.skippedCount,
                                accuracyPercent = effectiveAccuracy,
                                summaryInsight = dto.summaryInsight,
                                weakTopicsJson = weakTopicsJson,
                                studyPlanJson = studyPlanJson,
                                aiEngineUsed = dto.aiEngineUsed.ifBlank { existing.aiEngineUsed },
                                testDate = dto.testDateMillis
                            )
                        )
                        reportsNeedingQuestionFetch.add(existing.id to cloudId)
                    } else if (!fetchedQuestionReportIds.contains(cloudId)) {
                        val localQCount = dao.getQuestionsForReportOnce(existing.id).size
                        if (localQCount == 0 && dto.totalQuestions > 0) {
                            reportsNeedingQuestionFetch.add(existing.id to cloudId)
                        } else {
                            fetchedQuestionReportIds.add(cloudId)
                        }
                    }
                }
            }

            if (isAuthoritativeServer && initialSeedCompletedUid == uid) {
                val refreshedLocal = dao.getAllReportsOnce()
                for (local in refreshedLocal) {
                    val cid = sanitizeDocId(local.cloudId)
                    if (cid !in remoteCloudIds) {
                        dao.deleteReport(local.id)
                    }
                }
            }
        }

        // Fetch questions subcollection for newly discovered or updated reports
        for ((localReportId, cloudId) in reportsNeedingQuestionFetch) {
            if (activeSyncUid != uid) break
            fetchAndSaveRemoteQuestions(uid, localReportId, cloudId)
        }

        if (isAuthoritativeServer && initialSeedCompletedUid == uid &&
            cleanupPerformedForUid != uid && activeSyncUid == uid
        ) {
            cleanupPerformedForUid = uid
            runCatching { cleanupDuplicateCloudData(uid) }
                .onFailure { Log.w(TAG, "Cloud duplicate auto-cleanup skipped: ${it.message}") }
        }
    }

    private suspend fun fetchAndSaveRemoteQuestions(
        uid: String,
        localReportId: Long,
        reportCloudId: String
    ) {
        try {
            val snap = db.collection("users").document(uid)
                .collection("reports").document(reportCloudId)
                .collection("questions")
                .get()
                .awaitResult()

            val entities = snap.documents.mapNotNull { doc ->
                val dto = doc.toObject(QuestionAnalysisDto::class.java) ?: return@mapNotNull null
                val markStatus = enumValues<MarkStatus>().firstOrNull { it.name == dto.markStatus }
                    ?: MarkStatus.UNMARKED
                QuestionAnalysisEntity(
                    id = 0L,
                    reportId = localReportId,
                    questionNumber = dto.questionNumber,
                    questionSummary = dto.questionSummary,
                    topic = dto.topic.ifBlank { "General" },
                    difficulty = dto.difficulty.ifBlank { "Medium" },
                    officialAnswer = dto.officialAnswer.ifBlank { "-" },
                    markStatus = markStatus,
                    explanation = dto.explanation,
                    diagramSpec = dto.diagramSpec
                )
            }.sortedBy { it.questionNumber }

            if (entities.isNotEmpty()) {
                roomWriteMutex.withLock {
                    if (dao.getReportByIdOnce(localReportId) != null) {
                        dao.replaceQuestionsForReport(localReportId, entities)
                    }
                }
            }
            fetchedQuestionReportIds.add(reportCloudId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.LIST, "users/$uid/reports/$reportCloudId/questions", auth)
        }
    }

    private suspend fun applyRemoteChatsSnapshot(
        remoteChats: List<ChatMessageDto>,
        isAuthoritativeServer: Boolean
    ) {
        roomWriteMutex.withLock {
            val allReports = dao.getAllReportsOnce()
            val reportIdByCloudId = allReports.associate { sanitizeDocId(it.cloudId) to it.id }
            val localChats = dao.getAllChatMessagesOnce()
            val localByCloudId = localChats.associateByTo(HashMap()) { sanitizeDocId(it.cloudId) }
            val remoteCloudIds = remoteChats.mapTo(HashSet()) { sanitizeDocId(it.docId) }
            val localUnsynced = localChats.filter { sanitizeDocId(it.cloudId) !in remoteCloudIds }.toMutableList()

            for (dto in remoteChats) {
                val cid = sanitizeDocId(dto.docId)
                if (cid.isBlank()) continue
                val mappedReportId = dto.reportCloudId.takeIf { it.isNotBlank() }?.let { reportIdByCloudId[it] }
                val remoteRole = if (dto.role == "USER") "USER" else "MODEL"
                val remoteTs = dto.clientTimestamp.takeIf { it > 0L }
                    ?: dto.createdAt?.toDate()?.time
                    ?: System.currentTimeMillis()
                var existing = localByCloudId[cid]

                if (existing == null && localUnsynced.isNotEmpty()) {
                    val normContent = DataDeduplicator.normalizeText(dto.content)
                    val matchedIdx = localUnsynced.indexOfFirst { local ->
                        local.role == remoteRole &&
                            DataDeduplicator.normalizeText(local.content) == normContent &&
                            kotlin.math.abs(local.timestamp - remoteTs) <= 120_000L
                    }
                    if (matchedIdx != -1) {
                        val adopted = localUnsynced.removeAt(matchedIdx)
                        existing = adopted.copy(cloudId = cid)
                        dao.insertChatMessage(existing)
                        localByCloudId[cid] = existing
                    }
                }

                if (existing == null) {
                    dao.insertChatMessage(
                        ChatMessageEntity(
                            id = 0L,
                            cloudId = cid,
                            reportId = mappedReportId,
                            role = remoteRole,
                            content = dto.content,
                            engineUsed = dto.engineUsed.ifBlank { "AI" },
                            timestamp = remoteTs
                        )
                    )
                } else if (existing.content != dto.content || existing.engineUsed != dto.engineUsed) {
                    dao.insertChatMessage(
                        existing.copy(
                            content = dto.content,
                            engineUsed = dto.engineUsed.ifBlank { existing.engineUsed }
                        )
                    )
                }
            }

            if (isAuthoritativeServer && initialSeedCompletedUid == activeSyncUid) {
                val refreshedChats = dao.getAllChatMessagesOnce()
                val staleIds = refreshedChats.filter { sanitizeDocId(it.cloudId) !in remoteCloudIds }.map { it.id }
                if (staleIds.isNotEmpty()) {
                    dao.deleteChatMessagesByIds(staleIds)
                }
            }
        }
    }

    private suspend fun applyRemoteChapterReviewsSnapshot(
        remoteReviews: List<ChapterReviewDto>,
        isAuthoritativeServer: Boolean
    ) {
        roomWriteMutex.withLock {
            val localReviews = dao.getAllChapterReviewsOnce()
            val localById = localReviews.associateBy { it.chapterId }
            val remoteIds = remoteReviews.mapTo(HashSet()) { it.chapterId.ifBlank { it.docId } }

            for (dto in remoteReviews) {
                val cid = dto.chapterId.ifBlank { dto.docId }.trim()
                if (cid.isBlank()) continue
                val weakJson = ChapterReviewJsonParser.encodeStringList(dto.weakTopics)
                val reviseJson = ChapterReviewJsonParser.encodeStringList(dto.reviseTopics)
                val existing = localById[cid]
                if (existing == null ||
                    existing.chapterName != dto.chapterName ||
                    existing.classLevel != dto.classLevel ||
                    existing.subject != dto.subject ||
                    existing.weakTopicsJson != weakJson ||
                    existing.reviseTopicsJson != reviseJson ||
                    existing.practiceQuestionsCount != dto.practiceQuestionsCount
                ) {
                    val rawJson = JSONObject().apply {
                        put("chapter", dto.chapterName)
                        put("weakTopics", JSONArray(dto.weakTopics))
                        put("whatToRevise", JSONArray(dto.reviseTopics))
                        put("practiceQuestionsCount", dto.practiceQuestionsCount)
                    }.toString(2)

                    dao.upsertChapterReview(
                        ChapterReviewEntity(
                            chapterId = cid,
                            chapterName = dto.chapterName,
                            classLevel = dto.classLevel.ifBlank { "11th" },
                            subject = dto.subject.ifBlank { "Physics" },
                            weakTopicsJson = weakJson,
                            reviseTopicsJson = reviseJson,
                            practiceQuestionsCount = dto.practiceQuestionsCount,
                            rawJson = rawJson,
                            updatedAt = dto.clientUpdatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                        )
                    )
                }
            }

            if (isAuthoritativeServer && initialSeedCompletedUid == activeSyncUid) {
                for (local in localReviews) {
                    if (local.chapterId !in remoteIds && sanitizeDocId(local.chapterId) !in remoteIds) {
                        dao.deleteChapterReview(local.chapterId)
                    }
                }
            }
        }
    }

    // --- Outbound Sync Mutations (called from ExamRepository) ---

    suspend fun syncFullReport(
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            syncFullReportInternal(uid, report, questions)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/reports/${report.cloudId}", auth)
            Result.failure(e)
        }
    }

    private suspend fun syncFullReportInternal(
        uid: String,
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>
    ) {
        val reportDocId = sanitizeDocId(report.cloudId)
        val reportRef = db.collection("users").document(uid).collection("reports").document(reportDocId)
        val weakTopicsList = decodeWeakTopicsToMaps(report.weakTopicsJson)
        val studyPlanList = decodeStudyPlanToMaps(report.studyPlanJson)
        val accuracy = report.accuracyPercent.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0

        val existingSnap = runCatching { reportRef.get().awaitResult() }.getOrNull()
        val data = if (existingSnap != null && existingSnap.exists()) {
            mapOf(
                "title" to report.title.ifBlank { "Test Report" }.take(300),
                "subject" to report.subject.ifBlank { "General" }.take(120),
                "questionPaperName" to report.questionPaperName.take(300),
                "answerKeyName" to report.answerKeyName.take(300),
                "totalQuestions" to report.totalQuestions.coerceIn(0, 2000),
                "correctCount" to report.correctCount.coerceIn(0, 2000),
                "wrongCount" to report.wrongCount.coerceIn(0, 2000),
                "skippedCount" to report.skippedCount.coerceIn(0, 2000),
                "accuracyPercent" to accuracy,
                "summaryInsight" to report.summaryInsight.take(30000),
                "weakTopics" to weakTopicsList,
                "studyPlan" to studyPlanList,
                "aiEngineUsed" to report.aiEngineUsed.take(120),
                "testDateMillis" to report.testDate.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        } else {
            mapOf(
                "userId" to uid,
                "title" to report.title.ifBlank { "Test Report" }.take(300),
                "subject" to report.subject.ifBlank { "General" }.take(120),
                "questionPaperName" to report.questionPaperName.take(300),
                "answerKeyName" to report.answerKeyName.take(300),
                "totalQuestions" to report.totalQuestions.coerceIn(0, 2000),
                "correctCount" to report.correctCount.coerceIn(0, 2000),
                "wrongCount" to report.wrongCount.coerceIn(0, 2000),
                "skippedCount" to report.skippedCount.coerceIn(0, 2000),
                "accuracyPercent" to accuracy,
                "summaryInsight" to report.summaryInsight.take(30000),
                "weakTopics" to weakTopicsList,
                "studyPlan" to studyPlanList,
                "aiEngineUsed" to report.aiEngineUsed.take(120),
                "testDateMillis" to report.testDate.coerceAtLeast(0L),
                "clientCreatedAtMillis" to report.createdAt.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

        if (existingSnap != null && existingSnap.exists()) {
            reportRef.update(data).awaitResult()
        } else {
            reportRef.set(data).awaitResult()
        }

        // Write questions in chunks <= 400 per Firestore batch (max limit is 500)
        val usedQIds = HashSet<String>()
        val existingQuestions = runCatching {
            reportRef.collection("questions").get().awaitResult().documents.mapTo(HashSet()) { it.id }
        }.getOrDefault(emptySet())

        val chunks = questions.chunked(400)
        chunks.forEach { chunk ->
            val batch = db.batch()
            chunk.forEachIndexed { idx, q ->
                var qDocId = sanitizeDocId("q_${q.questionNumber}")
                if (!usedQIds.add(qDocId)) {
                    qDocId = sanitizeDocId("q_${q.questionNumber}_$idx")
                    usedQIds.add(qDocId)
                }
                val qRef = reportRef.collection("questions").document(qDocId)
                if (qDocId in existingQuestions) {
                    batch.update(
                        qRef,
                        mapOf(
                            "questionSummary" to q.questionSummary.take(25000),
                            "topic" to q.topic.take(200),
                            "difficulty" to q.difficulty.take(60),
                            "officialAnswer" to q.officialAnswer.take(5000),
                            "markStatus" to q.markStatus.name,
                            "explanation" to q.explanation.take(50000),
                            "diagramSpec" to q.diagramSpec.take(20000),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        qRef,
                        mapOf(
                            "userId" to uid,
                            "reportId" to reportDocId,
                            "questionNumber" to q.questionNumber.coerceIn(0, 5000),
                            "questionSummary" to q.questionSummary.take(25000),
                            "topic" to q.topic.take(200),
                            "difficulty" to q.difficulty.take(60),
                            "officialAnswer" to q.officialAnswer.take(5000),
                            "markStatus" to q.markStatus.name,
                            "explanation" to q.explanation.take(50000),
                            "diagramSpec" to q.diagramSpec.take(20000),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().awaitResult()
        }
        val staleQuestionIds = existingQuestions - usedQIds
        if (staleQuestionIds.isNotEmpty()) {
            staleQuestionIds.chunked(400).forEach { staleChunk ->
                val batch = db.batch()
                staleChunk.forEach { qDocId ->
                    batch.delete(reportRef.collection("questions").document(qDocId))
                }
                batch.commit().awaitResult()
            }
        }
        fetchedQuestionReportIds.add(reportDocId)
    }

    suspend fun syncQuestionDiagrams(
        report: TestReportEntity,
        updatedQuestions: List<QuestionAnalysisEntity>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        if (updatedQuestions.isEmpty()) return@withContext Result.success(Unit)
        val reportDocId = sanitizeDocId(report.cloudId)
        try {
            syncQuestionDiagramsInternal(uid, reportDocId, report, updatedQuestions)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/reports/$reportDocId/questions", auth)
            Result.failure(e)
        }
    }

    private suspend fun syncQuestionDiagramsInternal(
        uid: String,
        reportDocId: String,
        report: TestReportEntity,
        updatedQuestions: List<QuestionAnalysisEntity>
    ) {
        val reportRef = db.collection("users").document(uid).collection("reports").document(reportDocId)
        val reportSnap = runCatching { reportRef.get().awaitResult() }.getOrNull()
        if (reportSnap == null || !reportSnap.exists()) {
            val allQs = dao.getQuestionsForReportOnce(report.id).ifEmpty { updatedQuestions }
            syncFullReportInternal(uid, report, allQs)
            return
        }
        val existingQuestions = runCatching {
            reportRef.collection("questions").get().awaitResult().documents.mapTo(HashSet()) { it.id }
        }.getOrDefault(emptySet())

        updatedQuestions.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { q ->
                val qDocId = sanitizeDocId("q_${q.questionNumber}")
                val qRef = reportRef.collection("questions").document(qDocId)
                if (qDocId in existingQuestions) {
                    batch.update(
                        qRef,
                        mapOf(
                            "diagramSpec" to q.diagramSpec.take(20000),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        qRef,
                        mapOf(
                            "userId" to uid,
                            "reportId" to reportDocId,
                            "questionNumber" to q.questionNumber.coerceIn(0, 5000),
                            "questionSummary" to q.questionSummary.take(25000),
                            "topic" to q.topic.take(200),
                            "difficulty" to q.difficulty.take(60),
                            "officialAnswer" to q.officialAnswer.take(5000),
                            "markStatus" to q.markStatus.name,
                            "explanation" to q.explanation.take(50000),
                            "diagramSpec" to q.diagramSpec.take(20000),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().awaitResult()
        }
    }

    suspend fun syncReportTestDate(
        report: TestReportEntity,
        testDateMillis: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        val reportDocId = sanitizeDocId(report.cloudId)
        try {
            db.collection("users").document(uid)
                .collection("reports").document(reportDocId)
                .update(
                    mapOf(
                        "testDateMillis" to testDateMillis.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitResult()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/reports/$reportDocId", auth)
            Result.failure(e)
        }
    }

    suspend fun syncQuestionMarkAndReportStats(
        updatedReport: TestReportEntity,
        updatedQuestion: QuestionAnalysisEntity
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        val reportDocId = sanitizeDocId(updatedReport.cloudId)
        val qDocId = sanitizeDocId("q_${updatedQuestion.questionNumber}")
        try {
            val reportRef = db.collection("users").document(uid)
                .collection("reports").document(reportDocId)
            val qRef = reportRef.collection("questions").document(qDocId)
            val batch = db.batch()
            batch.update(
                qRef,
                mapOf(
                    "markStatus" to updatedQuestion.markStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                reportRef,
                mapOf(
                    "totalQuestions" to updatedReport.totalQuestions.coerceIn(0, 2000),
                    "correctCount" to updatedReport.correctCount.coerceIn(0, 2000),
                    "wrongCount" to updatedReport.wrongCount.coerceIn(0, 2000),
                    "skippedCount" to updatedReport.skippedCount.coerceIn(0, 2000),
                    "accuracyPercent" to (updatedReport.accuracyPercent.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0),
                    "weakTopics" to decodeWeakTopicsToMaps(updatedReport.weakTopicsJson),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().awaitResult()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/reports/$reportDocId", auth)
            Result.failure(e)
        }
    }

    suspend fun deleteRemoteReport(cloudId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        val reportDocId = sanitizeDocId(cloudId)
        try {
            val reportRef = db.collection("users").document(uid)
                .collection("reports").document(reportDocId)
            val qs = runCatching { reportRef.collection("questions").get().awaitResult().documents }.getOrDefault(emptyList())
            qs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().awaitResult()
            }
            reportRef.delete().awaitResult()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/reports/$reportDocId", auth)
            Result.failure(e)
        }
    }

    suspend fun syncChatMessage(
        message: ChatMessageEntity,
        reportCloudId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            syncChatMessageInternal(uid, message, reportCloudId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/chats/${message.cloudId}", auth)
            Result.failure(e)
        }
    }

    private suspend fun syncChatMessageInternal(
        uid: String,
        message: ChatMessageEntity,
        reportCloudId: String
    ) {
        val docId = sanitizeDocId(message.cloudId)
        val ref = db.collection("users").document(uid).collection("chats").document(docId)
        val content = message.content.ifBlank { "..." }.take(100000)
        val existing = runCatching { ref.get().awaitResult() }.getOrNull()
        if (existing != null && existing.exists()) {
            ref.update(
                mapOf(
                    "content" to content,
                    "engineUsed" to message.engineUsed.take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } else {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "reportCloudId" to reportCloudId.take(128),
                    "role" to if (message.role == "USER") "USER" else "MODEL",
                    "content" to content,
                    "engineUsed" to message.engineUsed.take(120),
                    "clientTimestamp" to message.timestamp.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        }
    }

    suspend fun deleteRemoteChatMessages(cloudIds: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        val uniqueIds = cloudIds.map { sanitizeDocId(it) }.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return@withContext Result.success(Unit)
        try {
            uniqueIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { cid ->
                    batch.delete(db.collection("users").document(uid).collection("chats").document(cid))
                }
                batch.commit().awaitResult()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/chats", auth)
            Result.failure(e)
        }
    }

    suspend fun clearRemoteChats(): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            val docs = db.collection("users").document(uid).collection("chats").get().awaitResult().documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { d -> batch.delete(d.reference) }
                batch.commit().awaitResult()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/chats", auth)
            Result.failure(e)
        }
    }

    suspend fun reconcileAfterBackupRestore(): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            val localReports = dao.getAllReportsOnce()
            val localReportCloudIds = localReports.mapTo(HashSet()) { sanitizeDocId(it.cloudId) }
            val localChats = dao.getAllChatMessagesOnce()
            val localChatCloudIds = localChats.mapTo(HashSet()) { sanitizeDocId(it.cloudId) }

            val remoteReportDocs = db.collection("users").document(uid).collection("reports").get().awaitResult().documents
            remoteReportDocs.forEach { doc ->
                if (sanitizeDocId(doc.id) !in localReportCloudIds) {
                    deleteRemoteReport(doc.id)
                }
            }

            val remoteChatDocs = db.collection("users").document(uid).collection("chats").get().awaitResult().documents
            val staleChatIds = remoteChatDocs
                .map { it.id }
                .filter { sanitizeDocId(it) !in localChatCloudIds }
            if (staleChatIds.isNotEmpty()) {
                deleteRemoteChatMessages(staleChatIds)
            }

            syncAllLocalToCloud(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid", auth)
            Result.failure(e)
        }
    }

    private suspend fun cleanupDuplicateCloudData(uid: String) {
        val localReports = dao.getAllReportsOnce()
        val questionsById = LinkedHashMap<Long, List<QuestionAnalysisEntity>>()
        for (report in localReports) {
            val localQs = dao.getQuestionsForReportOnce(report.id)
            if (localQs.isNotEmpty() || report.totalQuestions == 0) {
                questionsById[report.id] = localQs
            } else {
                // Only fetch questions for a report if its bucket actually has multiple candidates
                val bucketCount = localReports.count { DataDeduplicator.reportBucketKey(it) == DataDeduplicator.reportBucketKey(report) }
                if (bucketCount > 1) {
                    fetchAndSaveRemoteQuestions(uid, report.id, sanitizeDocId(report.cloudId))
                    questionsById[report.id] = dao.getQuestionsForReportOnce(report.id)
                } else {
                    questionsById[report.id] = localQs
                }
            }
        }

        val plans = DataDeduplicator.planReportDeduplication(localReports, questionsById)
        for (plan in plans) {
            roomWriteMutex.withLock {
                if (plan.canonicalChanged) {
                    dao.replaceFullReport(plan.canonicalReport.id, plan.canonicalReport, plan.mergedQuestions)
                }
                if (plan.redundantReportIds.isNotEmpty()) {
                    dao.deleteReportsByIds(plan.redundantReportIds)
                }
            }
            if (plan.canonicalChanged) {
                syncFullReportInternal(uid, plan.canonicalReport, plan.mergedQuestions)
            }
            plan.redundantCloudIds.forEach { redundantCid ->
                deleteRemoteReport(redundantCid)
            }
        }

        val allChats = dao.getAllChatMessagesOnce()
        val (dupChatIds, dupChatCids) = DataDeduplicator.planChatDeduplication(allChats)
        if (dupChatIds.isNotEmpty()) {
            roomWriteMutex.withLock {
                dao.deleteChatMessagesByIds(dupChatIds)
            }
        }
        if (dupChatCids.isNotEmpty()) {
            deleteRemoteChatMessages(dupChatCids)
        }
    }

    private fun toPlaceholderReportEntity(dto: TestReportDto, cloudId: String): TestReportEntity {
        val accuracy = dto.accuracyPercent.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0
        return TestReportEntity(
            id = 0L,
            cloudId = cloudId,
            title = dto.title.ifBlank { "Test Report" },
            subject = dto.subject.ifBlank { "General" },
            createdAt = dto.clientCreatedAtMillis.takeIf { it > 0L }
                ?: dto.createdAt?.toDate()?.time
                ?: 0L,
            questionPaperName = dto.questionPaperName.ifBlank { "Question Paper.pdf" },
            answerKeyName = dto.answerKeyName.ifBlank { "Answer Key.pdf" },
            totalQuestions = dto.totalQuestions,
            correctCount = dto.correctCount,
            wrongCount = dto.wrongCount,
            skippedCount = dto.skippedCount,
            accuracyPercent = accuracy,
            summaryInsight = dto.summaryInsight,
            weakTopicsJson = "[]",
            studyPlanJson = "[]",
            aiEngineUsed = dto.aiEngineUsed,
            testDate = dto.testDateMillis
        )
    }

    suspend fun syncChapterReview(review: ChapterReviewEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            syncChapterReviewInternal(uid, review)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/chapter_reviews/${review.chapterId}", auth)
            Result.failure(e)
        }
    }

    private suspend fun syncChapterReviewInternal(uid: String, review: ChapterReviewEntity) {
        val cid = sanitizeDocId(review.chapterId)
        val ref = db.collection("users").document(uid).collection("chapter_reviews").document(cid)
        val weak = ChapterReviewJsonParser.decodeStringList(review.weakTopicsJson).take(200)
        val revise = ChapterReviewJsonParser.decodeStringList(review.reviseTopicsJson).take(200)
        val existing = runCatching { ref.get().awaitResult() }.getOrNull()
        if (existing != null && existing.exists()) {
            ref.update(
                mapOf(
                    "chapterName" to review.chapterName.ifBlank { cid }.take(300),
                    "classLevel" to review.classLevel.ifBlank { "11th" }.take(40),
                    "subject" to review.subject.ifBlank { "Physics" }.take(80),
                    "weakTopics" to weak,
                    "reviseTopics" to revise,
                    "practiceQuestionsCount" to review.practiceQuestionsCount.coerceIn(0, 10000),
                    "clientUpdatedAt" to review.updatedAt.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } else {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "chapterId" to cid,
                    "chapterName" to review.chapterName.ifBlank { cid }.take(300),
                    "classLevel" to review.classLevel.ifBlank { "11th" }.take(40),
                    "subject" to review.subject.ifBlank { "Physics" }.take(80),
                    "weakTopics" to weak,
                    "reviseTopics" to revise,
                    "practiceQuestionsCount" to review.practiceQuestionsCount.coerceIn(0, 10000),
                    "clientUpdatedAt" to review.updatedAt.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        }
    }

    suspend fun deleteRemoteChapterReview(chapterId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        val cid = sanitizeDocId(chapterId)
        try {
            db.collection("users").document(uid)
                .collection("chapter_reviews").document(cid)
                .delete().awaitResult()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/chapter_reviews/$cid", auth)
            Result.failure(e)
        }
    }

    suspend fun syncChapterCatalogOverrides(overrides: ChapterCatalogOverrides): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            syncChapterCatalogOverridesInternal(uid, overrides)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/settings/chapter_catalog", auth)
            Result.failure(e)
        }
    }

    private suspend fun syncChapterCatalogOverridesInternal(
        uid: String,
        overrides: ChapterCatalogOverrides
    ) {
        val ref = db.collection("users").document(uid)
            .collection("settings").document("chapter_catalog")
        val customMaps = overrides.customAndEditedChapters.values.take(300).map { ch ->
            mapOf(
                "id" to ch.id,
                "name" to ch.name,
                "classLevel" to ch.classLevel,
                "subject" to ch.subject
            )
        }
        val deletedList = overrides.deletedChapterIds.take(300).toList()
        val existing = runCatching { ref.get().awaitResult() }.getOrNull()
        if (existing != null && existing.exists()) {
            ref.update(
                mapOf(
                    "customChapters" to customMaps,
                    "deletedChapterIds" to deletedList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } else {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "customChapters" to customMaps,
                    "deletedChapterIds" to deletedList,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        }
    }

    suspend fun syncPreferences(
        selectedAiEngine: String,
        customPromptTemplate: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentUid() ?: return@withContext Result.success(Unit)
        try {
            syncPreferencesInternal(uid, selectedAiEngine, customPromptTemplate)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/settings/preferences", auth)
            Result.failure(e)
        }
    }

    private suspend fun syncPreferencesInternal(
        uid: String,
        selectedAiEngine: String,
        customPromptTemplate: String
    ) {
        val ref = db.collection("users").document(uid)
            .collection("settings").document("preferences")
        val engine = selectedAiEngine.ifBlank { "Cloud AI" }.take(60)
        val prompt = customPromptTemplate.take(30000)
        val existing = runCatching { ref.get().awaitResult() }.getOrNull()
        if (existing != null && existing.exists()) {
            ref.update(
                mapOf(
                    "selectedAiEngine" to engine,
                    "customPromptTemplate" to prompt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } else {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "selectedAiEngine" to engine,
                    "customPromptTemplate" to prompt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).awaitResult()
        }
    }

    // --- Serialization helpers ---

    private fun decodeWeakTopicsToMaps(json: String): List<Map<String, Any>> {
        val items = runCatching { weakTopicsAdapter.fromJson(json) }.getOrNull().orEmpty()
        return items.take(200).map { wt ->
            mapOf(
                "topic" to wt.topic,
                "totalQuestions" to wt.totalQuestions,
                "correctCount" to wt.correctCount,
                "wrongCount" to wt.wrongCount,
                "skippedCount" to wt.skippedCount,
                "accuracyPercent" to wt.accuracyPercent,
                "severity" to wt.severity,
                "mistakePattern" to wt.mistakePattern,
                "recommendation" to wt.recommendation
            )
        }
    }

    private fun encodeWeakTopicsFromMap(raw: List<Map<String, Any>>): String {
        val items = raw.map { m ->
            WeakTopicItem(
                topic = (m["topic"] as? String).orEmpty().ifBlank { "General" },
                totalQuestions = (m["totalQuestions"] as? Number)?.toInt() ?: 0,
                correctCount = (m["correctCount"] as? Number)?.toInt() ?: 0,
                wrongCount = (m["wrongCount"] as? Number)?.toInt() ?: 0,
                skippedCount = (m["skippedCount"] as? Number)?.toInt() ?: 0,
                accuracyPercent = (m["accuracyPercent"] as? Number)?.toInt() ?: 0,
                severity = (m["severity"] as? String).orEmpty().ifBlank { "MODERATE" },
                mistakePattern = (m["mistakePattern"] as? String).orEmpty(),
                recommendation = (m["recommendation"] as? String).orEmpty()
            )
        }
        return weakTopicsAdapter.toJson(items)
    }

    private fun decodeStudyPlanToMaps(json: String): List<Map<String, Any>> {
        val items = runCatching { studyPlanAdapter.fromJson(json) }.getOrNull().orEmpty()
        return items.take(50).map { st ->
            mapOf(
                "priority" to st.priority,
                "title" to st.title,
                "actionDetail" to st.actionDetail,
                "estimatedMinutes" to st.estimatedMinutes
            )
        }
    }

    private fun encodeStudyPlanFromMap(raw: List<Map<String, Any>>): String {
        val items = raw.mapIndexed { idx, m ->
            StudyPlanStep(
                priority = (m["priority"] as? Number)?.toInt() ?: (idx + 1),
                title = (m["title"] as? String).orEmpty().ifBlank { "Study Step ${idx + 1}" },
                actionDetail = (m["actionDetail"] as? String).orEmpty(),
                estimatedMinutes = (m["estimatedMinutes"] as? Number)?.toInt() ?: 20
            )
        }
        return studyPlanAdapter.toJson(items)
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.trim().replace(VALID_DOC_ID_REGEX, "_").take(120)
        return cleaned.ifBlank { UUID.randomUUID().toString() }
    }
}
