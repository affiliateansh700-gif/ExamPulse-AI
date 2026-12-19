package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthSessionState
import com.example.data.local.AppDatabase
import com.example.data.local.TestReportEntity
import com.example.data.remote.CloudSyncStatus
import com.example.data.repository.ExamRepository
import com.example.ui.screens.AccountSessionSheet
import com.example.ui.theme.ExamPulseTheme
import com.example.ui.viewmodel.AnalyzeViewModel
import com.example.ui.viewmodel.AppUpdateViewModel
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateSource
import com.example.update.AppUpdateUiState
import com.example.update.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CloudFirstAndGraphGateRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class CountingUpdateSource : AppUpdateSource {
        override val currentVersionCode: Int = 1
        override val currentVersionName: String = "1.0"
        var checkCalls: Int = 0

        override suspend fun checkLatestRelease(): UpdateCheckResult {
            checkCalls++
            return UpdateCheckResult.UpToDate(null)
        }

        override suspend fun downloadApk(
            release: AppReleaseInfo,
            onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
        ): Result<File> = Result.failure(UnsupportedOperationException())

        override fun canInstallPackages(): Boolean = true
        override fun buildUnknownSourcesSettingsIntent(): Intent = Intent("test.SETTINGS")
        override fun buildInstallApkIntent(apkFile: File): Intent = Intent("test.INSTALL")
        override fun cleanupCachedUpdates() = Unit
    }

    @Test
    fun `score trend graph stays unloaded when disabled and resets immediately when turned off`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ExamRepository(context, db.examPulseDao())
            val vm = AnalyzeViewModel(repo)

            val reportsCollector = backgroundScope.launch { vm.scoreTrendReports.collect() }
            val trendCollector = backgroundScope.launch { vm.scoreTrendData.collect() }

            db.examPulseDao().insertReport(
                TestReportEntity(
                    title = "JEE Mock 1",
                    subject = "PCM",
                    createdAt = 1_700_000_000_000L,
                    questionPaperName = "qp.pdf",
                    answerKeyName = "ak.pdf",
                    totalQuestions = 10,
                    correctCount = 7,
                    wrongCount = 2,
                    skippedCount = 1,
                    accuracyPercent = 70.0,
                    summaryInsight = "Solid mock performance",
                    weakTopicsJson = "[]",
                    studyPlanJson = "[]",
                    aiEngineUsed = "Cloud AI"
                )
            )
            advanceUntilIdle()

            // Hidden by default -> zero trend reports / points loaded.
            assertTrue(vm.scoreTrendReports.value.isEmpty())
            assertTrue(vm.scoreTrendData.value.points.isEmpty())

            // Enabling graph loads the trend data.
            vm.setScoreGraphEnabled(true)
            var waited = 0
            while (vm.scoreTrendData.value.points.isEmpty() && waited < 40) {
                Thread.sleep(25L)
                waited++
            }
            assertEquals(1, vm.scoreTrendReports.value.size)
            assertEquals(1, vm.scoreTrendData.value.points.size)

            // Disabling graph clears trend state again promptly.
            vm.setScoreGraphEnabled(false)
            var resetWaited = 0
            while ((vm.scoreTrendReports.value.isNotEmpty() || vm.scoreTrendData.value.points.isNotEmpty()) && resetWaited < 40) {
                Thread.sleep(25L)
                resetWaited++
            }
            assertTrue(vm.scoreTrendReports.value.isEmpty())
            assertTrue(vm.scoreTrendData.value.points.isEmpty())

            reportsCollector.cancel()
            trendCollector.cancel()
        } finally {
            db.close()
        }
    }

    @Test
    fun `update viewmodel stays idle without auto-checking until user opens update dialog`() = runTest {
        val source = CountingUpdateSource()
        val vm = AppUpdateViewModel(source)

        assertTrue(vm.uiState.value is AppUpdateUiState.Idle)
        assertFalse(vm.hasAvailableUpdate.value)
        assertEquals(0, source.checkCalls)

        vm.openUpdateDialog()
        advanceUntilIdle()
        assertEquals(1, source.checkCalls)
        assertTrue(vm.uiState.value is AppUpdateUiState.UpToDate)
    }

    @Test
    fun `account session sheet displays on-open sync badge and invokes onSyncNow`() {
        var syncClicks = 0
        val session = AuthSessionState.Authenticated(
            uid = "u_sync",
            email = "sync@example.com",
            displayName = "Riya",
            currentDeviceId = "dev_1",
            currentDeviceName = "Pixel 9"
        )

        composeRule.setContent {
            ExamPulseTheme {
                AccountSessionSheet(
                    authSession = session,
                    syncStatus = CloudSyncStatus(activeUid = "u_sync", isSyncing = false, lastSyncedAt = 0L),
                    showScoreGraph = false,
                    onToggleScoreGraph = {},
                    onSignOutDevice = {},
                    onSyncNow = { syncClicks++ },
                    onSignOut = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("On-Open Sync").assertIsDisplayed()
        composeRule.onNodeWithText("Cloud Live").assertDoesNotExist()
        composeRule.onNodeWithTag("sync_now_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, syncClicks)
    }
}
