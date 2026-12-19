package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestReportEntity
import com.example.data.repository.ExamRepository
import com.example.export.CloudQuestionWeaknessNote
import com.example.export.CloudWeaknessSummary
import com.example.export.PdfExportScope
import com.example.export.PdfExportUiState
import com.example.export.WeaknessReportPdfGenerator
import com.example.export.WeaknessSummaryCloudGenerator
import com.example.ui.components.ReportExportPdfSheet
import com.example.ui.theme.ExamPulseTheme
import com.example.ui.viewmodel.ReportDetailUiState
import com.example.ui.viewmodel.ReportsViewModel
import android.graphics.Bitmap
import android.graphics.Canvas
import com.example.export.PdfDocumentBackend
import com.example.export.PdfPageSession
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CloudPdfExportRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var originalBackendFactory: () -> PdfDocumentBackend

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        originalBackendFactory = WeaknessReportPdfGenerator.documentBackendFactory
        WeaknessReportPdfGenerator.documentBackendFactory = { FakePdfDocumentBackend() }
    }

    @After
    fun tearDown() {
        WeaknessReportPdfGenerator.documentBackendFactory = originalBackendFactory
        Dispatchers.resetMain()
    }

    private class FakePdfDocumentBackend : PdfDocumentBackend {
        private var finishedPages = 0
        private val bitmaps = mutableListOf<Bitmap>()

        override fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageSession {
            val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bitmaps.add(bitmap)
            val pageCanvas = Canvas(bitmap)
            return object : PdfPageSession {
                override val canvas: Canvas = pageCanvas
            }
        }

        override fun finishPage(page: PdfPageSession) {
            finishedPages++
        }

        override fun writeTo(outputStream: OutputStream) {
            val payload = "%PDF-1.4\n% ExamPulse JVM Test PDF ($finishedPages pages)\n%%EOF\n"
                .padEnd(256, ' ')
                .toByteArray(Charsets.UTF_8)
            outputStream.write(payload)
        }

        override fun close() {
            bitmaps.forEach { it.recycle() }
            bitmaps.clear()
        }
    }

    private fun sampleReport() = TestReportEntity(
        id = 10L,
        title = "JEE Mains Full Mock 4",
        subject = "PCM",
        questionPaperName = "mock4_qp.pdf",
        answerKeyName = "mock4_ak.pdf",
        totalQuestions = 3,
        correctCount = 1,
        wrongCount = 1,
        skippedCount = 1,
        accuracyPercent = 33.3,
        summaryInsight = "Needs work in Rotational Motion and Thermodynamics.",
        weakTopicsJson = "[]",
        studyPlanJson = "[]",
        aiEngineUsed = "Cloud AI (Gemini)"
    )

    private fun sampleQuestions() = listOf(
        QuestionAnalysisEntity(
            id = 1L,
            reportId = 10L,
            questionNumber = 1,
            questionSummary = "Find angular acceleration of a uniform disc under torque 10 N·m.",
            topic = "Rotational Motion",
            difficulty = "Hard",
            officialAnswer = "B",
            markStatus = MarkStatus.WRONG,
            explanation = "Use τ = Iα with I = ½MR²."
        ),
        QuestionAnalysisEntity(
            id = 2L,
            reportId = 10L,
            questionNumber = 2,
            questionSummary = "Calculate isothermal expansion work for 1 mole of ideal gas.",
            topic = "Thermodynamics",
            difficulty = "Medium",
            officialAnswer = "C",
            markStatus = MarkStatus.UNMARKED,
            explanation = "W = nRT ln(V₂/V₁)."
        ),
        QuestionAnalysisEntity(
            id = 3L,
            reportId = 10L,
            questionNumber = 3,
            questionSummary = "Derivative of sin(x²) with respect to x.",
            topic = "Differentiation",
            difficulty = "Easy",
            officialAnswer = "2x cos(x²)",
            markStatus = MarkStatus.CORRECT,
            explanation = "Apply chain rule directly."
        )
    )

    private fun sampleSummary() = CloudWeaknessSummary(
        executiveSummary = "You solved basic calculus smoothly, while torque and gas-law questions accounted for all lost marks.",
        topFocusAreas = listOf("Rotational Motion moment of inertia", "Isothermal vs adiabatic work"),
        revisionStrategy = listOf("Drill 10 torque problems", "Revise thermodynamic process formulas"),
        questionNotes = listOf(
            CloudQuestionWeaknessNote(1, "Missed the ½ factor in disc inertia.", "Write standard I formulas before solving."),
            CloudQuestionWeaknessNote(2, "Skipped a direct ideal gas formula item.", "Memorize log values for ln 2 and ln 3.")
        )
    )

    @Test
    fun `pdf generator writes valid pdf file and builds fileprovider share intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = WeaknessReportPdfGenerator.generatePdf(
            context = context,
            report = sampleReport(),
            questions = sampleQuestions(),
            scope = PdfExportScope.WEAK_ONLY,
            summary = sampleSummary()
        )

        assertTrue(result.file.exists())
        assertTrue(result.fileSizeBytes > 100L)
        assertEquals(2, result.questionCount)
        assertTrue(result.pageCount >= 1)

        val header = result.file.inputStream().use { input ->
            val buf = ByteArray(5)
            val n = input.read(buf)
            if (n > 0) String(buf, 0, n) else ""
        }
        assertTrue("Expected %PDF- header but found '$header'", header.startsWith("%PDF-"))

        val chooser = WeaknessReportPdfGenerator.buildSharePdfIntent(context, result.file, sampleReport().title)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val target = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals(Intent.ACTION_SEND, target?.action)
        assertEquals("application/pdf", target?.type)
        assertTrue(((target?.flags ?: 0) and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun `reports viewmodel transitions to ready on cloud success and surfaces real errors on failure`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ExamRepository(context, db.examPulseDao())
            val detail = ReportDetailUiState(report = sampleReport(), questions = sampleQuestions())

            val successVm = ReportsViewModel(
                examRepository = repo,
                weaknessSummaryGenerator = WeaknessSummaryCloudGenerator { _, _, _, onStatus ->
                    onStatus?.invoke("Summarizing in cloud…")
                    Result.success(sampleSummary())
                }
            )
            successVm.generatePdfReport(context, detail, PdfExportScope.WEAK_ONLY)
            var waited = 0
            while (successVm.pdfExportState.value !is PdfExportUiState.Ready && waited < 60) {
                Thread.sleep(25L)
                waited++
            }
            val ready = successVm.pdfExportState.value as PdfExportUiState.Ready
            assertEquals(2, ready.questionCount)
            assertTrue(ready.pdfFile.exists())

            val failureVm = ReportsViewModel(
                examRepository = repo,
                weaknessSummaryGenerator = WeaknessSummaryCloudGenerator { _, _, _, _ ->
                    Result.failure(IllegalStateException("Cloud AI rate limit reached"))
                }
            )
            failureVm.generatePdfReport(context, detail, PdfExportScope.WEAK_ONLY)
            advanceUntilIdle()
            val error = failureVm.pdfExportState.value as PdfExportUiState.Error
            assertEquals("Cloud AI rate limit reached", error.message)
        } finally {
            db.close()
        }
    }

    @Test
    fun `export pdf sheet triggers share and print actions with 48dp touch targets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dummyFile = File(context.cacheDir, "dummy_summary.pdf").apply { writeText("%PDF-1.4") }
        var shared = false
        var printed = false

        composeRule.setContent {
            ExamPulseTheme {
                ReportExportPdfSheet(
                    reportTitle = "JEE Mains Full Mock 4",
                    weakQuestionsCount = 2,
                    totalQuestionsCount = 3,
                    state = PdfExportUiState.Ready(
                        pdfFile = dummyFile,
                        scope = PdfExportScope.WEAK_ONLY,
                        summary = sampleSummary(),
                        questionCount = 2,
                        pageCount = 1,
                        fileSizeBytes = 12_288L
                    ),
                    onGenerate = {},
                    onShare = { shared = true },
                    onPrint = { printed = true },
                    onReset = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("PDF Ready to Share or Print").assertIsDisplayed()
        composeRule.onNodeWithTag("share_pdf_button")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("print_pdf_button")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertTrue(shared)
        assertTrue(printed)
    }
}
