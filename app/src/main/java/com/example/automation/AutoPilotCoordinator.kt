package com.example.automation

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityManager
import com.example.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "AutoPilotCoordinator"
private const val PREFS_NAME = "exampulse_autopilot_prefs"
private const val KEY_WATCHED_TREE_URI = "watched_folder_tree_uri"
private const val KEY_PROCESSED_FILES = "processed_saf_file_keys"

enum class AutoPilotMode {
    REPORT_ANALYSIS,
    ASK_AI_CHAT
}

enum class AutoPilotPhase {
    IDLE,
    LAUNCHING_GEMINI,
    PASTING_PROMPT,
    SUBMITTING_PROMPT,
    WAITING_FOR_GEMINI,
    CAPTURING_OUTPUT,
    DECODING_OFFLINE,
    SAVED_SUCCESS,
    ERROR
}

data class AutoPilotStatus(
    val mode: AutoPilotMode = AutoPilotMode.REPORT_ANALYSIS,
    val targetPackages: Set<String> = setOf(GEMINI_PACKAGE_NAME, GOOGLE_SEARCH_PACKAGE_NAME),
    val phase: AutoPilotPhase = AutoPilotPhase.IDLE,
    val statusMessage: String = "",
    val sessionId: Long = 0L,
    val testTitle: String = "",
    val pendingPrompt: String = "",
    val expectedPdfNames: List<String> = emptyList(),
    val secondPdfDispatched: Boolean = true,
    val secondPdfDispatchedAtMs: Long = 0L,
    val pdfsConfirmedAttached: Boolean = false,
    val promptInjected: Boolean = false,
    val promptSubmitted: Boolean = false,
    val downloadTapped: Boolean = false,
    val targetJsonFileStem: String = TARGET_JSON_FILE_STEM,
    val savedReportId: Long? = null,
    val chatReportId: Long? = null,
    val savedChatMessageId: Long? = null,
    val errorMessage: String? = null,
    val isAccessibilityEnabled: Boolean = false,
    val watchedFolderUri: String? = null,
    val watchedFolderLabel: String? = null
) {
    val isActive: Boolean
        get() = phase != AutoPilotPhase.IDLE &&
            phase != AutoPilotPhase.SAVED_SUCCESS &&
            phase != AutoPilotPhase.ERROR
}

object AutoPilotCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow(AutoPilotStatus())
    val status: StateFlow<AutoPilotStatus> = _status.asStateFlow()

    private var safWatcherJob: Job? = null
    private var lastProcessedPayloadHash: Int = 0
    @Volatile
    private var cachedProcessedKeys: LinkedHashSet<String>? = null

    @Volatile
    private var hasCheckedAccessibilityOnce: Boolean = false

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val treeUri = prefs.getString(KEY_WATCHED_TREE_URI, null)
        val folderLabel = treeUri?.let { extractFolderLabel(Uri.parse(it)) }
        if (cachedProcessedKeys == null) {
            cachedProcessedKeys = LinkedHashSet(prefs.getStringSet(KEY_PROCESSED_FILES, emptySet()).orEmpty())
        }
        val enabled = isAccessibilityServiceEnabled(appCtx)
        hasCheckedAccessibilityOnce = true
        _status.update {
            it.copy(
                isAccessibilityEnabled = enabled,
                watchedFolderUri = treeUri,
                watchedFolderLabel = folderLabel
            )
        }
    }

    fun initializeAsync(context: Context) {
        val appCtx = context.applicationContext
        scope.launch {
            initialize(appCtx)
        }
    }

    fun refreshAccessibilityStatus(context: Context) {
        val enabled = isAccessibilityServiceEnabled(context.applicationContext)
        hasCheckedAccessibilityOnce = true
        _status.update { state ->
            if (state.isAccessibilityEnabled == enabled) state
            else state.copy(isAccessibilityEnabled = enabled)
        }
    }

    fun refreshAccessibilityStatusAsync(context: Context) {
        val appCtx = context.applicationContext
        scope.launch {
            refreshAccessibilityStatus(appCtx)
        }
    }

    private fun getCachedAccessibilityEnabledAndRefreshAsync(context: Context): Boolean {
        val appCtx = context.applicationContext
        val current = _status.value.isAccessibilityEnabled
        refreshAccessibilityStatusAsync(appCtx)
        return if (hasCheckedAccessibilityOnce) current else isAccessibilityServiceEnabled(appCtx).also {
            hasCheckedAccessibilityOnce = true
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        // Fast-path: check Settings.Secure string first to avoid heavyweight AccessibilityManager IPC
        // retrieving every AccessibilityServiceInfo parcel when our service is already enabled.
        val expectedComponent = ComponentName(context, GeminiAccessibilityService::class.java).flattenToString()
        val enabledSetting = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull()

        if (!enabledSetting.isNullOrEmpty()) {
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledSetting)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expectedComponent, ignoreCase = true)) {
                    return true
                }
            }
        }

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        if (am == null || !am.isEnabled) return false
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabledServices?.any {
            it.resolveInfo?.serviceInfo?.packageName == context.packageName &&
                it.resolveInfo?.serviceInfo?.name?.contains("GeminiAccessibilityService") == true
        } == true
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun setWatchedFolder(context: Context, treeUri: Uri) {
        val appCtx = context.applicationContext
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            appCtx.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (e: Exception) {
            Log.w(TAG, "Could not persist SAF folder permission", e)
        }
        val uriString = treeUri.toString()
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WATCHED_TREE_URI, uriString)
            .apply()

        _status.update {
            it.copy(
                watchedFolderUri = uriString,
                watchedFolderLabel = extractFolderLabel(treeUri)
            )
        }
        scanWatchedFolderOnce(appCtx)
    }

    fun clearWatchedFolder(context: Context) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_WATCHED_TREE_URI)
            .apply()
        _status.update {
            it.copy(watchedFolderUri = null, watchedFolderLabel = null)
        }
    }

    fun startChatGptAutoPilotSession(
        context: Context,
        testTitle: String,
        prompt: String,
        expectedPdfNames: List<String> = emptyList()
    ) {
        val appCtx = context.applicationContext
        safWatcherJob?.cancel()
        val sessionId = System.currentTimeMillis()
        val enabled = getCachedAccessibilityEnabledAndRefreshAsync(appCtx)
        val needSequentialSecond = expectedPdfNames.size >= 2
        _status.update {
            it.copy(
                mode = AutoPilotMode.REPORT_ANALYSIS,
                targetPackages = setOf(CHATGPT_PACKAGE_NAME),
                phase = AutoPilotPhase.LAUNCHING_GEMINI,
                statusMessage = if (enabled) {
                    "Uploading both PDFs & pasting prompt on ChatGPT…"
                } else {
                    "Prompt copied & PDFs shared to ChatGPT. Download JSON and upload it here."
                },
                sessionId = sessionId,
                testTitle = testTitle,
                pendingPrompt = prompt,
                expectedPdfNames = expectedPdfNames,
                secondPdfDispatched = !needSequentialSecond,
                secondPdfDispatchedAtMs = if (!needSequentialSecond) sessionId else 0L,
                pdfsConfirmedAttached = expectedPdfNames.isEmpty(),
                promptInjected = false,
                promptSubmitted = false,
                downloadTapped = false,
                targetJsonFileStem = TARGET_JSON_FILE_STEM,
                savedReportId = null,
                chatReportId = null,
                savedChatMessageId = null,
                errorMessage = null,
                isAccessibilityEnabled = enabled
            )
        }
    }

    fun startAutoPilotSession(
        context: Context,
        testTitle: String,
        prompt: String,
        expectedPdfNames: List<String> = emptyList()
    ) {
        val appCtx = context.applicationContext
        val sessionId = System.currentTimeMillis()
        val enabled = getCachedAccessibilityEnabledAndRefreshAsync(appCtx)
        val needSequentialSecond = expectedPdfNames.size >= 2
        _status.update {
            it.copy(
                mode = AutoPilotMode.REPORT_ANALYSIS,
                targetPackages = setOf(GEMINI_PACKAGE_NAME, GOOGLE_SEARCH_PACKAGE_NAME),
                phase = AutoPilotPhase.LAUNCHING_GEMINI,
                statusMessage = if (enabled) {
                    if (needSequentialSecond) "Uploading PDF 1/2 & 2/2 to Gemini…" else "Opening Gemini & attaching PDF…"
                } else {
                    "Prompt copied & PDFs shared. Output auto-imports on return."
                },
                sessionId = sessionId,
                testTitle = testTitle,
                pendingPrompt = prompt,
                expectedPdfNames = expectedPdfNames,
                secondPdfDispatched = !needSequentialSecond,
                secondPdfDispatchedAtMs = if (!needSequentialSecond) sessionId else 0L,
                pdfsConfirmedAttached = expectedPdfNames.isEmpty(),
                promptInjected = false,
                promptSubmitted = false,
                downloadTapped = false,
                targetJsonFileStem = TARGET_JSON_FILE_STEM,
                savedReportId = null,
                chatReportId = null,
                savedChatMessageId = null,
                errorMessage = null,
                isAccessibilityEnabled = enabled
            )
        }
        startSafBackgroundPolling(appCtx, sessionId)
    }

    fun markSecondPdfDispatched() {
        val now = System.currentTimeMillis()
        _status.update {
            it.copy(
                secondPdfDispatched = true,
                secondPdfDispatchedAtMs = now,
                statusMessage = if (it.mode == AutoPilotMode.REPORT_ANALYSIS && !it.promptInjected) {
                    "Both PDFs shared! Verifying attachments in Gemini…"
                } else {
                    it.statusMessage
                }
            )
        }
    }

    fun markPdfsAttachedConfirmed() {
        _status.update {
            it.copy(
                pdfsConfirmedAttached = true,
                phase = AutoPilotPhase.PASTING_PROMPT,
                statusMessage = "Both PDFs attached! Pasting prompt…"
            )
        }
    }

    fun markDownloadButtonTapped() {
        _status.update {
            it.copy(
                downloadTapped = true,
                statusMessage = "Downloading $TARGET_JSON_FILE_NAME for auto-capture…"
            )
        }
    }

    fun startAskAiAutoPilotSession(
        context: Context,
        userQuestion: String,
        fullPromptWithReportsJson: String,
        attachedReportId: Long?,
        expectedFileNames: List<String> = emptyList(),
        waitForSequentialDispatches: Boolean = false
    ) {
        safWatcherJob?.cancel()
        val sessionId = System.currentTimeMillis()
        val enabled = getCachedAccessibilityEnabledAndRefreshAsync(context)
        val needSequential = waitForSequentialDispatches && expectedFileNames.size > 1
        _status.update {
            it.copy(
                mode = AutoPilotMode.ASK_AI_CHAT,
                targetPackages = setOf(GEMINI_PACKAGE_NAME, GOOGLE_SEARCH_PACKAGE_NAME),
                phase = AutoPilotPhase.LAUNCHING_GEMINI,
                statusMessage = if (enabled) {
                    "Opening Gemini & sending all saved reports JSON…"
                } else {
                    "All reports JSON + question copied. Paste in Gemini."
                },
                sessionId = sessionId,
                testTitle = userQuestion,
                pendingPrompt = fullPromptWithReportsJson,
                expectedPdfNames = expectedFileNames,
                secondPdfDispatched = !needSequential,
                secondPdfDispatchedAtMs = if (!needSequential) sessionId else 0L,
                pdfsConfirmedAttached = expectedFileNames.isEmpty(),
                promptInjected = false,
                promptSubmitted = false,
                downloadTapped = false,
                savedReportId = null,
                chatReportId = attachedReportId,
                savedChatMessageId = null,
                errorMessage = null,
                isAccessibilityEnabled = enabled
            )
        }
    }

    fun startChatGptAskAiSession(
        context: Context,
        prompt: String,
        expectedFileNames: List<String> = emptyList()
    ) {
        safWatcherJob?.cancel()
        val sessionId = System.currentTimeMillis()
        val enabled = getCachedAccessibilityEnabledAndRefreshAsync(context)
        _status.update {
            it.copy(
                mode = AutoPilotMode.ASK_AI_CHAT,
                targetPackages = setOf(CHATGPT_PACKAGE_NAME),
                phase = AutoPilotPhase.LAUNCHING_GEMINI,
                statusMessage = "Opening ChatGPT & uploading all saved reports JSON…",
                sessionId = sessionId,
                testTitle = "Ask ChatGPT All Reports Analysis",
                pendingPrompt = prompt,
                expectedPdfNames = expectedFileNames,
                secondPdfDispatched = true,
                secondPdfDispatchedAtMs = sessionId,
                pdfsConfirmedAttached = expectedFileNames.isEmpty(),
                promptInjected = false,
                promptSubmitted = false,
                downloadTapped = false,
                savedReportId = null,
                chatReportId = null,
                savedChatMessageId = null,
                errorMessage = null,
                isAccessibilityEnabled = enabled
            )
        }
    }

    fun updateMacroPhase(phase: AutoPilotPhase, message: String) {
        _status.update { state ->
            state.copy(
                phase = phase,
                statusMessage = message,
                promptInjected = state.promptInjected || phase == AutoPilotPhase.SUBMITTING_PROMPT || phase == AutoPilotPhase.WAITING_FOR_GEMINI,
                promptSubmitted = state.promptSubmitted || phase == AutoPilotPhase.WAITING_FOR_GEMINI || phase == AutoPilotPhase.CAPTURING_OUTPUT
            )
        }
    }

    fun markPromptInjected() {
        _status.update {
            val appName = if (it.targetPackages.contains(CHATGPT_PACKAGE_NAME)) "ChatGPT" else "Gemini"
            it.copy(
                phase = AutoPilotPhase.SUBMITTING_PROMPT,
                statusMessage = if (it.mode == AutoPilotMode.ASK_AI_CHAT) {
                    "JSON + question pasted! Submitting to $appName…"
                } else {
                    "Prompt pasted! Submitting to $appName…"
                },
                promptInjected = true
            )
        }
    }

    fun markPromptSubmitted() {
        _status.update {
            val isChatGpt = it.targetPackages.contains(CHATGPT_PACKAGE_NAME)
            it.copy(
                phase = AutoPilotPhase.WAITING_FOR_GEMINI,
                statusMessage = when {
                    isChatGpt -> "Prompt sent on ChatGPT! Download the .json file and return here to upload it."
                    it.mode == AutoPilotMode.ASK_AI_CHAT -> "Waiting for Gemini's full formatted answer…"
                    else -> "Waiting for Gemini to finish Base64 JSON…"
                },
                promptInjected = true,
                promptSubmitted = true
            )
        }
    }

    fun onRawOutputCaptured(
        context: Context,
        rawText: String,
        sourceLabel: String = "Gemini App (Auto-Pilot)"
    ) {
        val hash = rawText.trim().hashCode()
        if (hash == lastProcessedPayloadHash && _status.value.phase == AutoPilotPhase.DECODING_OFFLINE) {
            return
        }
        lastProcessedPayloadHash = hash

        val currentTitle = _status.value.testTitle.ifBlank { "Gemini Automated Test" }
        _status.update {
            it.copy(
                phase = AutoPilotPhase.DECODING_OFFLINE,
                statusMessage = "Decoding Base64 & saving report offline…"
            )
        }

        val appCtx = context.applicationContext
        scope.launch {
            val repo = AppContainer.getInstance(appCtx).examRepository
            GeminiAutomationBridge.parseAndStoreGeminiOutput(
                rawOutput = rawText,
                examRepository = repo,
                fallbackTitle = currentTitle,
                engineUsedLabel = sourceLabel
            ).onSuccess { reportId ->
                safWatcherJob?.cancel()
                _status.update {
                    it.copy(
                        phase = AutoPilotPhase.SAVED_SUCCESS,
                        statusMessage = "Analysis saved offline! Opening dashboard…",
                        savedReportId = reportId,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                Log.e(TAG, "Auto-Pilot decode/save failed", err)
                _status.update {
                    it.copy(
                        phase = AutoPilotPhase.ERROR,
                        statusMessage = "Failed to decode Gemini output",
                        errorMessage = err.localizedMessage ?: "Malformed Base64/JSON payload"
                    )
                }
            }
        }
    }

    fun onChatOutputCaptured(
        context: Context,
        rawText: String,
        sourceLabel: String = "Gemini App (Auto-Pilot)"
    ) {
        val appCtx = context.applicationContext
        val current = _status.value
        val cleaned = GeminiAutomationBridge.cleanCapturedGeminiChatReply(
            rawWindowText = rawText,
            sentPrompt = current.pendingPrompt,
            exactUserQuestion = current.testTitle
        )
        if (cleaned.isBlank()) {
            _status.update {
                it.copy(
                    phase = AutoPilotPhase.ERROR,
                    statusMessage = "Could not extract reply text",
                    errorMessage = "Gemini's response appeared empty. Try copying the reply or ensure Gemini finished responding."
                )
            }
            return
        }

        val hash = cleaned.hashCode()
        if (hash == lastProcessedPayloadHash && current.phase == AutoPilotPhase.DECODING_OFFLINE) {
            return
        }
        lastProcessedPayloadHash = hash

        _status.update {
            it.copy(
                phase = AutoPilotPhase.DECODING_OFFLINE,
                statusMessage = "Saving formatted AI response…"
            )
        }

        scope.launch {
            try {
                val repo = AppContainer.getInstance(appCtx).examRepository
                val msgId = repo.insertChatMessage(
                    com.example.data.local.ChatMessageEntity(
                        reportId = current.chatReportId,
                        role = "MODEL",
                        content = cleaned,
                        engineUsed = sourceLabel
                    )
                )
                _status.update {
                    it.copy(
                        phase = AutoPilotPhase.SAVED_SUCCESS,
                        statusMessage = "Full formatted reply saved!",
                        savedChatMessageId = msgId,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed saving Auto-Pilot chat reply", e)
                _status.update {
                    it.copy(
                        phase = AutoPilotPhase.ERROR,
                        statusMessage = "Failed saving Gemini reply",
                        errorMessage = e.localizedMessage ?: "Database write failed"
                    )
                }
            }
        }
    }

    fun checkClipboardOnResume(context: Context) {
        val appCtx = context.applicationContext
        val current = _status.value
        if (current.sessionId == 0L && !current.isActive) {
            return
        }
        if (current.targetPackages.contains(CHATGPT_PACKAGE_NAME)) {
            return
        }
        if (current.phase == AutoPilotPhase.DECODING_OFFLINE || current.phase == AutoPilotPhase.SAVED_SUCCESS) {
            return
        }
        try {
            val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            if (clipText.isBlank() || clipText == current.pendingPrompt) return

            if (current.mode == AutoPilotMode.ASK_AI_CHAT && current.isActive) {
                scope.launch {
                    val cleaned = GeminiAutomationBridge.cleanCapturedGeminiChatReply(
                        rawWindowText = clipText,
                        sentPrompt = current.pendingPrompt,
                        exactUserQuestion = current.testTitle
                    )
                    if (cleaned.isNotBlank() && cleaned.hashCode() != lastProcessedPayloadHash) {
                        onChatOutputCaptured(
                            context = appCtx,
                            rawText = clipText,
                            sourceLabel = "Gemini App (Auto-Clipboard)"
                        )
                    }
                }
                return
            }

            scope.launch {
                if (GeminiAutomationBridge.containsCompleteStructuredPayload(clipText)) {
                    val hash = clipText.trim().hashCode()
                    if (hash != lastProcessedPayloadHash) {
                        onRawOutputCaptured(
                            context = appCtx,
                            rawText = clipText,
                            sourceLabel = "Gemini App (Auto-Clipboard)"
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Clipboard inspection skipped", e)
        }
    }

    fun scanWatchedFolderOnce(context: Context) {
        val appCtx = context.applicationContext
        val current = _status.value
        if (current.targetPackages.contains(CHATGPT_PACKAGE_NAME)) {
            return
        }
        if (current.watchedFolderUri == null && current.sessionId == 0L) {
            return
        }
        val treeUriStr = current.watchedFolderUri
        scope.launch {
            runLatestFileScans(
                context = appCtx,
                treeUri = treeUriStr?.let { Uri.parse(it) },
                sessionStartMs = current.sessionId.takeIf { it > 0L } ?: (System.currentTimeMillis() - 300_000L)
            )
        }
    }

    private fun startSafBackgroundPolling(context: Context, sessionId: Long) {
        val appCtx = context.applicationContext
        safWatcherJob?.cancel()
        safWatcherJob = scope.launch {
            // Adaptive backoff across ~4 minutes instead of flat 2s spin from t=0:
            // Wait initial 4s while PDFs upload/paste, then 3s (10x), 5s (18x), 8s (15x)
            delay(4_000L)
            var attempt = 0
            while (isActive && attempt < 44) {
                val snapshot = _status.value
                if (snapshot.sessionId != sessionId ||
                    !snapshot.isActive ||
                    snapshot.targetPackages.contains(CHATGPT_PACKAGE_NAME) ||
                    snapshot.mode == AutoPilotMode.ASK_AI_CHAT
                ) {
                    return@launch
                }
                val treeUri = snapshot.watchedFolderUri?.let { Uri.parse(it) }
                val found = runLatestFileScans(
                    context = appCtx,
                    treeUri = treeUri,
                    sessionStartMs = sessionId
                )
                if (found) return@launch
                attempt++
                val nextDelayMs = when {
                    attempt < 10 -> 3_000L
                    attempt < 28 -> 5_000L
                    else -> 8_000L
                }
                delay(nextDelayMs)
            }
        }
    }

    private fun runLatestFileScans(
        context: Context,
        treeUri: Uri?,
        sessionStartMs: Long
    ): Boolean {
        val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
        val processedSet = cachedProcessedKeys ?: synchronized(this) {
            cachedProcessedKeys ?: LinkedHashSet(
                prefs.getStringSet(KEY_PROCESSED_FILES, emptySet()).orEmpty()
            ).also { cachedProcessedKeys = it }
        }
        val expectedStem = _status.value.targetJsonFileStem.ifBlank { TARGET_JSON_FILE_STEM }

        val safMatch = treeUri?.let {
            SafFolderWatcher.findLatestUnprocessedAnalysisFile(
                context = context,
                treeUri = it,
                alreadyProcessedKeys = processedSet,
                expectedStem = expectedStem
            )
        }

        val match = safMatch ?: SafFolderWatcher.findLatestDownloadInMediaStore(
            context = context,
            sessionStartEpochMs = sessionStartMs,
            alreadyProcessedKeys = processedSet,
            expectedStem = expectedStem
        ) ?: return false

        synchronized(this) {
            processedSet.add(match.fileKey)
            while (processedSet.size > 150) {
                val oldest = processedSet.firstOrNull() ?: break
                processedSet.remove(oldest)
            }
            prefs.edit().putStringSet(KEY_PROCESSED_FILES, processedSet.toSet()).apply()
        }

        onRawOutputCaptured(
            context = context,
            rawText = match.content,
            sourceLabel = "Gemini File (${match.displayName})"
        )
        return true
    }

    fun consumeSavedReportId() {
        _status.update {
            it.copy(
                phase = AutoPilotPhase.IDLE,
                statusMessage = "",
                pendingPrompt = "",
                expectedPdfNames = emptyList(),
                savedReportId = null,
                savedChatMessageId = null,
                errorMessage = null
            )
        }
    }

    fun consumeSavedChatMessageId() {
        _status.update {
            it.copy(
                phase = AutoPilotPhase.IDLE,
                statusMessage = "",
                pendingPrompt = "",
                expectedPdfNames = emptyList(),
                savedChatMessageId = null,
                errorMessage = null
            )
        }
    }

    fun resetSession() {
        safWatcherJob?.cancel()
        _status.update {
            it.copy(
                phase = AutoPilotPhase.IDLE,
                statusMessage = "",
                testTitle = "",
                pendingPrompt = "",
                expectedPdfNames = emptyList(),
                promptInjected = false,
                promptSubmitted = false,
                downloadTapped = false,
                savedReportId = null,
                savedChatMessageId = null,
                errorMessage = null
            )
        }
    }

    private fun extractFolderLabel(uri: Uri): String {
        val last = uri.lastPathSegment.orEmpty()
        return last.substringAfterLast(':').ifBlank { "Selected Folder" }
    }
}
