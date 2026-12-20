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
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthSessionState
import com.example.data.remote.CloudSyncStatus
import com.example.ui.components.AppUpdateModal
import com.example.ui.components.UpdateTopBarPillAction
import com.example.ui.screens.AccountSessionSheet
import com.example.ui.theme.ExamPulseTheme
import com.example.ui.viewmodel.AppUpdateSideEffect
import com.example.ui.viewmodel.AppUpdateViewModel
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateSource
import com.example.update.AppUpdateUiState
import com.example.update.FirebaseAppUpdateRepository
import com.example.update.ParsedReleaseConfig
import com.example.update.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class AppUpdateRobolectricTest {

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

    private class FakeAppUpdateSource(
        private val context: Context,
        override val currentVersionCode: Int = 1,
        override val currentVersionName: String = "1.0",
        var checkResult: UpdateCheckResult = UpdateCheckResult.NotConfigured(),
        var installPermissionGranted: Boolean = true,
        var downloadShouldSucceed: Boolean = true
    ) : AppUpdateSource {
        var cleanupCalls = 0

        override suspend fun checkLatestRelease(): UpdateCheckResult = checkResult

        override suspend fun downloadApk(
            release: AppReleaseInfo,
            onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
        ): Result<File> {
            onProgress(512_000L, 1_024_000L)
            onProgress(1_024_000L, 1_024_000L)
            if (!downloadShouldSucceed) {
                return Result.failure(IllegalStateException("Network interrupted"))
            }
            val file = File(context.cacheDir, "fake_update_v${release.latestVersionCode}.apk")
            file.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
            return Result.success(file)
        }

        override fun canInstallPackages(): Boolean = installPermissionGranted

        override fun buildUnknownSourcesSettingsIntent(): Intent = Intent("test.UNKNOWN_SOURCES")

        override fun buildInstallApkIntent(apkFile: File): Intent = Intent("test.INSTALL_APK")

        override fun cleanupCachedUpdates() {
            cleanupCalls++
        }
    }

    @Test
    fun `https url validator rejects insecure or blank urls and accepts https`() {
        assertTrue(FirebaseAppUpdateRepository.isValidHttpsApkUrl("https://example.com/app-release.apk"))
        assertFalse(FirebaseAppUpdateRepository.isValidHttpsApkUrl("http://example.com/app-release.apk"))
        assertFalse(FirebaseAppUpdateRepository.isValidHttpsApkUrl("file:///sdcard/app.apk"))
        assertFalse(FirebaseAppUpdateRepository.isValidHttpsApkUrl(""))
    }

    @Test
    fun `viewmodel detects available update, downloads apk, and emits installer side effect`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val release = AppReleaseInfo(
            latestVersionCode = 2,
            latestVersionName = "1.1",
            apkUrl = "https://example.com/exampulse-v1.1.apk",
            releaseNotes = "Improved self-update flow",
            fileSizeBytes = 1_024_000L
        )
        val fakeSource = FakeAppUpdateSource(
            context = context,
            checkResult = UpdateCheckResult.UpdateAvailable(release),
            installPermissionGranted = true
        )
        val vm = AppUpdateViewModel(fakeSource)

        val effects = mutableListOf<AppUpdateSideEffect>()
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffects.collect { effects.add(it) }
        }

        vm.checkInBackgroundIfNeeded("uid_1")
        assertTrue(vm.hasAvailableUpdate.value)

        vm.openUpdateDialog()
        assertTrue(vm.showUpdateDialog.value)
        assertTrue(vm.uiState.value is AppUpdateUiState.UpdateAvailable)

        vm.startDownloadAndInstall(release)
        val state = vm.uiState.value
        assertTrue(state is AppUpdateUiState.ReadyToInstall)
        assertFalse((state as AppUpdateUiState.ReadyToInstall).needsUnknownSourcesPermission)
        assertEquals(1, effects.size)
        assertTrue(effects.first() is AppUpdateSideEffect.LaunchPackageInstaller)

        collectJob.cancel()
    }

    @Test
    fun `viewmodel requests unknown sources permission first then launches installer once granted`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val release = AppReleaseInfo(
            latestVersionCode = 3,
            latestVersionName = "1.2",
            apkUrl = "https://example.com/exampulse-v1.2.apk"
        )
        val fakeSource = FakeAppUpdateSource(
            context = context,
            checkResult = UpdateCheckResult.UpdateAvailable(release),
            installPermissionGranted = false
        )
        val vm = AppUpdateViewModel(fakeSource)

        val effects = mutableListOf<AppUpdateSideEffect>()
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffects.collect { effects.add(it) }
        }

        vm.startDownloadAndInstall(release)
        val stateBefore = vm.uiState.value as AppUpdateUiState.ReadyToInstall
        assertTrue(stateBefore.needsUnknownSourcesPermission)
        assertEquals(AppUpdateSideEffect.RequestUnknownSourcesPermission, effects.last())

        // User enables "Allow from this source" and returns to app
        fakeSource.installPermissionGranted = true
        vm.onUnknownSourcesSettingsResult()

        val stateAfter = vm.uiState.value as AppUpdateUiState.ReadyToInstall
        assertFalse(stateAfter.needsUnknownSourcesPermission)
        assertTrue(effects.last() is AppUpdateSideEffect.LaunchPackageInstaller)

        collectJob.cancel()
    }

    @Test
    fun `top bar update pill has 48dp touch target, shows badge when update available, and handles tap`() {
        var clicked = false
        composeRule.setContent {
            ExamPulseTheme {
                UpdateTopBarPillAction(
                    hasUpdate = true,
                    isDownloading = false,
                    onClick = { clicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("home_update_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeRule.onNodeWithTag("home_update_badge_dot", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(clicked)
    }

    @Test
    fun `update modal shows release notes and triggers download action`() {
        var startedRelease: AppReleaseInfo? = null
        val release = AppReleaseInfo(
            latestVersionCode = 2,
            latestVersionName = "1.1",
            apkUrl = "https://example.com/exampulse-v1.1.apk",
            releaseNotes = "Self-update support & UI improvements",
            fileSizeBytes = 5_242_880L
        )

        composeRule.setContent {
            ExamPulseTheme {
                AppUpdateModal(
                    state = AppUpdateUiState.UpdateAvailable(
                        currentVersionName = "1.0",
                        currentVersionCode = 1,
                        release = release
                    ),
                    onCheckAgain = {},
                    onStartDownload = { startedRelease = it },
                    onCancelDownload = {},
                    onInstallOrAllowPermission = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("update_available_card").assertIsDisplayed()
        composeRule.onNodeWithText("Self-update support & UI improvements").assertIsDisplayed()
        composeRule.onNodeWithTag("update_download_button").performClick()
        assertEquals(release, startedRelease)
    }

    @Test
    fun `release field parser supports console variants, numeric strings, and explains invalid fields`() {
        val valid = FirebaseAppUpdateRepository.parseReleaseFields(
            mapOf(
                "versionCode" to "3",
                "version_name" to "1.3",
                "downloadUrl" to "https://example.com/app-v1.3.apk",
                "notes" to "Faster cloud sync",
                "fileSizeBytes" to "2048000",
                "mandatory" to "true"
            )
        )
        assertTrue(valid is ParsedReleaseConfig.Valid)
        val rel = (valid as ParsedReleaseConfig.Valid).release
        assertEquals(3, rel.latestVersionCode)
        assertEquals("1.3", rel.latestVersionName)
        assertEquals("https://example.com/app-v1.3.apk", rel.apkUrl)
        assertEquals("Faster cloud sync", rel.releaseNotes)
        assertEquals(2048000L, rel.fileSizeBytes)
        assertTrue(rel.mandatory)

        val missingCode = FirebaseAppUpdateRepository.parseReleaseFields(
            mapOf("apkUrl" to "https://example.com/app.apk")
        )
        assertTrue(missingCode is ParsedReleaseConfig.Invalid)
        assertTrue((missingCode as ParsedReleaseConfig.Invalid).reason.contains("latestVersionCode"))

        val badScheme = FirebaseAppUpdateRepository.parseReleaseFields(
            mapOf("latestVersionCode" to 2, "apkUrl" to "http://insecure.example.com/app.apk")
        )
        assertTrue(badScheme is ParsedReleaseConfig.Invalid)
        assertTrue((badScheme as ParsedReleaseConfig.Invalid).reason.contains("https://"))
    }

    @Test
    fun `direct download rewriter normalizes google drive and dropbox links`() {
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQr&export=download&confirm=t",
            FirebaseAppUpdateRepository.resolveDirectDownloadUrl(
                "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view?usp=sharing"
            )
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1ZyXwVuTsRqPoNmLkJi&export=download&confirm=t",
            FirebaseAppUpdateRepository.resolveDirectDownloadUrl(
                "https://drive.google.com/open?id=1ZyXwVuTsRqPoNmLkJi"
            )
        )
        val dropboxResolved = FirebaseAppUpdateRepository.resolveDirectDownloadUrl(
            "https://www.dropbox.com/scl/fi/abc123/app.apk?rlkey=xyz&dl=0"
        )
        assertTrue(dropboxResolved.contains("dl=1"))
        assertFalse(dropboxResolved.contains("dl=0"))
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1l-GUsjt0cLAFzW7xEvh58_v2yy0Ce8Z9&export=download&confirm=t",
            FirebaseAppUpdateRepository.resolveDirectDownloadUrl(
                FirebaseAppUpdateRepository.DEFAULT_RELEASE_APK_URL
            )
        )
    }

    @Test
    fun `update modal shows copyable config json when unconfigured`() {
        composeRule.setContent {
            ExamPulseTheme {
                AppUpdateModal(
                    state = AppUpdateUiState.NotConfigured(
                        currentVersionName = "1.0",
                        currentVersionCode = 1,
                        reason = "Document \"app_config/latest_release\" does not exist yet in this Firestore database.",
                        documentMissing = true
                    ),
                    onCheckAgain = {},
                    onStartDownload = {},
                    onCancelDownload = {},
                    onInstallOrAllowPermission = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("update_not_configured_card").assertIsDisplayed()
        composeRule.onNodeWithText("Release config not created yet").assertIsDisplayed()
        composeRule.onNodeWithTag("update_copy_config_button")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("Copied JSON Template")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `update modal shows browser fallback button on error with https url`() {
        var openedUrl: String? = null
        composeRule.setContent {
            ExamPulseTheme {
                AppUpdateModal(
                    state = AppUpdateUiState.Error(
                        currentVersionName = "1.0",
                        currentVersionCode = 1,
                        message = "This link returned a web page instead of an APK file.",
                        fallbackBrowserUrl = "https://github.com/org/repo/releases/latest"
                    ),
                    onCheckAgain = {},
                    onStartDownload = {},
                    onCancelDownload = {},
                    onInstallOrAllowPermission = {},
                    onOpenBrowserUrl = { openedUrl = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("update_open_browser_button")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("https://github.com/org/repo/releases/latest", openedUrl)
    }

    @Test
    fun `case-insensitive fields, versionName fallback, sha256 normalization, and drive confirm url work`() {
        val parsed = FirebaseAppUpdateRepository.parseReleaseFields(
            fields = mapOf(
                "LatestVersionName" to "1.2.0",
                "ApkURL" to "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view?usp=sharing",
                "SHA256" to "sha256:AA:BB-CC DD"
            ),
            currentVersionCode = 1,
            currentVersionName = "1.0"
        )
        assertTrue(parsed is ParsedReleaseConfig.Valid)
        val release = (parsed as ParsedReleaseConfig.Valid).release
        assertEquals(2, release.latestVersionCode)
        assertEquals("1.2.0", release.latestVersionName)
        assertEquals("aabbccdd", release.sha256)

        assertTrue(FirebaseAppUpdateRepository.compareVersionNames("1.2", "1.10") < 0)
        assertTrue(FirebaseAppUpdateRepository.compareVersionNames("2.0", "1.9.9") > 0)

        val confirmHtml = """
            <form id="download-form" action="https://drive.usercontent.google.com/download">
              <input type="hidden" name="id" value="1AbCdEfGhIjKlMnOpQr">
              <input type="hidden" name="confirm" value="t">
              <input type="hidden" name="uuid" value="abcd-1234-efgh">
            </form>
        """.trimIndent()
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQr&export=download&confirm=t&uuid=abcd-1234-efgh",
            FirebaseAppUpdateRepository.extractGoogleDriveConfirmUrl(
                confirmHtml,
                "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view"
            )
        )
    }

    @Test
    fun `viewmodel manual direct apk url validates https and launches installer`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeSource = FakeAppUpdateSource(
            context = context,
            installPermissionGranted = true
        )
        val vm = AppUpdateViewModel(fakeSource)
        val effects = mutableListOf<AppUpdateSideEffect>()
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffects.collect { effects.add(it) }
        }

        vm.startManualApkUpdate("http://insecure.example.com/app.apk")
        assertTrue(vm.uiState.value is AppUpdateUiState.Error)

        vm.startManualApkUpdate("https://example.com/exampulse-new.apk")
        assertTrue(vm.uiState.value is AppUpdateUiState.ReadyToInstall)
        assertTrue(effects.last() is AppUpdateSideEffect.LaunchPackageInstaller)
        collectJob.cancel()
    }

    @Test
    fun `update modal shows developer credit and manual direct apk link input when unconfigured`() {
        var submittedUrl: String? = null
        composeRule.setContent {
            ExamPulseTheme {
                AppUpdateModal(
                    state = AppUpdateUiState.NotConfigured(
                        currentVersionName = "1.0",
                        currentVersionCode = 1
                    ),
                    onCheckAgain = {},
                    onStartDownload = {},
                    onCancelDownload = {},
                    onInstallOrAllowPermission = {},
                    onManualUrlDownload = { submittedUrl = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("update_developer_credit").assertIsDisplayed()
        composeRule.onNodeWithText("AnshSoni Developer").assertIsDisplayed()
        composeRule.onNodeWithTag("update_manual_url_input")
            .performScrollTo()
            .performTextClearance()
        composeRule.onNodeWithTag("update_manual_url_input")
            .performTextInput("https://example.com/exampulse-v2.apk")
        composeRule.onNodeWithTag("update_manual_download_button")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("https://example.com/exampulse-v2.apk", submittedUrl)
    }

    @Test
    fun `parseReleaseFields parses optional Windows exe fields case-insensitively and ignores bad url`() {
        val parsed = FirebaseAppUpdateRepository.parseReleaseFields(
            fields = mapOf(
                "latestVersionCode" to 2,
                "latestVersionName" to "1.1",
                "apkUrl" to "https://example.com/app.apk",
                "windows_exe_url" to "https://github.com/user/repo/releases/latest/download/ExamPulse-AI-Setup.exe",
                "windows_version_name" to "1.0.5",
                "windows_notes" to "Windows desktop companion",
                "windows_file_size_bytes" to "78643200"
            )
        )
        assertTrue(parsed is ParsedReleaseConfig.Valid)
        val rel = (parsed as ParsedReleaseConfig.Valid).release
        assertTrue(rel.hasWindowsExe())
        assertEquals("https://github.com/user/repo/releases/latest/download/ExamPulse-AI-Setup.exe", rel.windowsExeUrl)
        assertEquals("1.0.5", rel.windowsVersionName)
        assertEquals("Windows desktop companion", rel.windowsNotes)
        assertEquals(78643200L, rel.windowsFileSizeBytes)

        val badWin = FirebaseAppUpdateRepository.parseReleaseFields(
            fields = mapOf(
                "latestVersionCode" to 2,
                "apkUrl" to "https://example.com/app.apk",
                "windowsExeUrl" to "http://insecure.example.com/setup.exe"
            )
        )
        assertTrue(badWin is ParsedReleaseConfig.Valid)
        assertFalse((badWin as ParsedReleaseConfig.Valid).release.hasWindowsExe())

        assertEquals(null, FirebaseAppUpdateRepository.resolveWindowsDownloadUrl("http://insecure.example.com/a.exe"))
        assertEquals(null, FirebaseAppUpdateRepository.resolveWindowsDownloadUrl("javascript:alert(1)"))
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQr&export=download&confirm=t",
            FirebaseAppUpdateRepository.resolveWindowsDownloadUrl(
                "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view?usp=sharing"
            )
        )
    }

    @Test
    fun `update modal triggers onDownloadWindowsExe with resolved url when configured`() {
        var openedUrl: String? = null
        val release = AppReleaseInfo(
            latestVersionCode = 2,
            latestVersionName = "1.1",
            apkUrl = "https://example.com/app.apk",
            windowsExeUrl = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view?usp=sharing",
            windowsVersionName = "1.0.0",
            windowsNotes = "Desktop release"
        )
        composeRule.setContent {
            ExamPulseTheme {
                AppUpdateModal(
                    state = AppUpdateUiState.UpdateAvailable(
                        currentVersionName = "1.0",
                        currentVersionCode = 1,
                        release = release
                    ),
                    onCheckAgain = {},
                    onStartDownload = {},
                    onCancelDownload = {},
                    onInstallOrAllowPermission = {},
                    onDownloadWindowsExe = { openedUrl = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("windows_exe_download_button")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQr&export=download&confirm=t",
            openedUrl
        )
    }

    @Test
    fun `account session sheet displays download for windows button and invokes callback`() {
        var clicked = false
        composeRule.setContent {
            ExamPulseTheme {
                AccountSessionSheet(
                    authSession = AuthSessionState.Authenticated(
                        uid = "uid-1",
                        email = "student@example.com",
                        displayName = "Test Student",
                        currentDeviceId = "dev-1",
                        currentDeviceName = "Pixel 8",
                        activeDevices = emptyList()
                    ),
                    syncStatus = CloudSyncStatus(),
                    showScoreGraph = false,
                    onToggleScoreGraph = {},
                    onSignOutDevice = {},
                    onOpenWindowsDownload = { clicked = true },
                    onSignOut = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("account_download_windows_button")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(clicked)
    }
}

