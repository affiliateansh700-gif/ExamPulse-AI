package com.example.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.ai.ExtractedQuestion
import com.example.ai.PdfDocumentPayload
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.StudyPlanStep
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.WeakTopicItem
import com.example.data.local.effectiveTestDateMillis
import com.example.data.repository.ExamRepository
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiAutomation"
const val GEMINI_PACKAGE_NAME = "com.google.android.apps.bard"
const val GOOGLE_SEARCH_PACKAGE_NAME = "com.google.android.googlequicksearchbox"
const val CHATGPT_PACKAGE_NAME = "com.openai.chatgpt"
private const val GEMINI_WEB_URL = "https://gemini.google.com/app"
private const val CHATGPT_WEB_URL = "https://chatgpt.com"
private const val CHATGPT_PROMPT_PREFS = "exampulse_chatgpt_prompt_prefs"
private const val KEY_CUSTOM_CHATGPT_PROMPT = "custom_chatgpt_prompt_template"
private const val KEY_PROMPT_SCHEMA_VERSION = "chatgpt_prompt_schema_version"
private const val CURRENT_PROMPT_SCHEMA_VERSION = 2

const val B64_START_MARKER = "EXAMPULSE_B64_BEGIN"
const val B64_END_MARKER = "EXAMPULSE_B64_END"

