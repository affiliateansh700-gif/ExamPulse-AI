package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.automation.AutoPilotCoordinator
import com.example.automation.B64_END_MARKER
import com.example.automation.B64_START_MARKER
import com.example.automation.CHATGPT_PACKAGE_NAME
import com.example.automation.GEMINI_PACKAGE_NAME
import com.example.automation.GeminiAutomationBridge
import com.example.automation.SafFolderWatcher
import com.example.automation.TARGET_JSON_FILE_NAME
import com.example.ai.AiOrchestrator
import java.io.File
import com.example.data.local.AppDatabase
import com.example.data.local.MarkStatus
import com.example.data.repository.ExamRepository
import com.example.data.review.ChapterCatalog
import com.example.data.review.ChapterReviewJsonParser
import com.example.queue.AnalysisQueueManager
import com.example.ui.components.DiagramPrimitive
import com.example.ui.components.DiagramSpecParser
import com.example.ui.components.DiagnosticSummaryParser
import com.example.ui.components.MathTextFormatter
import com.example.ui.components.ParsedDiagram
import com.example.ui.viewmodel.AnalyzeUiState
import com.example.ui.viewmodel.AnalyzeViewModel
import com.example.ui.viewmodel.MarkingPairMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.graphics.Color
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.reminder.ACTION_SUNDAY_REMINDER
import com.example.reminder.NOTIFICATION_ID_SUNDAY
import com.example.reminder.SundayReminderReceiver
import com.example.ui.components.OverallScoreTrendData
import com.example.ui.viewmodel.ReportsViewModel
import com.example.ui.viewmodel.ReviewFilter
import com.example.ui.viewmodel.ReviewViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.robolectric.Robolectric
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @org.junit.Before
    fun clearRobolectricFileProviderCache() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            val cache = field.get(null) as? MutableMap<*, *>
            if (cache != null) {
                synchronized(cache) { cache.clear() }
            }
        }
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ExamPulse AI", appName)
    }

    @Test
    fun `gemini automation bridge generates structured Base64 and LaTeX prompt`() {
        val marks = mapOf(
            1 to MarkStatus.CORRECT,
            2 to MarkStatus.WRONG,
            3 to MarkStatus.UNMARKED
        )
        val prompt = GeminiAutomationBridge.generatePreWrittenPrompt(
            testTitle = "Chemistry Mock 1",
            subject = "Chemistry",
            totalQuestions = 3,
            marks = marks,
            questionPaperName = "chem_qp.pdf",
            answerKeyName = "chem_ak.pdf"
        )

        assertTrue(prompt.contains("Chemistry Mock 1"))
        assertTrue(prompt.contains("chem_qp.pdf"))
        assertTrue(prompt.contains("chem_ak.pdf"))
        assertTrue(prompt.contains("Q1: CORRECT"))
        assertTrue(prompt.contains("Q2: WRONG"))
        assertTrue(prompt.contains("Q3: UNMARKED"))
        assertTrue(prompt.contains(B64_START_MARKER))
        assertTrue(prompt.contains(B64_END_MARKER))
        assertTrue(prompt.contains("Base64"))
        assertTrue(prompt.contains("LaTeX"))
    }

    @Test
    fun `gemini automation bridge decodes Base64 package with LaTeX and stores in Room`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = ExamRepository(context, inMemoryDb.examPulseDao())

        val innerJson = """
        {
          "title": "Calculus & Physics Mock",
          "subject": "Mathematics & Physics",
          "summaryInsight": "Good grasp of kinematics (${'$'}v = u + at${'$'}), need work on integration (${'$'}\\int_0^1 x^2 dx = \\frac{1}{3}${'$'}).",
          "weakTopics": [
            {
              "topic": "Definite Integrals",
              "severity": "CRITICAL",
              "mistakePattern": "Missed limits substitution in ${'$'}\\int_a^b f(x)dx${'$'}",
              "recommendation": "Practice 10 problems using ${'$'}\\sqrt{x^2 + a^2}${'$'} substitutions."
            }
          ],
          "studyPlan": [
            {
              "priority": 1,
              "title": "Master Quadratic & Integral Identities",
              "actionDetail": "Revise ${'$'}x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}${'$'} and trigonometric identities.",
              "estimatedMinutes": 35
            }
          ],
          "questionExplanations": [
            {
              "questionNumber": 1,
              "topic": "Kinematics",
              "difficulty": "Easy",
              "officialAnswer": "B",
              "markStatus": "CORRECT",
              "explanation": "Use ${'$'}s = ut + \\frac{1}{2}at^2${'$'}."
            },
            {
              "questionNumber": 2,
              "topic": "Definite Integrals",
              "difficulty": "Hard",
              "officialAnswer": "A",
              "markStatus": "WRONG",
              "explanation": "Evaluate ${'$'}\\int_0^1 x^2 dx = \\frac{1}{3}${'$'}."
            }
          ]
        }
        """.trimIndent()

        val base64Wrapped = "Here is your structured report:\n" +
            GeminiAutomationBridge.encodeJsonToBase64Package(innerJson)

        assertTrue(GeminiAutomationBridge.containsCompleteStructuredPayload(base64Wrapped))

        val result = GeminiAutomationBridge.parseAndStoreGeminiOutput(
            rawOutput = base64Wrapped,
            examRepository = repository,
            fallbackTitle = "Fallback"
        )

        assertTrue(result.isSuccess)
        val reportId = result.getOrThrow()
        assertTrue(reportId > 0)

        val savedReport = repository.getReportOnce(reportId)
        assertNotNull(savedReport)
        savedReport?.let { report ->
            assertEquals("Calculus & Physics Mock", report.title)
            assertEquals(2, report.totalQuestions)
            assertEquals(1, report.correctCount)
            assertEquals(1, report.wrongCount)
            assertEquals(50.0, report.accuracyPercent, 0.01)

            // Export back to structured JSON and confirm roundtrip integrity
            val weakTopics = repository.decodeWeakTopics(report.weakTopicsJson)
            val studyPlan = repository.decodeStudyPlan(report.studyPlanJson)
            val qs = repository.getQuestionsOnce(reportId)
            val exported = GeminiAutomationBridge.exportReportToStructuredJson(report, weakTopics, studyPlan, qs)
            assertTrue(exported.contains("Calculus & Physics Mock"))
            assertTrue(exported.contains("Definite Integrals"))
        }

        // Cycle Q2 from WRONG -> UNMARKED (Skipped) and verify recalculation
        repository.cycleQuestionStatusAndRecalculate(reportId, 2)
        val updatedReport = repository.getReportOnce(reportId)
        assertEquals(1, updatedReport?.correctCount)
        assertEquals(0, updatedReport?.wrongCount)
        assertEquals(1, updatedReport?.skippedCount)

        inMemoryDb.close()
    }

    @Test
    fun `math text formatter converts LaTeX expressions into readable math symbols`() {
        val raw = "Solve \$\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}\$ for \$\\alpha \\le \\beta\$ and \$H_2O\$."
        val readable = MathTextFormatter.formatToPlainReadable(raw)

        assertTrue(readable.contains("±"))
        assertTrue(readable.contains("√("))
        assertTrue(readable.contains("α"))
        assertTrue(readable.contains("β"))
        assertTrue(readable.contains("≤"))
        assertTrue(readable.contains("²"))
        assertTrue(readable.contains("₂"))
    }

    @Test
    fun `all saved reports convert to full JSON and Ask AI prompt includes JSON and exact user question`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = ExamRepository(context, inMemoryDb.examPulseDao())

        val json1 = """
        {
          "title": "Physics Optics Test",
          "subject": "Physics",
          "questionExplanations": [
            { "questionNumber": 1, "topic": "Refraction", "difficulty": "Medium", "officialAnswer": "C", "markStatus": "WRONG", "explanation": "Use Snell's law." }
          ]
        }
        """.trimIndent()

        val json2 = """
        {
          "title": "Organic Chemistry Test",
          "subject": "Chemistry",
          "questionExplanations": [
            { "questionNumber": 1, "topic": "Aldehydes", "difficulty": "Hard", "officialAnswer": "A", "markStatus": "CORRECT", "explanation": "Nucleophilic addition." }
          ]
        }
        """.trimIndent()

        val id1 = GeminiAutomationBridge.parseAndStoreGeminiOutput(json1, repository).getOrThrow()
        GeminiAutomationBridge.parseAndStoreGeminiOutput(json2, repository).getOrThrow()

        val allReportsJson = repository.buildAllSavedReportsFullJson(focusedReportId = id1)
        assertTrue(allReportsJson.contains("\"totalSavedReports\":2") || allReportsJson.contains("\"totalSavedReports\": 2"))
        assertTrue(allReportsJson.contains("Physics Optics Test"))
        assertTrue(allReportsJson.contains("Organic Chemistry Test"))
        assertTrue(allReportsJson.contains("Use Snell's law."))
        assertTrue(allReportsJson.contains("Nucleophilic addition."))

        val exactQuestion = "Why did I lose marks in Refraction across my saved tests?"
        val prompt = GeminiAutomationBridge.buildAskAiPromptWithAllReportsJson(
            allReportsJson = allReportsJson,
            exactUserQuestion = exactQuestion,
            focusedReportTitle = "Physics Optics Test"
        )

        assertTrue(prompt.contains("This is my saved test reports data in JSON format"))
        assertTrue(prompt.contains("Physics Optics Test"))
        assertTrue(prompt.contains("Organic Chemistry Test"))
        assertTrue(prompt.contains("Question: $exactQuestion"))

        // Verify cleanCapturedGeminiChatReply extracts full formatted output without prompt echo or UI chrome
        val simulatedGeminiWindow = """
            Gemini
            $prompt
            ## Refraction Mistake Breakdown
            You missed **Question 1** in *Physics Optics Test*.
            - Formula: ${'$'}n_1 \sin\theta_1 = n_2 \sin\theta_2${'$'}
            1. Always measure angles from the **normal**.
            Good response
            Bad response
            Copy
            Gemini can make mistakes, so double-check it.
        """.trimIndent()

        val cleanedReply = GeminiAutomationBridge.cleanCapturedGeminiChatReply(
            rawWindowText = simulatedGeminiWindow,
            sentPrompt = prompt,
            exactUserQuestion = exactQuestion
        )

        assertTrue(cleanedReply.startsWith("## Refraction Mistake Breakdown"))
        assertTrue(cleanedReply.contains("Formula:"))
        assertTrue(cleanedReply.contains("1. Always measure angles"))
        assertTrue(!cleanedReply.contains("This is my saved test reports data"))
        assertTrue(!cleanedReply.contains("Good response"))
        assertTrue(!cleanedReply.contains("Gemini can make mistakes"))

        inMemoryDb.close()
    }

    @Test
    fun `study markdown parser splits headings, lists, code, math blocks, and tables`() {
        val sample = """
            # Study Plan
            Here is your **priority** breakdown:
            - Revise *Electrostatics*
            1. Solve 10 problems
            > Focus on conceptual derivations first.
            ${'$'}${'$'}F = \frac{1}{4\pi\varepsilon_0} \frac{q_1 q_2}{r^2}${'$'}${'$'}
            ```kotlin
            val score = 85
            ```
            | Topic | Accuracy |
            | --- | --- |
            | Optics | 45% |
        """.trimIndent()

        val blocks = com.example.ui.components.StudyMarkdownParser.parse(sample)
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.Heading })
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.BulletItem })
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.NumberedItem })
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.BlockQuote })
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.MathBlock })
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.CodeBlock })
        assertTrue(blocks.any { it is com.example.ui.components.StudyMarkdownBlock.TableBlock })
    }

    @Test
    fun `saf folder watcher matches target json filename including duplicate suffixes`() {
        assertEquals("exampulse_analysis_report", SafFolderWatcher.normalizeBaseStem("exampulse_analysis_report.json"))
        assertEquals("exampulse_analysis_report", SafFolderWatcher.normalizeBaseStem("exampulse_analysis_report (1).json"))
        assertEquals("exampulse_analysis_report", SafFolderWatcher.normalizeBaseStem("exampulse_analysis_report(2).json"))
        assertEquals("exampulse_analysis_report", SafFolderWatcher.normalizeBaseStem("exampulse_analysis_report-1.json"))
        assertEquals("exampulse_analysis_report", SafFolderWatcher.normalizeBaseStem("exampulse_analysis_report_3.json"))
        assertEquals("exampulse_analysis_report", SafFolderWatcher.normalizeBaseStem("exampulse_analysis_report copy (1).json"))

        assertTrue(SafFolderWatcher.matchesTargetAnalysisFilename("exampulse_analysis_report.json"))
        assertTrue(SafFolderWatcher.matchesTargetAnalysisFilename("exampulse_analysis_report (1).json"))
        assertTrue(SafFolderWatcher.matchesTargetAnalysisFilename("exampulse_analysis_report (12).txt"))
        assertTrue(!SafFolderWatcher.matchesTargetAnalysisFilename("exampulse_analysis_report.pdf"))
        assertTrue(!SafFolderWatcher.matchesTargetAnalysisFilename("other_notes (1).json"))
    }

    @Test
    fun `gemini prompt requests downloadable exampulse_analysis_report json and raw json decodes into Room`() = runBlocking {
        val prompt = GeminiAutomationBridge.generatePreWrittenPrompt(
            testTitle = "Full Mock 7",
            subject = "Physics",
            totalQuestions = 2,
            marks = mapOf(1 to MarkStatus.CORRECT, 2 to MarkStatus.WRONG),
            questionPaperName = "mock7_qp.pdf",
            answerKeyName = "mock7_ak.pdf"
        )
        assertTrue(prompt.contains(TARGET_JSON_FILE_NAME))
        assertTrue(prompt.contains("downloadable JSON file"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = ExamRepository(context, inMemoryDb.examPulseDao())

        val downloadedRawJson = """
        {
          "title": "Full Mock 7",
          "subject": "Physics",
          "summaryInsight": "Review rotational motion inertia formulas.",
          "weakTopics": [
            {
              "topic": "Rotational Motion",
              "severity": "HIGH",
              "mistakePattern": "Confused parallel and perpendicular axis theorems",
              "recommendation": "Solve 15 moment of inertia problems"
            }
          ],
          "studyPlan": [
            {
              "priority": 1,
              "title": "Moment of Inertia Drill",
              "actionDetail": "Derive I for disc, ring, and sphere",
              "estimatedMinutes": 25
            }
          ],
          "questionExplanations": [
            {
              "questionNumber": 1,
              "topic": "Kinematics",
              "difficulty": "Easy",
              "officialAnswer": "B",
              "markStatus": "CORRECT",
              "explanation": "Apply ${'$'}v^2 = u^2 + 2as${'$'}."
            },
            {
              "questionNumber": 2,
              "topic": "Rotational Motion",
              "difficulty": "Hard",
              "officialAnswer": "D",
              "markStatus": "WRONG",
              "explanation": "Use ${'$'}I = I_{cm} + Md^2${'$'}."
            }
          ]
        }
        """.trimIndent()

        assertTrue(GeminiAutomationBridge.containsCompleteStructuredPayload(downloadedRawJson))
        val savedId = GeminiAutomationBridge.parseAndStoreGeminiOutput(
            rawOutput = downloadedRawJson,
            examRepository = repository,
            fallbackTitle = "Fallback"
        ).getOrThrow()

        val report = repository.getReportOnce(savedId)
        assertNotNull(report)
        assertEquals("Full Mock 7", report?.title)
        assertEquals(2, report?.totalQuestions)
        assertEquals(1, report?.wrongCount)
        inMemoryDb.close()
    }

    @Test
    fun `chatgpt editable prompt persists, resets, resolves PDF names, and requests downloadable json without marking fields`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val defaultTemplate = GeminiAutomationBridge.defaultChatGptPromptTemplate()
        assertTrue(defaultTemplate.contains("DOWNLOADABLE", ignoreCase = true))
        assertTrue(defaultTemplate.contains(".json"))
        assertTrue(defaultTemplate.contains(TARGET_JSON_FILE_NAME))
        assertTrue(defaultTemplate.contains("{question_paper}"))
        assertTrue(defaultTemplate.contains("{answer_key}"))
        assertTrue(defaultTemplate.contains("\"topic\""))
        assertTrue(defaultTemplate.contains("\"diagram\""))
        // Prompt schema must NOT contain student answer marking keys
        assertFalse(defaultTemplate.contains("\"markStatus\""))
        assertFalse(defaultTemplate.contains("\"correctCount\""))
        assertFalse(defaultTemplate.contains("\"wrongCount\""))
        assertFalse(defaultTemplate.contains("\"skippedCount\""))

        val customPrompt = "Custom prompt for {question_paper} and {answer_key}. Output downloadable $TARGET_JSON_FILE_NAME."
        GeminiAutomationBridge.saveChatGptPromptTemplate(context, customPrompt)
        assertEquals(customPrompt, GeminiAutomationBridge.getSavedChatGptPromptTemplate(context))

        val resolved = GeminiAutomationBridge.resolveChatGptPrompt(
            template = GeminiAutomationBridge.getSavedChatGptPromptTemplate(context),
            questionPaperName = "neet_qp.pdf",
            answerKeyName = "neet_key.pdf"
        )
        assertTrue(resolved.contains("neet_qp.pdf"))
        assertTrue(resolved.contains("neet_key.pdf"))

        val reset = GeminiAutomationBridge.resetChatGptPromptTemplate(context)
        assertEquals(defaultTemplate, reset)
        assertEquals(defaultTemplate, GeminiAutomationBridge.getSavedChatGptPromptTemplate(context))
    }

    @Test
    fun `chatgpt autopilot session targets chatgpt package instead of gemini`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AutoPilotCoordinator.startChatGptAutoPilotSession(
            context = context,
            testTitle = "JEE Mock 3",
            prompt = "Analyze PDFs and output downloadable $TARGET_JSON_FILE_NAME",
            expectedPdfNames = listOf("jee_qp.pdf", "jee_ak.pdf")
        )

        val status = AutoPilotCoordinator.status.value
        assertTrue(status.targetPackages.contains(CHATGPT_PACKAGE_NAME))
        assertTrue(!status.targetPackages.contains(GEMINI_PACKAGE_NAME))
        assertEquals(2, status.expectedPdfNames.size)
        assertTrue(!status.secondPdfDispatched)

        AutoPilotCoordinator.markSecondPdfDispatched()
        assertTrue(AutoPilotCoordinator.status.value.secondPdfDispatched)
        AutoPilotCoordinator.resetSession()
    }

    @Test
    fun `post json marking computes correct incorrect skipped and per-topic performance with diagram persistence`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = ExamRepository(context, inMemoryDb.examPulseDao())

        val chatGptJson = """
        {
          "title": "JEE Physics Test 1",
          "subject": "Physics",
          "summaryInsight": "Strong mechanics & optics coverage.",
          "questions": [
            {
              "questionNumber": 1,
              "topic": "Ray Optics",
              "difficulty": "Medium",
              "questionText": "Find focal length for R = 20 cm.",
              "officialAnswer": "10 cm",
              "explanation": "Use ${'$'}f = R/2 = 10${'$'} cm.",
              "diagram": "TYPE: OPTICS\nLINE: 10,50 -> 90,50 | Principal Axis\nCURVE: 50,15 -> 40,50 -> 50,85 | Concave Mirror"
            },
            {
              "questionNumber": 2,
              "topic": "Ray Optics",
              "difficulty": "Hard",
              "questionText": "Critical angle for n=2.",
              "officialAnswer": "30 deg",
              "explanation": "${'$'}\\sin C = 1/n = 0.5 \\implies C = 30^\\circ${'$'}.",
              "diagram": ""
            },
            {
              "questionNumber": 3,
              "topic": "Electrostatics",
              "difficulty": "Easy",
              "questionText": "Unit of electric flux.",
              "officialAnswer": "N m^2 / C",
              "explanation": "Flux ${'$'}\\Phi = E \\cdot A${'$'}.",
              "diagram": ""
            }
          ]
        }
        """.trimIndent()

        val preview = GeminiAutomationBridge.parseJsonPreview(chatGptJson).getOrThrow()
        assertEquals(3, preview.questions.size)
        assertTrue(preview.questions[0].diagramSpec.contains("TYPE: OPTICS"))

        // Q1 = Correct, Q2 = Incorrect, Q3 = unmarked -> auto Skipped
        val reportId = GeminiAutomationBridge.saveMarkedPreviewToRepository(
            preview = preview,
            correctQuestions = setOf(1),
            incorrectQuestions = setOf(2),
            examRepository = repository
        ).getOrThrow()

        val savedReport = repository.getReportOnce(reportId)
        assertNotNull(savedReport)
        savedReport?.let { report ->
            assertEquals(3, report.totalQuestions)
            assertEquals(1, report.correctCount)
            assertEquals(1, report.wrongCount)
            assertEquals(1, report.skippedCount)

            val topics = repository.decodeWeakTopics(report.weakTopicsJson)
            val opticsTopic = topics.find { it.topic == "Ray Optics" }
            val electroTopic = topics.find { it.topic == "Electrostatics" }
            assertNotNull(opticsTopic)
            assertNotNull(electroTopic)
            assertEquals(2, opticsTopic?.totalQuestions)
            assertEquals(1, opticsTopic?.correctCount)
            assertEquals(1, opticsTopic?.wrongCount)
            assertEquals(50, opticsTopic?.accuracyPercent)
            assertEquals(1, electroTopic?.skippedCount)
            assertEquals(0, electroTopic?.accuracyPercent)
        }

        val savedQuestions = repository.getQuestionsOnce(reportId)
        assertEquals(3, savedQuestions.size)
        assertTrue(savedQuestions[0].diagramSpec.contains("TYPE: OPTICS"))
        assertEquals(MarkStatus.CORRECT, savedQuestions[0].markStatus)
        assertEquals(MarkStatus.WRONG, savedQuestions[1].markStatus)
        assertEquals(MarkStatus.UNMARKED, savedQuestions[2].markStatus)

        inMemoryDb.close()
    }

    @Test
    fun `marking question in any category removes it from other two and any 2 auto-assigns rest to 3rd`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = inMemoryDb.examPulseDao()
        val repository = ExamRepository(context, dao)
        val orchestrator = AiOrchestrator()
        val queueManager = AnalysisQueueManager(context, dao, repository, orchestrator)
        val vm = AnalyzeViewModel(repository, orchestrator, queueManager)

        val preview = GeminiAutomationBridge.ParsedJsonTestPreview(
            title = "Mock 6Q",
            subject = "Math",
            summaryInsight = "Overview",
            studyPlan = emptyList(),
            questions = (1..6).map { q ->
                GeminiAutomationBridge.ParsedQuestionPreview(
                    questionNumber = q,
                    questionSummary = "Q$q",
                    topic = "Algebra",
                    difficulty = "Medium",
                    officialAnswer = "A",
                    explanation = "Exp $q"
                )
            }
        )

        // 1. 3-way mutual exclusion across Correct, Incorrect, and Skipped
        vm.toggleIncorrectQuestion(2)
        assertTrue(vm.uiState.value.markedIncorrectQuestions.contains(2))

        vm.toggleCorrectQuestion(2)
        assertTrue(vm.uiState.value.markedCorrectQuestions.contains(2))
        assertFalse(vm.uiState.value.markedIncorrectQuestions.contains(2))
        assertFalse(vm.uiState.value.markedSkippedQuestions.contains(2))

        vm.toggleSkippedQuestion(2)
        assertTrue(vm.uiState.value.markedSkippedQuestions.contains(2))
        assertFalse(vm.uiState.value.markedCorrectQuestions.contains(2))
        assertFalse(vm.uiState.value.markedIncorrectQuestions.contains(2))

        // Unmark Q2 from Skipped -> now completely unmarked
        vm.toggleSkippedQuestion(2)
        assertFalse(vm.uiState.value.markedSkippedQuestions.contains(2))

        // 2. Any 2 chosen -> rest automatically goes to the 3rd
        // Correct + Skipped marked -> remaining go to Incorrect
        val csState = AnalyzeUiState(
            parsedPreview = preview,
            markedCorrectQuestions = setOf(1, 2, 3),
            markedSkippedQuestions = setOf(6)
        )
        assertEquals(MarkStatus.WRONG, csState.autoAssignTarget)
        assertEquals(3, csState.effectiveCorrectCount)
        assertEquals(2, csState.effectiveIncorrectCount)
        assertEquals(1, csState.effectiveSkippedCount)

        // Incorrect + Skipped marked -> remaining go to Correct
        val isState = AnalyzeUiState(
            parsedPreview = preview,
            markedIncorrectQuestions = setOf(4),
            markedSkippedQuestions = setOf(5, 6)
        )
        assertEquals(MarkStatus.CORRECT, isState.autoAssignTarget)
        assertEquals(3, isState.effectiveCorrectCount)
        assertEquals(1, isState.effectiveIncorrectCount)
        assertEquals(2, isState.effectiveSkippedCount)

        // Explicit 2-category mode clears the 3rd category cleanly
        vm.toggleCorrectQuestion(1)
        vm.toggleSkippedQuestion(6)
        vm.setMarkingPairMode(MarkingPairMode.INCORRECT_AND_SKIPPED)
        assertTrue(vm.uiState.value.markedCorrectQuestions.isEmpty())
        assertTrue(vm.uiState.value.markedSkippedQuestions.contains(6))
        assertEquals(MarkStatus.CORRECT, vm.uiState.value.autoAssignTarget)

        inMemoryDb.close()
    }

    @Test
    fun `diagram spec parser handles vector dsl, svg, flowcharts, and ascii schematics`() {
        val vectorDiagram = DiagramSpecParser.parse(
            """
            TYPE: GEOMETRY
            TRIANGLE: 20,80, 80,80, 20,20 | ABC
            TEXT: 50,86 | base = 4
            """.trimIndent()
        )
        assertTrue(vectorDiagram is ParsedDiagram.VectorCanvas)
        val vc = vectorDiagram as ParsedDiagram.VectorCanvas
        assertEquals("GEOMETRY", vc.title)
        assertTrue(vc.primitives.any { it is DiagramPrimitive.Triangle })
        assertTrue(vc.primitives.any { it is DiagramPrimitive.Label })

        val svgDiagram = DiagramSpecParser.parse(
            """<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="25" /></svg>"""
        )
        assertTrue(svgDiagram is ParsedDiagram.VectorCanvas)

        val flowchartDiagram = DiagramSpecParser.parse("[Reactant] -> [Intermediate] -> [Product]")
        assertTrue(flowchartDiagram is ParsedDiagram.Flowchart)
        assertEquals(3, (flowchartDiagram as ParsedDiagram.Flowchart).chains.first().size)

        val asciiDiagram = DiagramSpecParser.parse("  +---R1---+  \n  |        |  \n  +---V----+  ")
        assertTrue(asciiDiagram is ParsedDiagram.AsciiSchematic)
    }

    @Test
    fun `prepareAllSavedReportJsonUris exports strictly 2 combined FileProvider URIs for all tests and all marked answers`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repository = ExamRepository(context, inMemoryDb.examPulseDao())

        val report1 = """
        {
          "title": "Physics Optics Mock",
          "subject": "Physics",
          "questionExplanations": [
            { "questionNumber": 1, "topic": "Optics", "difficulty": "Medium", "officialAnswer": "A", "markStatus": "WRONG", "explanation": "Mirror formula." }
          ]
        }
        """.trimIndent()
        val report2 = """
        {
          "title": "Chemistry Equilibrium Mock",
          "subject": "Chemistry",
          "questionExplanations": [
            { "questionNumber": 1, "topic": "Ionic Equilibrium", "difficulty": "Hard", "officialAnswer": "C", "markStatus": "CORRECT", "explanation": "Buffer pH." }
          ]
        }
        """.trimIndent()
        val report3 = """
        {
          "title": "Maths Calculus Mock",
          "subject": "Mathematics",
          "questionExplanations": [
            { "questionNumber": 1, "topic": "Integrals", "difficulty": "Easy", "officialAnswer": "B", "markStatus": "UNMARKED", "explanation": "Power rule." }
          ]
        }
        """.trimIndent()

        GeminiAutomationBridge.parseAndStoreGeminiOutput(report1, repository).getOrThrow()
        GeminiAutomationBridge.parseAndStoreGeminiOutput(report2, repository).getOrThrow()
        GeminiAutomationBridge.parseAndStoreGeminiOutput(report3, repository).getOrThrow()

        val uris = GeminiAutomationBridge.prepareAllSavedReportJsonUris(context, repository)
        // Strictly 2 files total: (1) all tests combined, (2) all marked answers combined
        assertEquals(2, uris.size)

        val masterEntry = uris.find { it.first == "exampulse_all_saved_reports_master.json" }
        val markedEntry = uris.find { it.first == "exampulse_my_marked_answers.json" }
        assertNotNull(masterEntry)
        assertNotNull(markedEntry)

        val masterContent = context.contentResolver.openInputStream(masterEntry!!.second)
            ?.use { it.readBytes() }
            ?.toString(Charsets.UTF_8)
            .orEmpty()
        assertTrue(masterContent.contains("\"totalSavedReports\":3"))
        assertTrue(masterContent.contains("Physics Optics Mock"))
        assertTrue(masterContent.contains("Chemistry Equilibrium Mock"))
        assertTrue(masterContent.contains("Maths Calculus Mock"))
        assertTrue(masterContent.contains("\"questionText\""))
        assertTrue(masterContent.contains("\"question\""))
        assertTrue(masterContent.contains("Mirror formula."))
        assertTrue(masterContent.contains("Buffer pH."))
        assertTrue(masterContent.contains("Power rule."))

        val markedContent = context.contentResolver.openInputStream(markedEntry!!.second)
            ?.use { it.readBytes() }
            ?.toString(Charsets.UTF_8)
            .orEmpty()
        assertTrue(markedContent.contains("\"totalTests\":3"))
        assertTrue(markedContent.contains("\"correctQuestions\""))
        assertTrue(markedContent.contains("\"wrongQuestions\""))
        assertTrue(markedContent.contains("\"skippedQuestions\""))
        assertTrue(markedContent.contains("\"questionText\""))
        assertTrue(markedContent.contains("\"question\""))
        assertTrue(markedContent.contains("Mirror formula."))
        assertTrue(markedContent.contains("Buffer pH."))
        assertTrue(markedContent.contains("Power rule."))

        uris.forEach { (name, uri) ->
            assertTrue(name.endsWith(".json"))
            assertEquals("content", uri.scheme)
        }

        inMemoryDb.close()
    }

    @Test
    fun `diagnostic summary parser separates score, weak topics, paper overview, and subject breakdowns cleanly`() {
        val raw = """
            Scored 57/75 (76.0% accuracy) with 16 wrong and 2 skipped. Priority weak topics: Composite Lamina — Centre of Mass, Conservation of Momentum — Perfectly Inelastic Collisions, Centre of Mass of a Composite Flag-shaped Lamina. The paper is a 75-question, 300-mark JEE practice test dated 22/11/2026, with 25 questions each in Physics, Chemistry and Mathematics. Physics focuses on Centre of Mass and System of Particles, including momentum conservation, collisions, explosions, springs, projectile motion and composite-body centroids. Chemistry covers Chemical Equilibrium and Ionic Equilibrium, including equilibrium constants, reaction quotient, buffers, pH, hydrolysis and salt solutions; titration and solubility topics are excluded according to the paper's coverage note. Mathematics covers Straight Lines and Circles, emphasizing locus and tangents.
        """.trimIndent()

        val parsed = DiagnosticSummaryParser.parse(raw)
        assertEquals(57, parsed.scoreCorrect)
        assertEquals(75, parsed.scoreTotal)
        assertEquals(16, parsed.wrongCount)
        assertEquals(2, parsed.skippedCount)
        assertEquals(3, parsed.priorityWeakTopics.size)
        assertTrue(parsed.paperContext?.contains("75-question") == true)
        assertEquals(3, parsed.subjectBreakdowns.size)

        val physics = parsed.subjectBreakdowns.first { it.subject == "Physics" }
        assertTrue(physics.summary.startsWith("Physics focuses on"))
        assertFalse(physics.summary.contains("The paper is a"))

        val chemistry = parsed.subjectBreakdowns.first { it.subject == "Chemistry" }
        assertTrue(chemistry.summary.startsWith("Chemistry covers"))
        assertFalse(chemistry.summary.contains("The paper is a"))
        assertFalse(chemistry.keyConcepts.any { it.contains("excluded", ignoreCase = true) })

        val math = parsed.subjectBreakdowns.first { it.subject == "Mathematics" }
        assertTrue(math.summary.startsWith("Mathematics covers"))
        assertFalse(math.summary.contains("The paper is a"))
    }

    @Test
    fun `chapter review json parser works offline and persists Class 11 and 12 reviews in Room`() = runBlocking {
        assertTrue(ChapterCatalog.chapters.any { it.classLevel == "11th" && it.subject == "Physics" })
        assertTrue(ChapterCatalog.chapters.any { it.classLevel == "12th" && it.subject == "Chemistry" })
        assertTrue(ChapterCatalog.chapters.any { it.classLevel == "11th" && it.subject == "Mathematics" })
        assertTrue(ChapterCatalog.chapters.any { it.classLevel == "12th" && it.subject == "Biology" })

        val sampleParsed = ChapterReviewJsonParser.parse(ChapterCatalog.sampleJson).getOrThrow()
        assertEquals(3, sampleParsed.weakTopics.size)
        assertEquals(3, sampleParsed.reviseTopics.size)
        assertEquals(30, sampleParsed.practiceQuestionsCount)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = inMemoryDb.examPulseDao()
        val chapter = ChapterCatalog.chapters.first { it.id == "11_phy_rotational" }
        val entity = ChapterReviewJsonParser.toEntity(chapter, sampleParsed, ChapterCatalog.sampleJson)
        dao.upsertChapterReview(entity)

        val stored = dao.getChapterReviewByIdOnce(chapter.id)
        assertNotNull(stored)
        assertEquals(30, stored?.practiceQuestionsCount)
        assertEquals(3, ChapterReviewJsonParser.decodeStringList(stored!!.weakTopicsJson).size)

        inMemoryDb.close()
    }

    @Test
    fun `gemini ask ai session respects expected file names and ai engine toggle persists`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        GeminiAutomationBridge.saveAiEngine(context, "Gemini")
        assertEquals("Gemini", GeminiAutomationBridge.getSavedAiEngine(context))

        AutoPilotCoordinator.startAskAiAutoPilotSession(
            context = context,
            userQuestion = "Ask Gemini All Reports Analysis",
            fullPromptWithReportsJson = "Attached JSON files prompt",
            attachedReportId = null,
            expectedFileNames = listOf("report_1.json", "exampulse_my_marked_answers.json")
        )
        val withFiles = AutoPilotCoordinator.status.value
        assertTrue(withFiles.targetPackages.contains(GEMINI_PACKAGE_NAME))
        assertEquals(2, withFiles.expectedPdfNames.size)
        assertFalse(withFiles.pdfsConfirmedAttached)

        AutoPilotCoordinator.startAskAiAutoPilotSession(
            context = context,
            userQuestion = "Ask Gemini All Reports Analysis",
            fullPromptWithReportsJson = "Inline JSON fallback prompt",
            attachedReportId = null,
            expectedFileNames = emptyList()
        )
        val inlineFallback = AutoPilotCoordinator.status.value
        assertTrue(inlineFallback.pdfsConfirmedAttached)
        assertTrue(inlineFallback.expectedPdfNames.isEmpty())

        GeminiAutomationBridge.saveAiEngine(context, "ChatGPT")
        assertEquals("ChatGPT", GeminiAutomationBridge.getSavedAiEngine(context))
        AutoPilotCoordinator.resetSession()
    }

    @Test
    fun `full backup exports every database table, api key vault, and preferences into single json and restores cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)

        // Populate every single data layer
        val reportId = dao.saveFullReport(
            com.example.data.local.TestReportEntity(
                title = "Full Backup Physics Test",
                subject = "Physics",
                questionPaperName = "backup_qp.pdf",
                answerKeyName = "backup_ak.pdf",
                totalQuestions = 1,
                correctCount = 1,
                wrongCount = 0,
                skippedCount = 0,
                accuracyPercent = 100.0,
                summaryInsight = "Strong work on Laws of Motion.",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "Gemini"
            ),
            listOf(
                com.example.data.local.QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 1,
                    questionSummary = "Newton second law",
                    topic = "Laws of Motion",
                    difficulty = "Medium",
                    officialAnswer = "F = ma",
                    markStatus = MarkStatus.CORRECT,
                    explanation = "Direct formula.",
                    diagramSpec = "TYPE: GEOMETRY"
                )
            )
        )
        dao.insertChatMessage(
            com.example.data.local.ChatMessageEntity(
                reportId = reportId,
                role = "USER",
                content = "How was my Physics accuracy?",
                engineUsed = "Gemini"
            )
        )
        val chapter = ChapterCatalog.chapters.first()
        dao.upsertChapterReview(
            ChapterReviewJsonParser.toEntity(
                chapter = chapter,
                parsed = ChapterReviewJsonParser.parse(ChapterCatalog.sampleJson).getOrThrow(),
                rawJson = ChapterCatalog.sampleJson
            )
        )
        dao.insertQueueItem(
            com.example.data.local.AnalysisQueueEntity(
                title = "Queued Chem",
                subject = "Chemistry",
                questionPaperFileName = "chem_qp.pdf",
                questionPaperFilePath = "/tmp/chem_qp.pdf",
                answerKeyFileName = "chem_ak.pdf",
                answerKeyFilePath = "/tmp/chem_ak.pdf",
                generatedReportId = reportId
            )
        )
        GeminiAutomationBridge.saveAiEngine(context, "Gemini")
        GeminiAutomationBridge.saveChatGptPromptTemplate(context, "Custom Prompt {question_paper} {answer_key}")

        // Export into single JSON string
        val backupJson = com.example.backup.AppBackupManager
            .exportFullBackupJson(context, db)
            .getOrThrow()

        assertTrue(backupJson.contains("EXAMPULSE_FULL_BACKUP"))
        assertTrue(backupJson.contains("Full Backup Physics Test"))
        assertTrue(backupJson.contains("How was my Physics accuracy?"))
        assertTrue(backupJson.contains("Custom Prompt {question_paper} {answer_key}"))
        assertTrue(backupJson.contains(chapter.id))

        // Wipe everything in memory & prefs to verify restore spreads everything back
        dao.deleteAllQuestions()
        dao.deleteAllReports()
        dao.clearChatHistory()
        dao.deleteAllQueueItems()
        dao.deleteAllChapterReviews()
        GeminiAutomationBridge.saveAiEngine(context, "ChatGPT")
        GeminiAutomationBridge.resetChatGptPromptTemplate(context)

        // Restore from that single JSON file
        val summary = com.example.backup.AppBackupManager
            .restoreFullBackupJson(context, backupJson, db)
            .getOrThrow()

        assertEquals(1, summary.reportsCount)
        assertEquals(1, summary.questionsCount)
        assertEquals(1, summary.chatMessagesCount)
        assertEquals(1, summary.chapterReviewsCount)
        assertEquals(1, summary.queueItemsCount)

        val restoredReports = repo.getAllReportsOnce()
        assertEquals(1, restoredReports.size)
        assertEquals("Full Backup Physics Test", restoredReports.first().title)
        val restoredChats = dao.getAllChatMessagesOnce()
        assertEquals(restoredReports.first().id, restoredChats.first().reportId)
        assertEquals("Gemini", GeminiAutomationBridge.getSavedAiEngine(context))
        assertEquals(
            "Custom Prompt {question_paper} {answer_key}",
            GeminiAutomationBridge.getSavedChatGptPromptTemplate(context)
        )

        GeminiAutomationBridge.saveAiEngine(context, "ChatGPT")
        GeminiAutomationBridge.resetChatGptPromptTemplate(context)
        db.close()
    }

    @Test
    fun `low ram optimizations preserve singleton container, stream pdfs to disk cache, and export backup cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. AppContainer returns a single shared instance across calls
        val container1 = AppContainer.getInstance(context)
        val container2 = AppContainer.getInstance(context)
        assertTrue(container1 === container2)

        // 2. Streaming PDF read keeps payload.bytes empty, resolves on demand, and cleans up disk cache
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ExamRepository(context, inMemoryDb.examPulseDao())
        val sampleBytes = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF".toByteArray()
        val tempInput = File(context.cacheDir, "sample_low_ram_test.pdf").apply {
            writeBytes(sampleBytes)
        }
        val payload = repo.readPdfFromUri(Uri.fromFile(tempInput)).getOrThrow()
        assertTrue(payload.bytes.isEmpty())
        assertNotNull(payload.cachedFilePath)
        val cachedFile = File(payload.cachedFilePath!!)
        assertTrue(cachedFile.exists())
        assertTrue(payload.resolveBytes(context).contentEquals(sampleBytes))

        repo.releaseCachedPdf(payload)
        assertFalse(cachedFile.exists())
        tempInput.delete()

        // 3. Single-pass backup write produces valid JSON and accurate summary
        val outFile = File(context.cacheDir, "single_pass_backup.json")
        val writeSummary = com.example.backup.AppBackupManager
            .writeBackupToUri(context, Uri.fromFile(outFile), inMemoryDb)
            .getOrThrow()
        assertEquals(0, writeSummary.reportsCount)
        assertTrue(outFile.exists())
        val exportedText = outFile.readText()
        assertTrue(exportedText.contains("EXAMPULSE_FULL_BACKUP"))
        outFile.delete()

        inMemoryDb.close()
    }

    @Test
    fun `performance - TestDateParser fast-path and OverallScoreTrendData precomputation handle large batches accurately`() {
        val nonDateInputs = List(500) { idx -> "Physics Rotational Mock Test Chapter $idx Concepts" }
        val datedInputs = List(200) { idx ->
            val day = (idx % 28) + 1
            val month = (idx % 12) + 1
            val year = 2025 + (idx / 100)
            "Mock_$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}_paper.pdf"
        }

        val startNonDateNs = System.nanoTime()
        var nonDateHits = 0
        for (s in nonDateInputs) {
            if (TestDateParser.parseDateToEpochMillis(s) != null) nonDateHits++
        }
        val nonDateElapsedMs = (System.nanoTime() - startNonDateNs) / 1_000_000.0
        assertEquals(0, nonDateHits)

        val startDatedNs = System.nanoTime()
        var datedHits = 0
        for (s in datedInputs) {
            if (TestDateParser.parseDateToEpochMillis(s) != null) datedHits++
        }
        val datedElapsedMs = (System.nanoTime() - startDatedNs) / 1_000_000.0
        assertEquals(200, datedHits)

        val reports = (1..60).map { i ->
            val day = (i % 28) + 1
            val month = (i % 12) + 1
            val year = if (i <= 30) 2025 else 2026
            TestReportEntity(
                id = i.toLong(),
                title = "Mock $i ($year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')})",
                subject = "Physics",
                questionPaperName = "qp_$i.pdf",
                answerKeyName = "ak_$i.pdf",
                totalQuestions = 10,
                correctCount = (i % 10),
                wrongCount = 10 - (i % 10),
                skippedCount = 0,
                accuracyPercent = (i % 10) * 10.0,
                summaryInsight = "Insight",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "Gemini",
                testDate = 0L,
                createdAt = i * 1000L
            )
        }

        val startTrendNs = System.nanoTime()
        val trendData = OverallScoreTrendData.fromReports(reports)
        val trendElapsedMs = (System.nanoTime() - startTrendNs) / 1_000_000.0

        assertEquals(60, trendData.points.size)
        assertTrue(trendData.rangeLabel.contains("'25"))
        assertTrue(trendData.rangeLabel.contains("'26"))
        for (idx in 1 until trendData.points.size) {
            assertTrue(trendData.points[idx - 1].effectiveDateMillis <= trendData.points[idx].effectiveDateMillis)
        }
        println(
            "BENCHMARK_DATE_TREND nonDate500Ms=${"%.2f".format(nonDateElapsedMs)} " +
                "dated200Ms=${"%.2f".format(datedElapsedMs)} trend60Ms=${"%.2f".format(trendElapsedMs)}"
        )
    }

    @Test
    fun `performance - SundayReminderReceiver does not post spurious notification on BOOT_COMPLETED`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotifications = Shadows.shadowOf(notificationManager)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val receiver = SundayReminderReceiver()

        // Boot completed should ONLY schedule the alarm, never fire an immediate notification
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(0, shadowNotifications.allNotifications.size)
        assertNotNull(shadowAlarm.nextScheduledAlarm)

        // Package replaced should also ONLY schedule the alarm
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(0, shadowNotifications.allNotifications.size)

        // Explicit weekly alarm action invokes notification flow when permitted
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        receiver.onReceive(context, Intent(ACTION_SUNDAY_REMINDER))
        assertTrue(shadowNotifications.getNotification(NOTIFICATION_ID_SUNDAY) != null)
    }

    @Test
    fun `performance - ReportsViewModel and ReviewViewModel predecode and filter off-main cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)

        val weakJson = """[{"topic":"Thermodynamics","severity":"HIGH","mistakePattern":"Sign","recommendation":"Practice","totalQuestions":5,"correctCount":1,"wrongCount":4,"skippedCount":0,"accuracyPercent":20}]"""
        repeat(50) { idx ->
            dao.saveFullReport(
                TestReportEntity(
                    title = "JEE Grand Test #${idx + 1}",
                    subject = if (idx % 2 == 0) "Physics" else "Chemistry",
                    questionPaperName = "jee_${idx + 1}.pdf",
                    answerKeyName = "jee_ak_${idx + 1}.pdf",
                    totalQuestions = 30,
                    correctCount = 20,
                    wrongCount = 8,
                    skippedCount = 2,
                    accuracyPercent = 66.7,
                    summaryInsight = "Good attempt",
                    weakTopicsJson = weakJson,
                    studyPlanJson = "[]",
                    aiEngineUsed = "Gemini",
                    testDate = 1_760_000_000_000L + idx * 86_400_000L,
                    createdAt = 1_760_000_000_000L + idx * 1000L
                ),
                emptyList()
            )
        }

        val reportsVm = ReportsViewModel(repo)
        val reportsStartNs = System.nanoTime()
        val allItems = withTimeout(5_000) {
            reportsVm.reportItems.first { it.size == 50 }
        }
        val reportsDecodeMs = (System.nanoTime() - reportsStartNs) / 1_000_000.0
        assertEquals("Thermodynamics", allItems.first().topWeakTopicName)
        assertEquals(20, allItems.first().topWeakAccuracy)
        assertTrue(allItems.first().formattedDate.isNotBlank())
        assertTrue(allItems.first().effectiveDateMillis >= allItems.last().effectiveDateMillis)

        reportsVm.onSearchQueryChanged("Grand Test #42")
        val filteredReport = withTimeout(5_000) {
            reportsVm.reportItems.first { it.size == 1 && it.first().report.title.contains("#42") }
        }
        assertEquals(1, filteredReport.size)

        val reviewVm = ReviewViewModel(repo)
        val chapter = ChapterCatalog.chapters.first { it.id == "11_phy_rotational" }
        dao.upsertChapterReview(
            ChapterReviewJsonParser.toEntity(
                chapter = chapter,
                parsed = ChapterReviewJsonParser.parse(ChapterCatalog.sampleJson).getOrThrow(),
                rawJson = ChapterCatalog.sampleJson
            )
        )

        val reviewStartNs = System.nanoTime()
        val loadedReview = withTimeout(5_000) {
            reviewVm.uiState.first { it.uploadedCount == 1 && it.items.isNotEmpty() }
        }
        val reviewLoadMs = (System.nanoTime() - reviewStartNs) / 1_000_000.0
        assertTrue(loadedReview.items.size >= 50)

        reviewVm.setFilter(ReviewFilter.UPLOADED)
        reviewVm.onSearchQueryChanged("Rolling")
        val topicSearch = withTimeout(5_000) {
            reviewVm.uiState.first { it.selectedFilter == ReviewFilter.UPLOADED && it.items.size == 1 }
        }
        assertEquals("11_phy_rotational", topicSearch.items.first().chapter.id)

        println(
            "BENCHMARK_VIEWMODELS reports50DecodeMs=${"%.2f".format(reportsDecodeMs)} " +
                "reviewCatalogMs=${"%.2f".format(reviewLoadMs)}"
        )
        db.close()
    }

    @Test
    fun `performance - MathTextFormatter plain fast-path and AnnotatedString LruCache preserve correctness`() {
        val plain = "Review weak topics: Electrostatics, Ray Optics, and Chemical Equilibrium."
        val latex = "Apply \$\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}\$ and \$x^{2} + y_{1} \\le \\infty\$."
        val accent = Color(0xFF22D3EE)

        // Plain fast-path equality check
        assertEquals(plain, MathTextFormatter.formatToPlainReadable(plain))
        assertEquals(plain, MathTextFormatter.formatToAnnotatedString(plain, accent).text)

        val uncachedLatex = MathTextFormatter.formatToAnnotatedString(latex, accent)
        assertTrue(uncachedLatex.text.contains("±"))
        assertTrue(uncachedLatex.text.contains("√("))
        assertTrue(uncachedLatex.text.contains("≤"))
        assertTrue(uncachedLatex.text.contains("∞"))

        val startPlainNs = System.nanoTime()
        repeat(500) {
            MathTextFormatter.formatToAnnotatedString(plain, accent)
        }
        val plain500Ms = (System.nanoTime() - startPlainNs) / 1_000_000.0

        val startCachedLatexNs = System.nanoTime()
        repeat(500) {
            MathTextFormatter.formatToAnnotatedString(latex, accent)
        }
        val cachedLatex500Ms = (System.nanoTime() - startCachedLatexNs) / 1_000_000.0

        println(
            "BENCHMARK_MATH plain500Ms=${"%.2f".format(plain500Ms)} " +
                "cachedLatex500Ms=${"%.2f".format(cachedLatex500Ms)}"
        )
    }

    @Test
    fun `adaptable testDate parsing extracts dates from various JSON keys formats and nested structures`() {
        // 1. ISO date string
        val isoObj = org.json.JSONObject("""{"testDate": "2026-11-22", "title": "Mock 1"}""")
        val isoMillis = TestDateParser.extractDateFromJson(isoObj)
        assertNotNull(isoMillis)
        assertEquals("2026-11-22", TestDateParser.formatIsoDate(isoMillis!!))

        // 2. DMY slash string with "test_date"
        val dmyObj = org.json.JSONObject("""{"test_date": "15/08/2025", "title": "Mock 2"}""")
        val dmyMillis = TestDateParser.extractDateFromJson(dmyObj)
        assertNotNull(dmyMillis)
        assertEquals("2025-08-15", TestDateParser.formatIsoDate(dmyMillis!!))

        // 3. Short year DMY with "heldOn"
        val shortYearObj = org.json.JSONObject("""{"heldOn": "24/03/26", "title": "Mock 3"}""")
        val shortYearMillis = TestDateParser.extractDateFromJson(shortYearObj)
        assertNotNull(shortYearMillis)
        assertEquals("2026-03-24", TestDateParser.formatIsoDate(shortYearMillis!!))

        // 4. Named month with "conductedOn"
        val namedMonthObj = org.json.JSONObject("""{"conductedOn": "12 October 2025", "title": "Mock 4"}""")
        val namedMonthMillis = TestDateParser.extractDateFromJson(namedMonthObj)
        assertNotNull(namedMonthMillis)
        assertEquals("2025-10-12", TestDateParser.formatIsoDate(namedMonthMillis!!))

        // 5. Nested object in "metadata"
        val nestedObj = org.json.JSONObject("""{"metadata": {"examDate": "2026-05-18"}, "title": "Mock 5"}""")
        val nestedMillis = TestDateParser.extractDateFromJson(nestedObj)
        assertNotNull(nestedMillis)
        assertEquals("2026-05-18", TestDateParser.formatIsoDate(nestedMillis!!))

        // 6. Direct numeric epoch in "testDateEpochMs"
        val epochObj = org.json.JSONObject("""{"testDateEpochMs": 1795262400000, "title": "Mock 6"}""")
        val epochMillis = TestDateParser.extractDateFromJson(epochObj)
        assertNotNull(epochMillis)
        assertTrue(epochMillis!! > 1700000000000L)

        // 7. Date embedded in title candidate
        val titleCandidateObj = org.json.JSONObject("""{"title": "JEE Main Physics Paper (2026-04-10)"}""")
        val titleMillis = TestDateParser.extractDateFromJson(titleCandidateObj)
        assertNotNull(titleMillis)
        assertEquals("2026-04-10", TestDateParser.formatIsoDate(titleMillis!!))
    }

    @Test
    fun `ai prompt templates instruct AI to detect and output testDate in JSON schema`() {
        // ChatGPT prompt template
        val chatGptPrompt = GeminiAutomationBridge.defaultChatGptPromptTemplate()
        assertTrue(chatGptPrompt.contains("testDate"))
        assertTrue(chatGptPrompt.contains("YYYY-MM-DD"))
        assertTrue(chatGptPrompt.contains("\"testDate\": \"YYYY-MM-DD\""))

        // Gemini pre-written prompt
        val geminiPrompt = GeminiAutomationBridge.generatePreWrittenPrompt(
            testTitle = "Biology NEET Test",
            subject = "Biology",
            totalQuestions = 45
        )
        assertTrue(geminiPrompt.contains("testDate"))
        assertTrue(geminiPrompt.contains("YYYY-MM-DD"))
        assertTrue(geminiPrompt.contains("\"testDate\": \"YYYY-MM-DD\""))
    }

    @Test
    fun `export and backup include testDate fields and restore properly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)

        val reportDate = TestDateParser.parseDateToEpochMillis("2026-11-22")!!
        val report = TestReportEntity(
            id = 1L,
            title = "NEET Full Mock 2026",
            subject = "Biology",
            questionPaperName = "bio_paper.pdf",
            answerKeyName = "bio_key.pdf",
            totalQuestions = 1,
            correctCount = 1,
            wrongCount = 0,
            skippedCount = 0,
            accuracyPercent = 100.0,
            summaryInsight = "Outstanding performance in genetics",
            weakTopicsJson = "[]",
            studyPlanJson = "[]",
            aiEngineUsed = "ChatGPT (.json Import)",
            testDate = reportDate
        )
        dao.insertReport(report)

        // Verify writeAllSavedReportsFullJson outputs testDate
        val fullJson = repo.buildAllSavedReportsFullJson()
        assertTrue(fullJson.contains("\"testDate\":\"2026-11-22\""))
        assertTrue(fullJson.contains("\"testDateIso\":\"2026-11-22\""))
        assertTrue(fullJson.contains("\"testDateEpochMs\":$reportDate"))

        // Verify writeStudentMarkedAnswersJson outputs testDate
        val studentMarksJson = repo.buildStudentMarkedAnswersJson()
        assertTrue(studentMarksJson.contains("\"testDate\":\"2026-11-22\""))
        assertTrue(studentMarksJson.contains("\"testDateIso\":\"2026-11-22\""))
        assertTrue(studentMarksJson.contains("\"testDateEpochMs\":$reportDate"))

        // Verify exportReportToStructuredJson outputs testDate
        val structuredJson = GeminiAutomationBridge.exportReportToStructuredJson(
            report = report,
            weakTopics = emptyList(),
            studyPlan = emptyList(),
            questions = emptyList()
        )
        val structObj = org.json.JSONObject(structuredJson)
        assertEquals("2026-11-22", structObj.getString("testDate"))
        assertEquals("2026-11-22", structObj.getString("testDateIso"))
        assertEquals(reportDate, structObj.getLong("testDateEpochMs"))

        db.close()
    }

    @Test
    fun `analyze subscreen state activates and dismisses cleanly for prompt backup awaiting json and preview`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)
        val orchestrator = AiOrchestrator()
        val queueManager = AnalysisQueueManager(context, dao, repo, orchestrator)
        val vm = AnalyzeViewModel(repo, orchestrator, queueManager)

        assertFalse(vm.uiState.value.isSubScreenActive)

        vm.openEditPrompt()
        assertTrue(vm.uiState.value.isSubScreenActive)
        vm.dismissEditPrompt()
        assertFalse(vm.uiState.value.isSubScreenActive)

        vm.openBackupDialog()
        assertTrue(vm.uiState.value.isSubScreenActive)
        vm.dismissBackupDialog()
        assertFalse(vm.uiState.value.isSubScreenActive)

        val awaitingState = AnalyzeUiState(awaitingJsonUpload = true)
        assertTrue(awaitingState.isSubScreenActive)

        vm.cancelAwaitingJsonUpload()
        assertFalse(vm.uiState.value.awaitingJsonUpload)
        assertFalse(vm.uiState.value.isSubScreenActive)

        val previewState = AnalyzeUiState(
            parsedPreview = GeminiAutomationBridge.ParsedJsonTestPreview(
                title = "Mock",
                subject = "Physics",
                summaryInsight = "Overview",
                studyPlan = emptyList(),
                questions = emptyList()
            )
        )
        assertTrue(previewState.isSubScreenActive)

        db.close()
    }

    @Test
    fun `chapter catalog supports persistent add edit delete and backup restore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ExamRepository.saveChapterCatalogOverrides(
            context,
            com.example.data.review.ChapterCatalogOverrides()
        )
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)
        val vm = ReviewViewModel(repo)

        val initialCount = ChapterCatalog.chapters.size

        // 1. Add custom chapter with weak topics & revise notes
        vm.addOrUpdateChapter(
            existingChapterId = null,
            name = "Circular Motion & Banking",
            classLevel = "11th",
            subject = "Physics",
            weakTopicsRaw = "Conical Pendulum, Vertical Loop",
            reviseTopicsRaw = "Check tension at top & bottom",
            practiceCountRaw = "25"
        )
        val afterAdd = withTimeout(5_000) {
            vm.uiState.first { state ->
                state.items.size == initialCount + 1 &&
                    state.items.any { it.chapter.name == "Circular Motion & Banking" && it.hasUploadedJson }
            }
        }
        val addedItem = afterAdd.items.first { it.chapter.name == "Circular Motion & Banking" }
        assertTrue(addedItem.hasUploadedJson)
        assertEquals(25, addedItem.review?.practiceQuestionsCount)
        assertEquals(listOf("Conical Pendulum", "Vertical Loop"), addedItem.weakTopics)

        // 2. Edit a built-in chapter name & subject
        vm.addOrUpdateChapter(
            existingChapterId = "11_phy_units",
            name = "Units, Dimensions & Error Analysis",
            classLevel = "11th",
            subject = "Physics",
            weakTopicsRaw = "Vernier Calipers",
            reviseTopicsRaw = "Screw Gauge Zero Error",
            practiceCountRaw = "15"
        )
        withTimeout(5_000) {
            vm.uiState.first { state ->
                state.items.any { it.chapter.id == "11_phy_units" && it.chapter.name == "Units, Dimensions & Error Analysis" }
            }
        }

        // 3. Delete a built-in chapter
        vm.deleteChapter("12_bio_ecosystem")
        withTimeout(5_000) {
            vm.uiState.first { state ->
                state.items.none { it.chapter.id == "12_bio_ecosystem" }
            }
        }

        // 4. Export full backup, wipe overrides, and verify restore brings back add/edit/delete
        val backupJson = com.example.backup.AppBackupManager.exportFullBackupJson(context, db).getOrThrow()
        assertTrue(backupJson.contains("Circular Motion & Banking"))
        assertTrue(backupJson.contains("Units, Dimensions & Error Analysis"))
        assertTrue(backupJson.contains("12_bio_ecosystem"))

        ExamRepository.saveChapterCatalogOverrides(
            context,
            com.example.data.review.ChapterCatalogOverrides()
        )

        com.example.backup.AppBackupManager.restoreFullBackupJson(context, backupJson, db).getOrThrow()
        val repoReloaded = ExamRepository(context, dao)
        val vmReloaded = ReviewViewModel(repoReloaded)
        val restoredState = withTimeout(5_000) {
            vmReloaded.uiState.first { state ->
                state.items.any { it.chapter.name == "Circular Motion & Banking" } &&
                    state.items.any { it.chapter.id == "11_phy_units" && it.chapter.name == "Units, Dimensions & Error Analysis" } &&
                    state.items.none { it.chapter.id == "12_bio_ecosystem" }
            }
        }
        assertEquals(initialCount, restoredState.items.size)

        ExamRepository.saveChapterCatalogOverrides(
            context,
            com.example.data.review.ChapterCatalogOverrides()
        )
        db.close()
    }

    @Test
    fun `root chrome shows only on main analyze page and hides everywhere else`() {
        assertFalse(shouldHideRootChrome(currentRoute = ROUTE_ANALYZE, isAnalyzeSubScreenActive = false))
        assertFalse(shouldHideRootChrome(currentRoute = null, isAnalyzeSubScreenActive = false))

        assertTrue(shouldHideRootChrome(currentRoute = ROUTE_ANALYZE, isAnalyzeSubScreenActive = true))
        assertTrue(shouldHideRootChrome(currentRoute = ROUTE_REPORTS, isAnalyzeSubScreenActive = false))
        assertTrue(shouldHideRootChrome(currentRoute = ROUTE_REPORT_DETAIL, isAnalyzeSubScreenActive = false))
        assertTrue(shouldHideRootChrome(currentRoute = ROUTE_REVIEW, isAnalyzeSubScreenActive = false))
        assertTrue(shouldHideRootChrome(currentRoute = ROUTE_ASK_AI, isAnalyzeSubScreenActive = false))
    }

    @Test
    fun `accessibility IDLE fast-path ignores foreign and idle events and cleans up leftover overlay once`() {
        val targetPkgs = setOf(GEMINI_PACKAGE_NAME, "com.google.android.googlequicksearchbox")
        val idleStatus = com.example.automation.AutoPilotStatus(
            mode = com.example.automation.AutoPilotMode.REPORT_ANALYSIS,
            phase = com.example.automation.AutoPilotPhase.IDLE,
            sessionId = 10L,
            targetPackages = targetPkgs
        )

        // Idle + no timers/overlay => IGNORE immediately (zero tree walk)
        assertEquals(
            com.example.automation.IdleFastPathAction.IGNORE,
            com.example.automation.GeminiAccessibilityService.classifyAccessibilityEvent(
                status = idleStatus,
                eventPackage = StringBuilder("com.android.systemui"),
                lastReturnedSessionId = -1L,
                hasOverlayOrTimers = false
            )
        )
        assertEquals(
            com.example.automation.IdleFastPathAction.IGNORE,
            com.example.automation.GeminiAccessibilityService.classifyAccessibilityEvent(
                status = idleStatus,
                eventPackage = GEMINI_PACKAGE_NAME,
                lastReturnedSessionId = -1L,
                hasOverlayOrTimers = false
            )
        )

        // Idle + leftover overlay/timers => CLEANUP_AND_IGNORE once
        assertEquals(
            com.example.automation.IdleFastPathAction.CLEANUP_AND_IGNORE,
            com.example.automation.GeminiAccessibilityService.classifyAccessibilityEvent(
                status = idleStatus,
                eventPackage = "com.android.launcher3",
                lastReturnedSessionId = -1L,
                hasOverlayOrTimers = true
            )
        )

        // Completed session in Gemini => RETURN_TO_EXAMPULSE once
        val savedStatus = idleStatus.copy(
            phase = com.example.automation.AutoPilotPhase.SAVED_SUCCESS,
            sessionId = 42L
        )
        assertEquals(
            com.example.automation.IdleFastPathAction.RETURN_TO_EXAMPULSE,
            com.example.automation.GeminiAccessibilityService.classifyAccessibilityEvent(
                status = savedStatus,
                eventPackage = GEMINI_PACKAGE_NAME,
                lastReturnedSessionId = 10L,
                hasOverlayOrTimers = false
            )
        )

        // Active session checks package without allocating Strings from CharSequence
        val activeStatus = idleStatus.copy(
            phase = com.example.automation.AutoPilotPhase.PASTING_PROMPT,
            sessionId = 43L
        )
        assertEquals(
            com.example.automation.IdleFastPathAction.IGNORE,
            com.example.automation.GeminiAccessibilityService.classifyAccessibilityEvent(
                status = activeStatus,
                eventPackage = "com.android.systemui",
                lastReturnedSessionId = 42L,
                hasOverlayOrTimers = true
            )
        )
        assertEquals(
            com.example.automation.IdleFastPathAction.PROCESS_ACTIVE_SESSION,
            com.example.automation.GeminiAccessibilityService.classifyAccessibilityEvent(
                status = activeStatus,
                eventPackage = StringBuilder(GEMINI_PACKAGE_NAME),
                lastReturnedSessionId = 42L,
                hasOverlayOrTimers = true
            )
        )
    }

    @Test
    fun `AutoPilotCoordinator reset and consumeSavedReportId release large prompt strings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AutoPilotCoordinator.startAutoPilotSession(
            context = context,
            testTitle = "Full Physics Mock",
            prompt = "LARGE_PROMPT_PAYLOAD_DATA",
            expectedPdfNames = listOf("qp.pdf", "ak.pdf")
        )
        assertTrue(AutoPilotCoordinator.status.value.isActive)
        assertEquals("LARGE_PROMPT_PAYLOAD_DATA", AutoPilotCoordinator.status.value.pendingPrompt)

        AutoPilotCoordinator.consumeSavedReportId()
        assertEquals("", AutoPilotCoordinator.status.value.pendingPrompt)
        assertTrue(AutoPilotCoordinator.status.value.expectedPdfNames.isEmpty())
        assertEquals(com.example.automation.AutoPilotPhase.IDLE, AutoPilotCoordinator.status.value.phase)

        AutoPilotCoordinator.startAskAiAutoPilotSession(
            context = context,
            userQuestion = "Explain rotational inertia",
            fullPromptWithReportsJson = "LARGE_CHAT_CONTEXT",
            attachedReportId = null
        )
        assertTrue(AutoPilotCoordinator.status.value.isActive)
        AutoPilotCoordinator.resetSession()
        assertEquals("", AutoPilotCoordinator.status.value.pendingPrompt)
        assertEquals("", AutoPilotCoordinator.status.value.testTitle)
        assertFalse(AutoPilotCoordinator.status.value.isActive)
    }

    @Test
    fun `AppDatabase MIGRATION_5_6 preserves existing rows and creates performance indices`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration_5_6_test.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        // Create authentic v5 schema without v6 indices
        val v5Sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v5Sqlite.execSQL(
            """
            CREATE TABLE `test_reports` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `questionPaperName` TEXT NOT NULL,
                `answerKeyName` TEXT NOT NULL,
                `totalQuestions` INTEGER NOT NULL,
                `correctCount` INTEGER NOT NULL,
                `wrongCount` INTEGER NOT NULL,
                `skippedCount` INTEGER NOT NULL,
                `accuracyPercent` REAL NOT NULL,
                `summaryInsight` TEXT NOT NULL,
                `weakTopicsJson` TEXT NOT NULL,
                `studyPlanJson` TEXT NOT NULL,
                `aiEngineUsed` TEXT NOT NULL,
                `testDate` INTEGER NOT NULL DEFAULT 0,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v5Sqlite.execSQL(
            """
            CREATE TABLE `question_analyses` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `reportId` INTEGER NOT NULL,
                `questionNumber` INTEGER NOT NULL,
                `markStatus` TEXT NOT NULL,
                `topic` TEXT NOT NULL,
                `difficulty` TEXT NOT NULL,
                `questionSummary` TEXT NOT NULL,
                `officialAnswer` TEXT NOT NULL,
                `explanation` TEXT NOT NULL,
                `diagramSpec` TEXT NOT NULL,
                FOREIGN KEY(`reportId`) REFERENCES `test_reports`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        v5Sqlite.execSQL("CREATE INDEX `index_question_analyses_reportId` ON `question_analyses` (`reportId`)")
        v5Sqlite.execSQL(
            """
            CREATE TABLE `chat_messages` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `reportId` INTEGER,
                `role` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `engineUsed` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v5Sqlite.execSQL(
            """
            CREATE TABLE `analysis_queue` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `questionPaperFileName` TEXT NOT NULL,
                `questionPaperFilePath` TEXT NOT NULL,
                `answerKeyFileName` TEXT NOT NULL,
                `answerKeyFilePath` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `userMarksJson` TEXT,
                `totalQuestions` INTEGER NOT NULL,
                `retryCount` INTEGER NOT NULL,
                `statusDetail` TEXT NOT NULL,
                `queuedAt` INTEGER NOT NULL,
                `completedAt` INTEGER,
                `generatedReportId` INTEGER
            )
            """.trimIndent()
        )
        v5Sqlite.execSQL(
            """
            CREATE TABLE `chapter_reviews` (
                `chapterId` TEXT NOT NULL,
                `chapterName` TEXT NOT NULL,
                `classLevel` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `weakTopicsJson` TEXT NOT NULL,
                `reviseTopicsJson` TEXT NOT NULL,
                `practiceQuestionsCount` INTEGER NOT NULL,
                `rawJson` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`chapterId`)
            )
            """.trimIndent()
        )
        v5Sqlite.execSQL(
            "INSERT INTO test_reports (id, title, subject, questionPaperName, answerKeyName, totalQuestions, correctCount, wrongCount, skippedCount, accuracyPercent, summaryInsight, weakTopicsJson, studyPlanJson, aiEngineUsed, testDate, createdAt) " +
                "VALUES (7, 'Pre-Migration Mock', 'Physics', 'qp.pdf', 'ak.pdf', 10, 8, 2, 0, 80.0, 'Good', '[]', '[]', 'Gemini', 1760000000000, 1760000001000)"
        )
        v5Sqlite.version = 5
        v5Sqlite.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.name)
            .allowMainThreadQueries()
            .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8)
            .build()

        val migratedReports = roomDb.examPulseDao().getAllReportsOnce()
        assertEquals(1, migratedReports.size)
        assertEquals("Pre-Migration Mock", migratedReports.first().title)
        assertEquals("rep_7", migratedReports.first().cloudId)

        val indexNames = mutableSetOf<String>()
        roomDb.openHelper.readableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type='index'"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                indexNames.add(cursor.getString(0))
            }
        }
        assertTrue(indexNames.contains("index_test_reports_testDate_createdAt"))
        assertTrue(indexNames.contains("index_test_reports_cloudId"))
        assertTrue(indexNames.contains("index_question_analyses_reportId_questionNumber"))
        assertTrue(indexNames.contains("index_chat_messages_timestamp"))
        assertTrue(indexNames.contains("index_chat_messages_cloudId"))
        assertTrue(indexNames.contains("index_analysis_queue_status_queuedAt"))
        assertTrue(indexNames.contains("index_chapter_reviews_updatedAt"))

        roomDb.close()
        dbFile.delete()
        Unit
    }

    @Test
    fun `performance - StudyMarkdownParser LruCache and atomic question cycle transaction perform cleanly`() = runBlocking {
        val sampleMarkdown = """
            ## Rotational Dynamics Summary
            - Moment of inertia of a solid sphere: ${'$'}I = \frac{2}{5}MR^2${'$'}
            - Check **angular momentum conservation** when net external torque is zero.
            1. Compute torque about COM
            2. Apply ${'$'}\tau = I\alpha${'$'}
        """.trimIndent()

        // Prime cache
        val firstBlocks = com.example.ui.components.StudyMarkdownParser.parse(sampleMarkdown)
        assertTrue(firstBlocks.size >= 4)

        val startNs = System.nanoTime()
        repeat(500) {
            val cached = com.example.ui.components.StudyMarkdownParser.parse(sampleMarkdown)
            assertEquals(firstBlocks.size, cached.size)
        }
        val markdownCached500Ms = (System.nanoTime() - startNs) / 1_000_000.0
        println("BENCHMARK_MARKDOWN cached500Ms=${"%.2f".format(markdownCached500Ms)}")

        // Verify atomic transaction updates both question and report totals consistently
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)
        val reportId = dao.saveFullReport(
            TestReportEntity(
                title = "Atomic Tx Test",
                subject = "Physics",
                questionPaperName = "qp.pdf",
                answerKeyName = "ak.pdf",
                totalQuestions = 1,
                correctCount = 0,
                wrongCount = 1,
                skippedCount = 0,
                accuracyPercent = 0.0,
                summaryInsight = "Overview",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "Gemini"
            ),
            listOf(
                com.example.data.local.QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 1,
                    markStatus = MarkStatus.WRONG,
                    topic = "Kinematics",
                    difficulty = "Medium",
                    questionSummary = "Q1 summary",
                    officialAnswer = "B",
                    explanation = "Exp"
                )
            )
        )
        repo.cycleQuestionStatusAndRecalculate(reportId, 1) // WRONG -> UNMARKED
        var updated = dao.getReportByIdOnce(reportId)!!
        assertEquals(0, updated.correctCount)
        assertEquals(0, updated.wrongCount)
        assertEquals(1, updated.skippedCount)

        repo.cycleQuestionStatusAndRecalculate(reportId, 1) // UNMARKED -> CORRECT
        updated = dao.getReportByIdOnce(reportId)!!
        assertEquals(1, updated.correctCount)
        assertEquals(100.0, updated.accuracyPercent, 0.01)
        db.close()
        Unit
    }

    @Test
    fun `performance - retryable queue count fast-path, streaming PDF share URI copy, and uncached markdown parse`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()

        // 1. Empty queue -> 0 retryable items
        assertEquals(0, dao.countRetryableQueueItems())

        val baseTime = 1_760_000_000_000L
        dao.insertQueueItem(
            com.example.data.local.AnalysisQueueEntity(
                title = "Queued",
                subject = "Physics",
                questionPaperFileName = "q1.pdf",
                questionPaperFilePath = "/tmp/q1.pdf",
                answerKeyFileName = "a1.pdf",
                answerKeyFilePath = "/tmp/a1.pdf",
                status = com.example.data.local.QueueStatus.QUEUED,
                retryCount = 0,
                queuedAt = baseTime
            )
        )
        dao.insertQueueItem(
            com.example.data.local.AnalysisQueueEntity(
                title = "Waiting Retryable",
                subject = "Chemistry",
                questionPaperFileName = "q2.pdf",
                questionPaperFilePath = "/tmp/q2.pdf",
                answerKeyFileName = "a2.pdf",
                answerKeyFilePath = "/tmp/a2.pdf",
                status = com.example.data.local.QueueStatus.WAITING_FOR_LIMITS,
                retryCount = 2,
                queuedAt = baseTime + 1
            )
        )
        dao.insertQueueItem(
            com.example.data.local.AnalysisQueueEntity(
                title = "Exhausted Waiting",
                subject = "Maths",
                questionPaperFileName = "q3.pdf",
                questionPaperFilePath = "/tmp/q3.pdf",
                answerKeyFileName = "a3.pdf",
                answerKeyFilePath = "/tmp/a3.pdf",
                status = com.example.data.local.QueueStatus.WAITING_FOR_LIMITS,
                retryCount = 6,
                queuedAt = baseTime + 2
            )
        )
        dao.insertQueueItem(
            com.example.data.local.AnalysisQueueEntity(
                title = "Completed",
                subject = "Maths",
                questionPaperFileName = "q4.pdf",
                questionPaperFilePath = "/tmp/q4.pdf",
                answerKeyFileName = "a4.pdf",
                answerKeyFilePath = "/tmp/a4.pdf",
                status = com.example.data.local.QueueStatus.COMPLETED,
                retryCount = 0,
                queuedAt = baseTime + 3
            )
        )
        assertEquals(2, dao.countRetryableQueueItems())
        db.close()

        // 2. Streaming PDF share URI copy without holding bytes in memory
        val qpBytes = "%PDF-1.4\nURI streamed question paper\n%%EOF".toByteArray()
        val akBytes = "%PDF-1.4\nURI streamed answer key\n%%EOF".toByteArray()
        val qpSource = File(context.cacheDir, "uri_only_qp.pdf").apply { writeBytes(qpBytes) }
        val akSource = File(context.cacheDir, "uri_only_ak.pdf").apply { writeBytes(akBytes) }

        val prepared = com.example.automation.GeminiAutomationBridge.preparePdfShareUris(
            context = context,
            questionPaper = com.example.ai.PdfDocumentPayload(
                uriString = qpSource.toURI().toString(),
                fileName = "uri_only_qp.pdf",
                bytes = ByteArray(0),
                cachedFilePath = null,
                sizeBytes = qpBytes.size.toLong()
            ),
            answerKey = com.example.ai.PdfDocumentPayload(
                uriString = akSource.toURI().toString(),
                fileName = "uri_only_ak.pdf",
                bytes = ByteArray(0),
                cachedFilePath = null,
                sizeBytes = akBytes.size.toLong()
            )
        )
        assertEquals(2, prepared.size)
        val copiedQp = File(File(context.cacheDir, "shared_pdfs"), "1_uri_only_qp.pdf")
        val copiedAk = File(File(context.cacheDir, "shared_pdfs"), "2_uri_only_ak.pdf")
        assertTrue(copiedQp.exists() && copiedQp.readBytes().contentEquals(qpBytes))
        assertTrue(copiedAk.exists() && copiedAk.readBytes().contentEquals(akBytes))
        qpSource.delete()
        akSource.delete()
        copiedQp.delete()
        copiedAk.delete()

        // 3. Uncached streaming markdown parse works cleanly
        val blocks = com.example.ui.components.StudyMarkdownParser.parse(
            markdown = "## Live Partial\n- Step ${'$'}E = mc^2${'$'}",
            enableCache = false
        )
        assertEquals(2, blocks.size)
        Unit
    }

    @Test
    fun `auth allows unlimited devices without eviction, filters logged-on devices, and replaceQuestionsForReport updates atomically`() = runBlocking {
        // 1. Verify no 2-device eviction limit & only active logged-on devices are shown
        val d1 = com.example.data.remote.DeviceSessionDto(docId = "dev_1", deviceId = "dev_1", active = true)
        val d2 = com.example.data.remote.DeviceSessionDto(docId = "dev_2", deviceId = "dev_2", active = true)
        val d3Inactive = com.example.data.remote.DeviceSessionDto(docId = "dev_old", deviceId = "dev_old", active = false)

        val kickOnSecond = com.example.auth.AuthSessionManager.selectSessionsToKickOnLogin(
            activeSessions = listOf(d1, d3Inactive),
            currentDeviceId = "dev_2"
        )
        assertTrue(kickOnSecond.isEmpty())

        val kickOnThird = com.example.auth.AuthSessionManager.selectSessionsToKickOnLogin(
            activeSessions = listOf(d1, d2, d3Inactive),
            currentDeviceId = "dev_3"
        )
        assertTrue(kickOnThird.isEmpty())

        val activeOnly = com.example.auth.AuthSessionManager.filterActiveLoggedInDevices(
            sessions = listOf(d1, d2, d3Inactive),
            currentDeviceId = "dev_2"
        )
        assertEquals(listOf("dev_2", "dev_1"), activeOnly.map { it.deviceId })

        val ctxForSession = ApplicationProvider.getApplicationContext<Context>()
        val sessionMgr = com.example.auth.AuthSessionManager(ctxForSession) { }
        assertFalse(sessionMgr.showScoreGraph.value)
        sessionMgr.answerGraphPermissionPrompt(true)
        assertTrue(sessionMgr.showScoreGraph.value)
        assertFalse(sessionMgr.shouldAskGraphPermission.value)
        sessionMgr.setShowScoreGraph(false)
        assertFalse(sessionMgr.showScoreGraph.value)
        sessionMgr.setShowScoreGraph(true)
        assertTrue(sessionMgr.showScoreGraph.value)

        // 2. Verify replaceQuestionsForReport replaces existing questions atomically
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val reportId = dao.saveFullReport(
            TestReportEntity(
                title = "Cloud Sync Replace",
                subject = "Physics",
                questionPaperName = "qp.pdf",
                answerKeyName = "ak.pdf",
                totalQuestions = 1,
                correctCount = 1,
                wrongCount = 0,
                skippedCount = 0,
                accuracyPercent = 100.0,
                summaryInsight = "Overview",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "Cloud Sync",
                cloudId = "cloud_rep_1"
            ),
            listOf(
                com.example.data.local.QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 1,
                    questionSummary = "Old Q1",
                    topic = "Mechanics",
                    difficulty = "Easy",
                    officialAnswer = "A",
                    markStatus = MarkStatus.CORRECT,
                    explanation = "Old exp"
                )
            )
        )
        dao.replaceQuestionsForReport(
            reportId = reportId,
            questions = listOf(
                com.example.data.local.QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 1,
                    questionSummary = "New Q1",
                    topic = "Optics",
                    difficulty = "Medium",
                    officialAnswer = "B",
                    markStatus = MarkStatus.WRONG,
                    explanation = "New exp"
                )
            )
        )
        val loaded = dao.getQuestionsForReportOnce(reportId)
        assertEquals(1, loaded.size)
        assertEquals("New Q1", loaded.first().questionSummary)
        assertEquals(MarkStatus.WRONG, loaded.first().markStatus)
        assertEquals("cloud_rep_1", dao.getReportByIdOnce(reportId)?.cloudId)
        db.close()
        Unit
    }

    @Test
    fun `migration 7 to 8 cleans duplicate reports, questions, and chat messages before enforcing unique indexes`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration_v7_to_v8_dedupe_test.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        val v7Sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v7Sqlite.execSQL(
            """
            CREATE TABLE `test_reports` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `questionPaperName` TEXT NOT NULL,
                `answerKeyName` TEXT NOT NULL,
                `totalQuestions` INTEGER NOT NULL,
                `correctCount` INTEGER NOT NULL,
                `wrongCount` INTEGER NOT NULL,
                `skippedCount` INTEGER NOT NULL,
                `accuracyPercent` REAL NOT NULL,
                `summaryInsight` TEXT NOT NULL,
                `weakTopicsJson` TEXT NOT NULL,
                `studyPlanJson` TEXT NOT NULL,
                `aiEngineUsed` TEXT NOT NULL,
                `testDate` INTEGER NOT NULL DEFAULT 0,
                `cloudId` TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        v7Sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_test_reports_testDate_createdAt` ON `test_reports` (`testDate`, `createdAt`)")
        v7Sqlite.execSQL(
            """
            CREATE TABLE `question_analyses` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `reportId` INTEGER NOT NULL,
                `questionNumber` INTEGER NOT NULL,
                `questionSummary` TEXT NOT NULL,
                `topic` TEXT NOT NULL,
                `difficulty` TEXT NOT NULL,
                `officialAnswer` TEXT NOT NULL,
                `markStatus` TEXT NOT NULL,
                `explanation` TEXT NOT NULL,
                `diagramSpec` TEXT NOT NULL DEFAULT '',
                FOREIGN KEY(`reportId`) REFERENCES `test_reports`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        v7Sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_question_analyses_reportId` ON `question_analyses` (`reportId`)")
        v7Sqlite.execSQL(
            """
            CREATE TABLE `chat_messages` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `reportId` INTEGER,
                `role` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `engineUsed` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `cloudId` TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        v7Sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_timestamp` ON `chat_messages` (`timestamp`)")
        v7Sqlite.execSQL(
            """
            CREATE TABLE `analysis_queue` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `questionPaperFileName` TEXT NOT NULL,
                `questionPaperFilePath` TEXT NOT NULL,
                `answerKeyFileName` TEXT NOT NULL,
                `answerKeyFilePath` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `userMarksJson` TEXT,
                `totalQuestions` INTEGER NOT NULL,
                `retryCount` INTEGER NOT NULL,
                `statusDetail` TEXT NOT NULL,
                `queuedAt` INTEGER NOT NULL,
                `completedAt` INTEGER,
                `generatedReportId` INTEGER
            )
            """.trimIndent()
        )
        v7Sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_analysis_queue_status_queuedAt` ON `analysis_queue` (`status`, `queuedAt`)")
        v7Sqlite.execSQL(
            """
            CREATE TABLE `chapter_reviews` (
                `chapterId` TEXT NOT NULL,
                `chapterName` TEXT NOT NULL,
                `classLevel` TEXT NOT NULL,
                `subject` TEXT NOT NULL,
                `weakTopicsJson` TEXT NOT NULL,
                `reviseTopicsJson` TEXT NOT NULL,
                `practiceQuestionsCount` INTEGER NOT NULL,
                `rawJson` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`chapterId`)
            )
            """.trimIndent()
        )
        v7Sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_reviews_updatedAt` ON `chapter_reviews` (`updatedAt`)")

        // Duplicate reports with identical cloudId and duplicate questionNumber rows on report 1
        v7Sqlite.execSQL(
            "INSERT INTO test_reports (id, title, subject, createdAt, questionPaperName, answerKeyName, totalQuestions, correctCount, wrongCount, skippedCount, accuracyPercent, summaryInsight, weakTopicsJson, studyPlanJson, aiEngineUsed, testDate, cloudId) " +
                "VALUES (1, 'AITS 01', 'Physics', 1760000001000, 'qp.pdf', 'ak.pdf', 1, 1, 0, 0, 100.0, 'Good', '[]', '[]', 'ChatGPT', 1760000000000, 'dup_cloud')"
        )
        v7Sqlite.execSQL(
            "INSERT INTO test_reports (id, title, subject, createdAt, questionPaperName, answerKeyName, totalQuestions, correctCount, wrongCount, skippedCount, accuracyPercent, summaryInsight, weakTopicsJson, studyPlanJson, aiEngineUsed, testDate, cloudId) " +
                "VALUES (2, 'AITS 01', 'Physics', 1760000002000, 'qp.pdf', 'ak.pdf', 1, 1, 0, 0, 100.0, 'Duplicate', '[]', '[]', 'ChatGPT', 1760000000000, 'dup_cloud')"
        )
        v7Sqlite.execSQL(
            "INSERT INTO question_analyses (id, reportId, questionNumber, questionSummary, topic, difficulty, officialAnswer, markStatus, explanation, diagramSpec) " +
                "VALUES (10, 1, 1, 'Q1', 'Mechanics', 'Easy', 'A', 'CORRECT', 'Exp 1', '')"
        )
        v7Sqlite.execSQL(
            "INSERT INTO question_analyses (id, reportId, questionNumber, questionSummary, topic, difficulty, officialAnswer, markStatus, explanation, diagramSpec) " +
                "VALUES (11, 1, 1, 'Q1 richer', 'Mechanics', 'Easy', 'A', 'CORRECT', 'Exp 2', '<svg viewBox=\"0 0 100 100\"><circle cx=\"50\" cy=\"50\" r=\"20\"/></svg>')"
        )
        v7Sqlite.execSQL(
            "INSERT INTO chat_messages (id, reportId, role, content, engineUsed, timestamp, cloudId) " +
                "VALUES (1, NULL, 'USER', 'Hello', 'User', 1760000000000, 'chat_dup')"
        )
        v7Sqlite.execSQL(
            "INSERT INTO chat_messages (id, reportId, role, content, engineUsed, timestamp, cloudId) " +
                "VALUES (2, NULL, 'USER', 'Hello', 'User', 1760000000000, 'chat_dup')"
        )
        v7Sqlite.version = 7
        v7Sqlite.close()

        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.name)
            .allowMainThreadQueries()
            .addMigrations(AppDatabase.MIGRATION_7_8)
            .build()

        val reports = roomDb.examPulseDao().getAllReportsOnce()
        assertEquals(1, reports.size)
        assertEquals(1L, reports.first().id)

        val questions = roomDb.examPulseDao().getQuestionsForReportOnce(1L)
        assertEquals(1, questions.size)
        assertTrue(questions.first().diagramSpec.contains("<svg"))

        val chats = roomDb.examPulseDao().getAllChatMessagesOnce()
        assertEquals(1, chats.size)
        assertEquals(1L, chats.first().id)

        roomDb.close()
        dbFile.delete()
        Unit
    }

    @Test
    fun `repository deduplicates semantic reports and chats, preserves richer diagrams on replace, and backup round-trip stays duplicate-free`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.examPulseDao()
        val repo = ExamRepository(context, dao)

        val baseReport = TestReportEntity(
            title = "Arjuna JEE (2027) - Practice Test",
            subject = "Physics, Chemistry, Mathematics",
            createdAt = 1760000001000L,
            questionPaperName = "arjuna_qp.pdf",
            answerKeyName = "arjuna_ak.pdf",
            totalQuestions = 1,
            correctCount = 1,
            wrongCount = 0,
            skippedCount = 0,
            accuracyPercent = 100.0,
            summaryInsight = "Good",
            weakTopicsJson = "[]",
            studyPlanJson = "[]",
            aiEngineUsed = "ChatGPT",
            testDate = 1760000000000L,
            cloudId = "rep_a"
        )
        val qWithSvg = com.example.data.local.QuestionAnalysisEntity(
            reportId = 0L,
            questionNumber = 1,
            questionSummary = "Find current I",
            topic = "Current Electricity",
            difficulty = "Medium",
            officialAnswer = "B",
            markStatus = MarkStatus.CORRECT,
            explanation = "Ohm's law",
            diagramSpec = "<svg viewBox=\"0 0 100 100\"><line x1=\"10\" y1=\"50\" x2=\"90\" y2=\"50\"/></svg>"
        )

        // Direct DAO inserts simulating 2 pre-existing semantic duplicates with distinct cloudIds
        val firstId = dao.saveFullReport(baseReport, listOf(qWithSvg.copy(diagramSpec = "")))
        val secondId = dao.saveFullReport(baseReport.copy(cloudId = "rep_b", createdAt = 1760000002000L), listOf(qWithSvg))
        assertTrue(firstId != secondId)
        assertEquals(2, dao.getAllReportsOnce().size)

        // Cleanup removes the duplicate and retains the richer SVG one
        val dedupeSummary = repo.deduplicateLocalDatabase()
        assertEquals(1, dedupeSummary.removedReportsCount)
        val remaining = dao.getAllReportsOnce()
        assertEquals(1, remaining.size)
        val winnerId = remaining.first().id
        assertTrue(dao.getQuestionsForReportOnce(winnerId).first().diagramSpec.contains("<svg"))

        // Duplicate detection for re-import finds the existing report
        val preview = GeminiAutomationBridge.ParsedJsonTestPreview(
            title = "Arjuna JEE (2027) - Practice Test",
            subject = "Physics, Chemistry, Mathematics",
            summaryInsight = "Updated overview",
            studyPlan = emptyList(),
            questions = listOf(
                GeminiAutomationBridge.ParsedQuestionPreview(
                    questionNumber = 1,
                    questionSummary = "Find current I",
                    topic = "Current Electricity",
                    difficulty = "Medium",
                    officialAnswer = "B",
                    explanation = "Ohm's law",
                    diagramSpec = ""
                )
            ),
            testDateMillis = 1760000000000L
        )
        val duplicateMatch = repo.findDuplicateReportForPreview(preview)
        assertNotNull(duplicateMatch)
        assertEquals(winnerId, duplicateMatch?.id)

        // Replace preserves id & existing SVG when incoming diagramSpec is empty
        repo.replaceFullReport(
            existingReportId = winnerId,
            updatedReport = baseReport.copy(title = "Arjuna JEE (2027) - Practice Test", accuracyPercent = 95.0),
            questions = listOf(qWithSvg.copy(questionSummary = "Find current I (updated)", diagramSpec = ""))
        )
        val afterReplace = dao.getAllReportsOnce()
        assertEquals(1, afterReplace.size)
        assertEquals(winnerId, afterReplace.first().id)
        val replacedQ = dao.getQuestionsForReportOnce(winnerId).first()
        assertEquals("Find current I (updated)", replacedQ.questionSummary)
        assertTrue(replacedQ.diagramSpec.contains("<svg"))

        // Chat duplicate suppression
        repo.insertChatMessage(com.example.data.local.ChatMessageEntity(reportId = winnerId, role = "USER", content = "Explain Q1", engineUsed = "User", timestamp = 5000L))
        repo.insertChatMessage(com.example.data.local.ChatMessageEntity(reportId = winnerId, role = "USER", content = "Explain Q1", engineUsed = "User", timestamp = 5005L))
        assertEquals(1, dao.getAllChatMessagesOnce().size)

        // Backup export & restore keeps cloudId and does not duplicate
        val backupJson = com.example.backup.AppBackupManager.exportFullBackupJson(context, db).getOrThrow()
        com.example.backup.AppBackupManager.restoreFullBackupJson(context, backupJson, db).getOrThrow()
        assertEquals(1, dao.getAllReportsOnce().size)
        assertEquals(1, dao.getAllChatMessagesOnce().size)
        db.close()
        Unit
    }

    @Test
    fun `exampulse diagrams json parser supports all formats and merges into preview and saved report`() = runBlocking {
        val arrayFormat = """
            ```json
            {
              "testTitle": "Electrostatics Mock",
              "diagrams": [
                { "questionNumber": 2, "diagramSpec": "<svg viewBox=\"0 0 320 220\"><circle cx=\"160\" cy=\"110\" r=\"50\"/></svg>" },
                { "questionNumber": 5, "svg": "<svg viewBox=\"0 0 320 220\"><path d=\"M20 110 L300 110\"/></svg>" }
              ]
            }
            ```
        """.trimIndent()
        val parsedArray = GeminiAutomationBridge.parseDiagramsJsonFile(arrayFormat).getOrThrow()
        assertEquals(2, parsedArray.size)
        assertTrue(parsedArray[2]?.contains("<circle") == true)
        assertTrue(parsedArray[5]?.contains("<path") == true)

        val mapFormat = """{"diagrams": {"1": "<svg viewBox='0 0 100 100'><rect x='10' y='10' width='80' height='80'/></svg>"}}"""
        val parsedMap = GeminiAutomationBridge.parseDiagramsJsonFile(mapFormat).getOrThrow()
        assertEquals(1, parsedMap.size)
        assertTrue(parsedMap[1]?.contains("<rect") == true)

        val topLevelMap = """{"3": "<svg viewBox='0 0 100 100'><line x1='0' y1='0' x2='100' y2='100'/></svg>"}"""
        val parsedTop = GeminiAutomationBridge.parseDiagramsJsonFile(topLevelMap).getOrThrow()
        assertEquals(1, parsedTop.size)

        val preview = GeminiAutomationBridge.ParsedJsonTestPreview(
            title = "Electrostatics Mock",
            subject = "Physics",
            summaryInsight = "Overview",
            studyPlan = emptyList(),
            questions = listOf(
                GeminiAutomationBridge.ParsedQuestionPreview(1, "Q1", "Gauss Law", "Medium", "A", "Exp", ""),
                GeminiAutomationBridge.ParsedQuestionPreview(2, "Q2", "Capacitor", "Hard", "C", "Exp", "")
            )
        )
        val (mergedPreview, matchedCount) = GeminiAutomationBridge.mergeDiagramsIntoPreview(preview, parsedArray)
        assertEquals(1, matchedCount)
        assertEquals("", mergedPreview.questions[0].diagramSpec)
        assertTrue(mergedPreview.questions[1].diagramSpec.contains("<circle"))

        // Also verify updateReportDiagrams on saved report in Room
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ExamRepository(context, db.examPulseDao())
        val reportId = repo.saveFullReport(
            TestReportEntity(
                title = "Electrostatics Mock",
                subject = "Physics",
                questionPaperName = "qp.pdf",
                answerKeyName = "ak.pdf",
                totalQuestions = 2,
                correctCount = 1,
                wrongCount = 1,
                skippedCount = 0,
                accuracyPercent = 50.0,
                summaryInsight = "Overview",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "ChatGPT"
            ),
            listOf(
                com.example.data.local.QuestionAnalysisEntity(reportId = 0L, questionNumber = 1, questionSummary = "Q1", topic = "Gauss Law", difficulty = "Medium", officialAnswer = "A", markStatus = MarkStatus.CORRECT, explanation = "Exp"),
                com.example.data.local.QuestionAnalysisEntity(reportId = 0L, questionNumber = 2, questionSummary = "Q2", topic = "Capacitor", difficulty = "Hard", officialAnswer = "C", markStatus = MarkStatus.WRONG, explanation = "Exp")
            )
        )
        val mergeRes = repo.updateReportDiagrams(reportId, parsedArray).getOrThrow()
        assertEquals(1, mergeRes.updatedCount)
        assertEquals(1, mergeRes.matchedCount)
        assertEquals(listOf(5), mergeRes.unmatchedQuestionNumbers)
        val savedQs = db.examPulseDao().getQuestionsForReportOnce(reportId)
        assertTrue(savedQs.first { it.questionNumber == 2 }.diagramSpec.contains("<circle"))
        db.close()
        Unit
    }

    @Test
    fun `full svg parser handles paths with curves and arcs, groups with transforms, polylines, ellipses, markers, and entities`() {
        val richSvg = """
            <svg viewBox="0 0 320 220" xmlns="http://www.w3.org/2000/svg">
              <defs>
                <marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto">
                  <path d="M 0 0 L 10 5 L 0 10 z"/>
                </marker>
              </defs>
              <g transform="translate(20, 10)" stroke="#000000" stroke-width="2">
                <path d="M10 10 L90 10 Q110 50 90 90 A20 20 0 0150 90 Z" fill="none" stroke-dasharray="5,3"/>
                <line x1="0" y1="120" x2="180" y2="120" marker-end="url(#arrow)"/>
              </g>
              <polyline points="20,180 60,165 80,195 100,180" fill="none"/>
              <polygon points="220,40 280,40 250,100" fill="#38bdf8"/>
              <ellipse cx="250" cy="160" rx="30" ry="15" stroke="#ef4444"/>
              <text x="160" y="205" text-anchor="middle">R = 10 &Omega;, 30&deg;</text>
            </svg>
        """.trimIndent()

        val parsed = DiagramSpecParser.parse(richSvg)
        assertTrue(parsed is ParsedDiagram.VectorCanvas)
        val canvas = parsed as ParsedDiagram.VectorCanvas
        assertEquals(320f / 220f, canvas.aspectRatio, 0.01f)

        val vectorPaths = canvas.primitives.filterIsInstance<DiagramPrimitive.VectorPath>()
        assertEquals(1, vectorPaths.size)
        assertTrue(vectorPaths.first().dashed)
        assertTrue(vectorPaths.first().commands.any { it is com.example.ui.components.SvgPathCommand.QuadTo })
        assertTrue(vectorPaths.first().commands.any { it is com.example.ui.components.SvgPathCommand.CubicTo })
        assertTrue(vectorPaths.first().commands.any { it is com.example.ui.components.SvgPathCommand.Close })
        // Dark ink #000000 should be adapted to bright visible PulseCyan on Midnight Cosmic canvas
        assertFalse(vectorPaths.first().strokeColor == Color.Black)

        val arrowLine = canvas.primitives.filterIsInstance<DiagramPrimitive.Line>().firstOrNull()
        assertNotNull(arrowLine)
        assertTrue(arrowLine!!.isArrow)
        // Verify group translate(20, 10) shifted x1=0 to 20/320 * 100 = 6.25
        assertEquals(6.25f, arrowLine.x1, 0.05f)

        assertTrue(canvas.primitives.any { it is DiagramPrimitive.Polyline && !it.closed })
        assertTrue(canvas.primitives.any { it is DiagramPrimitive.Polyline && it.closed })
        assertTrue(canvas.primitives.any { it is DiagramPrimitive.Ellipse })
        val label = canvas.primitives.filterIsInstance<DiagramPrimitive.Label>().firstOrNull()
        assertEquals("R = 10 Ω, 30°", label?.text)
    }
}

