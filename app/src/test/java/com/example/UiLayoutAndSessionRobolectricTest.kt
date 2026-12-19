package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthSessionState
import com.example.data.local.AppDatabase
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestReportEntity
import com.example.data.remote.CloudSyncStatus
import com.example.data.remote.DeviceSessionDto
import com.example.data.repository.ExamRepository
import com.example.ui.screens.AccountSessionSheet
import com.example.ui.screens.AnalyzeScreen
import com.example.ui.screens.ReportDetailScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.theme.ExamPulseTheme
import com.example.ui.viewmodel.AnalyzeViewModel
import com.example.ui.viewmodel.ReportsViewModel
import com.example.ui.viewmodel.ReviewViewModel
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UiLayoutAndSessionRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `account session sheet shows all logged-on devices, supports remote logout, and toggles score graph`() {
        var toggledTo: Boolean? = null
        var signedOutTarget: String? = null
        val session = AuthSessionState.Authenticated(
            uid = "u1",
            email = "student@example.com",
            displayName = "Aarav",
            currentDeviceId = "dev_phone_1",
            currentDeviceName = "Galaxy M13",
            activeDevices = listOf(
                DeviceSessionDto(docId = "dev_phone_1", deviceId = "dev_phone_1", deviceName = "Galaxy M13", active = true),
                DeviceSessionDto(docId = "dev_phone_2", deviceId = "dev_phone_2", deviceName = "Pixel 8", active = true),
                DeviceSessionDto(docId = "dev_phone_3", deviceId = "dev_phone_3", deviceName = "Tablet Tab S9", active = true),
                DeviceSessionDto(docId = "dev_old_off", deviceId = "dev_old_off", deviceName = "Old Signed Out Phone", active = false)
            )
        )

        composeRule.setContent {
            ExamPulseTheme {
                AccountSessionSheet(
                    authSession = session,
                    syncStatus = CloudSyncStatus(),
                    showScoreGraph = false,
                    onToggleScoreGraph = { toggledTo = it },
                    onSignOutDevice = { signedOutTarget = it },
                    onSignOut = { signedOutTarget = "manual_self" },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("3 Logged On").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Galaxy M13").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Pixel 8").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tablet Tab S9").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Old Signed Out Phone").assertDoesNotExist()

        composeRule.onNodeWithTag("toggle_score_graph_switch").performScrollTo().performClick()
        assertEquals(true, toggledTo)

        composeRule.onNodeWithTag("sign_out_device_dev_phone_2").performScrollTo().performClick()
        assertEquals("dev_phone_2", signedOutTarget)
    }

    @Test
    fun `analyze screen shows score graph only when showScoreGraph is enabled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ExamRepository(context, db.examPulseDao())
        val analyzeVm = AnalyzeViewModel(repo)

        composeRule.setContent {
            ExamPulseTheme {
                AnalyzeScreen(
                    viewModel = analyzeVm,
                    onReportSaved = {},
                    showScoreGraph = false
                )
            }
        }
        composeRule.onNodeWithTag("home_score_line_graph").assertDoesNotExist()
        db.close()
    }

    @Test
    fun `reports screen arranges saved test cards 2 per row`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ExamRepository(context, db.examPulseDao())
        val dao = db.examPulseDao()

        val id1 = dao.saveFullReport(
            TestReportEntity(
                title = "Mock Test Alpha Extended Longer Title",
                subject = "Physics",
                questionPaperName = "qp1.pdf",
                answerKeyName = "ak1.pdf",
                totalQuestions = 10,
                correctCount = 8,
                wrongCount = 2,
                skippedCount = 0,
                accuracyPercent = 80.0,
                summaryInsight = "Overview",
                weakTopicsJson = """[{"topic":"Rotational Motion","totalCount":5,"correctCount":2,"wrongCount":3,"skippedCount":0,"accuracyPercent":40.0}]""",
                studyPlanJson = "[]",
                aiEngineUsed = "ChatGPT"
            ),
            emptyList()
        )
        val id2 = dao.saveFullReport(
            TestReportEntity(
                title = "Mock Test Beta",
                subject = "Chemistry",
                questionPaperName = "qp2.pdf",
                answerKeyName = "ak2.pdf",
                totalQuestions = 10,
                correctCount = 9,
                wrongCount = 1,
                skippedCount = 0,
                accuracyPercent = 90.0,
                summaryInsight = "Overview",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "ChatGPT"
            ),
            emptyList()
        )

        val reportsVm = ReportsViewModel(repo)
        composeRule.setContent {
            ExamPulseTheme {
                ReportsScreen(
                    viewModel = reportsVm,
                    onOpenReport = {},
                    onGoToAnalyze = {}
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("report_card_$id1").fetchSemanticsNodes().isNotEmpty()
        }
        val b1 = composeRule.onNodeWithTag("report_card_$id1").fetchSemanticsNode().boundsInRoot
        val b2 = composeRule.onNodeWithTag("report_card_$id2").fetchSemanticsNode().boundsInRoot
        assertTrue(abs(b1.top - b2.top) < 20f)
        assertTrue(b1.left != b2.left)

        db.close()
        Unit
    }

    @Test
    fun `review screen arranges chapter cards 2 per row`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ExamRepository(context, db.examPulseDao())
        val reviewVm = ReviewViewModel(repo)

        composeRule.setContent {
            ExamPulseTheme {
                ReviewScreen(viewModel = reviewVm)
            }
        }
        val firstTwo = com.example.data.review.ChapterCatalog.chapters.take(2)
        val firstId = firstTwo[0].id
        val secondId = firstTwo[1].id
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("chapter_card_$firstId").fetchSemanticsNodes().isNotEmpty()
        }
        val b1 = composeRule.onNodeWithTag("chapter_card_$firstId").fetchSemanticsNode().boundsInRoot
        val b2 = composeRule.onNodeWithTag("chapter_card_$secondId").fetchSemanticsNode().boundsInRoot
        assertTrue(abs(b1.top - b2.top) < 20f)
        assertTrue(b1.left != b2.left)

        db.close()
        Unit
    }

    @Test
    fun `report detail screen renders cosmic analysis cards and interactive question boxes`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ExamRepository(context, db.examPulseDao())
        val dao = db.examPulseDao()

        val reportId = dao.saveFullReport(
            TestReportEntity(
                title = "11th JEE Advanced - AITS",
                subject = "Physics & Chem",
                questionPaperName = "aits_qp.pdf",
                answerKeyName = "aits_ak.pdf",
                totalQuestions = 3,
                correctCount = 1,
                wrongCount = 1,
                skippedCount = 1,
                accuracyPercent = 33.3,
                summaryInsight = "Focus on numerical accuracy in weak chapters.",
                weakTopicsJson = "[]",
                studyPlanJson = "[]",
                aiEngineUsed = "ChatGPT"
            ),
            listOf(
                QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 1,
                    questionSummary = "Projectile range check",
                    topic = "Motion in a Plane",
                    difficulty = "Medium",
                    officialAnswer = "B",
                    markStatus = MarkStatus.CORRECT,
                    explanation = "Correct range formula applied."
                ),
                QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 2,
                    questionSummary = "Kp and Kc relation",
                    topic = "Chemical Equilibrium",
                    difficulty = "Hard",
                    officialAnswer = "C",
                    markStatus = MarkStatus.WRONG,
                    explanation = "Sign error in delta n."
                ),
                QuestionAnalysisEntity(
                    reportId = 0L,
                    questionNumber = 3,
                    questionSummary = "Adiabatic expansion work",
                    topic = "Thermodynamics",
                    difficulty = "Hard",
                    officialAnswer = "A",
                    markStatus = MarkStatus.UNMARKED,
                    explanation = "Use PV^gamma = constant."
                )
            )
        )

        val reportsVm = ReportsViewModel(repo)
        composeRule.setContent {
            ExamPulseTheme {
                ReportDetailScreen(
                    reportId = reportId,
                    viewModel = reportsVm,
                    onBack = {},
                    onAskAiAboutReport = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("test_analysis_hero_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("test_analysis_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("report_detail_lazy_list")
            .performScrollToNode(hasTestTag("performance_overview_card"))
        composeRule.onNodeWithTag("performance_overview_card").assertIsDisplayed()

        composeRule.onNodeWithTag("report_detail_lazy_list")
            .performScrollToNode(hasTestTag("question_box_1"))
        composeRule.onNodeWithTag("question_box_1").assertIsDisplayed()
        composeRule.onNodeWithTag("question_box_2").assertIsDisplayed()
        composeRule.onNodeWithTag("question_box_3").performClick()

        composeRule.onNodeWithTag("report_detail_lazy_list")
            .performScrollToNode(hasTestTag("selected_question_inspector_card"))
        composeRule.onNodeWithText("Q3 • SKIPPED").assertIsDisplayed()
        composeRule.onNodeWithText("Thermodynamics • Hard").assertIsDisplayed()

        composeRule.onNodeWithTag("report_detail_lazy_list")
            .performScrollToNode(hasTestTag("topic_wise_analysis_card"))
        composeRule.onNodeWithTag("topic_wise_analysis_card").assertIsDisplayed()

        composeRule.onNodeWithTag("report_detail_lazy_list")
            .performScrollToNode(hasTestTag("key_insights_card"))
        composeRule.onNodeWithTag("key_insights_card").assertIsDisplayed()

        composeRule.onNodeWithTag("report_detail_lazy_list")
            .performScrollToNode(hasTestTag("revise_weak_topics_button"))
        composeRule.onNodeWithTag("revise_weak_topics_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ask_ai_about_report_button").assertIsDisplayed()

        db.close()
        Unit
    }
}