object GeminiAutomationBridge {

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    private val NEWLINE_COLLAPSE_REGEX = Regex("\n{3,}")
    private val SAFE_FILE_NAME_REGEX = Regex("[^A-Za-z0-9._-]")
    private val FENCE_REGEX = Regex("```(?:base64|json|txt)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val TRAILING_COMMA_REGEX = Regex(",\\s*([}\\]])")
    private val STRAY_BACKSLASH_REGEX = Regex("""\\(?!["\\/bfnrtu])""")
    private val Q_KEY_NUM_REGEX = Regex("""\d+""")

    fun defaultChatGptPromptTemplate(): String = """
You are an expert academic exam diagnostician for ExamPulse AI.
Attached PDFs: Question Paper = "{question_paper}", Answer Key = "{answer_key}".

Analyze EVERY question across both attached PDFs and generate DOWNLOADABLE `.json` output files:
1) Main report file named EXACTLY `$TARGET_JSON_FILE_NAME` (ALL questions, answers, explanations, and weak-topic diagnostics).
2) If ANY questions contain diagrams, circuits, graphs, ray optics, geometric figures, organic structures, or flowcharts, ALSO create a SECOND SEPARATE downloadable `.json` file named EXACTLY `$TARGET_DIAGRAMS_JSON_FILE_NAME` containing exact full vector SVG code (`<svg viewBox="0 0 320 220" xmlns="http://www.w3.org/2000/svg">...</svg>`) for ONLY those figure questions (leaving `"diagram": ""` in `$TARGET_JSON_FILE_NAME` so the main report stays fast and untruncated).

CRITICAL RULES:
1. Main output MUST be a downloadable `.json` file named `$TARGET_JSON_FILE_NAME` containing valid UTF-8 JSON.
2. Detect the actual date when the test/exam was conducted from the PDFs, header, or title. Include it in the JSON as `"testDate": "YYYY-MM-DD"` (e.g. `"2026-11-22"`).
3. Do NOT include any student answer marking fields (no `markStatus`, `correctCount`, `wrongCount`, or `skippedCount` — I will mark Correct / Incorrect / Skipped inside the app after uploading the JSON).
4. Every question MUST include an accurate `"topic"` so the app can analyze topic-wise performance.
5. Format every `"questionText"`, `"officialAnswer"`, and `"explanation"` cleanly with Markdown headings/steps and readable LaTeX `${'$'}...${'$'}` + Unicode math symbols.
6. EXACT VECTOR SVG DIAGRAMS IN `$TARGET_DIAGRAMS_JSON_FILE_NAME` (read each figure visually from the PDF page — NEVER guess or omit labels):
   - Output exact `<svg viewBox="0 0 320 220" xmlns="http://www.w3.org/2000/svg">...</svg>` markup per figure question using standard SVG primitives:
     `<line>`, `<polyline>`, `<polygon>`, `<rect>`, `<circle>`, `<ellipse>`, `<path d="M/L/H/V/C/S/Q/T/A/Z">`, `<g transform="...">`, `<text>`, `stroke-dasharray`, and `<marker id="arrow" ...><path d="M0,0 L8,3 L0,6 Z"/></marker>` with `marker-end="url(#arrow)"`.
   - Use bright high-contrast strokes/labels for dark background (`#38BDF8` cyan, `#E2E8F0` light gray/white, `#FBBF24` amber, `#A78BFA` violet; `fill="none"` on shapes unless shaded), keep every SVG compact (< 12,000 chars, no `<style>`, no `<image>` raster data), and label EVERY resistor/capacitor/battery value, ray angle, focal point, axis tick, vertex, and dimension shown in the PDF figure!
   - Omit non-diagram questions from `$TARGET_DIAGRAMS_JSON_FILE_NAME`. (If a test has NO figures at all, do not create `$TARGET_DIAGRAMS_JSON_FILE_NAME`.)

Exact JSON schema inside `$TARGET_JSON_FILE_NAME`:
{
  "title": "Test Title",
  "subject": "Subject Name",
  "testDate": "YYYY-MM-DD",
  "totalQuestions": 30,
  "summaryInsight": "High-level overview of paper difficulty, syllabus coverage, and key concepts tested.",
  "questions": [
    {
      "questionNumber": 1,
      "topic": "Specific Chapter / Topic Name",
      "difficulty": "Medium",
      "questionText": "Full well-formatted question statement with LaTeX e.g. Find ${'$'}\\int_0^1 x^2 dx${'$'}.",
      "officialAnswer": "B",
      "explanation": "1. Identify formula.\n2. Substitute values: ${'$'}\\int_0^1 x^2 dx = \\frac{1}{3}${'$'}.\n3. Therefore option **B** is correct.",
      "diagram": ""
    }
  ]
}

Exact JSON schema inside separate `$TARGET_DIAGRAMS_JSON_FILE_NAME` (only if the test has figure questions):
{
  "title": "Test Title",
  "diagrams": [
    {
      "questionNumber": 4,
      "diagramType": "CIRCUIT",
      "svg": "<svg viewBox=\"0 0 320 220\" xmlns=\"http://www.w3.org/2000/svg\"><line x1=\"40\" y1=\"110\" x2=\"100\" y2=\"110\" stroke=\"#38BDF8\" stroke-width=\"2.5\"/><polyline points=\"100,110 110,96 122,124 134,96 146,124 156,110\" fill=\"none\" stroke=\"#E2E8F0\" stroke-width=\"2.5\"/><text x=\"128\" y=\"86\" fill=\"#FBBF24\" font-size=\"12\" text-anchor=\"middle\">R = 4 Ω</text></svg>"
    }
  ]
}

IMPORTANT: Include ALL questions completely in `"questions"` inside `$TARGET_JSON_FILE_NAME` without truncating, and provide `$TARGET_DIAGRAMS_JSON_FILE_NAME` alongside it if any question has a figure. Provide the downloadable files now.
    """.trimIndent()

    fun getSavedChatGptPromptTemplate(context: Context): String {
        val prefs = context.getSharedPreferences(CHATGPT_PROMPT_PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_CUSTOM_CHATGPT_PROMPT, null)?.trim()
        if (saved.isNullOrBlank()) return defaultChatGptPromptTemplate()

        val version = prefs.getInt(KEY_PROMPT_SCHEMA_VERSION, 1)
        val looksLikeLegacyBuiltIn = version < CURRENT_PROMPT_SCHEMA_VERSION &&
            saved.contains("You are an expert academic exam diagnostician for ExamPulse AI.") &&
            saved.contains("TRIANGLE: 20,80, 80,80, 20,20 | ABC") &&
            !saved.contains(TARGET_DIAGRAMS_JSON_FILE_NAME)

        return if (looksLikeLegacyBuiltIn) {
            val upgraded = defaultChatGptPromptTemplate()
            prefs.edit()
                .remove(KEY_CUSTOM_CHATGPT_PROMPT)
                .putInt(KEY_PROMPT_SCHEMA_VERSION, CURRENT_PROMPT_SCHEMA_VERSION)
                .apply()
            upgraded
        } else {
            saved
        }
    }

    fun saveChatGptPromptTemplate(context: Context, template: String) {
        val clean = template.trim().ifBlank { defaultChatGptPromptTemplate() }
        context.getSharedPreferences(CHATGPT_PROMPT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_CHATGPT_PROMPT, clean)
            .putInt(KEY_PROMPT_SCHEMA_VERSION, CURRENT_PROMPT_SCHEMA_VERSION)
            .apply()
    }

    fun resetChatGptPromptTemplate(context: Context): String {
        val fallback = defaultChatGptPromptTemplate()
        context.getSharedPreferences(CHATGPT_PROMPT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CUSTOM_CHATGPT_PROMPT)
            .putInt(KEY_PROMPT_SCHEMA_VERSION, CURRENT_PROMPT_SCHEMA_VERSION)
            .apply()
        return fallback
    }

    fun resolveChatGptPrompt(
        template: String,
        questionPaperName: String?,
        answerKeyName: String?
    ): String {
        val qp = questionPaperName?.takeIf { it.isNotBlank() } ?: "question_paper.pdf"
        val ak = answerKeyName?.takeIf { it.isNotBlank() } ?: "answer_key.pdf"
        val base = template.trim().ifBlank { defaultChatGptPromptTemplate() }
        val replaced = base
            .replace("{question_paper}", qp)
            .replace("{answer_key}", ak)

        val hasPdfContext = base.contains("{question_paper}") || base.contains("{answer_key}")
        return if (!hasPdfContext && (!questionPaperName.isNullOrBlank() || !answerKeyName.isNullOrBlank())) {
            "Attached PDFs: Question Paper = \"$qp\", Answer Key = \"$ak\".\n\n$replaced"
        } else {
            replaced
        }
    }

    /**
     * Generates a pre-written structured prompt instructing Gemini to analyze the attached
     * Question Paper PDF & Answer Key PDF, format math/formulas in clean LaTeX (`$...$`),
     * and encode the strict JSON report in UTF-8 Base64 between sentinel markers so our
     * Accessibility Auto-Pilot & offline decoder extract it losslessly.
     */
    fun generatePreWrittenPrompt(
        testTitle: String,
        subject: String,
        totalQuestions: Int,
        marks: Map<Int, MarkStatus> = emptyMap(),
        extractedQuestions: List<ExtractedQuestion>? = null,
        questionPaperName: String? = null,
        answerKeyName: String? = null
    ): String {
        val qCount = if (totalQuestions > 0) totalQuestions else (extractedQuestions?.size ?: 30)
        val title = testTitle.ifBlank { "Practice Test" }
        val subj = subject.ifBlank { "General Studies" }

        val filesNote = if (!questionPaperName.isNullOrBlank() && !answerKeyName.isNullOrBlank()) {
            "Attached PDFs: Question Paper = \"$questionPaperName\", Answer Key = \"$answerKeyName\". Extract every question, topic, difficulty, official answer, and solution directly from these two files.\n"
        } else {
            ""
        }

        val markingsSection = if (marks.isNotEmpty()) {
            val markSummary = (1..qCount).joinToString(", ") { qNum ->
                val status = marks[qNum] ?: MarkStatus.UNMARKED
                val topicInfo = extractedQuestions?.find { it.questionNumber == qNum }?.topic?.let { " ($it)" } ?: ""
                "Q$qNum$topicInfo: ${status.name}"
            }
            "\nStudent Question Markings (CORRECT, WRONG, UNMARKED=SKIPPED):\n$markSummary\n"
        } else {
            "\nIf student markings are not explicitly marked above, evaluate all questions cleanly and label status as CORRECT, WRONG, or UNMARKED.\n"
        }

        val schemaExample = """
{
  "title": "$title",
  "subject": "$subj",
  "testDate": "YYYY-MM-DD",
  "totalQuestions": $qCount,
  "summaryInsight": "2-3 sentence diagnostic summary highlighting accuracy, strong topics, and top weaklings. Use readable math like ${'$'}\\frac{1}{2}mv^2${'$'} where relevant.",
  "weakTopics": [
    {
      "topic": "Topic Name",
      "totalQuestions": 5,
      "correctCount": 2,
      "wrongCount": 2,
      "skippedCount": 1,
      "accuracyPercent": 40,
      "severity": "CRITICAL",
      "mistakePattern": "Why marks were lost or skipped",
      "recommendation": "Actionable targeted revision fix"
    }
  ],
  "studyPlan": [
    {
      "priority": 1,
      "title": "Immediate Focus",
      "actionDetail": "Specific chapters, formulas like ${'$'}E = mc^2${'$'}, and problem sets",
      "estimatedMinutes": 30
    }
  ],
  "questionExplanations": [
    {
      "questionNumber": 1,
      "questionSummary": "Brief 1-line summary of the question",
      "topic": "Topic Name",
      "difficulty": "Medium",
      "officialAnswer": "A",
      "markStatus": "CORRECT",
      "explanation": "Step-by-step readable LaTeX solution (e.g. ${'$'}\\int_0^1 x^2 dx = \\frac{1}{3}${'$'}) and trap to avoid."
    }
  ]
}
        """.trimIndent()

        return """
You are an expert academic exam diagnostician for ExamPulse AI.
Test Title: $title
Subject: $subj
$filesNote$markingsSection
STRICT OUTPUT INSTRUCTIONS (CRITICAL FOR AUTOMATION):
1. Provide a complete, detailed diagnostic analysis of EVERY question and weak topic by creating a **downloadable JSON file** named EXACTLY:
   `$TARGET_JSON_FILE_NAME`
   (or save/export it as `$TARGET_JSON_FILE_NAME` — full UTF-8 JSON matching this exact strict schema with clean LaTeX `${'$'}...${'$'}` for all math, physics, and chemistry formulas/symbols):
$schemaExample

2. IMPORTANT: Detect the actual date when this exam was conducted from the attached PDFs, title, or header and include it as "testDate": "YYYY-MM-DD" (e.g. "2026-11-22"). Make sure `$TARGET_JSON_FILE_NAME` contains ALL questions (`questionExplanations`), ALL `weakTopics`, `studyPlan`, and `summaryInsight` completely without truncating or omitting any keys.

3. For ANY question containing a circuit, graph, ray optics, or geometry figure, visually inspect the PDF figure and ALSO create a companion downloadable file named `$TARGET_DIAGRAMS_JSON_FILE_NAME` (`{"diagrams":[{"questionNumber":4,"svg":"<svg viewBox=\"0 0 320 220\" xmlns=\"http://www.w3.org/2000/svg\">...</svg>"}]}`) OR include compact clean `<svg viewBox="0 0 320 220" ...>...</svg>` in `"diagram"`. Keep every SVG crisp (< 12,000 chars) with accurate component values and labels.

4. ALSO include the complete UTF-8 **Base64** encoding of that exact minified JSON at the bottom of your message between these markers so ExamPulse AI can auto-capture immediately even before file download completes:

$B64_START_MARKER
<PUT_BASE64_ENCODED_UTF8_JSON_HERE>
$B64_END_MARKER
        """.trimIndent()
    }

    /**
     * Builds the Ask AI prompt containing ALL saved test reports serialized into full JSON,
     * an explanation telling the AI "This is my saved test report(s)...", and the exact question
     * typed by the user so either Inbuilt AI or Gemini App Auto-Pilot answers accurately in full formatting.
     */
    fun buildAskAiPromptWithAllReportsJson(
        allReportsJson: String,
        exactUserQuestion: String,
        focusedReportTitle: String? = null
    ): String {
        val cleanQuestion = exactUserQuestion.trim()
        val focusNote = if (!focusedReportTitle.isNullOrBlank()) {
            "Focused Test Report: \"$focusedReportTitle\"\n"
        } else {
            ""
        }

        return """
This is my saved test reports data in JSON format (containing all my saved tests, scores, weak topics, study plans, and question-by-question details):
```json
$allReportsJson
```

${focusNote}Please analyze my saved reports JSON above and answer my question clearly using full rich formatting (Markdown headings #, ##, ###, bold **key points**, bullet/numbered lists, tables or code/equation blocks where helpful, and clean LaTeX `${'$'}...${'$'}` for math/science formulas).

Question: $cleanQuestion
        """.trimIndent()
    }

    /**
     * Strips echoed prompt/JSON context and Gemini UI toolbar chrome from Accessibility window text
     * while preserving 100% of Gemini's formatted response (headings, lists, tables, code blocks, LaTeX).
     */
    fun cleanCapturedGeminiChatReply(
        rawWindowText: String,
        sentPrompt: String,
        exactUserQuestion: String
    ): String {
        val normalized = rawWindowText.replace("\r\n", "\n").trim()
        if (normalized.isBlank()) return ""
        if (normalized == sentPrompt.trim()) return ""

        val qTrimmed = exactUserQuestion.trim()
        val qMarker = if (qTrimmed.isNotBlank()) "Question: $qTrimmed" else ""

        // Locate where the echoed user prompt ends so we take ONLY Gemini's response after it
        var replyText = normalized
        val qMarkerIdx = if (qMarker.isNotBlank()) normalized.lastIndexOf(qMarker) else -1
        if (qMarkerIdx != -1) {
            replyText = normalized.substring(qMarkerIdx + qMarker.length)
        } else {
            val tailNeedle = sentPrompt.trim().takeLast(64).trim()
            val tailIdx = if (tailNeedle.length >= 16) normalized.lastIndexOf(tailNeedle) else -1
            if (tailIdx != -1) {
                replyText = normalized.substring(tailIdx + tailNeedle.length)
            } else if (qTrimmed.length >= 4) {
                val qOnlyIdx = normalized.lastIndexOf(qTrimmed)
                if (qOnlyIdx != -1) {
                    replyText = normalized.substring(qOnlyIdx + qTrimmed.length)
                }
            }
        }

        // Reject if we somehow still have only the prompt JSON header without a reply
        val trimmedAfterAnchor = replyText.trim()
        if (trimmedAfterAnchor.isBlank()) return ""
        if (trimmedAfterAnchor.startsWith("This is my saved test reports data in JSON format")) {
            return ""
        }

        val uiChromeExactLines = setOf(
            "gemini",
            "ask gemini",
            "type something",
            "enter a prompt here",
            "good response",
            "bad response",
            "copy",
            "share",
            "listen",
            "regenerate",
            "modify response",
            "show drafts",
            "hide drafts",
            "sources",
            "export to docs",
            "draft in gmail",
            "double-check response",
            "gemini can make mistakes, so double-check it.",
            "gemini may display inaccurate info, including about people, so double-check its responses.",
            "new chat",
            "upgrade",
            "pro",
            "flash",
            "thinking"
        )

        val cleanedLines = trimmedAfterAnchor
            .lines()
            .dropWhile { line ->
                val l = line.trim().lowercase()
                l.isBlank() || l in uiChromeExactLines
            }
            .dropLastWhile { line ->
                val l = line.trim().lowercase()
                l.isBlank() || l in uiChromeExactLines ||
                    l.startsWith("gemini can make mistakes") ||
                    l.startsWith("gemini may display inaccurate")
            }
            .filterNot { line ->
                val l = line.trim().lowercase()
                l in uiChromeExactLines || l.startsWith("gemini can make mistakes")
            }

        return cleanedLines
            .joinToString("\n")
            .replace(NEWLINE_COLLAPSE_REGEX, "\n\n")
            .trim()
    }

    /**
     * Copies the edited prompt and attaches BOTH Question Paper & Answer Key PDFs automatically
     * into ChatGPT. Prefers Intent.ACTION_SEND_MULTIPLE with both EXTRA_STREAM & ClipData items
     * so ChatGPT receives both PDFs atomically, falling back to sequential ACTION_SEND if needed.
     */
    fun launchChatGptWithPdfsAndPrompt(
        context: Context,
        prompt: String,
        questionPaper: PdfDocumentPayload?,
        answerKey: PdfDocumentPayload?
    ): Boolean {
        copyPromptToClipboard(context, prompt)

        val preparedFiles = preparePdfShareUris(context, questionPaper, answerKey)
        if (preparedFiles.isEmpty()) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openChatGptAppWithPrompt(context, prompt)
            return false
        }

        if (preparedFiles.size >= 2) {
            val sentMultiple = dispatchMultiplePdfsToChatGpt(context, preparedFiles)
            if (sentMultiple) {
                AutoPilotCoordinator.markSecondPdfDispatched()
                Toast.makeText(context, "Uploading both PDFs to ChatGPT…", Toast.LENGTH_SHORT).show()
                return true
            }
        }

        val chatGptShareProbe = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            setPackage(CHATGPT_PACKAGE_NAME)
        }
        if (chatGptShareProbe.resolveActivity(context.packageManager) == null) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openChatGptAppWithPrompt(context, prompt)
            return false
        }

        val firstFile = preparedFiles[0]
        val sentFirst = dispatchSinglePdfSendIntent(
            context = context,
            targetPackage = CHATGPT_PACKAGE_NAME,
            label = firstFile.first,
            pdfUri = firstFile.second,
            promptIfSingle = null
        )

        if (!sentFirst) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openChatGptAppWithPrompt(context, prompt)
            return false
        }

        if (preparedFiles.size >= 2) {
            val secondFile = preparedFiles[1]
            Toast.makeText(context, "Uploading PDF 1/2 & 2/2 to ChatGPT…", Toast.LENGTH_SHORT).show()
            mainHandler.postDelayed({
                dispatchSinglePdfSendIntent(
                    context = context,
                    targetPackage = CHATGPT_PACKAGE_NAME,
                    label = secondFile.first,
                    pdfUri = secondFile.second,
                    promptIfSingle = null
                )
                AutoPilotCoordinator.markSecondPdfDispatched()
            }, 2_200L)
        } else {
            AutoPilotCoordinator.markSecondPdfDispatched()
            Toast.makeText(context, "Uploading PDF to ChatGPT…", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun dispatchMultiplePdfsToChatGpt(
        context: Context,
        files: List<Pair<String, Uri>>
    ): Boolean {
        val uris = ArrayList(files.map { it.second })
        if (uris.size < 2) return false

        val mimeCandidates = listOf("application/pdf", "*/*")
        for (mime in mimeCandidates) {
            val probe = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                setPackage(CHATGPT_PACKAGE_NAME)
            }
            if (probe.resolveActivity(context.packageManager) != null) {
                return try {
                    val clip = ClipData.newUri(context.contentResolver, files[0].first, uris[0]).apply {
                        for (i in 1 until uris.size) {
                            addItem(ClipData.Item(uris[i]))
                        }
                    }
                    val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = mime
                        if (mime == "*/*") {
                            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf"))
                        }
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        clipData = clip
                        setPackage(CHATGPT_PACKAGE_NAME)
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        )
                    }
                    uris.forEach { uri ->
                        context.grantUriPermission(
                            CHATGPT_PACKAGE_NAME,
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    context.startActivity(multiIntent)
                    true
                } catch (e: Exception) {
                    Log.w(TAG, "ACTION_SEND_MULTIPLE to ChatGPT failed for mime=$mime", e)
                    false
                }
            }
        }
        return false
    }

    fun openChatGptAppWithPrompt(context: Context, prompt: String) {
        copyPromptToClipboard(context, prompt)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(CHATGPT_PACKAGE_NAME)
        if (launchIntent != null) {
            Toast.makeText(context, "Prompt copied! Opening ChatGPT…", Toast.LENGTH_SHORT).show()
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        } else {
            Toast.makeText(context, "ChatGPT app not found — prompt copied, opening web…", Toast.LENGTH_SHORT).show()
            try {
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(CHATGPT_WEB_URL)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(webIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Could not open ChatGPT web", e)
                sharePrompt(context, prompt)
            }
        }
    }

    /**
     * Prepares strictly TWO combined JSON files containing 100% of stored data:
     * 1) `exampulse_all_saved_reports_master.json`: ALL saved test reports combined one after another
     *    in a single JSON file (every test, topic breakdown, study plan, question, answer, explanation, diagram).
     * 2) `exampulse_my_marked_answers.json`: ALL student marked answers (Correct, Wrong/Incorrect, Skipped)
     *    with complete question & answer details across every saved test.
     */
    suspend fun prepareAllSavedReportJsonUris(
        context: Context,
        examRepository: ExamRepository,
        preloadedReports: List<TestReportEntity>? = null
    ): List<Pair<String, Uri>> = withContext(Dispatchers.IO) {
        val reports = preloadedReports ?: examRepository.getAllReportsOnce()
        val sharedDir = File(context.cacheDir, "shared_json").apply {
            deleteRecursively()
            mkdirs()
        }
        val authority = "${context.packageName}.fileprovider"
        val preparedFiles = mutableListOf<Pair<String, Uri>>()

        if (reports.isNotEmpty()) {
            // 1. Single combined JSON file containing EVERY saved test report and all its details
            val masterFile = File(sharedDir, "exampulse_all_saved_reports_master.json")
            examRepository.writeAllSavedReportsFullJsonToFile(masterFile)
            val masterUri = FileProvider.getUriForFile(context, authority, masterFile)
            preparedFiles.add(masterFile.name to masterUri)

            // 2. Single combined JSON file containing ALL student marked answers across every test
            val markedAnswersFile = File(sharedDir, "exampulse_my_marked_answers.json")
            examRepository.writeStudentMarkedAnswersJsonToFile(markedAnswersFile)
            val markedAnswersUri = FileProvider.getUriForFile(context, authority, markedAnswersFile)
            preparedFiles.add(markedAnswersFile.name to markedAnswersUri)
        }
        preparedFiles
    }

    /**
     * Exports all stored test reports combined into 1 JSON file + all marked answers combined into 1 JSON file
     * (strictly 2 files total) and uploads both directly to ChatGPT via Intent.ACTION_SEND_MULTIPLE,
     * auto-typing the prompt so AccessibilityService auto-sends without any overlay popup.
     */
    suspend fun launchChatGptWithAllStoredJsonReports(
        context: Context,
        examRepository: ExamRepository,
        customQuestion: String? = null,
        focusedReportTitle: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val reports = examRepository.getAllReportsOnce()
        val preparedFiles = try {
            prepareAllSavedReportJsonUris(context, examRepository, preloadedReports = reports)
        } catch (e: Exception) {
            Log.e(TAG, "Failed creating 2 combined JSON files for ChatGPT upload", e)
            emptyList()
        }

        val titlesSummary = if (reports.isNotEmpty()) {
            reports.joinToString(", ") { "\"${it.title}\"" }
        } else {
            "No prior tests saved yet"
        }

        val focusNote = if (!focusedReportTitle.isNullOrBlank()) {
            " Please pay special attention to \"$focusedReportTitle\"."
        } else {
            ""
        }

        val userQuestionPart = if (!customQuestion.isNullOrBlank()) {
            "\n\nStudent Question:\n$customQuestion"
        } else {
            "\n\nPlease analyze ALL ${reports.size} combined tests inside `exampulse_all_saved_reports_master.json` along with ALL my marked answers inside `exampulse_my_marked_answers.json` (Correct, Wrong/Incorrect, and Skipped questions with full details), and answer my questions based on this complete data."
        }

        val prompt = """
Attached are 2 combined JSON files from ExamPulse AI covering ALL ${reports.size} saved tests ($titlesSummary): (1) `exampulse_all_saved_reports_master.json` containing every saved test, complete questions (with full question statements, questionText, diagrams, official answers, and step-by-step explanations), weak topics, and study plans combined into one file, and (2) `exampulse_my_marked_answers.json` containing all my marked answers (Correct, Wrong/Incorrect, and Skipped questions with full question text and explanations) across every test.$focusNote$userQuestionPart
        """.trimIndent()

        withContext(Dispatchers.Main) {
            copyPromptToClipboard(context, prompt)

            AutoPilotCoordinator.startChatGptAskAiSession(
                context = context,
                prompt = prompt,
                expectedFileNames = preparedFiles.map { it.first }
            )

            if (preparedFiles.isEmpty()) {
                openChatGptAppWithPrompt(context, prompt)
                return@withContext true
            }

            if (preparedFiles.size >= 2) {
                val sentMultiple = dispatchMultipleJsonFilesToChatGpt(context, preparedFiles, prompt)
                if (sentMultiple) {
                    Toast.makeText(context, "Uploading 2 combined JSON files (All Tests + My Answers) to ChatGPT…", Toast.LENGTH_SHORT).show()
                    return@withContext true
                }
            }

            val resolvedSingleMime = resolveChatGptShareMime(context, isMultiple = false)
            if (resolvedSingleMime == null) {
                openChatGptAppWithPrompt(context, prompt)
                return@withContext true
            }

            // Fallback to single / sequential ACTION_SEND with resolved MIME
            Toast.makeText(context, "Uploading 2 combined JSON files to ChatGPT…", Toast.LENGTH_SHORT).show()
            preparedFiles.forEachIndexed { idx, (fileName, uri) ->
                val delayMs = idx * 1_600L
                val runnable = Runnable {
                    try {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = resolvedSingleMime
                            putExtra(Intent.EXTRA_STREAM, uri)
                            if (idx == preparedFiles.size - 1) {
                                putExtra(Intent.EXTRA_TEXT, prompt)
                            }
                            clipData = ClipData.newUri(context.contentResolver, fileName, uri)
                            setPackage(CHATGPT_PACKAGE_NAME)
                            addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                            )
                        }
                        context.grantUriPermission(CHATGPT_PACKAGE_NAME, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(sendIntent)
                    } catch (e: Exception) {
                        Log.w(TAG, "Sequential JSON share failed for $fileName", e)
                    }
                }
                if (delayMs == 0L) runnable.run()
                else mainHandler.postDelayed(runnable, delayMs)
            }
            true
        }
    }

    private fun resolveChatGptShareMime(context: Context, isMultiple: Boolean): String? {
        val action = if (isMultiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND
        val candidates = listOf("application/json", "application/octet-stream", "*/*", "text/plain")
        for (mime in candidates) {
            val probe = Intent(action).apply {
                type = mime
                setPackage(CHATGPT_PACKAGE_NAME)
            }
            if (probe.resolveActivity(context.packageManager) != null) {
                return mime
            }
        }
        return null
    }

    private fun dispatchMultipleJsonFilesToChatGpt(
        context: Context,
        files: List<Pair<String, Uri>>,
        prompt: String
    ): Boolean {
        val uris = ArrayList(files.map { it.second })
        if (uris.size < 2) return false

        val mime = resolveChatGptShareMime(context, isMultiple = true) ?: return false
        val a11yEnabled = AutoPilotCoordinator.isAccessibilityServiceEnabled(context)
        return try {
            val clip = ClipData.newUri(context.contentResolver, files[0].first, uris[0]).apply {
                for (i in 1 until uris.size) {
                    addItem(ClipData.Item(uris[i]))
                }
            }
            val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                if (!a11yEnabled) {
                    putExtra(Intent.EXTRA_TEXT, prompt)
                }
                clipData = clip
                setPackage(CHATGPT_PACKAGE_NAME)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            uris.forEach { uri ->
                context.grantUriPermission(
                    CHATGPT_PACKAGE_NAME,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            context.startActivity(multiIntent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "ACTION_SEND_MULTIPLE JSON to ChatGPT failed for mime=$mime", e)
            false
        }
    }

    internal fun preparePdfShareUris(
        context: Context,
        questionPaper: PdfDocumentPayload?,
        answerKey: PdfDocumentPayload?
    ): List<Pair<String, Uri>> {
        val preparedFiles = mutableListOf<Pair<String, Uri>>()
        try {
            val sharedDir = File(context.cacheDir, "shared_pdfs").apply { mkdirs() }
            val authority = "${context.packageName}.fileprovider"

            listOfNotNull(questionPaper, answerKey).forEachIndexed { idx, pdf ->
                val existingCached = pdf.cachedFilePath?.let(::File)
                val shareFile: File = if (existingCached != null && existingCached.exists() && existingCached.length() > 0L) {
                    if (existingCached.parentFile?.absolutePath == sharedDir.absolutePath) {
                        existingCached
                    } else {
                        val rawSafe = pdf.fileName.replace(SAFE_FILE_NAME_REGEX, "_")
                        val safeName = if (rawSafe.lowercase().endsWith(".pdf")) rawSafe else "$rawSafe.pdf"
                        File(sharedDir, "${idx + 1}_$safeName").also { dst ->
                            existingCached.inputStream().use { input ->
                                FileOutputStream(dst).use { output -> input.copyTo(output, bufferSize = 8 * 1024) }
                            }
                        }
                    }
                } else {
                    val rawSafe = pdf.fileName.replace(SAFE_FILE_NAME_REGEX, "_")
                    val safeName = if (rawSafe.lowercase().endsWith(".pdf")) rawSafe else "$rawSafe.pdf"
                    val outFile = File(sharedDir, "${idx + 1}_$safeName")
                    var copied = false
                    if (pdf.uriString.isNotBlank()) {
                        runCatching {
                            context.contentResolver.openInputStream(Uri.parse(pdf.uriString))?.use { input ->
                                FileOutputStream(outFile).use { output ->
                                    input.copyTo(output, bufferSize = 8 * 1024)
                                }
                                copied = outFile.length() > 0L
                            }
                        }
                    }
                    if (!copied && pdf.bytes.isNotEmpty()) {
                        outFile.writeBytes(pdf.bytes)
                        copied = outFile.length() > 0L
                    }
                    if (!copied) {
                        runCatching { outFile.delete() }
                        return@forEachIndexed
                    }
                    outFile
                }
                val contentUri = FileProvider.getUriForFile(context, authority, shareFile)
                preparedFiles.add(pdf.fileName to contentUri)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed preparing PDF URIs for FileProvider", e)
        }
        return preparedFiles
    }

    /**
     * Copies the pre-written prompt and attaches BOTH PDFs reliably into Gemini using
     * sequential Intent.ACTION_SEND dispatches (Question Paper first, then Answer Key)
     * with explicit ClipData + read URI permissions so neither file is dropped.
     */
    fun launchGeminiWithPdfsAndPrompt(
        context: Context,
        prompt: String,
        questionPaper: PdfDocumentPayload?,
        answerKey: PdfDocumentPayload?
    ): Boolean {
        copyPromptToClipboard(context, prompt)

        val preparedFiles = preparePdfShareUris(context, questionPaper, answerKey)
        if (preparedFiles.isEmpty()) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openGeminiAppWithPrompt(context, prompt)
            return false
        }

        val targetPackage = resolvePdfShareTargetPackage(context)
        if (targetPackage == null) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openGeminiAppWithPrompt(context, prompt)
            return false
        }

        val firstFile = preparedFiles[0]
        val sentFirst = dispatchSinglePdfSendIntent(
            context = context,
            targetPackage = targetPackage,
            label = firstFile.first,
            pdfUri = firstFile.second,
            promptIfSingle = if (preparedFiles.size == 1) prompt else null
        )

        if (!sentFirst) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openGeminiAppWithPrompt(context, prompt)
            return false
        }

        if (preparedFiles.size >= 2) {
            val secondFile = preparedFiles[1]
            Toast.makeText(context, "Uploading PDF 1/2 & 2/2 to Gemini…", Toast.LENGTH_SHORT).show()
            mainHandler.postDelayed({
                dispatchSinglePdfSendIntent(
                    context = context,
                    targetPackage = targetPackage,
                    label = secondFile.first,
                    pdfUri = secondFile.second,
                    promptIfSingle = null
                )
                AutoPilotCoordinator.markSecondPdfDispatched()
            }, 1_450L)
        } else {
            AutoPilotCoordinator.markSecondPdfDispatched()
            Toast.makeText(context, "Opening Gemini with PDF & prompt…", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun resolvePdfShareTargetPackage(context: Context): String? {
        val candidates = listOf(GEMINI_PACKAGE_NAME, GOOGLE_SEARCH_PACKAGE_NAME)
        for (pkg in candidates) {
            val probe = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                setPackage(pkg)
            }
            if (probe.resolveActivity(context.packageManager) != null) {
                return pkg
            }
        }
        return null
    }

    private fun dispatchSinglePdfSendIntent(
        context: Context,
        targetPackage: String,
        label: String,
        pdfUri: Uri,
        promptIfSingle: String?
    ): Boolean {
        return try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                if (!promptIfSingle.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TEXT, promptIfSingle)
                }
                clipData = ClipData.newRawUri(label, pdfUri)
                setPackage(targetPackage)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.grantUriPermission(targetPackage, pdfUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(sendIntent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "ACTION_SEND PDF dispatch to $targetPackage failed for $label", e)
            false
        }
    }



    fun copyPromptToClipboard(context: Context, prompt: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("ExamPulse AI Pre-Written Prompt", prompt)
        clipboard.setPrimaryClip(clip)
    }

    fun sharePrompt(context: Context, prompt: String) {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, prompt)
            }
            val chooser = Intent.createChooser(sendIntent, "Send Pre-Written Prompt to Gemini").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to share prompt", e)
        }
    }

    /**
     * Quick heuristic check used by AccessibilityService / Clipboard monitor / SAF & Downloads Watcher
     * to detect when raw text or a downloaded file contains a completed ExamPulse payload.
     */
    fun containsCompleteStructuredPayload(rawText: String): Boolean {
        if (rawText.isBlank()) return false
        val hasB64Markers = rawText.contains(B64_START_MARKER) && rawText.contains(B64_END_MARKER)
        if (hasB64Markers) {
            val start = rawText.indexOf(B64_START_MARKER) + B64_START_MARKER.length
            val end = rawText.indexOf(B64_END_MARKER, start)
            if (end > start) {
                val candidate = rawText.substring(start, end).trim()
                // Avoid triggering on the prompt template itself
                if (!candidate.contains("PUT_BASE64_ENCODED_UTF8_JSON_HERE") && candidate.length > 40) {
                    return decodeBase64ToJson(candidate) != null
                }
            }
        }
        // Check complete raw JSON response or downloaded JSON file (must not be the example template from the prompt)
        if (!rawText.contains("PUT_BASE64_ENCODED_UTF8_JSON_HERE") &&
            !rawText.contains("Brief 1-line summary of the question") &&
            (rawText.contains("\"weakTopics\"") || rawText.contains("\"questionExplanations\"") || rawText.contains("\"questions\""))
        ) {
            val jsonCandidate = extractJsonObject(rawText) ?: return false
            return runCatching { parseJsonLeniently(jsonCandidate) }.isSuccess
        }
        return false
    }

    data class ParsedQuestionPreview(
        val questionNumber: Int,
        val questionSummary: String,
        val topic: String,
        val difficulty: String,
        val officialAnswer: String,
        val explanation: String,
        val diagramSpec: String = ""
    )

    data class ParsedJsonTestPreview(
        val title: String,
        val subject: String,
        val summaryInsight: String,
        val studyPlan: List<StudyPlanStep>,
        val questions: List<ParsedQuestionPreview>,
        val testDateMillis: Long? = null
    )

    suspend fun parseJsonPreview(
        rawOutput: String,
        fallbackTitle: String = "ChatGPT Analysis"
    ): Result<ParsedJsonTestPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanJson = extractAndDecodeJsonPayload(rawOutput)
                ?: throw IllegalArgumentException(
                    "No valid structured JSON found in the uploaded file."
                )
            val root = parseJsonLeniently(cleanJson)
            val title = root.optString("title")
                .ifBlank { root.optString("testTitle") }
                .ifBlank { fallbackTitle }
            val subject = root.optString("subject")
                .ifBlank { root.optString("topic") }
                .ifBlank { "General Test" }
            val summaryInsight = root.optString("summaryInsight")
                .ifBlank { root.optString("summary") }
                .ifBlank { root.optString("overview") }
                .ifBlank { "Full diagnostic breakdown generated from uploaded JSON." }

            val questions = mutableListOf<ParsedQuestionPreview>()
            val qArray = root.optJSONArray("questions")
                ?: root.optJSONArray("questionExplanations")
                ?: root.optJSONArray("explanations")
                ?: root.optJSONArray("solutions")

            if (qArray != null) {
                for (i in 0 until qArray.length()) {
                    val obj = qArray.getJSONObject(i)
                    val qNum = when {
                        obj.has("questionNumber") -> obj.optInt("questionNumber")
                        obj.has("qNum") -> obj.optInt("qNum")
                        obj.has("number") -> obj.optInt("number")
                        else -> i + 1
                    }
                    val topic = obj.optString("topic")
                        .ifBlank { obj.optString("chapter") }
                        .ifBlank { "General" }
                    val difficulty = obj.optString("difficulty").ifBlank { "Medium" }
                    val officialAnswer = obj.optString("officialAnswer")
                        .ifBlank { obj.optString("correctAnswer") }
                        .ifBlank { obj.optString("answer", "-") }
                    val qText = obj.optString("questionText")
                        .ifBlank { obj.optString("questionSummary") }
                        .ifBlank { obj.optString("question") }
                        .ifBlank { "Question $qNum in $topic" }
                    val explanation = obj.optString("explanation")
                        .ifBlank { obj.optString("solution") }
                        .ifBlank { "Official solution: $officialAnswer" }
                    val diagram = obj.optString("diagram")
                        .ifBlank { obj.optString("diagramText") }
                        .ifBlank { obj.optString("diagramSpec") }
                        .ifBlank { obj.optString("diagramDescription") }
                        .ifBlank { obj.optString("figureText") }

                    questions.add(
                        ParsedQuestionPreview(
                            questionNumber = qNum,
                            questionSummary = qText,
                            topic = topic,
                            difficulty = difficulty,
                            officialAnswer = officialAnswer,
                            explanation = explanation,
                            diagramSpec = diagram
                        )
                    )
                }
            }

            if (questions.isEmpty()) {
                val fallbackTotal = root.optInt("totalQuestions", 0)
                if (fallbackTotal <= 0) {
                    throw IllegalArgumentException("Uploaded JSON has no questions array.")
                }
                for (qNum in 1..fallbackTotal) {
                    questions.add(
                        ParsedQuestionPreview(
                            questionNumber = qNum,
                            questionSummary = "Question $qNum",
                            topic = subject,
                            difficulty = "Medium",
                            officialAnswer = "-",
                            explanation = "Review Question $qNum in $subject.",
                            diagramSpec = ""
                        )
                    )
                }
            }

            val studyPlan = mutableListOf<StudyPlanStep>()
            val planArray = root.optJSONArray("studyPlan")
                ?: root.optJSONArray("study_plan")
                ?: root.optJSONArray("actionPlan")
            if (planArray != null) {
                for (i in 0 until planArray.length()) {
                    val obj = planArray.getJSONObject(i)
                    studyPlan.add(
                        StudyPlanStep(
                            priority = obj.optInt("priority", i + 1),
                            title = obj.optString("title").ifBlank { "Study Step ${i + 1}" },
                            actionDetail = obj.optString("actionDetail").ifBlank { obj.optString("detail", "Review notes") },
                            estimatedMinutes = obj.optInt("estimatedMinutes", 25)
                        )
                    )
                }
            }

            val detectedDate = TestDateParser.extractDateFromJson(root)
            ParsedJsonTestPreview(
                title = title,
                subject = subject,
                summaryInsight = summaryInsight,
                studyPlan = studyPlan,
                questions = questions.sortedBy { it.questionNumber },
                testDateMillis = detectedDate
            )
        }
    }

    /**
     * Parses an optional companion diagrams file (`exampulse_diagrams.json`) into a map of
     * `questionNumber -> SVG / diagram markup`. Supports:
     * - `{"diagrams": [{"questionNumber": 4, "svg": "<svg.../>"}, ...]}`
     * - `{"questions": [{"questionNumber": 4, "diagram": "<svg.../>"}, ...]}`
     * - `{"diagrams": {"4": "<svg.../>", "Q12": "<svg.../>"}}`
     * - `{"4": "<svg.../>", "12": "<svg.../>"}`
     * - Top-level array `[{"questionNumber": 4, "svg": "<svg.../>"}, ...]`
     */
    suspend fun parseDiagramsJsonFile(rawOutput: String): Result<Map<Int, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawOutput.trim()
            if (trimmed.isBlank()) {
                throw IllegalArgumentException("Selected diagrams file is empty.")
            }
            val resultMap = LinkedHashMap<Int, String>()

            fun extractQuestionNumberFromObj(obj: JSONObject): Int? {
                val keys = listOf("questionNumber", "qNum", "number", "question", "q")
                for (k in keys) {
                    if (obj.has(k)) {
                        val rawVal = obj.opt(k)
                        when (rawVal) {
                            is Number -> if (rawVal.toInt() > 0) return rawVal.toInt()
                            is String -> Q_KEY_NUM_REGEX.find(rawVal)?.value?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
                        }
                    }
                }
                return null
            }

            fun extractSvgFromObj(obj: JSONObject): String {
                val svgKeys = listOf("svg", "diagramSvg", "diagram", "diagramSpec", "diagramText", "vectorSvg", "markup", "code")
                for (k in svgKeys) {
                    val value = obj.optString(k).trim()
                    if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) {
                        return value
                    }
                }
                return ""
            }

            fun absorbArray(arr: JSONArray) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qNum = extractQuestionNumberFromObj(obj) ?: continue
                    val svg = extractSvgFromObj(obj)
                    if (svg.isNotBlank()) {
                        resultMap[qNum] = svg
                    }
                }
            }

            fun absorbObjectMap(obj: JSONObject) {
                val iter = obj.keys()
                while (iter.hasNext()) {
                    val key = iter.next()
                    val qNum = Q_KEY_NUM_REGEX.find(key)?.value?.toIntOrNull()?.takeIf { it > 0 } ?: continue
                    val rawVal = obj.opt(key)
                    val svg = when (rawVal) {
                        is String -> rawVal.trim()
                        is JSONObject -> extractSvgFromObj(rawVal)
                        else -> ""
                    }
                    if (svg.isNotBlank() && !svg.equals("null", ignoreCase = true)) {
                        resultMap[qNum] = svg
                    }
                }
            }

            val unwrapped = extractAndDecodeJsonPayload(trimmed) ?: run {
                // Check fenced blocks or top-level JSON array
                var arrayCandidate: String? = null
                for (match in FENCE_REGEX.findAll(trimmed)) {
                    val inner = match.groupValues[1].trim()
                    if (inner.startsWith("[")) {
                        val l = inner.lastIndexOf(']')
                        if (l > 0) {
                            arrayCandidate = inner.substring(0, l + 1).replace(TRAILING_COMMA_REGEX, "$1")
                            break
                        }
                    }
                }
                if (arrayCandidate == null && trimmed.contains("[")) {
                    val f = trimmed.indexOf('[')
                    val l = trimmed.lastIndexOf(']')
                    if (l > f) {
                        arrayCandidate = trimmed.substring(f, l + 1).replace(TRAILING_COMMA_REGEX, "$1")
                    }
                }
                arrayCandidate ?: throw IllegalArgumentException(
                    "No valid JSON found in the selected diagrams file."
                )
            }

            val candidateTrimmed = unwrapped.trim()
            if (candidateTrimmed.startsWith("[")) {
                absorbArray(JSONArray(candidateTrimmed))
            } else {
                val root = parseJsonLeniently(candidateTrimmed)
                val arr = root.optJSONArray("diagrams")
                    ?: root.optJSONArray("questions")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("figures")
                if (arr != null) {
                    absorbArray(arr)
                }
                val nestedObj = root.optJSONObject("diagrams")
                    ?: root.optJSONObject("diagramMap")
                if (nestedObj != null) {
                    absorbObjectMap(nestedObj)
                }
                if (resultMap.isEmpty()) {
                    absorbObjectMap(root)
                }
            }

            if (resultMap.isEmpty()) {
                throw IllegalArgumentException(
                    "No question diagrams found. Expected question numbers paired with SVG markup inside $TARGET_DIAGRAMS_JSON_FILE_NAME."
                )
            }
            resultMap
        }
    }

    fun mergeDiagramsIntoPreview(
        preview: ParsedJsonTestPreview,
        diagramsByQuestionNumber: Map<Int, String>
    ): Pair<ParsedJsonTestPreview, Int> {
        if (diagramsByQuestionNumber.isEmpty()) return preview to 0
        var matched = 0
        val updatedQuestions = preview.questions.map { q ->
            val svg = diagramsByQuestionNumber[q.questionNumber]?.trim()
            if (!svg.isNullOrBlank()) {
                matched++
                q.copy(diagramSpec = svg)
            } else {
                q
            }
        }
        return preview.copy(questions = updatedQuestions) to matched
    }

    suspend fun saveMarkedPreviewToRepository(
        preview: ParsedJsonTestPreview,
        correctQuestions: Set<Int>,
        incorrectQuestions: Set<Int>,
        examRepository: ExamRepository,
        questionPaperName: String = "Question Paper.pdf",
        answerKeyName: String = "Answer Key.pdf",
        engineUsedLabel: String = "ChatGPT (.json Import)",
        testDateMillis: Long? = null,
        replaceExistingReportId: Long? = null,
        dedupeSemantic: Boolean = true
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val finalEntities = preview.questions.map { q ->
                val markStatus = when {
                    correctQuestions.contains(q.questionNumber) -> MarkStatus.CORRECT
                    incorrectQuestions.contains(q.questionNumber) -> MarkStatus.WRONG
                    else -> MarkStatus.UNMARKED
                }
                QuestionAnalysisEntity(
                    reportId = 0,
                    questionNumber = q.questionNumber,
                    questionSummary = q.questionSummary,
                    topic = q.topic,
                    difficulty = q.difficulty,
                    officialAnswer = q.officialAnswer,
                    markStatus = markStatus,
                    explanation = q.explanation,
                    diagramSpec = q.diagramSpec
                )
            }

            val totalQ = finalEntities.size
            val correctCount = finalEntities.count { it.markStatus == MarkStatus.CORRECT }
            val wrongCount = finalEntities.count { it.markStatus == MarkStatus.WRONG }
            val skippedCount = (totalQ - correctCount - wrongCount).coerceAtLeast(0)
            val accuracy = if (totalQ > 0) (correctCount * 100.0) / totalQ else 0.0

            val topicItems = finalEntities
                .groupBy { it.topic.ifBlank { "General" } }
                .map { (topicName, qs) ->
                    val tTotal = qs.size
                    val tCorrect = qs.count { it.markStatus == MarkStatus.CORRECT }
                    val tWrong = qs.count { it.markStatus == MarkStatus.WRONG }
                    val tSkipped = (tTotal - tCorrect - tWrong).coerceAtLeast(0)
                    val tAcc = if (tTotal > 0) ((tCorrect * 100.0) / tTotal).toInt() else 0
                    val sev = when {
                        tAcc < 40 || (tWrong >= 2 && tAcc < 50) -> "CRITICAL"
                        tAcc < 70 -> "NEEDS_WORK"
                        tAcc < 85 -> "MODERATE"
                        else -> "STRONG"
                    }
                    WeakTopicItem(
                        topic = topicName,
                        totalQuestions = tTotal,
                        correctCount = tCorrect,
                        wrongCount = tWrong,
                        skippedCount = tSkipped,
                        accuracyPercent = tAcc,
                        severity = sev,
                        mistakePattern = "$tWrong incorrect and $tSkipped skipped out of $tTotal questions in $topicName.",
                        recommendation = if (tAcc >= 85) {
                            "Maintain speed & accuracy in $topicName."
                        } else {
                            "Revise core concepts & solve targeted practice questions in $topicName."
                        }
                    )
                }
                .sortedWith(compareBy<WeakTopicItem> { it.accuracyPercent }.thenByDescending { it.wrongCount })

            val finalStudyPlan = if (preview.studyPlan.isNotEmpty()) {
                preview.studyPlan
            } else {
                topicItems
                    .filter { it.accuracyPercent < 85 }
                    .take(5)
                    .mapIndexed { idx, wt ->
                        StudyPlanStep(
                            priority = idx + 1,
                            title = "Strengthen ${wt.topic} (${wt.accuracyPercent}%)",
                            actionDetail = wt.recommendation,
                            estimatedMinutes = (15 + (wt.wrongCount + wt.skippedCount) * 8).coerceIn(15, 60)
                        )
                    }
                    .ifEmpty {
                        listOf(
                            StudyPlanStep(
                                priority = 1,
                                title = "Review Skipped & Timed Practice",
                                actionDetail = "Re-attempt any skipped problems and review explanations.",
                                estimatedMinutes = 20
                            )
                        )
                    }
            }

            val weakestList = topicItems.filter { it.accuracyPercent < 70 }.take(3).joinToString(", ") { it.topic }
            val dynamicSummary = buildString {
                append("Scored $correctCount/$totalQ (${"%.1f".format(accuracy)}% accuracy) with $wrongCount wrong and $skippedCount skipped. ")
                if (weakestList.isNotBlank()) {
                    append("Priority weak topics: $weakestList. ")
                }
                append(preview.summaryInsight)
            }

            val resolvedTestDate = testDateMillis
                ?: preview.testDateMillis
                ?: TestDateParser.extractBestDateMillis(
                    preview.title,
                    preview.summaryInsight,
                    questionPaperName,
                    answerKeyName
                )
                ?: TestDateParser.normalizeEpochToLocalNoon(System.currentTimeMillis())

            val reportEntity = TestReportEntity(
                title = preview.title,
                subject = preview.subject,
                questionPaperName = questionPaperName,
                answerKeyName = answerKeyName,
                totalQuestions = totalQ,
                correctCount = correctCount,
                wrongCount = wrongCount,
                skippedCount = skippedCount,
                accuracyPercent = accuracy,
                summaryInsight = dynamicSummary.trim(),
                weakTopicsJson = examRepository.encodeWeakTopics(topicItems),
                studyPlanJson = examRepository.encodeStudyPlan(finalStudyPlan),
                aiEngineUsed = engineUsedLabel,
                testDate = resolvedTestDate
            )

            if (replaceExistingReportId != null) {
                examRepository.replaceFullReport(replaceExistingReportId, reportEntity, finalEntities)
            } else {
                examRepository.saveFullReport(reportEntity, finalEntities, dedupeSemantic = dedupeSemantic)
            }
        }
    }

    /**
     * Parses Base64-encoded or raw structured JSON response obtained from Gemini and
     * automatically stores it into the local Room database offline.
     */
    suspend fun parseAndStoreGeminiOutput(
        rawOutput: String,
        examRepository: ExamRepository,
        fallbackTitle: String = "Gemini Automated Test",
        engineUsedLabel: String = "Gemini App (Auto-Pilot)"
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanJson = extractAndDecodeJsonPayload(rawOutput)
                ?: throw IllegalArgumentException(
                    "No valid Base64 or structured JSON payload found. Ensure the Gemini output contains the EXAMPULSE_B64 block or JSON object."
                )

            val root = parseJsonLeniently(cleanJson)
            val title = root.optString("title")
                .ifBlank { root.optString("testTitle") }
                .ifBlank { fallbackTitle }
            val subject = root.optString("subject")
                .ifBlank { root.optString("topic") }
                .ifBlank { "General Test" }
            val summaryInsight = root.optString("summaryInsight")
                .ifBlank { root.optString("summary") }
                .ifBlank { root.optString("overview") }
                .ifBlank { "Analysis generated via Gemini automation." }

            // Parse question explanations first so topic stats can be cross-verified
            val questions = mutableListOf<QuestionAnalysisEntity>()
            val qArray = root.optJSONArray("questionExplanations")
                ?: root.optJSONArray("questions")
                ?: root.optJSONArray("explanations")
                ?: root.optJSONArray("solutions")

            var correctCount = 0
            var wrongCount = 0
            var skippedCount = 0

            if (qArray != null) {
                for (i in 0 until qArray.length()) {
                    val obj = qArray.getJSONObject(i)
                    val qNum = when {
                        obj.has("questionNumber") -> obj.optInt("questionNumber")
                        obj.has("qNum") -> obj.optInt("qNum")
                        obj.has("number") -> obj.optInt("number")
                        else -> i + 1
                    }
                    val topic = obj.optString("topic").ifBlank { "General" }
                    val difficulty = obj.optString("difficulty").ifBlank { "Medium" }
                    val officialAnswer = obj.optString("officialAnswer")
                        .ifBlank { obj.optString("correctAnswer") }
                        .ifBlank { obj.optString("answer", "-") }

                    val rawStatus = obj.optString("markStatus")
                        .ifBlank { obj.optString("status") }
                        .uppercase()

                    val status = when {
                        rawStatus.contains("CORRECT") || rawStatus == "RIGHT" || rawStatus == "TRUE" -> MarkStatus.CORRECT
                        rawStatus.contains("WRONG") || rawStatus.contains("INCORRECT") || rawStatus == "FALSE" -> MarkStatus.WRONG
                        else -> MarkStatus.UNMARKED
                    }

                    val qSummary = obj.optString("questionText")
                        .ifBlank { obj.optString("questionSummary") }
                        .ifBlank { "Question $qNum in $topic" }
                    val explanation = obj.optString("explanation")
                        .ifBlank { obj.optString("solution") }
                        .ifBlank { "Official solution: $officialAnswer" }
                    val diagram = obj.optString("diagram")
                        .ifBlank { obj.optString("diagramText") }
                        .ifBlank { obj.optString("diagramSpec") }
                        .ifBlank { obj.optString("diagramDescription") }

                    when (status) {
                        MarkStatus.CORRECT -> correctCount++
                        MarkStatus.WRONG -> wrongCount++
                        MarkStatus.UNMARKED -> skippedCount++
                    }

                    questions.add(
                        QuestionAnalysisEntity(
                            reportId = 0,
                            questionNumber = qNum,
                            questionSummary = qSummary,
                            topic = topic,
                            difficulty = difficulty,
                            officialAnswer = officialAnswer,
                            markStatus = status,
                            explanation = explanation,
                            diagramSpec = diagram
                        )
                    )
                }
            }

            // Parse weak topics and backfill exact counts from parsed questions when missing
            val groupedQuestionsByTopic = questions.groupBy { it.topic.lowercase().trim() }
            val weakTopics = mutableListOf<WeakTopicItem>()
            val weakTopicsArray = root.optJSONArray("weakTopics")
                ?: root.optJSONArray("weaknesses")
                ?: root.optJSONArray("weak_topics")
                ?: root.optJSONArray("weakAreas")

            if (weakTopicsArray != null) {
                for (i in 0 until weakTopicsArray.length()) {
                    val obj = weakTopicsArray.getJSONObject(i)
                    val topic = obj.optString("topic").ifBlank { obj.optString("name", "Topic #${i + 1}") }
                    val matchingQs = groupedQuestionsByTopic[topic.lowercase().trim()].orEmpty()

                    val tTotal = if (obj.has("totalQuestions") && obj.optInt("totalQuestions") > 0) {
                        obj.optInt("totalQuestions")
                    } else if (matchingQs.isNotEmpty()) matchingQs.size else 5

                    val tCorrect = if (obj.has("correctCount")) obj.optInt("correctCount")
                    else if (matchingQs.isNotEmpty()) matchingQs.count { it.markStatus == MarkStatus.CORRECT } else 2

                    val tWrong = if (obj.has("wrongCount")) obj.optInt("wrongCount")
                    else if (matchingQs.isNotEmpty()) matchingQs.count { it.markStatus == MarkStatus.WRONG } else 2

                    val tSkipped = if (obj.has("skippedCount")) obj.optInt("skippedCount")
                    else (tTotal - tCorrect - tWrong).coerceAtLeast(0)

                    val tAcc = if (obj.has("accuracyPercent")) {
                        obj.optInt("accuracyPercent")
                    } else if (tTotal > 0) {
                        ((tCorrect * 100.0) / tTotal).toInt()
                    } else 0

                    val severity = obj.optString("severity").ifBlank {
                        when {
                            tAcc < 40 -> "CRITICAL"
                            tAcc < 70 -> "NEEDS_WORK"
                            tAcc < 85 -> "MODERATE"
                            else -> "STRONG"
                        }
                    }

                    val pattern = obj.optString("mistakePattern")
                        .ifBlank { obj.optString("reason") }
                        .ifBlank { "Review core fundamentals and problem solving." }
                    val rec = obj.optString("recommendation")
                        .ifBlank { obj.optString("action") }
                        .ifBlank { "Practice 10 targeted problems on $topic." }

                    weakTopics.add(
                        WeakTopicItem(
                            topic = topic,
                            totalQuestions = tTotal,
                            correctCount = tCorrect,
                            wrongCount = tWrong,
                            skippedCount = tSkipped,
                            accuracyPercent = tAcc,
                            severity = severity,
                            mistakePattern = pattern,
                            recommendation = rec
                        )
                    )
                }
            } else if (groupedQuestionsByTopic.isNotEmpty()) {
                // Auto-derive weakTopics cleanly if omitted
                groupedQuestionsByTopic.values.forEach { topicQs ->
                    val topicName = topicQs.first().topic
                    val tTotal = topicQs.size
                    val tCorrect = topicQs.count { it.markStatus == MarkStatus.CORRECT }
                    val tWrong = topicQs.count { it.markStatus == MarkStatus.WRONG }
                    val tSkipped = tTotal - tCorrect - tWrong
                    val tAcc = ((tCorrect * 100.0) / tTotal).toInt()
                    val sev = when {
                        tAcc < 40 -> "CRITICAL"
                        tAcc < 70 -> "NEEDS_WORK"
                        tAcc < 85 -> "MODERATE"
                        else -> "STRONG"
                    }
                    weakTopics.add(
                        WeakTopicItem(
                            topic = topicName,
                            totalQuestions = tTotal,
                            correctCount = tCorrect,
                            wrongCount = tWrong,
                            skippedCount = tSkipped,
                            accuracyPercent = tAcc,
                            severity = sev,
                            mistakePattern = "Reviewed $tWrong wrong and $tSkipped skipped out of $tTotal questions.",
                            recommendation = "Practice targeted problems on $topicName."
                        )
                    )
                }
            }

            val sortedWeakTopics = weakTopics.sortedWith(
                compareBy<WeakTopicItem> { it.accuracyPercent }.thenByDescending { it.wrongCount }
            )

            // Parse study plan
            val studyPlan = mutableListOf<StudyPlanStep>()
            val planArray = root.optJSONArray("studyPlan")
                ?: root.optJSONArray("study_plan")
                ?: root.optJSONArray("actionPlan")
                ?: root.optJSONArray("recommendations")

            if (planArray != null) {
                for (i in 0 until planArray.length()) {
                    val obj = planArray.getJSONObject(i)
                    studyPlan.add(
                        StudyPlanStep(
                            priority = obj.optInt("priority", i + 1),
                            title = obj.optString("title").ifBlank { "Study Step ${i + 1}" },
                            actionDetail = obj.optString("actionDetail").ifBlank { obj.optString("detail", "Review notes") },
                            estimatedMinutes = obj.optInt("estimatedMinutes", 25)
                        )
                    )
                }
            }

            val totalQ = if (questions.isNotEmpty()) questions.size else root.optInt("totalQuestions", 20)
            if (questions.isEmpty()) {
                correctCount = root.optInt("correctCount", (totalQ * 0.6).toInt())
                wrongCount = root.optInt("wrongCount", (totalQ * 0.25).toInt())
                skippedCount = (totalQ - correctCount - wrongCount).coerceAtLeast(0)
            }
            val accuracy = if (totalQ > 0) (correctCount * 100.0) / totalQ else 0.0

            val detectedDate = TestDateParser.extractDateFromJson(root)
                ?: TestDateParser.extractBestDateMillis(title, summaryInsight)
                ?: TestDateParser.normalizeEpochToLocalNoon(System.currentTimeMillis())
            val reportEntity = TestReportEntity(
                title = title,
                subject = subject,
                questionPaperName = "Gemini Automated Export",
                answerKeyName = "Structured Base64/JSON",
                totalQuestions = totalQ,
                correctCount = correctCount,
                wrongCount = wrongCount,
                skippedCount = skippedCount,
                accuracyPercent = accuracy,
                summaryInsight = summaryInsight,
                weakTopicsJson = examRepository.encodeWeakTopics(sortedWeakTopics),
                studyPlanJson = examRepository.encodeStudyPlan(studyPlan),
                aiEngineUsed = engineUsedLabel,
                testDate = detectedDate
            )

            examRepository.saveFullReport(reportEntity, questions.sortedBy { it.questionNumber })
        }
    }

    /**
     * Exports a stored TestReport + Questions as a strict JSON or Base64 package.
     */
    fun exportReportToStructuredJson(
        report: TestReportEntity,
        weakTopics: List<WeakTopicItem>,
        studyPlan: List<StudyPlanStep>,
        questions: List<QuestionAnalysisEntity>
    ): String {
        val root = JSONObject().apply {
            val effectiveTestDate = report.effectiveTestDateMillis()
            put("title", report.title)
            put("subject", report.subject)
            put("testDate", TestDateParser.formatIsoDate(effectiveTestDate))
            put("testDateIso", TestDateParser.formatIsoDate(effectiveTestDate))
            put("testDateFormatted", TestDateParser.formatMediumDate(effectiveTestDate))
            put("testDateEpochMs", effectiveTestDate)
            put("createdAt", report.createdAt)
            put("totalQuestions", report.totalQuestions)
            put("correctCount", report.correctCount)
            put("wrongCount", report.wrongCount)
            put("skippedCount", report.skippedCount)
            put("accuracyPercent", report.accuracyPercent)
            put("summaryInsight", report.summaryInsight)
            put("weakTopics", JSONArray().apply {
                weakTopics.forEach { wt ->
                    put(JSONObject().apply {
                        put("topic", wt.topic)
                        put("totalQuestions", wt.totalQuestions)
                        put("correctCount", wt.correctCount)
                        put("wrongCount", wt.wrongCount)
                        put("skippedCount", wt.skippedCount)
                        put("accuracyPercent", wt.accuracyPercent)
                        put("severity", wt.severity)
                        put("mistakePattern", wt.mistakePattern)
                        put("recommendation", wt.recommendation)
                    })
                }
            })
            put("studyPlan", JSONArray().apply {
                studyPlan.forEach { step ->
                    put(JSONObject().apply {
                        put("priority", step.priority)
                        put("title", step.title)
                        put("actionDetail", step.actionDetail)
                        put("estimatedMinutes", step.estimatedMinutes)
                    })
                }
            })
            put("questionExplanations", JSONArray().apply {
                questions.forEach { q ->
                    put(JSONObject().apply {
                        put("questionNumber", q.questionNumber)
                        put("questionText", q.questionSummary)
                        put("question", q.questionSummary)
                        put("questionSummary", q.questionSummary)
                        put("topic", q.topic)
                        put("difficulty", q.difficulty)
                        put("officialAnswer", q.officialAnswer)
                        put("markStatus", q.markStatus.name)
                        put("explanation", q.explanation)
                        if (q.diagramSpec.isNotBlank()) {
                            put("diagram", q.diagramSpec)
                        }
                    })
                }
            })
        }
        return root.toString()
    }

    fun encodeJsonToBase64Package(jsonString: String): String {
        val encoded = Base64.encodeToString(jsonString.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        return "$B64_START_MARKER\n$encoded\n$B64_END_MARKER"
    }

    /**
     * Decodes Base64 sentinel blocks, raw Base64 strings, Base64-wrapped JSON envelopes,
     * or raw/fenced JSON objects into a valid JSON string.
     */
    fun extractAndDecodeJsonPayload(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        // 1. Sentinel markers: EXAMPULSE_B64_BEGIN ... EXAMPULSE_B64_END
        val startIdx = trimmed.lastIndexOf(B64_START_MARKER)
        if (startIdx != -1) {
            val contentStart = startIdx + B64_START_MARKER.length
            val endIdx = trimmed.indexOf(B64_END_MARKER, contentStart)
            if (endIdx > contentStart) {
                val b64Candidate = trimmed.substring(contentStart, endIdx)
                decodeBase64ToJson(b64Candidate)?.let { return it }
            }
        }

        // 2. Fenced ```base64 ... ``` or ```json ... ```
        for (match in FENCE_REGEX.findAll(trimmed)) {
            val inner = match.groupValues[1].trim()
            if (!inner.startsWith("{")) {
                decodeBase64ToJson(inner)?.let { return it }
            } else {
                extractJsonObject(inner)?.let { jsonStr ->
                    unwrapBase64EnvelopeIfPresent(jsonStr)?.let { return it }
                }
            }
        }

        // 3. Direct Base64 string without markers (e.g., starts with "eyJ" -> "{")
        if (!trimmed.contains("{") && trimmed.length >= 24) {
            decodeBase64ToJson(trimmed)?.let { return it }
        }

        // 4. Raw JSON object (or Base64 envelope inside JSON)
        extractJsonObject(trimmed)?.let { jsonStr ->
            return unwrapBase64EnvelopeIfPresent(jsonStr)
        }

        return null
    }

    private fun unwrapBase64EnvelopeIfPresent(jsonStr: String): String? {
        return try {
            val obj = parseJsonLeniently(jsonStr)
            val enc = obj.optString("encoding").lowercase()
            val payload = obj.optString("payload").ifBlank { obj.optString("data") }
            if (enc == "base64" && payload.isNotBlank()) {
                decodeBase64ToJson(payload) ?: jsonStr
            } else {
                jsonStr
            }
        } catch (_: Exception) {
            jsonStr
        }
    }

    private fun decodeBase64ToJson(rawB64: String): String? {
        val cleaned = rawB64
            .replace("```base64", "", ignoreCase = true)
            .replace("```", "")
            .replace(WHITESPACE_REGEX, "")
            .trim()
        if (cleaned.isBlank() || cleaned.contains("PUT_BASE64_ENCODED_UTF8_JSON_HERE")) return null

        val decodedBytes = try {
            Base64.decode(cleaned, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            try {
                Base64.decode(cleaned, Base64.URL_SAFE or Base64.NO_WRAP)
            } catch (_: IllegalArgumentException) {
                return null
            }
        }

        val decodedStr = String(decodedBytes, StandardCharsets.UTF_8).trim()
        return extractJsonObject(decodedStr)
    }

    private fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            val candidate = trimmed.substring(firstBrace, lastBrace + 1)
            return candidate.replace(TRAILING_COMMA_REGEX, "$1")
        }
        return null
    }

    /**
     * Parses JSON while tolerating unescaped LaTeX backslashes (e.g. \frac, \sqrt, \theta)
     * that occasionally appear in raw non-Base64 AI outputs.
     */
    private fun parseJsonLeniently(jsonCandidate: String): JSONObject {
        return try {
            JSONObject(jsonCandidate)
        } catch (_: Exception) {
            // Escape stray LaTeX single backslashes that aren't valid JSON escape sequences
            val escapedLatex = jsonCandidate.replace(STRAY_BACKSLASH_REGEX, "\\\\\\\\")
            JSONObject(escapedLatex)
        }
    }

    fun getSavedAiEngine(context: Context): String {
        return context.getSharedPreferences(CHATGPT_PROMPT_PREFS, Context.MODE_PRIVATE)
            .getString("selected_ai_engine", "ChatGPT") ?: "ChatGPT"
    }

    fun saveAiEngine(context: Context, engine: String) {
        context.getSharedPreferences(CHATGPT_PROMPT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("selected_ai_engine", engine)
            .apply()
    }

    fun launchAiEngineWithPdfsAndPrompt(
        context: Context,
        engine: String,
        prompt: String,
        questionPaper: PdfDocumentPayload?,
        answerKey: PdfDocumentPayload?
    ): Boolean {
        return if (engine.equals("Gemini", ignoreCase = true)) {
            launchGeminiWithPdfsAndPrompt(context, prompt, questionPaper, answerKey)
        } else {
            launchChatGptWithPdfsAndPrompt(context, prompt, questionPaper, answerKey)
        }
    }

    suspend fun launchAiEngineWithPdfsAndPromptAsync(
        context: Context,
        engine: String,
        prompt: String,
        questionPaper: PdfDocumentPayload?,
        answerKey: PdfDocumentPayload?
    ): Boolean {
        val prepared = withContext(Dispatchers.IO) {
            preparePdfShareUris(context.applicationContext, questionPaper, answerKey)
        }
        return withContext(Dispatchers.Main) {
            if (engine.equals("Gemini", ignoreCase = true)) {
                launchGeminiWithPreparedPdfs(context, prompt, prepared)
            } else {
                launchChatGptWithPreparedPdfs(context, prompt, prepared)
            }
        }
    }

    private fun launchChatGptWithPreparedPdfs(
        context: Context,
        prompt: String,
        preparedFiles: List<Pair<String, Uri>>
    ): Boolean {
        copyPromptToClipboard(context, prompt)
        if (preparedFiles.isEmpty()) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openChatGptAppWithPrompt(context, prompt)
            return false
        }
        if (preparedFiles.size >= 2) {
            val sentMultiple = dispatchMultiplePdfsToChatGpt(context, preparedFiles)
            if (sentMultiple) {
                AutoPilotCoordinator.markSecondPdfDispatched()
                Toast.makeText(context, "Uploading both PDFs to ChatGPT…", Toast.LENGTH_SHORT).show()
                return true
            }
        }
        val chatGptShareProbe = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            setPackage(CHATGPT_PACKAGE_NAME)
        }
        if (chatGptShareProbe.resolveActivity(context.packageManager) == null) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openChatGptAppWithPrompt(context, prompt)
            return false
        }
        val firstFile = preparedFiles[0]
        val sentFirst = dispatchSinglePdfSendIntent(
            context = context,
            targetPackage = CHATGPT_PACKAGE_NAME,
            label = firstFile.first,
            pdfUri = firstFile.second,
            promptIfSingle = null
        )
        if (!sentFirst) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openChatGptAppWithPrompt(context, prompt)
            return false
        }
        if (preparedFiles.size >= 2) {
            val secondFile = preparedFiles[1]
            Toast.makeText(context, "Uploading PDF 1/2 & 2/2 to ChatGPT…", Toast.LENGTH_SHORT).show()
            mainHandler.postDelayed({
                dispatchSinglePdfSendIntent(
                    context = context,
                    targetPackage = CHATGPT_PACKAGE_NAME,
                    label = secondFile.first,
                    pdfUri = secondFile.second,
                    promptIfSingle = null
                )
                AutoPilotCoordinator.markSecondPdfDispatched()
            }, 2_200L)
        } else {
            AutoPilotCoordinator.markSecondPdfDispatched()
            Toast.makeText(context, "Uploading PDF to ChatGPT…", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun launchGeminiWithPreparedPdfs(
        context: Context,
        prompt: String,
        preparedFiles: List<Pair<String, Uri>>
    ): Boolean {
        copyPromptToClipboard(context, prompt)
        if (preparedFiles.isEmpty()) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openGeminiAppWithPrompt(context, prompt)
            return false
        }
        val targetPackage = resolvePdfShareTargetPackage(context)
        if (targetPackage == null) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openGeminiAppWithPrompt(context, prompt)
            return false
        }
        val firstFile = preparedFiles[0]
        val sentFirst = dispatchSinglePdfSendIntent(
            context = context,
            targetPackage = targetPackage,
            label = firstFile.first,
            pdfUri = firstFile.second,
            promptIfSingle = if (preparedFiles.size == 1) prompt else null
        )
        if (!sentFirst) {
            AutoPilotCoordinator.markSecondPdfDispatched()
            openGeminiAppWithPrompt(context, prompt)
            return false
        }
        if (preparedFiles.size >= 2) {
            val secondFile = preparedFiles[1]
            Toast.makeText(context, "Uploading PDF 1/2 & 2/2 to Gemini…", Toast.LENGTH_SHORT).show()
            mainHandler.postDelayed({
                dispatchSinglePdfSendIntent(
                    context = context,
                    targetPackage = targetPackage,
                    label = secondFile.first,
                    pdfUri = secondFile.second,
                    promptIfSingle = null
                )
                AutoPilotCoordinator.markSecondPdfDispatched()
            }, 1_450L)
        } else {
            AutoPilotCoordinator.markSecondPdfDispatched()
            Toast.makeText(context, "Opening Gemini with PDF & prompt…", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    suspend fun launchAiEngineWithAllStoredJsonReports(
        context: Context,
        examRepository: ExamRepository,
        engine: String,
        customQuestion: String? = null,
        focusedReportTitle: String? = null
    ): Boolean {
        return if (engine.equals("Gemini", ignoreCase = true)) {
            launchGeminiWithAllStoredJsonReports(context, examRepository, customQuestion, focusedReportTitle)
        } else {
            launchChatGptWithAllStoredJsonReports(context, examRepository, customQuestion, focusedReportTitle)
        }
    }

    suspend fun launchGeminiWithAllStoredJsonReports(
        context: Context,
        examRepository: ExamRepository,
        customQuestion: String? = null,
        focusedReportTitle: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val reports = examRepository.getAllReportsOnce()
        val preparedFiles = try {
            prepareAllSavedReportJsonUris(context, examRepository, preloadedReports = reports)
        } catch (e: Exception) {
            Log.e(TAG, "Failed creating shared JSON files for Gemini upload", e)
            emptyList()
        }

        val titlesSummary = if (reports.isNotEmpty()) {
            reports.joinToString(", ") { "\"${it.title}\"" }
        } else {
            "No prior tests saved yet"
        }

        val focusNote = if (!focusedReportTitle.isNullOrBlank()) {
            " Please pay special attention to \"$focusedReportTitle\"."
        } else {
            ""
        }

        val userQuestionPart = if (!customQuestion.isNullOrBlank()) {
            "\n\nStudent Question:\n$customQuestion"
        } else {
            "\n\nPlease analyze ALL ${reports.size} combined tests inside `exampulse_all_saved_reports_master.json` along with ALL my marked answers inside `exampulse_my_marked_answers.json` (Correct, Wrong/Incorrect, and Skipped questions with full details), and answer my questions based on this complete data."
        }

        val fileAttachPrompt = """
Attached are 2 combined JSON files from ExamPulse AI covering ALL ${reports.size} saved tests ($titlesSummary): (1) `exampulse_all_saved_reports_master.json` containing every saved test, complete questions (with full question statements, questionText, diagrams, official answers, and step-by-step explanations), weak topics, and study plans combined into one file, and (2) `exampulse_my_marked_answers.json` containing all my marked answers (Correct, Wrong/Incorrect, and Skipped questions with full question text and explanations) across every test.$focusNote$userQuestionPart
        """.trimIndent()

        suspend fun buildFullInlineReportsFallback(): String = withContext(Dispatchers.IO) {
            if (reports.isEmpty()) return@withContext fileAttachPrompt
            val sharedDir = File(context.cacheDir, "shared_json")
            val masterFile = File(sharedDir, "exampulse_all_saved_reports_master.json")
            val markedFile = File(sharedDir, "exampulse_my_marked_answers.json")
            val allReportsJsonInline = runCatching {
                if (masterFile.exists() && masterFile.length() > 0L) masterFile.readText()
                else examRepository.buildAllSavedReportsFullJson()
            }.getOrDefault("{}")
            val markedAnswersJsonInline = runCatching {
                if (markedFile.exists() && markedFile.length() > 0L) markedFile.readText()
                else examRepository.buildStudentMarkedAnswersJson()
            }.getOrDefault("{}")
            """
Here is all my saved exam reports JSON data and my marked answers JSON (Correct, Wrong/Incorrect, and Skipped questions) from ExamPulse AI ($titlesSummary).$focusNote

Saved Reports JSON:
```json
$allReportsJsonInline
```

Student Marked Answers JSON:
```json
$markedAnswersJsonInline
```$userQuestionPart
            """.trimIndent()
        }

        withContext(Dispatchers.Main) {
            if (preparedFiles.isEmpty()) {
                copyPromptToClipboard(context, fileAttachPrompt)
                AutoPilotCoordinator.startAskAiAutoPilotSession(
                    context = context,
                    userQuestion = customQuestion ?: "Ask Gemini All Reports Analysis",
                    fullPromptWithReportsJson = fileAttachPrompt,
                    attachedReportId = null,
                    expectedFileNames = emptyList()
                )
                openGeminiAppWithPrompt(context, fileAttachPrompt)
                return@withContext true
            }

            if (preparedFiles.size >= 2) {
                val multiTarget = resolveGeminiJsonShareTarget(context, isMultiple = true)
                if (multiTarget != null) {
                    copyPromptToClipboard(context, fileAttachPrompt)
                    AutoPilotCoordinator.startAskAiAutoPilotSession(
                        context = context,
                        userQuestion = customQuestion ?: "Ask Gemini All Reports Analysis",
                        fullPromptWithReportsJson = fileAttachPrompt,
                        attachedReportId = null,
                        expectedFileNames = preparedFiles.map { it.first }
                    )
                    val sentMultiple = dispatchMultipleJsonFilesToGemini(
                        context = context,
                        files = preparedFiles,
                        prompt = fileAttachPrompt,
                        targetPackage = multiTarget.first,
                        mimeType = multiTarget.second
                    )
                    if (sentMultiple) {
                        Toast.makeText(
                            context,
                            "Uploading 2 combined JSON files (All Tests + My Answers) to Gemini…",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@withContext true
                    }
                }
            }

            val singleTarget = resolveGeminiJsonShareTarget(context, isMultiple = false)
            if (singleTarget != null) {
                val targetPackage = singleTarget.first
                val mimeType = singleTarget.second
                val a11yEnabled = AutoPilotCoordinator.isAccessibilityServiceEnabled(context)
                copyPromptToClipboard(context, fileAttachPrompt)
                AutoPilotCoordinator.startAskAiAutoPilotSession(
                    context = context,
                    userQuestion = customQuestion ?: "Ask Gemini All Reports Analysis",
                    fullPromptWithReportsJson = fileAttachPrompt,
                    attachedReportId = null,
                    expectedFileNames = preparedFiles.map { it.first },
                    waitForSequentialDispatches = preparedFiles.size > 1
                )

                val firstFile = preparedFiles.first()
                val firstSent = dispatchSingleJsonFileToGemini(
                    context = context,
                    fileName = firstFile.first,
                    uri = firstFile.second,
                    targetPackage = targetPackage,
                    mimeType = mimeType,
                    promptIfLast = if (preparedFiles.size == 1 && !a11yEnabled) fileAttachPrompt else null
                )

                if (firstSent) {
                    Toast.makeText(
                        context,
                        "Uploading 2 combined JSON files (All Tests + My Answers) to Gemini…",
                        Toast.LENGTH_SHORT
                    ).show()
                    if (preparedFiles.size == 1) {
                        AutoPilotCoordinator.markSecondPdfDispatched()
                    } else {
                        preparedFiles.drop(1).forEachIndexed { idx, (fileName, uri) ->
                            val delayMs = (idx + 1) * 1_500L
                            val isLast = idx == preparedFiles.size - 2
                            mainHandler.postDelayed({
                                dispatchSingleJsonFileToGemini(
                                    context = context,
                                    fileName = fileName,
                                    uri = uri,
                                    targetPackage = targetPackage,
                                    mimeType = mimeType,
                                    promptIfLast = if (isLast && !a11yEnabled) fileAttachPrompt else null
                                )
                                if (isLast) {
                                    AutoPilotCoordinator.markSecondPdfDispatched()
                                }
                            }, delayMs)
                        }
                    }
                    return@withContext true
                }
            }

            // Fallback: Gemini share receiver on this device doesn't accept .json URIs,
            // so build inline JSON lazily and auto-paste into Gemini!
            val fullInlinePrompt = buildFullInlineReportsFallback()
            copyPromptToClipboard(context, fullInlinePrompt)
            AutoPilotCoordinator.startAskAiAutoPilotSession(
                context = context,
                userQuestion = customQuestion ?: "Ask Gemini All Reports Analysis",
                fullPromptWithReportsJson = fullInlinePrompt,
                attachedReportId = null,
                expectedFileNames = emptyList()
            )
            openGeminiAppWithPrompt(context, fullInlinePrompt)
            true
        }
    }

    private fun resolveGeminiJsonShareTarget(
        context: Context,
        isMultiple: Boolean
    ): Pair<String, String>? {
        val action = if (isMultiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND
        val geminiMimeCandidates = listOf(
            "application/json",
            "text/json",
            "application/octet-stream",
            "text/plain"
        )
        for (mime in geminiMimeCandidates) {
            val probe = Intent(action).apply {
                type = mime
                setPackage(GEMINI_PACKAGE_NAME)
            }
            if (probe.resolveActivity(context.packageManager) != null) {
                return GEMINI_PACKAGE_NAME to mime
            }
        }
        val googleJsonCandidates = listOf("application/json", "text/json")
        for (mime in googleJsonCandidates) {
            val probe = Intent(action).apply {
                type = mime
                setPackage(GOOGLE_SEARCH_PACKAGE_NAME)
            }
            if (probe.resolveActivity(context.packageManager) != null) {
                return GOOGLE_SEARCH_PACKAGE_NAME to mime
            }
        }
        return null
    }

    private fun dispatchSingleJsonFileToGemini(
        context: Context,
        fileName: String,
        uri: Uri,
        targetPackage: String,
        mimeType: String,
        promptIfLast: String?
    ): Boolean {
        return try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!promptIfLast.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TEXT, promptIfLast)
                }
                clipData = ClipData.newUri(context.contentResolver, fileName, uri)
                setPackage(targetPackage)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.grantUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(sendIntent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "ACTION_SEND JSON to Gemini failed for $fileName (pkg=$targetPackage mime=$mimeType)", e)
            false
        }
    }

    private fun dispatchMultipleJsonFilesToGemini(
        context: Context,
        files: List<Pair<String, Uri>>,
        prompt: String,
        targetPackage: String,
        mimeType: String
    ): Boolean {
        val uris = ArrayList(files.map { it.second })
        if (uris.size < 2) return false

        val a11yEnabled = AutoPilotCoordinator.isAccessibilityServiceEnabled(context)
        return try {
            val clip = ClipData.newUri(context.contentResolver, files[0].first, uris[0]).apply {
                for (i in 1 until uris.size) {
                    addItem(ClipData.Item(uris[i]))
                }
            }
            val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                if (!a11yEnabled) {
                    putExtra(Intent.EXTRA_TEXT, prompt)
                }
                clipData = clip
                setPackage(targetPackage)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            uris.forEach { uri ->
                context.grantUriPermission(
                    targetPackage,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            context.startActivity(multiIntent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "ACTION_SEND_MULTIPLE JSON to Gemini failed (pkg=$targetPackage mime=$mimeType)", e)
            false
        }
    }

    private fun openGeminiAppWithPrompt(context: Context, prompt: String) {
        copyPromptToClipboard(context, prompt)
        val geminiLaunch = context.packageManager.getLaunchIntentForPackage(GEMINI_PACKAGE_NAME)
        if (geminiLaunch != null) {
            Toast.makeText(context, "Opening Gemini with saved reports…", Toast.LENGTH_SHORT).show()
            geminiLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(geminiLaunch)
            return
        }
        try {
            Toast.makeText(context, "Opening Gemini…", Toast.LENGTH_SHORT).show()
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(GEMINI_WEB_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Could not open Gemini app or web", e)
            val googleLaunch = context.packageManager.getLaunchIntentForPackage(GOOGLE_SEARCH_PACKAGE_NAME)
            if (googleLaunch != null) {
                googleLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(googleLaunch)
            } else {
                sharePrompt(context, prompt)
            }
        }
    }
}
