package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity

private const val TAG = "GeminiA11yService"

internal enum class IdleFastPathAction {
    IGNORE,
    CLEANUP_AND_IGNORE,
    RETURN_TO_EXAMPULSE,
    PROCESS_ACTIVE_SESSION
}

/**
 * Accessibility Macro Auto-Pilot for automating dual-PDF attachment verification,
 * prompt pasting, automatic sending, downloadable JSON file clicking, and full
 * response capture across Gemini App, Google App, and ChatGPT containers.
 */
class GeminiAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var statusPillView: LinearLayout? = null
    private var statusTitleView: TextView? = null
    private var statusSubtitleView: TextView? = null
    private var dismissButtonView: TextView? = null
    private var lastOverlayTitle: String = ""
    private var lastOverlaySubtitle: String = ""

    private var lastObservedResponseText: String = ""
    private var lastCapturedHash: Int = 0
    private var lastInjectSessionId: Long = -1L
    private var lastSubmitSessionId: Long = -1L
    private var lastReturnedSessionId: Long = -1L
    private var dismissedOverlaySessionId: Long = -1L
    private var lastPasteTimestampMs: Long = 0L
    private var lastSubmitAttemptAtMs: Long = 0L
    private var lastEventStepUptimeMs: Long = 0L
    private var submitAttemptCount: Int = 0
    private var missingSendPollCount: Int = 0
    private var activeSubmitSessionId: Long = -1L
    private var pendingFinalizeRunnable: Runnable? = null
    private var heartbeatRunnable: Runnable? = null
    private var heartbeatSessionId: Long = -1L

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = applicationContext.getSystemService(WINDOW_SERVICE) as? WindowManager
        AutoPilotCoordinator.refreshAccessibilityStatusAsync(applicationContext)
        Log.i(TAG, "ExamPulse Auto-Pilot AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val status = AutoPilotCoordinator.status.value
        val hasResources = statusPillView != null ||
            heartbeatRunnable != null ||
            pendingFinalizeRunnable != null ||
            lastObservedResponseText.isNotEmpty()

        when (
            classifyAccessibilityEvent(
                status = status,
                eventPackage = event?.packageName,
                lastReturnedSessionId = lastReturnedSessionId,
                hasOverlayOrTimers = hasResources
            )
        ) {
            IdleFastPathAction.IGNORE -> return
            IdleFastPathAction.CLEANUP_AND_IGNORE -> {
                stopTimersAndOverlay()
                return
            }
            IdleFastPathAction.RETURN_TO_EXAMPULSE -> {
                lastReturnedSessionId = status.sessionId
                stopTimersAndOverlay()
                val targetTab = if (status.mode == AutoPilotMode.ASK_AI_CHAT) "ask_ai" else null
                bringExamPulseToForeground(targetTab)
                return
            }
            IdleFastPathAction.PROCESS_ACTIVE_SESSION -> Unit
        }

        val nowUptime = SystemClock.uptimeMillis()
        ensureHeartbeatRunning(status.sessionId)
        val minGapMs = if (status.promptSubmitted && status.mode == AutoPilotMode.REPORT_ANALYSIS) 500L else 280L
        if (nowUptime - lastEventStepUptimeMs < minGapMs) {
            return
        }
        lastEventStepUptimeMs = nowUptime
        processMacroStep()
    }

    private fun stopTimersAndOverlay() {
        heartbeatRunnable?.let { mainHandler.removeCallbacks(it) }
        heartbeatRunnable = null
        heartbeatSessionId = -1L
        pendingFinalizeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingFinalizeRunnable = null
        lastObservedResponseText = ""
        hideOverlayPill()
    }

    private fun stopHeartbeatOnly() {
        heartbeatRunnable?.let { mainHandler.removeCallbacks(it) }
        heartbeatRunnable = null
        heartbeatSessionId = -1L
    }

    private fun ensureHeartbeatRunning(sessionId: Long) {
        if (heartbeatRunnable != null && heartbeatSessionId == sessionId) return
        stopHeartbeatOnly()
        heartbeatSessionId = sessionId
        val ticker = object : Runnable {
            override fun run() {
                val st = AutoPilotCoordinator.status.value
                if (st.phase == AutoPilotPhase.SAVED_SUCCESS &&
                    st.sessionId == sessionId &&
                    st.sessionId != lastReturnedSessionId
                ) {
                    lastReturnedSessionId = st.sessionId
                    stopTimersAndOverlay()
                    val targetTab = if (st.mode == AutoPilotMode.ASK_AI_CHAT) "ask_ai" else null
                    bringExamPulseToForeground(targetTab)
                    return
                }
                if (!st.isActive || st.sessionId != sessionId) {
                    stopTimersAndOverlay()
                    return
                }
                if (st.promptSubmitted &&
                    (st.mode == AutoPilotMode.ASK_AI_CHAT || st.targetPackages.contains(CHATGPT_PACKAGE_NAME))
                ) {
                    stopHeartbeatOnly()
                    return
                }

                processMacroStep()

                val afterSt = AutoPilotCoordinator.status.value
                if (!afterSt.isActive ||
                    afterSt.sessionId != sessionId ||
                    (afterSt.promptSubmitted &&
                        (afterSt.mode == AutoPilotMode.ASK_AI_CHAT ||
                            afterSt.targetPackages.contains(CHATGPT_PACKAGE_NAME)))
                ) {
                    stopHeartbeatOnly()
                    return
                }

                val nextDelayMs = when {
                    afterSt.promptSubmitted && afterSt.downloadTapped -> 1_400L
                    afterSt.promptSubmitted -> 1_100L
                    else -> 650L
                }
                mainHandler.postDelayed(this, nextDelayMs)
            }
        }
        heartbeatRunnable = ticker
        mainHandler.postDelayed(ticker, 650L)
    }

    private fun processMacroStep() {
        val status = AutoPilotCoordinator.status.value
        if (!status.isActive) {
            stopTimersAndOverlay()
            return
        }

        // Phase 3 immediate exit for Ask AI / ChatGPT before doing ANY AccessibilityNodeInfo tree work
        val isChatGptSession = status.targetPackages.contains(CHATGPT_PACKAGE_NAME)
        if (status.promptSubmitted) {
            if (status.mode == AutoPilotMode.ASK_AI_CHAT) {
                stopTimersAndOverlay()
                AutoPilotCoordinator.resetSession()
                return
            }
            if (isChatGptSession) {
                stopHeartbeatOnly()
                return
            }
        }

        val needsInputLookup = status.pdfsConfirmedAttached && !status.promptSubmitted
        val rootSelection = if (needsInputLookup) {
            findBestTargetRootWithInput(status.targetPackages) ?: return
        } else {
            val foundRoot = findBestTargetRoot(status.targetPackages) ?: return
            RootWithInput(foundRoot, null)
        }
        val root = rootSelection.root
        val initialInputNode = rootSelection.inputNode
        val activePkg = root.packageName

        val targetLabel = if (charSequenceEquals(activePkg, CHATGPT_PACKAGE_NAME)) "ChatGPT" else "Gemini"
        showOrUpdateOverlayPill(
            "ExamPulse Auto-Pilot",
            status.statusMessage.ifBlank { "Automating $targetLabel…" }
        )

        try {
            // Phase 0: Wait for attached PDF/JSON files & confirm attachments aren't still uploading
            if (!status.pdfsConfirmedAttached) {
                if (!status.secondPdfDispatched) {
                    if (status.mode == AutoPilotMode.REPORT_ANALYSIS) {
                        showOrUpdateOverlayPill("Auto-Pilot • Step 1/5", "Uploading Question Paper & Answer Key PDFs…")
                    }
                    return
                }
                val attachScan = scanWindowSinglePass(
                    root = root,
                    expectedPdfNames = status.expectedPdfNames,
                    checkUploads = true,
                    checkAttachments = status.expectedPdfNames.isNotEmpty(),
                    findInput = false,
                    checkGenerating = false,
                    findDownload = false,
                    collectText = false
                )
                val stillUploading = attachScan.isUploading
                val detectedChips = maxOf(
                    attachScan.matchedExpectedCount,
                    attachScan.pdfChipMatches.coerceAtMost(status.expectedPdfNames.size)
                )
                val elapsedSinceSecond = System.currentTimeMillis() - status.secondPdfDispatchedAtMs

                val readyToPaste = if (status.mode == AutoPilotMode.ASK_AI_CHAT) {
                    !stillUploading && (detectedChips >= status.expectedPdfNames.size || elapsedSinceSecond >= 4_000L)
                } else {
                    !stillUploading && (detectedChips >= status.expectedPdfNames.size || elapsedSinceSecond >= 7_500L)
                }

                if (!readyToPaste) {
                    if (status.mode == AutoPilotMode.REPORT_ANALYSIS) {
                        showOrUpdateOverlayPill(
                            "Auto-Pilot • Step 1/5",
                            if (stillUploading) "Waiting for both PDFs to finish uploading…"
                            else "Attaching PDFs (${detectedChips.coerceAtLeast(1)}/${status.expectedPdfNames.size})…"
                        )
                    }
                    return
                }
                AutoPilotCoordinator.markPdfsAttachedConfirmed()
            }

            // Phase 1: Auto-paste prompt into Gemini/ChatGPT input field if not already injected
            val currentForPaste = AutoPilotCoordinator.status.value
            var cachedInputNode = initialInputNode
            if (!currentForPaste.promptInjected &&
                currentForPaste.sessionId != lastInjectSessionId &&
                currentForPaste.pendingPrompt.isNotBlank()
            ) {
                val inputNode = cachedInputNode ?: findEditableInputNode(root).also { cachedInputNode = it }
                if (inputNode != null) {
                    val existing = inputNode.text?.toString().orEmpty()
                    val alreadyInjected = existing == currentForPaste.pendingPrompt ||
                        existing.contains(B64_START_MARKER) ||
                        (existing.length > 40 && existing.contains(TARGET_JSON_FILE_NAME)) ||
                        (currentForPaste.mode == AutoPilotMode.ASK_AI_CHAT &&
                            (existing.contains("saved test reports data in JSON format") ||
                                existing.contains("Attached are 2 combined JSON files") ||
                                existing.contains("exampulse_all_saved_reports_master.json") ||
                                existing.contains("Attached are all my saved exam report JSON files") ||
                                existing.contains("Attached are all my saved exam diagnostic report JSON files") ||
                                existing.contains("Here is all my saved exam reports JSON data") ||
                                existing.contains("exampulse_my_marked_answers.json")))

                    if (!alreadyInjected) {
                        GeminiAutomationBridge.copyPromptToClipboard(applicationContext, currentForPaste.pendingPrompt)
                        inputNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

                        val args = Bundle().apply {
                            putCharSequence(
                                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                currentForPaste.pendingPrompt
                            )
                        }
                        val setOk = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                        inputNode.refresh()
                        val postText = inputNode.text?.toString().orEmpty()
                        if (!setOk || postText.isBlank()) {
                            inputNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                        }
                    }

                    lastInjectSessionId = currentForPaste.sessionId
                    lastPasteTimestampMs = System.currentTimeMillis()
                    activeSubmitSessionId = currentForPaste.sessionId
                    submitAttemptCount = 0
                    missingSendPollCount = 0
                    lastSubmitAttemptAtMs = 0L
                    lastSubmitSessionId = -1L
                    AutoPilotCoordinator.markPromptInjected()
                    val step2Label = if (currentForPaste.mode == AutoPilotMode.ASK_AI_CHAT) {
                        "JSON + question pasted! Sending…"
                    } else {
                        "Prompt pasted! Submitting to $targetLabel…"
                    }
                    showOrUpdateOverlayPill("Auto-Pilot • Step 2/5", step2Label)
                }
            }

            // Phase 2: Auto-tap Send button with verified submission & gesture tap + IME Enter fallback
            val refreshedStatus = AutoPilotCoordinator.status.value
            if (refreshedStatus.promptInjected && !refreshedStatus.promptSubmitted) {
                val now = System.currentTimeMillis()
                if (activeSubmitSessionId != refreshedStatus.sessionId) {
                    activeSubmitSessionId = refreshedStatus.sessionId
                    submitAttemptCount = 0
                    missingSendPollCount = 0
                    lastSubmitAttemptAtMs = 0L
                }

                // Wait briefly after pasting so Gemini/ChatGPT renders the active Send button
                if (now - lastPasteTimestampMs < 400L) {
                    return
                }

                // Single pass for submit readiness: generating state, uploads, input text, and send button
                val submitScan = scanWindowSinglePass(
                    root = root,
                    expectedPdfNames = emptyList(),
                    checkUploads = (now - refreshedStatus.secondPdfDispatchedAtMs) < 12_000L,
                    checkAttachments = false,
                    findInput = cachedInputNode == null,
                    checkGenerating = true,
                    findDownload = false,
                    collectText = false
                )
                val currentInput = cachedInputNode?.also { it.refresh() } ?: submitScan.inputNode
                if (didPromptActuallySubmitFast(submitScan.isStillGenerating, currentInput, refreshedStatus)) {
                    onPromptSubmitConfirmed(refreshedStatus)
                    return
                }

                val uploadsCleared = !submitScan.isUploading ||
                    (now - refreshedStatus.secondPdfDispatchedAtMs) >= 12_000L
                if (!uploadsCleared) {
                    return
                }

                if (now - lastSubmitAttemptAtMs < 1_700L || submitAttemptCount >= 10) {
                    return
                }

                val isGeminiTarget = !charSequenceEquals(activePkg, CHATGPT_PACKAGE_NAME)
                val sendTarget = findSendButtonTarget(root, currentInput)
                if (sendTarget != null && (sendTarget.clickableNode.isEnabled || sendTarget.tapNode.isEnabled)) {
                    val sessionId = refreshedStatus.sessionId
                    submitAttemptCount++
                    missingSendPollCount = 0
                    lastSubmitAttemptAtMs = now
                    lastSubmitSessionId = sessionId

                    val delayMs = if (submitAttemptCount == 1) 300L else 80L
                    mainHandler.postDelayed({
                        val latestStatus = AutoPilotCoordinator.status.value
                        if (!latestStatus.isActive || latestStatus.promptSubmitted || latestStatus.sessionId != sessionId) {
                            return@postDelayed
                        }

                        val latestRoot = findBestTargetRoot(latestStatus.targetPackages) ?: return@postDelayed
                        val latestInput = findEditableInputNode(latestRoot)
                        if (didPromptActuallySubmit(latestRoot, latestInput, latestStatus)) {
                            onPromptSubmitConfirmed(latestStatus)
                            return@postDelayed
                        }

                        val freshTarget = findSendButtonTarget(latestRoot, latestInput) ?: sendTarget
                        if (isGeminiTarget) {
                            if (submitAttemptCount % 2 == 1) {
                                performGestureTapOnNode(freshTarget.tapNode)
                                freshTarget.clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            } else {
                                val clicked = freshTarget.clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                if (!clicked) {
                                    performGestureTapOnNode(freshTarget.tapNode)
                                }
                            }
                        } else {
                            val useGestureFirst = submitAttemptCount >= 2
                            var acted = false
                            if (!useGestureFirst) {
                                acted = freshTarget.clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            }
                            if (!acted || useGestureFirst) {
                                acted = performGestureTapOnNode(freshTarget.tapNode) ||
                                    freshTarget.clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            }
                        }

                        mainHandler.postDelayed({
                            val checkStatus = AutoPilotCoordinator.status.value
                            if (!checkStatus.isActive || checkStatus.promptSubmitted || checkStatus.sessionId != sessionId) {
                                return@postDelayed
                            }
                            val verifyRoot = findBestTargetRoot(checkStatus.targetPackages)
                            val verifyInput = verifyRoot?.let { findEditableInputNode(it) }
                            if (verifyRoot != null && didPromptActuallySubmit(verifyRoot, verifyInput, checkStatus)) {
                                onPromptSubmitConfirmed(checkStatus)
                            } else if (verifyRoot != null) {
                                val retryTarget = findSendButtonTarget(verifyRoot, verifyInput)
                                if (retryTarget != null) {
                                    performGestureTapOnNode(retryTarget.tapNode)
                                }
                                if (isGeminiTarget && submitAttemptCount >= 2 && verifyInput != null &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                                ) {
                                    verifyInput.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                                    verifyInput.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                                }
                                mainHandler.postDelayed({
                                    val finalStatus = AutoPilotCoordinator.status.value
                                    if (!finalStatus.isActive || finalStatus.promptSubmitted || finalStatus.sessionId != sessionId) {
                                        return@postDelayed
                                    }
                                    val finalRoot = findBestTargetRoot(finalStatus.targetPackages)
                                    val finalInput = finalRoot?.let { findEditableInputNode(it) }
                                    if (finalRoot != null && didPromptActuallySubmit(finalRoot, finalInput, finalStatus)) {
                                        onPromptSubmitConfirmed(finalStatus)
                                    } else {
                                        lastSubmitSessionId = -1L
                                    }
                                }, 650L)
                            } else {
                                lastSubmitSessionId = -1L
                            }
                        }, 750L)
                    }, delayMs)
                    return
                } else if (currentInput != null) {
                    missingSendPollCount++
                    if (missingSendPollCount >= 2 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        submitAttemptCount++
                        lastSubmitAttemptAtMs = now
                        currentInput.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                        currentInput.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    }
                }
            }

            // Phase 3: Monitor response tree (Gemini REPORT_ANALYSIS only; ASK_AI/ChatGPT returned early above)
            val activeStatus = AutoPilotCoordinator.status.value
            if (activeStatus.promptSubmitted && activeStatus.mode == AutoPilotMode.REPORT_ANALYSIS) {
                if (activeStatus.targetPackages.contains(CHATGPT_PACKAGE_NAME)) {
                    stopHeartbeatOnly()
                    return
                }
                // Single pass checks generating state, download button, JSON card indicator,
                // and only allocates window text StringBuilder when needed.
                val phase3Scan = scanWindowSinglePass(
                    root = root,
                    expectedPdfNames = emptyList(),
                    checkUploads = false,
                    checkAttachments = false,
                    findInput = false,
                    checkGenerating = true,
                    findDownload = !activeStatus.downloadTapped,
                    collectText = true
                )
                val stillGenerating = phase3Scan.isStillGenerating
                val downloadBtn = phase3Scan.downloadButton
                if (!activeStatus.downloadTapped &&
                    downloadBtn != null &&
                    (phase3Scan.hasJsonMention || phase3Scan.collectedText.contains(".json", ignoreCase = true))
                ) {
                    val tapped = downloadBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (tapped) {
                        AutoPilotCoordinator.markDownloadButtonTapped()
                        showOrUpdateOverlayPill(
                            "Auto-Pilot • Step 4/5",
                            "Downloading $TARGET_JSON_FILE_NAME…"
                        )
                    }
                }

                if (!stillGenerating && phase3Scan.collectedText.isNotEmpty() &&
                    GeminiAutomationBridge.containsCompleteStructuredPayload(phase3Scan.collectedText)
                ) {
                    scheduleStableReportCapture(phase3Scan.collectedText, activeStatus.sessionId)
                } else if (!stillGenerating) {
                    AutoPilotCoordinator.scanWatchedFolderOnce(applicationContext)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error during Gemini macro step", e)
        }
    }

    private fun scheduleStableReportCapture(candidateText: String, sessionId: Long) {
        if (candidateText == lastObservedResponseText && pendingFinalizeRunnable != null) {
            return
        }
        lastObservedResponseText = candidateText
        pendingFinalizeRunnable?.let { mainHandler.removeCallbacks(it) }

        showOrUpdateOverlayPill("Auto-Pilot • Step 5/5", "Analysis output detected! Capturing…")

        val runnable = Runnable {
            pendingFinalizeRunnable = null
            val currentStatus = AutoPilotCoordinator.status.value
            if (!currentStatus.isActive || currentStatus.sessionId != sessionId) {
                lastObservedResponseText = ""
                return@Runnable
            }

            val freshRoot = rootInActiveWindow
            val finalPayload = if (freshRoot != null) {
                val freshText = collectWindowText(freshRoot)
                if (GeminiAutomationBridge.containsCompleteStructuredPayload(freshText)) freshText else candidateText
            } else {
                candidateText
            }
            lastObservedResponseText = ""

            val hash = finalPayload.trim().hashCode()
            if (hash == lastCapturedHash) return@Runnable
            lastCapturedHash = hash

            AutoPilotCoordinator.updateMacroPhase(
                AutoPilotPhase.CAPTURING_OUTPUT,
                "Captured! Decoding & opening dashboard…"
            )
            AutoPilotCoordinator.onRawOutputCaptured(
                context = applicationContext,
                rawText = finalPayload,
                sourceLabel = "Gemini App (Accessibility Auto-Pilot)"
            )

            lastReturnedSessionId = sessionId
            stopTimersAndOverlay()
            bringExamPulseToForeground(targetTab = null)
        }
        pendingFinalizeRunnable = runnable
        mainHandler.postDelayed(runnable, 1_600L)
    }

    private data class RootWithInput(
        val root: AccessibilityNodeInfo,
        val inputNode: AccessibilityNodeInfo?
    )

    private class WindowScanResult {
        var inputNode: AccessibilityNodeInfo? = null
        var isUploading: Boolean = false
        var isStillGenerating: Boolean = false
        var pdfChipMatches: Int = 0
        var matchedExpectedCount: Int = 0
        var downloadButton: AccessibilityNodeInfo? = null
        var hasJsonMention: Boolean = false
        var collectedText: String = ""
    }

    private fun scanWindowSinglePass(
        root: AccessibilityNodeInfo,
        expectedPdfNames: List<String>,
        checkUploads: Boolean,
        checkAttachments: Boolean,
        findInput: Boolean,
        checkGenerating: Boolean,
        findDownload: Boolean,
        collectText: Boolean
    ): WindowScanResult {
        val result = WindowScanResult()
        val matchedNeedles = if (checkAttachments && expectedPdfNames.isNotEmpty()) {
            BooleanArray(expectedPdfNames.size)
        } else {
            null
        }
        val cleanNeedles = if (matchedNeedles != null) {
            Array(expectedPdfNames.size) { idx ->
                expectedPdfNames[idx].substringBeforeLast('.').take(18)
            }
        } else {
            emptyArray()
        }
        var fallbackInput: AccessibilityNodeInfo? = null
        var preferredInput: AccessibilityNodeInfo? = null
        val textSb = if (collectText) StringBuilder(2048) else null

        var visitedNodes = 0

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_TREE_DEPTH || visitedNodes >= MAX_TREE_NODES) return
            visitedNodes++
            val isVisible = node.isVisibleToUser
            val txt = node.text
            val desc = node.contentDescription

            if (isVisible) {
                if (checkUploads && !result.isUploading) {
                    val cls = node.className
                    if ((cls != null && cls.contains("progressbar", ignoreCase = true)) ||
                        (desc != null && (desc.contains("uploading", ignoreCase = true) ||
                            desc.contains("attaching", ignoreCase = true))) ||
                        (txt != null && txt.contains("uploading", ignoreCase = true))
                    ) {
                        result.isUploading = true
                    }
                }

                if (checkGenerating && !result.isStillGenerating) {
                    if ((desc != null && (desc.contains("stop generating", ignoreCase = true) ||
                            desc.contains("stop responding", ignoreCase = true) ||
                            desc.contains("stop response", ignoreCase = true))) ||
                        (txt != null && (charSequenceEqualsIgnoreCase(txt, "stop generating") ||
                            charSequenceEqualsIgnoreCase(txt, "stop")))
                    ) {
                        result.isStillGenerating = true
                    }
                }

                if (findInput) {
                    val cls = node.className
                    val isInput = (node.isEditable && node.isFocusable) ||
                        (cls != null && cls.contains("EditText", ignoreCase = true))
                    if (isInput) {
                        fallbackInput = node
                        val hint = node.hintText
                        val viewId = node.viewIdResourceName
                        val isSearch = (hint != null && hint.contains("search", ignoreCase = true)) ||
                            (desc != null && desc.contains("search", ignoreCase = true)) ||
                            (viewId != null && viewId.contains("search", ignoreCase = true))
                        if (!isSearch) {
                            preferredInput = node
                        }
                    }
                }

                if (findDownload && result.downloadButton == null && node.isClickable) {
                    val viewId = node.viewIdResourceName
                    val looksLikeDownload =
                        (desc != null && (desc.contains("download", ignoreCase = true) ||
                            desc.contains("save file", ignoreCase = true))) ||
                            (txt != null && (charSequenceEqualsIgnoreCase(txt, "download") ||
                                charSequenceEqualsIgnoreCase(txt, "export"))) ||
                            (viewId != null && viewId.contains("download", ignoreCase = true))
                    if (looksLikeDownload) {
                        result.downloadButton = node
                    }
                }
            }

            if (checkAttachments && matchedNeedles != null && (!txt.isNullOrBlank() || !desc.isNullOrBlank())) {
                for (i in cleanNeedles.indices) {
                    if (!matchedNeedles[i]) {
                        val needle = cleanNeedles[i]
                        if (needle.length >= 3 &&
                            ((txt != null && txt.contains(needle, ignoreCase = true)) ||
                                (desc != null && desc.contains(needle, ignoreCase = true)))
                        ) {
                            matchedNeedles[i] = true
                            result.matchedExpectedCount++
                        }
                    }
                }
                val isBadge =
                    (txt != null && (trimmedEqualsIgnoreCase(txt, "pdf") ||
                        trimmedEqualsIgnoreCase(txt, "json") ||
                        txt.contains(".pdf", ignoreCase = true) ||
                        txt.contains(".json", ignoreCase = true))) ||
                        (desc != null && (trimmedEqualsIgnoreCase(desc, "pdf") ||
                            trimmedEqualsIgnoreCase(desc, "json") ||
                            desc.contains(".pdf", ignoreCase = true) ||
                            desc.contains(".json", ignoreCase = true) ||
                            desc.contains("pdf document", ignoreCase = true) ||
                            desc.contains("json", ignoreCase = true) ||
                            desc.contains("remove attachment", ignoreCase = true)))
                if (isBadge) {
                    result.pdfChipMatches++
                }
            }

            if (textSb != null && !node.isEditable && !txt.isNullOrBlank()) {
                if (!result.hasJsonMention &&
                    (txt.contains(TARGET_JSON_FILE_STEM, ignoreCase = true) ||
                        txt.contains(".json", ignoreCase = true))
                ) {
                    result.hasJsonMention = true
                }
                textSb.append(txt).append('\n')
            } else if (!result.hasJsonMention && findDownload &&
                ((txt != null && (txt.contains(TARGET_JSON_FILE_STEM, ignoreCase = true) ||
                    txt.contains(".json", ignoreCase = true))) ||
                    (desc != null && (desc.contains(TARGET_JSON_FILE_STEM, ignoreCase = true) ||
                        desc.contains(".json", ignoreCase = true))))
            ) {
                result.hasJsonMention = true
            }

            for (i in 0 until node.childCount) {
                if (visitedNodes >= MAX_TREE_NODES) break
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
            }
        }

        walk(root, 0)
        result.inputNode = preferredInput ?: fallbackInput
        if (textSb != null && textSb.isNotEmpty()) {
            result.collectedText = textSb.toString()
        }
        return result
    }

    private fun isGeminiStillGenerating(node: AccessibilityNodeInfo, depth: Int = 0): Boolean {
        if (depth > MAX_TREE_DEPTH) return false
        if (node.isVisibleToUser) {
            val desc = node.contentDescription
            val text = node.text
            if ((desc != null && (desc.contains("stop generating", ignoreCase = true) ||
                    desc.contains("stop responding", ignoreCase = true) ||
                    desc.contains("stop response", ignoreCase = true))) ||
                (text != null && (charSequenceEqualsIgnoreCase(text, "stop generating") ||
                    charSequenceEqualsIgnoreCase(text, "stop")))
            ) {
                return true
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (isGeminiStillGenerating(child, depth + 1)) return true
        }
        return false
    }

    private fun bringExamPulseToForeground(targetTab: String? = null) {
        try {
            val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                if (!targetTab.isNullOrBlank()) {
                    putExtra(MainActivity.EXTRA_NAVIGATE_TAB, targetTab)
                }
            }
            startActivity(launchIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed returning ExamPulse to foreground", e)
        }
    }

    private fun findEditableInputNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var fallbackInput: AccessibilityNodeInfo? = null
        var preferredInput: AccessibilityNodeInfo? = null
        var visitedNodes = 0
        fun collect(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_TREE_DEPTH || visitedNodes >= MAX_INPUT_SEARCH_NODES) return
            visitedNodes++
            if (node.isVisibleToUser) {
                val cls = node.className
                val isInput = (node.isEditable && node.isFocusable) ||
                    (cls != null && cls.contains("EditText", ignoreCase = true))
                if (isInput) {
                    fallbackInput = node
                    val hint = node.hintText
                    val desc = node.contentDescription
                    val viewId = node.viewIdResourceName
                    val isSearch = (hint != null && hint.contains("search", ignoreCase = true)) ||
                        (desc != null && desc.contains("search", ignoreCase = true)) ||
                        (viewId != null && viewId.contains("search", ignoreCase = true))
                    if (!isSearch) {
                        preferredInput = node
                    }
                }
            }
            for (i in 0 until node.childCount) {
                if (preferredInput != null || visitedNodes >= MAX_INPUT_SEARCH_NODES) break
                val child = node.getChild(i) ?: continue
                collect(child, depth + 1)
            }
        }
        collect(root, 0)
        return preferredInput ?: fallbackInput
    }

    private fun findBestTargetRoot(targetPackages: Set<String>): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && containsPackage(targetPackages, active.packageName)) {
            return active
        }
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        for (win in windowList) {
            val wRoot = win.root ?: continue
            if (containsPackage(targetPackages, wRoot.packageName)) {
                return wRoot
            }
        }
        return null
    }

    private fun findBestTargetRootWithInput(targetPackages: Set<String>): RootWithInput? {
        val active = rootInActiveWindow
        if (active != null && containsPackage(targetPackages, active.packageName)) {
            val activeInput = findEditableInputNode(active)
            if (activeInput != null) {
                return RootWithInput(active, activeInput)
            }
        }
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        var fallbackTargetRoot: AccessibilityNodeInfo? = null
        for (win in windowList) {
            val wRoot = win.root ?: continue
            if (containsPackage(targetPackages, wRoot.packageName)) {
                val winInput = findEditableInputNode(wRoot)
                if (winInput != null) {
                    return RootWithInput(wRoot, winInput)
                }
                if (fallbackTargetRoot == null) {
                    fallbackTargetRoot = wRoot
                }
            }
        }
        val chosenRoot = if (active != null && containsPackage(targetPackages, active.packageName)) {
            active
        } else {
            fallbackTargetRoot
        }
        return chosenRoot?.let { RootWithInput(it, null) }
    }

    private fun didPromptActuallySubmitFast(
        isStillGenerating: Boolean,
        inputNode: AccessibilityNodeInfo?,
        status: AutoPilotStatus
    ): Boolean {
        if (isStillGenerating) return true
        val needle = status.pendingPrompt.trim().take(36)
        if (needle.isBlank()) return false
        val currentText = inputNode?.text
        if (inputNode != null && currentText != null && currentText.contains(needle)) {
            return false
        }
        return submitAttemptCount > 0 && inputNode != null &&
            (currentText.isNullOrBlank() || !currentText.contains(needle))
    }

    private fun didPromptActuallySubmit(
        root: AccessibilityNodeInfo,
        inputNode: AccessibilityNodeInfo?,
        status: AutoPilotStatus
    ): Boolean {
        return didPromptActuallySubmitFast(isGeminiStillGenerating(root), inputNode, status)
    }

    private fun onPromptSubmitConfirmed(status: AutoPilotStatus) {
        if (AutoPilotCoordinator.status.value.promptSubmitted) return
        AutoPilotCoordinator.markPromptSubmitted()
        val isChatGptTarget = status.targetPackages.contains(CHATGPT_PACKAGE_NAME)
        if (status.mode == AutoPilotMode.ASK_AI_CHAT) {
            stopTimersAndOverlay()
            AutoPilotCoordinator.resetSession()
        } else if (isChatGptTarget) {
            stopHeartbeatOnly()
            showOrUpdateOverlayPill(
                "Prompt Sent on ChatGPT!",
                "Download .json file & return to ExamPulse to upload it"
            )
            mainHandler.postDelayed({
                hideOverlayPill()
            }, 3_500L)
        } else {
            showOrUpdateOverlayPill(
                "Auto-Pilot • Step 3/5",
                "Waiting for $TARGET_JSON_FILE_NAME…"
            )
        }
    }

    private fun performGestureTapOnNode(node: AccessibilityNodeInfo): Boolean {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty || bounds.width() <= 0 || bounds.height() <= 0) return false
        val cx = bounds.centerX().toFloat().coerceAtLeast(1f)
        val cy = bounds.centerY().toFloat().coerceAtLeast(1f)
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + 0.5f, cy + 0.5f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 90L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private data class SendButtonTarget(
        val clickableNode: AccessibilityNodeInfo,
        val tapNode: AccessibilityNodeInfo
    )

    private fun findSendButtonTarget(
        root: AccessibilityNodeInfo,
        inputNode: AccessibilityNodeInfo? = null
    ): SendButtonTarget? {
        var enabledFallback: SendButtonTarget? = null
        val canUsePositionalFallback = inputNode != null && !inputNode.text.isNullOrBlank()
        val inputRect = Rect()
        var hasValidInputRect = false
        var aboveTolPx = 0
        var belowTolPx = 0
        var rightSlackPx = 0
        var minSizePx = 0
        var maxSizePx = 0
        if (canUsePositionalFallback) {
            inputNode!!.getBoundsInScreen(inputRect)
            hasValidInputRect = !inputRect.isEmpty
            if (hasValidInputRect) {
                aboveTolPx = dpToPx(36f).toInt()
                belowTolPx = dpToPx(116f).toInt()
                rightSlackPx = dpToPx(88f).toInt()
                minSizePx = dpToPx(18f).toInt()
                maxSizePx = dpToPx(96f).toInt()
            }
        }
        val scratchRect = Rect()
        var bestPositionalCandidate: AccessibilityNodeInfo? = null
        var bestPositionalCenterX = Int.MIN_VALUE

        fun findClickableChild(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 3) return null
            if (node.isClickable && node.isEnabled && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                findClickableChild(child, depth + 1)?.let { return it }
            }
            return null
        }

        fun pickTighterTapNode(clickable: AccessibilityNodeInfo, visual: AccessibilityNodeInfo): AccessibilityNodeInfo {
            val cRect = Rect()
            val vRect = Rect()
            clickable.getBoundsInScreen(cRect)
            visual.getBoundsInScreen(vRect)
            return if (!vRect.isEmpty && !cRect.isEmpty &&
                (cRect.width() > vRect.width() * 2 || cRect.height() > vRect.height() * 2)
            ) {
                visual
            } else {
                clickable
            }
        }

        fun hasNegativeActionLabel(cs: CharSequence?): Boolean {
            if (cs.isNullOrEmpty()) return false
            return cs.contains("stop", ignoreCase = true) ||
                cs.contains("cancel", ignoreCase = true) ||
                cs.contains("attach", ignoreCase = true) ||
                cs.contains("delete", ignoreCase = true) ||
                cs.contains("remove", ignoreCase = true) ||
                cs.contains("close", ignoreCase = true)
        }

        fun hasExcludedWord(cs: CharSequence?): Boolean {
            if (cs.isNullOrEmpty()) return false
            return EXCLUDED_WORD_REGEX.containsMatchIn(cs) ||
                cs.contains("talk to gemini", ignoreCase = true) ||
                cs.contains("gemini live", ignoreCase = true) ||
                cs.contains("start live", ignoreCase = true)
        }

        fun isExcludedViewId(viewId: String?): Boolean {
            if (viewId.isNullOrEmpty()) return false
            return viewId.contains("voice", ignoreCase = true) ||
                viewId.contains("mic", ignoreCase = true) ||
                viewId.contains("live", ignoreCase = true) ||
                viewId.contains("attach", ignoreCase = true) ||
                viewId.contains("plus", ignoreCase = true) ||
                viewId.contains("camera", ignoreCase = true)
        }

        fun findMatchAndCollectPositional(node: AccessibilityNodeInfo): SendButtonTarget? {
            if (node.isVisibleToUser) {
                val desc = node.contentDescription
                val text = node.text
                val tooltip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.tooltipText else null
                val viewId = node.viewIdResourceName

                val negative = hasNegativeActionLabel(desc) ||
                    hasNegativeActionLabel(text) ||
                    hasNegativeActionLabel(tooltip)

                if (!negative) {
                    val explicitSendInLabel =
                        (desc != null && (desc.contains("send", ignoreCase = true) ||
                            desc.contains("submit", ignoreCase = true) ||
                            desc.contains("ask gemini", ignoreCase = true) ||
                            desc.contains("भेजें"))) ||
                            (tooltip != null && (tooltip.contains("send", ignoreCase = true) ||
                                tooltip.contains("submit", ignoreCase = true))) ||
                            (text != null && (charSequenceEqualsIgnoreCase(text, "send") ||
                                charSequenceEqualsIgnoreCase(text, "submit") ||
                                text == "भेजें"))

                    val excluded = hasExcludedWord(desc) ||
                        hasExcludedWord(text) ||
                        hasExcludedWord(tooltip) ||
                        isExcludedViewId(viewId)

                    val sendByViewId = !excluded &&
                        viewId != null &&
                        (viewId.contains("send", ignoreCase = true) || viewId.contains("submit", ignoreCase = true))

                    if (explicitSendInLabel || sendByViewId) {
                        var clickable: AccessibilityNodeInfo? = node
                        var depth = 0
                        while (clickable != null && depth <= 5) {
                            if (clickable.isClickable && clickable.isEnabled) {
                                return SendButtonTarget(
                                    clickableNode = clickable,
                                    tapNode = pickTighterTapNode(clickable, node)
                                )
                            }
                            clickable = clickable.parent
                            depth++
                        }
                        findClickableChild(node, 0)?.let { childClickable ->
                            return SendButtonTarget(
                                clickableNode = childClickable,
                                tapNode = pickTighterTapNode(childClickable, node)
                            )
                        }
                        if (node.isEnabled && enabledFallback == null) {
                            enabledFallback = SendButtonTarget(clickableNode = node, tapNode = node)
                        }
                    } else if (hasValidInputRect &&
                        node.isClickable &&
                        node.isEnabled &&
                        !node.isEditable &&
                        !excluded
                    ) {
                        node.getBoundsInScreen(scratchRect)
                        val nearComposerVertically =
                            scratchRect.centerY() in (inputRect.top - aboveTolPx)..(inputRect.bottom + belowTolPx)
                        val onRightSide = scratchRect.centerX() >= inputRect.right - rightSlackPx
                        val reasonableButtonSize = scratchRect.width() in minSizePx..maxSizePx &&
                            scratchRect.height() in minSizePx..maxSizePx
                        if (nearComposerVertically && onRightSide && reasonableButtonSize &&
                            scratchRect.centerX() > bestPositionalCenterX
                        ) {
                            bestPositionalCenterX = scratchRect.centerX()
                            bestPositionalCandidate = node
                        }
                    }
                }
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val match = findMatchAndCollectPositional(child)
                if (match != null) return match
            }
            return null
        }

        findMatchAndCollectPositional(root)?.let { return it }
        enabledFallback?.let { return it }
        return bestPositionalCandidate?.let { SendButtonTarget(clickableNode = it, tapNode = it) }
    }

    private fun collectWindowText(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder(2048)
        var visitedNodes = 0
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_TREE_DEPTH || visitedNodes >= MAX_TREE_NODES) return
            visitedNodes++
            if (!node.isEditable) {
                val txt = node.text
                if (!txt.isNullOrBlank()) {
                    sb.append(txt).append('\n')
                }
            }
            for (i in 0 until node.childCount) {
                if (visitedNodes >= MAX_TREE_NODES) break
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return sb.toString()
    }

    private fun showOrUpdateOverlayPill(title: String, subtitle: String) {
        val currentStatus = AutoPilotCoordinator.status.value
        if (currentStatus.mode != AutoPilotMode.REPORT_ANALYSIS ||
            currentStatus.sessionId == dismissedOverlaySessionId
        ) {
            hideOverlayPill()
            return
        }
        if (statusPillView != null && title == lastOverlayTitle && subtitle == lastOverlaySubtitle) {
            return
        }
        val applyBlock = {
            try {
                if (statusPillView == null) {
                    val wrapper = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                    }

                    val pillBox = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        val bg = GradientDrawable().apply {
                            setColor(Color.parseColor("#EE141B2D"))
                            cornerRadius = dpToPx(16f)
                            setStroke(dpToPx(1f).toInt(), Color.parseColor("#22D3EE"))
                        }
                        background = bg
                        val padH = dpToPx(14f).toInt()
                        val padV = dpToPx(8f).toInt()
                        setPadding(padH, padV, padH, padV)
                    }
                    val titleTv = TextView(this).apply {
                        setTextColor(Color.parseColor("#22D3EE"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        paint.isFakeBoldText = true
                    }
                    val subTv = TextView(this).apply {
                        setTextColor(Color.parseColor("#F1F5F9"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    }
                    pillBox.addView(titleTv)
                    pillBox.addView(subTv)

                    val closeBtn = TextView(this).apply {
                        text = "✕"
                        setTextColor(Color.parseColor("#FCA5A5"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        paint.isFakeBoldText = true
                        gravity = Gravity.CENTER
                        val closeBg = GradientDrawable().apply {
                            setColor(Color.parseColor("#EE1E293B"))
                            cornerRadius = dpToPx(999f)
                            setStroke(dpToPx(1f).toInt(), Color.parseColor("#F87171"))
                        }
                        background = closeBg
                        val sizePx = dpToPx(34f).toInt()
                        val closeParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                            topMargin = dpToPx(6f).toInt()
                        }
                        layoutParams = closeParams
                        visibility = View.GONE
                        contentDescription = "Hide overlay"
                        setOnClickListener {
                            dismissedOverlaySessionId = AutoPilotCoordinator.status.value.sessionId
                            hideOverlayPill()
                        }
                    }

                    pillBox.setOnClickListener {
                        closeBtn.visibility = if (closeBtn.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }

                    wrapper.addView(pillBox)
                    wrapper.addView(closeBtn)

                    val params = WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        y = dpToPx(42f).toInt()
                    }
                    windowManager?.addView(wrapper, params)
                    statusPillView = wrapper
                    statusTitleView = titleTv
                    statusSubtitleView = subTv
                    dismissButtonView = closeBtn
                }
                if (lastOverlayTitle != title) {
                    statusTitleView?.text = title
                    lastOverlayTitle = title
                }
                if (lastOverlaySubtitle != subtitle) {
                    statusSubtitleView?.text = subtitle
                    lastOverlaySubtitle = subtitle
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to show accessibility status pill: ${e.localizedMessage}")
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyBlock()
        } else {
            mainHandler.post { applyBlock() }
        }
    }

    private fun hideOverlayPill() {
        if (statusPillView == null) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideOverlayPillImmediate()
        } else {
            mainHandler.post {
                hideOverlayPillImmediate()
            }
        }
    }

    private fun hideOverlayPillImmediate() {
        try {
            statusPillView?.let { windowManager?.removeViewImmediate(it) }
        } catch (_: Exception) {
        } finally {
            statusPillView = null
            statusTitleView = null
            statusSubtitleView = null
            dismissButtonView = null
            lastOverlayTitle = ""
            lastOverlaySubtitle = ""
        }
    }

    private fun cleanupServiceResources() {
        mainHandler.removeCallbacksAndMessages(null)
        heartbeatRunnable = null
        heartbeatSessionId = -1L
        pendingFinalizeRunnable = null
        lastObservedResponseText = ""
        hideOverlayPill()
    }

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics
        )
    }

    override fun onInterrupt() {
        cleanupServiceResources()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanupServiceResources()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanupServiceResources()
        windowManager = null
        super.onDestroy()
    }

    internal companion object {
        private const val MAX_TREE_DEPTH = 48
        private const val MAX_TREE_NODES = 2_400
        private const val MAX_INPUT_SEARCH_NODES = 1_200
        private val EXCLUDED_WORD_REGEX = Regex(
            "\\b(stop|cancel|close|delete|remove|voice|mic|microphone|dictate|record|live|attach|camera|gallery|photo|plus|add|audio|speak)\\b",
            RegexOption.IGNORE_CASE
        )

        internal fun classifyAccessibilityEvent(
            status: AutoPilotStatus,
            eventPackage: CharSequence?,
            lastReturnedSessionId: Long,
            hasOverlayOrTimers: Boolean
        ): IdleFastPathAction {
            if (!status.isActive) {
                if (status.phase == AutoPilotPhase.SAVED_SUCCESS &&
                    status.sessionId != lastReturnedSessionId &&
                    containsPackage(status.targetPackages, eventPackage)
                ) {
                    return IdleFastPathAction.RETURN_TO_EXAMPULSE
                }
                return if (hasOverlayOrTimers) {
                    IdleFastPathAction.CLEANUP_AND_IGNORE
                } else {
                    IdleFastPathAction.IGNORE
                }
            }
            if (!containsPackage(status.targetPackages, eventPackage)) {
                return IdleFastPathAction.IGNORE
            }
            return IdleFastPathAction.PROCESS_ACTIVE_SESSION
        }

        internal fun containsPackage(targetPackages: Set<String>, pkg: CharSequence?): Boolean {
            if (pkg == null || pkg.isEmpty()) return false
            for (target in targetPackages) {
                if (charSequenceEquals(pkg, target)) return true
            }
            return false
        }

        private fun charSequenceEquals(a: CharSequence?, b: CharSequence?): Boolean {
            if (a === b) return true
            if (a == null || b == null || a.length != b.length) return false
            for (i in 0 until a.length) {
                if (a[i] != b[i]) return false
            }
            return true
        }

        private fun charSequenceEqualsIgnoreCase(a: CharSequence, b: String): Boolean {
            if (a.length != b.length) return false
            for (i in 0 until a.length) {
                if (a[i].lowercaseChar() != b[i].lowercaseChar()) return false
            }
            return true
        }

        private fun trimmedEqualsIgnoreCase(cs: CharSequence, targetLower: String): Boolean {
            var start = 0
            var end = cs.length
            while (start < end && cs[start].isWhitespace()) start++
            while (end > start && cs[end - 1].isWhitespace()) end--
            if (end - start != targetLower.length) return false
            for (i in 0 until targetLower.length) {
                if (cs[start + i].lowercaseChar() != targetLower[i]) return false
            }
            return true
        }
    }
}
