package com.example.ai

import android.util.Log
import com.example.AppJson
import com.example.automation.GeminiAutomationBridge
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.export.CloudQuestionWeaknessNote
import com.example.export.CloudWeaknessSummary
import com.example.export.PdfExportScope
import com.example.export.WeaknessSummaryCloudGenerator
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "AiOrchestrator"
internal const val PRIMARY_AI_MODEL = "gemini-4-hydrogen"
internal const val FALLBACK_AI_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_ENGINE_LABEL = "Cloud AI (Gemini)"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface ChatStreamEvent {
    data class Chunk(
        val delta: String,
        val engineLabel: String,
        val usedFallback: Boolean,
        val fallbackReason: String? = null
    ) : ChatStreamEvent

    data class Completed(
        val fullText: String,
        val engineLabel: String,
        val usedFallback: Boolean,
        val fallbackReason: String? = null
    ) : ChatStreamEvent

    data class Error(val message: String) : ChatStreamEvent
}

class AiOrchestrator(
    moshi: Moshi = AppJson.moshi
) : WeaknessSummaryCloudGenerator {
    private val extractedPaperAdapter = moshi.adapter(ExtractedTestPaper::class.java)
    private val diagnosticPayloadAdapter = moshi.adapter(DiagnosticReportPayload::class.java)

    private fun jsonModelConfig(
        schema: Schema,
        temperature: Float,
        level: ThinkingLevel
    ) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        this.temperature = temperature
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatModelConfig(level: ThinkingLevel) = generationConfig {
        temperature = 0.6f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    // Lazy Firebase AI models (primary: gemini-4-hydrogen LOW, fallback: gemini-3.5-flash-lite MINIMAL)
    private val primaryPaperExtractionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseExtractionSchema(), 0.2f, ThinkingLevel.LOW)
        )
    }

    private val fallbackPaperExtractionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseExtractionSchema(), 0.2f, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryCloudPreviewModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseCloudPreviewSchema(), 0.2f, ThinkingLevel.LOW)
        )
    }

    private val fallbackCloudPreviewModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseCloudPreviewSchema(), 0.2f, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryDiagnosticReportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseDiagnosticSchema(), 0.25f, ThinkingLevel.LOW)
        )
    }

    private val fallbackDiagnosticReportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseDiagnosticSchema(), 0.25f, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryStudyChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_AI_MODEL,
            generationConfig = chatModelConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackStudyChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_AI_MODEL,
            generationConfig = chatModelConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryWeaknessPdfModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseWeaknessPdfSchema(), 0.25f, ThinkingLevel.LOW)
        )
    }

    private val fallbackWeaknessPdfModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_AI_MODEL,
            generationConfig = jsonModelConfig(firebaseWeaknessPdfSchema(), 0.25f, ThinkingLevel.MINIMAL)
        )
    }

    /**
     * Runs PDF Question Paper + Answer Key analysis entirely on Google Cloud AI servers
     * (no heavy external app switching required, smooth on <=4GB RAM devices) and returns
     * a ParsedJsonTestPreview ready for MarkJsonQuestionsStep.
     */
    suspend fun extractTestPaperForCloudPreview(
        questionPaper: PdfDocumentPayload,
        answerKey: PdfDocumentPayload,
        customInstructions: String = "",
        onStatusUpdate: ((String) -> Unit)? = null
    ): AiExecutionResult<GeminiAutomationBridge.ParsedJsonTestPreview> {
        val extraHint = customInstructions.trim().take(1200).takeIf { it.isNotBlank() }?.let {
            "\nAdditional user instructions:\n$it\n"
        }.orEmpty()

        val prompt = """
            You are an expert academic exam diagnostician for ExamPulse AI.
            Analyze both attached PDFs completely on server:
            1) Question Paper PDF: ${questionPaper.fileName}
            2) Answer Key PDF: ${answerKey.fileName}

            Extract EVERY question sequentially (1..N):
            - title: concise exam title
            - subject: primary subject (e.g., "Physics", "Chemistry", "Mathematics", "Biology", "PCM", "PCB")
            - testDate: exam conducted date detected from headers/title/filenames as "YYYY-MM-DD", or "" if none
            - summaryInsight: 2-3 sentence overview of syllabus coverage, difficulty, and key tested concepts
            - questions: ALL questions in order with:
              * questionNumber (integer)
              * topic (concise standardized chapter/topic name)
              * difficulty ("Easy", "Medium", or "Hard")
              * questionText (clear complete statement with LaTeX ${'$'}...${'$'} for math/science)
              * officialAnswer (exact correct option or numerical answer from Answer Key)
              * explanation (clear step-by-step solution with LaTeX ${'$'}...${'$'} and common trap)
              * diagram (compact clean full <svg viewBox="0 0 320 220" xmlns="http://www.w3.org/2000/svg">...</svg> vector markup reproducing the exact circuit/graph/ray-optics/geometry figure with all labels, or "" if the question has no figure)
            $extraHint
        """.trimIndent()

        return executePrimaryAi {
            onStatusUpdate?.invoke("Uploading PDFs to Cloud AI server…")
            val (qpBytes, akBytes) = withContext(Dispatchers.IO) {
                questionPaper.resolveBytes() to answerKey.resolveBytes()
            }
            if (qpBytes.isEmpty() || akBytes.isEmpty()) {
                throw IllegalStateException("One or both PDF files are empty or unreadable.")
            }
            val pdfContent = content {
                text("Document 1 — Question Paper PDF (${questionPaper.fileName}):")
                inlineData(qpBytes, "application/pdf")
                text("Document 2 — Answer Key PDF (${answerKey.fileName}):")
                inlineData(akBytes, "application/pdf")
                text(prompt)
            }

            val rawJson = runFirebaseWithFailover(
                primary = primaryCloudPreviewModel,
                fallback = fallbackCloudPreviewModel,
                onFallbackSwitch = {
                    onStatusUpdate?.invoke("Switching to fast Cloud AI server model…")
                }
            ) { model ->
                onStatusUpdate?.invoke("Analyzing questions on Cloud AI server…")
                val buffer = StringBuilder()
                var chunkCount = 0
                model.generateContentStream(pdfContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        chunkCount++
                        if (chunkCount % 4 == 1) {
                            onStatusUpdate?.invoke("Streaming structured questions from Cloud AI (${buffer.length / 1024 + 1} KB)…")
                        }
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                throw IllegalStateException("Cloud AI returned an empty response.")
            }
            withContext(Dispatchers.Default) {
                parseCloudPreviewJson(
                    rawJson = rawJson,
                    fallbackTitle = questionPaper.fileName
                        .removeSuffix(".pdf")
                        .replace('_', ' ')
                        .replace('-', ' ')
                        .ifBlank { "Cloud AI Test Analysis" }
                )
            }
        }
    }

    suspend fun extractTestPaper(
        questionPaper: PdfDocumentPayload,
        answerKey: PdfDocumentPayload
    ): AiExecutionResult<ExtractedTestPaper> {
        val prompt = """
            You are an expert exam parser. I am providing two PDFs:
            1) Question Paper PDF: ${questionPaper.fileName}
            2) Answer Key PDF: ${answerKey.fileName}

            Analyze both PDFs carefully and extract EVERY question in sequential numerical order (1..N).
            For each question:
            - questionNumber: integer question number
            - topic: concise standardized topic/chapter name (e.g., "Thermodynamics", "Quadratic Equations", "Organic Mechanisms")
            - difficulty: one of "Easy", "Medium", or "Hard"
            - officialAnswer: the exact correct option or answer from the Answer Key PDF (e.g., "B", "42.5", "True")
            - questionSummary: a crisp 1-sentence summary of what the question asks (without copying huge tables).
            Also provide detectedTitle (short exam title), detectedSubject (main subject), and totalQuestions.
        """.trimIndent()

        return executePrimaryAi {
            val (qpBytes, akBytes) = withContext(Dispatchers.IO) {
                questionPaper.resolveBytes() to answerKey.resolveBytes()
            }
            val pdfContent = content {
                text("Document 1 — Question Paper PDF (${questionPaper.fileName}):")
                inlineData(qpBytes, "application/pdf")
                text("Document 2 — Answer Key PDF (${answerKey.fileName}):")
                inlineData(akBytes, "application/pdf")
                text(prompt)
            }
            val raw = runFirebaseWithFailover(
                primary = primaryPaperExtractionModel,
                fallback = fallbackPaperExtractionModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(pdfContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
            if (raw.isBlank()) {
                throw IllegalStateException("Cloud AI returned an empty response.")
            }
            parseExtractedPaper(raw)
        }
    }

    suspend fun generateDiagnosticReport(
        title: String,
        subject: String,
        extractedPaper: ExtractedTestPaper,
        marks: Map<Int, MarkStatus>
    ): AiExecutionResult<DiagnosticReportPayload> {
        val questionLines = extractedPaper.questions.joinToString("\n") { q ->
            val mark = marks[q.questionNumber] ?: MarkStatus.UNMARKED
            val statusLabel = when (mark) {
                MarkStatus.CORRECT -> "CORRECT (Green)"
                MarkStatus.WRONG -> "WRONG (Red)"
                MarkStatus.UNMARKED -> "SKIPPED (Unmarked)"
            }
            "Q${q.questionNumber} | Topic: ${q.topic} | Difficulty: ${q.difficulty} | Official Answer: ${q.officialAnswer} | User Result: $statusLabel | Summary: ${q.questionSummary}"
        }

        val correctCount = extractedPaper.questions.count { marks[it.questionNumber] == MarkStatus.CORRECT }
        val wrongCount = extractedPaper.questions.count { marks[it.questionNumber] == MarkStatus.WRONG }
        val skippedCount = extractedPaper.questions.size - correctCount - wrongCount

        val prompt = """
            You are an elite academic diagnostician analyzing a student's test results.
            Test: $title ($subject)
            Totals: ${extractedPaper.questions.size} questions | Correct: $correctCount | Wrong: $wrongCount | Skipped: $skippedCount

            Question-by-question data:
            $questionLines

            Generate a comprehensive diagnostic report in JSON:
            1. summaryInsight: 2-3 sharp sentences diagnosing overall performance, strong areas, and top weaklings.
            2. weakTopics: For EVERY distinct topic appearing in the test, provide:
               - topic (exact topic name from the list above)
               - severity: "CRITICAL" (<40% or multiple wrongs), "NEEDS_WORK" (40-69%), "MODERATE" (70-84%), or "STRONG" (>=85%)
               - mistakePattern: concise diagnosis of why the student lost or skipped marks in this topic
               - recommendation: specific actionable study fix
            3. studyPlan: 4 prioritized steps (priority 1..4) with title, actionDetail, and estimatedMinutes.
            4. questionExplanations: For EVERY WRONG and SKIPPED question (and brief confirmation for any tricky ones), provide questionNumber and a clear, step-by-step explanation of why the official answer is correct and what trap to avoid.
        """.trimIndent()

        return executePrimaryAi {
            val raw = runFirebaseWithFailover(
                primary = primaryDiagnosticReportModel,
                fallback = fallbackDiagnosticReportModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
            if (raw.isBlank()) {
                throw IllegalStateException("Cloud AI returned an empty diagnostic response.")
            }
            parseDiagnosticPayload(raw)
        }
    }

    fun streamStudyChat(
        userPrompt: String,
        history: List<ChatMessageEntity>,
        allSavedReportsJson: String,
        studentMarkedAnswersJson: String? = null,
        focusedReportTitle: String? = null
    ): Flow<ChatStreamEvent> = flow {
        val systemContext = buildStudySystemPrompt(allSavedReportsJson, studentMarkedAnswersJson, focusedReportTitle)
        val formattedTurnPrompt = """
            Using my complete saved test reports JSON provided in context, answer this exact question clearly using rich Markdown headings, bullet/numbered lists, bold key points, and LaTeX math:
            Question: $userPrompt
        """.trimIndent()

        var primaryError: Exception? = null
        val chatHistory = buildList {
            add(content("user") { text(systemContext) })
            add(content("model") { text("Understood. I have your complete saved test reports JSON ready. Ask me anything!") })
            history.takeLast(12).forEach { msg ->
                val role = if (msg.role == "USER") "user" else "model"
                add(content(role) { text(msg.content) })
            }
        }

        try {
            val fullReply = runFirebaseWithFailover(
                primary = primaryStudyChatModel,
                fallback = fallbackStudyChatModel
            ) { model ->
                val chat = model.startChat(history = chatHistory)
                val accumulated = StringBuilder()
                chat.sendMessageStream(formattedTurnPrompt).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(
                            ChatStreamEvent.Chunk(
                                delta = delta,
                                engineLabel = PRIMARY_ENGINE_LABEL,
                                usedFallback = false
                            )
                        )
                    }
                }
                accumulated.toString()
            }

            if (fullReply.isNotBlank()) {
                emit(
                    ChatStreamEvent.Completed(
                        fullText = fullReply,
                        engineLabel = PRIMARY_ENGINE_LABEL,
                        usedFallback = false
                    )
                )
            } else {
                emit(ChatStreamEvent.Error(formatPrimaryFailure(IllegalStateException("Cloud AI returned an empty response."))))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud Firebase AI chat failed", e)
            emit(ChatStreamEvent.Error(formatPrimaryFailure(e)))
        }
    }

    override suspend fun generateWeaknessSummaryForPdf(
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>,
        scope: PdfExportScope,
        onStatusUpdate: ((String) -> Unit)?
    ): Result<CloudWeaknessSummary> {
        val scopedQuestions = scope.filterQuestions(questions).sortedBy { it.questionNumber }
        if (scopedQuestions.isEmpty()) {
            return Result.failure(
                IllegalStateException(
                    if (scope == PdfExportScope.WEAK_ONLY) {
                        "No wrong or skipped questions found in this test. Try \"All Questions\" instead."
                    } else {
                        "This report does not contain any question entries to export."
                    }
                )
            )
        }

        val cappedQuestions = scopedQuestions.take(60)
        val questionsDigest = buildString {
            cappedQuestions.forEach { q ->
                val statusLabel = when (q.markStatus) {
                    MarkStatus.CORRECT -> "CORRECT"
                    MarkStatus.WRONG -> "WRONG"
                    MarkStatus.UNMARKED -> "SKIPPED"
                }
                append("Q").append(q.questionNumber)
                    .append(" [").append(statusLabel).append("] ")
                    .append("Topic: ").append(q.topic.ifBlank { "General" })
                    .append(" | Difficulty: ").append(q.difficulty.ifBlank { "Medium" }).append('\n')
                append("  Question: ").append(q.questionSummary.replace("\n", " ").take(260)).append('\n')
                append("  Official Answer: ").append(q.officialAnswer.ifBlank { "-" }.take(80)).append('\n')
                if (q.explanation.isNotBlank()) {
                    append("  Solution hint: ").append(q.explanation.replace("\n", " ").take(240)).append('\n')
                }
            }
        }

        val scopeInstruction = if (scope == PdfExportScope.WEAK_ONLY) {
            "Focus strictly on why each Wrong/Skipped question was missed and how to fix it."
        } else {
            "Provide concise question-by-question takeaway notes across Wrong, Skipped, and Correct questions (prioritize depth on Wrong & Skipped)."
        }

        val prompt = """
            You are an expert exam coach preparing a printable PDF Question-by-Question Weakness Summary for a student.
            Test Title: ${report.title}
            Subject: ${report.subject}
            Score: ${report.accuracyPercent.toInt()}% (${report.correctCount} Correct, ${report.wrongCount} Wrong, ${report.skippedCount} Skipped out of ${report.totalQuestions})
            Export Scope: ${scope.label} (${cappedQuestions.size} questions included)
            $scopeInstruction

            Questions Data:
            $questionsDigest

            Return strict JSON with:
            - executiveSummary: 2-4 crisp sentences summarizing overall performance, error pattern, and biggest score-gain opportunity (plain printable text, no Markdown fences).
            - topFocusAreas: 3-5 short topic/skill priority bullets to fix first.
            - revisionStrategy: 3-5 concrete, ordered revision steps before the next test.
            - questionNotes: one entry per included question number containing:
              * questionNumber (integer)
              * diagnosis: 1-2 crisp sentences identifying the concept, trap, or key takeaway (plain text suitable for printing).
              * actionTip: 1 short concrete study action (under 18 words).
        """.trimIndent()

        return try {
            onStatusUpdate?.invoke("Analyzing ${cappedQuestions.size} questions on Cloud AI…")
            var usedModel = PRIMARY_AI_MODEL
            val rawJson = runFirebaseWithFailover(
                primary = primaryWeaknessPdfModel,
                fallback = fallbackWeaknessPdfModel,
                onFallbackSwitch = {
                    usedModel = FALLBACK_AI_MODEL
                    onStatusUpdate?.invoke("Switching to fast Cloud AI model…")
                }
            ) { model ->
                val buffer = StringBuilder()
                var chunkCount = 0
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        chunkCount++
                        if (chunkCount % 4 == 1) {
                            onStatusUpdate?.invoke("Generating weakness summary in cloud (${buffer.length / 1024 + 1} KB)…")
                        }
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Cloud AI returned an empty summary. Please retry."))
            }

            val parsed = withContext(Dispatchers.Default) {
                parseWeaknessSummaryJson(rawJson, usedModel)
            }
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Cloud PDF weakness summary timed out", e)
            Result.failure(IllegalStateException("Cloud AI timed out while summarizing. Please check your connection and retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud PDF weakness summary failed", e)
            Result.failure(IllegalStateException(formatPrimaryFailure(e)))
        }
    }

    internal fun parseWeaknessSummaryJson(
        rawJson: String,
        modelName: String
    ): CloudWeaknessSummary {
        val root = org.json.JSONObject(rawJson.trim())
        val executiveSummary = root.optString("executiveSummary").trim()
        if (executiveSummary.isBlank()) {
            throw IllegalStateException("Cloud AI response was missing the executive summary.")
        }

        val focusAreas = buildList {
            val arr = root.optJSONArray("topFocusAreas")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        }

        val strategy = buildList {
            val arr = root.optJSONArray("revisionStrategy")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        }

        val notes = buildList {
            val arr = root.optJSONArray("questionNotes")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qNum = obj.optInt("questionNumber", -1)
                    if (qNum <= 0) continue
                    val diagnosis = obj.optString("diagnosis").trim()
                    val actionTip = obj.optString("actionTip").trim()
                    if (diagnosis.isNotBlank() || actionTip.isNotBlank()) {
                        add(
                            CloudQuestionWeaknessNote(
                                questionNumber = qNum,
                                diagnosis = diagnosis,
                                actionTip = actionTip
                            )
                        )
                    }
                }
            }
        }

        val friendlyLabel = if (modelName == FALLBACK_AI_MODEL) {
            "Cloud AI (Gemini Fast)"
        } else {
            PRIMARY_ENGINE_LABEL
        }
        return CloudWeaknessSummary(
            executiveSummary = executiveSummary,
            topFocusAreas = focusAreas,
            revisionStrategy = strategy,
            questionNotes = notes.sortedBy { it.questionNumber },
            generatedByModel = friendlyLabel
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runFirebaseWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        onFallbackSwitch: (() -> Unit)? = null,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "$PRIMARY_AI_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; switching to $FALLBACK_AI_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "$PRIMARY_AI_MODEL hit transient error; switching to $FALLBACK_AI_MODEL", e)
        }
        onFallbackSwitch?.invoke()
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun <T> executePrimaryAi(
        primaryCall: suspend () -> T
    ): AiExecutionResult<T> {
        try {
            val result = primaryCall()
            return AiExecutionResult(
                data = result,
                engineLabel = PRIMARY_ENGINE_LABEL,
                usedFallback = false
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud Firebase AI call failed", e)
            throw IllegalStateException(formatPrimaryFailure(e))
        }
    }

    private fun parseCloudPreviewJson(
        rawJson: String,
        fallbackTitle: String
    ): GeminiAutomationBridge.ParsedJsonTestPreview {
        val root = org.json.JSONObject(rawJson.trim())
        val title = root.optString("title").ifBlank { fallbackTitle }
        val subject = root.optString("subject").ifBlank { "General Test" }
        val summaryInsight = root.optString("summaryInsight")
            .ifBlank { "Server-side AI diagnostic breakdown generated from PDFs." }

        val questions = mutableListOf<GeminiAutomationBridge.ParsedQuestionPreview>()
        val qArr = root.optJSONArray("questions")
        if (qArr != null) {
            for (i in 0 until qArr.length()) {
                val obj = qArr.getJSONObject(i)
                val qNum = obj.optInt("questionNumber", i + 1)
                val topic = obj.optString("topic").ifBlank { "General" }
                val difficulty = obj.optString("difficulty").ifBlank { "Medium" }
                val qText = obj.optString("questionText").ifBlank { "Question $qNum in $topic" }
                val answer = obj.optString("officialAnswer").ifBlank { "-" }
                val explanation = obj.optString("explanation").ifBlank { "Official Answer: $answer" }
                val diagram = obj.optString("diagram")
                questions.add(
                    GeminiAutomationBridge.ParsedQuestionPreview(
                        questionNumber = qNum,
                        questionSummary = qText,
                        topic = topic,
                        difficulty = difficulty,
                        officialAnswer = answer,
                        explanation = explanation,
                        diagramSpec = diagram
                    )
                )
            }
        }
        if (questions.isEmpty()) {
            throw IllegalStateException("Cloud AI did not detect any questions in the uploaded PDFs.")
        }

        val detectedDate = TestDateParser.extractDateFromJson(root)
        return GeminiAutomationBridge.ParsedJsonTestPreview(
            title = title,
            subject = subject,
            summaryInsight = summaryInsight,
            studyPlan = emptyList(),
            questions = questions.sortedBy { it.questionNumber },
            testDateMillis = detectedDate
        )
    }

    private fun parseExtractedPaper(rawJson: String): ExtractedTestPaper {
        val parsed = extractedPaperAdapter.fromJson(rawJson)
            ?: throw IllegalStateException("Could not parse extracted test paper JSON.")
        if (parsed.questions.isEmpty()) {
            throw IllegalStateException("No questions were detected in the uploaded PDFs.")
        }
        val sorted = parsed.questions.sortedBy { it.questionNumber }
        return parsed.copy(
            totalQuestions = sorted.size,
            questions = sorted
        )
    }

    private fun parseDiagnosticPayload(rawJson: String): DiagnosticReportPayload {
        return diagnosticPayloadAdapter.fromJson(rawJson)
            ?: throw IllegalStateException("Could not parse diagnostic report JSON.")
    }

    private fun buildStudySystemPrompt(
        allSavedReportsJson: String,
        studentMarkedAnswersJson: String? = null,
        focusedReportTitle: String? = null
    ): String {
        val focusLine = if (!focusedReportTitle.isNullOrBlank()) {
            "Currently Focused Report: \"$focusedReportTitle\"\n"
        } else {
            ""
        }
        val markedAnswersSection = if (!studentMarkedAnswersJson.isNullOrBlank()) {
            """

            Student Marked Answers JSON (all Correct, Wrong/Incorrect, and Skipped questions with full question text and explanations):
            ```json
            $studentMarkedAnswersJson
            ```
            """.trimIndent()
        } else {
            ""
        }
        return """
            You are ExamPulse AI, a personal study tutor helping the student improve across all their saved test reports.
            ${focusLine}This is my saved test reports data in JSON format (containing all saved reports, weak topics, study plans, and complete questions with questionText, diagrams, options, and explanations):
            ```json
            $allSavedReportsJson
            ```$markedAnswersSection
            Always base your diagnosis, scores, weaklings, and practice drills on the saved reports JSON above when relevant.
            Format every reply cleanly in full rich Markdown (headings #, ##, ###, bold **key points**, bullet/numbered lists, tables or fenced code/formula blocks where helpful, and LaTeX `${'$'}...${'$'}` for math/physics/chemistry expressions).
        """.trimIndent()
    }

    private fun formatPrimaryFailure(error: Exception?): String {
        return when (error) {
            is TimeoutCancellationException -> "Cloud AI timed out. Please check your internet and try again."
            else -> {
                val msg = error?.localizedMessage.orEmpty()
                if (msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED") || msg.contains("quota", ignoreCase = true)) {
                    "Cloud AI rate limit reached temporarily. Please wait a moment and try again."
                } else {
                    msg.take(140).ifBlank { "Cloud AI connection error. Please check internet and retry." }
                }
            }
        }
    }

    private fun firebaseCloudPreviewSchema(): Schema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Detected exam title"),
            "subject" to Schema.string(description = "Main subject name"),
            "testDate" to Schema.string(description = "Exam date as YYYY-MM-DD or empty string if unknown"),
            "summaryInsight" to Schema.string(description = "High-level overview of paper difficulty and coverage"),
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionNumber" to Schema.integer(),
                        "topic" to Schema.string(),
                        "difficulty" to Schema.enumeration(listOf("Easy", "Medium", "Hard")),
                        "questionText" to Schema.string(),
                        "officialAnswer" to Schema.string(),
                        "explanation" to Schema.string(),
                        "diagram" to Schema.string()
                    )
                )
            )
        )
    )

    private fun firebaseExtractionSchema(): Schema = Schema.obj(
        properties = mapOf(
            "detectedTitle" to Schema.string(description = "Detected exam or test title"),
            "detectedSubject" to Schema.string(description = "Main subject of the test"),
            "totalQuestions" to Schema.integer(description = "Total number of questions detected"),
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionNumber" to Schema.integer(),
                        "topic" to Schema.string(),
                        "difficulty" to Schema.enumeration(listOf("Easy", "Medium", "Hard")),
                        "officialAnswer" to Schema.string(),
                        "questionSummary" to Schema.string()
                    )
                )
            )
        )
    )

    private fun firebaseDiagnosticSchema(): Schema = Schema.obj(
        properties = mapOf(
            "summaryInsight" to Schema.string(),
            "weakTopics" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "topic" to Schema.string(),
                        "severity" to Schema.enumeration(listOf("CRITICAL", "NEEDS_WORK", "MODERATE", "STRONG")),
                        "mistakePattern" to Schema.string(),
                        "recommendation" to Schema.string()
                    )
                )
            ),
            "studyPlan" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "priority" to Schema.integer(),
                        "title" to Schema.string(),
                        "actionDetail" to Schema.string(),
                        "estimatedMinutes" to Schema.integer()
                    )
                )
            ),
            "questionExplanations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionNumber" to Schema.integer(),
                        "explanation" to Schema.string()
                    )
                )
            )
        )
    )

    private fun firebaseWeaknessPdfSchema(): Schema = Schema.obj(
        properties = mapOf(
            "executiveSummary" to Schema.string(description = "2-4 sentence printable diagnostic summary"),
            "topFocusAreas" to Schema.array(
                items = Schema.string(),
                description = "3-5 priority topics or error patterns to fix first"
            ),
            "revisionStrategy" to Schema.array(
                items = Schema.string(),
                description = "3-5 concrete revision action steps"
            ),
            "questionNotes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionNumber" to Schema.integer(),
                        "diagnosis" to Schema.string(description = "1-2 crisp sentences on concept/mistake/takeaway"),
                        "actionTip" to Schema.string(description = "1 short concrete study action under 18 words")
                    )
                )
            )
        )
    )
}
