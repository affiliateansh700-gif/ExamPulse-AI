package com.example

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import com.example.ui.icons.AppIcons
import com.example.ui.icons.Assessment
import com.example.ui.icons.AssessmentOutlined
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.AutoAwesomeOutlined
import com.example.ui.icons.DocumentScanner
import com.example.ui.icons.DocumentScannerOutlined
import com.example.ui.icons.MenuBook
import com.example.ui.icons.MenuBookOutlined
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.components.AppUpdateModal
import com.example.ui.components.AutoSizeText
import com.example.ui.components.ExamPulseWaveLogo
import com.example.ui.components.ExamPulseWordmark
import com.example.ui.components.UpdateTopBarPillAction
import com.example.ui.components.cosmicBackground
import com.example.ui.components.rememberNeonBorderBrush
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.VividPurple
import com.example.ai.ensureFirebaseAndAppCheckInitialized
import com.example.auth.AuthSessionState
import com.example.automation.GeminiAutomationBridge
import com.example.reminder.SundayReminderManager
import com.example.ui.screens.AccountSessionSheet
import com.example.ui.screens.AnalyzeScreen
import com.example.ui.screens.AskAiScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ReportDetailScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.ExamPulseTheme
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.AnalyzeViewModel
import com.example.ui.viewmodel.AppUpdateSideEffect
import com.example.ui.viewmodel.AppUpdateViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ReportsViewModel
import com.example.ui.viewmodel.ReviewViewModel
import com.example.ui.viewmodel.StudyChatViewModel
import com.example.update.AppUpdateUiState
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val ROUTE_ANALYZE = "analyze"
internal const val ROUTE_REPORTS = "reports"
internal const val ROUTE_REPORT_DETAIL = "report_detail/{reportId}"
internal const val ROUTE_REVIEW = "review"
internal const val ROUTE_ASK_AI = "ask_ai"

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_NAVIGATE_TAB = "extra_navigate_tab"
    }

    private val incomingSharedTextState = mutableStateOf<String?>(null)
    private val pendingNavigateTabState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        handleSendIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val container = AppContainer.getInstance(applicationContext)
        val appCtx = applicationContext
        val launchIntent = intent
        lifecycleScope.launch(Dispatchers.IO) {
            ensureFirebaseAndAppCheckInitialized(appCtx, launchIntent)
            runCatching { SundayReminderManager.createNotificationChannel(appCtx) }
        }

        setContent {
            ExamPulseTheme {
                ExamPulseRootApp(
                    container = container,
                    incomingSharedText = incomingSharedTextState.value,
                    onClearSharedText = { incomingSharedTextState.value = null },
                    pendingNavigateTab = pendingNavigateTabState.value,
                    onClearNavigateTab = { pendingNavigateTabState.value = null }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (com.example.automation.AutoPilotCoordinator.status.value.isActive) {
            runCatching {
                com.example.automation.AutoPilotCoordinator.refreshAccessibilityStatusAsync(applicationContext)
                com.example.automation.AutoPilotCoordinator.checkClipboardOnResume(applicationContext)
                com.example.automation.AutoPilotCoordinator.scanWatchedFolderOnce(applicationContext)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSendIntent(intent)
    }

    private fun handleSendIntent(intent: Intent?) {
        val navTab = intent?.getStringExtra(EXTRA_NAVIGATE_TAB)
        if (!navTab.isNullOrBlank()) {
            pendingNavigateTabState.value = navTab
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) {
                incomingSharedTextState.value = text
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamPulseRootApp(
    container: AppContainer,
    incomingSharedText: String? = null,
    onClearSharedText: () -> Unit = {},
    pendingNavigateTab: String? = null,
    onClearNavigateTab: () -> Unit = {}
) {
    val navController = rememberNavController()
    var showAccountSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val rootViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current)
    val authViewModel: AuthViewModel = viewModel(
        viewModelStoreOwner = rootViewModelStoreOwner,
        factory = AuthViewModel.Factory(container.authSessionManager, container.cloudSyncRepository)
    )
    val appUpdateViewModel: AppUpdateViewModel = viewModel(
        viewModelStoreOwner = rootViewModelStoreOwner,
        factory = AppUpdateViewModel.Factory(container.appUpdateRepository)
    )
    val sessionState by authViewModel.sessionState.collectAsStateWithLifecycle()
    val syncStatus by authViewModel.syncStatus.collectAsStateWithLifecycle()
    val showScoreGraph by authViewModel.showScoreGraph.collectAsStateWithLifecycle()
    val shouldAskGraphPermission by authViewModel.shouldAskGraphPermission.collectAsStateWithLifecycle()
    val deviceManagementError by authViewModel.deviceManagementError.collectAsStateWithLifecycle()
    val updateUiState by appUpdateViewModel.uiState.collectAsStateWithLifecycle()
    val hasAvailableUpdate by appUpdateViewModel.hasAvailableUpdate.collectAsStateWithLifecycle()
    val showUpdateDialog by appUpdateViewModel.showUpdateDialog.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        authViewModel.initialize(context)
    }

    LaunchedEffect(sessionState) {
        when (sessionState) {
            is AuthSessionState.SignedOut -> {
                appUpdateViewModel.resetOnSignOut()
            }
            is AuthSessionState.Authenticated, AuthSessionState.Checking -> Unit
        }
    }

    when (val auth = sessionState) {
        AuthSessionState.Checking -> {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MidnightBg
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = PulseCyan)
                }
            }
            return
        }
        is AuthSessionState.SignedOut -> {
            AuthScreen(
                state = auth,
                onGoogleSignIn = { authViewModel.signInWithGoogle(context) },
                onDismissBanner = { authViewModel.clearSignedOutBanner() }
            )
            return
        }
        is AuthSessionState.Authenticated -> Unit
    }

    val authenticatedState = sessionState as AuthSessionState.Authenticated

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        appUpdateViewModel.onUnknownSourcesSettingsResult()
    }

    LaunchedEffect(appUpdateViewModel) {
        appUpdateViewModel.sideEffects.collect { effect ->
            when (effect) {
                AppUpdateSideEffect.RequestUnknownSourcesPermission -> {
                    runCatching {
                        unknownSourcesLauncher.launch(
                            container.appUpdateRepository.buildUnknownSourcesSettingsIntent()
                        )
                    }.onFailure { err ->
                        appUpdateViewModel.onInstallerLaunchFailed(err.localizedMessage)
                    }
                }
                is AppUpdateSideEffect.LaunchPackageInstaller -> {
                    runCatching {
                        context.startActivity(
                            container.appUpdateRepository.buildInstallApkIntent(effect.apkFile)
                        )
                    }.onFailure { err ->
                        appUpdateViewModel.onInstallerLaunchFailed(err.localizedMessage)
                    }
                }
            }
        }
    }

    // Request notification permission on Android 13+ gracefully
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* result handled */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                withFrameNanos { }
                delay(450L)
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val analyzeViewModel: AnalyzeViewModel = viewModel(
        viewModelStoreOwner = rootViewModelStoreOwner,
        factory = AnalyzeViewModel.Factory(container.examRepository)
    )

    LaunchedEffect(incomingSharedText) {
        if (!incomingSharedText.isNullOrBlank()) {
            navController.popBackStack(ROUTE_ANALYZE, inclusive = false)
            analyzeViewModel.handleIncomingSharedText(incomingSharedText)
            onClearSharedText()
        }
    }

    LaunchedEffect(pendingNavigateTab) {
        when (pendingNavigateTab) {
            "ask_ai" -> {
                coroutineScope.launch {
                    val engine = withContext(Dispatchers.IO) {
                        GeminiAutomationBridge.getSavedAiEngine(context.applicationContext)
                    }
                    GeminiAutomationBridge.launchAiEngineWithAllStoredJsonReports(
                        context = context,
                        examRepository = container.examRepository,
                        engine = engine
                    )
                }
                onClearNavigateTab()
            }
            "reports" -> {
                navController.navigate(ROUTE_REPORTS) {
                    launchSingleTop = true
                }
                onClearNavigateTab()
            }
        }
    }

    val tabs = remember {
        listOf(
            NavTab(
                route = ROUTE_ANALYZE,
                label = "Analyze",
                selectedIcon = AppIcons.DocumentScanner,
                unselectedIcon = AppIcons.DocumentScannerOutlined
            ),
            NavTab(
                route = ROUTE_REPORTS,
                label = "Reports",
                selectedIcon = AppIcons.Assessment,
                unselectedIcon = AppIcons.AssessmentOutlined
            ),
            NavTab(
                route = ROUTE_REVIEW,
                label = "Review",
                selectedIcon = AppIcons.MenuBook,
                unselectedIcon = AppIcons.MenuBookOutlined
            ),
            NavTab(
                route = ROUTE_ASK_AI,
                label = "Ask AI",
                selectedIcon = AppIcons.AutoAwesome,
                unselectedIcon = AppIcons.AutoAwesomeOutlined
            )
        )
    }

    val navigateBackToAnalyze: () -> Unit = remember(navController) {
        {
            val popped = navController.popBackStack(ROUTE_ANALYZE, inclusive = false)
            if (!popped) {
                navController.navigate(ROUTE_ANALYZE) {
                    launchSingleTop = true
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .cosmicBackground(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.statusBars
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_ANALYZE,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(ROUTE_ANALYZE) {
                AnalyzeScreen(
                    viewModel = analyzeViewModel,
                    onReportSaved = { reportId ->
                        navController.navigate("report_detail/$reportId") {
                            launchSingleTop = true
                        }
                    },
                    showScoreGraph = showScoreGraph,
                    homeTopBar = {
                        TopAppBar(
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    ExamPulseWaveLogo(size = 32.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    ExamPulseWordmark(
                                        fontSize = 20.sp,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            },
                            actions = {
                                UpdateTopBarPillAction(
                                    hasUpdate = hasAvailableUpdate,
                                    isDownloading = updateUiState is AppUpdateUiState.Downloading,
                                    onClick = { appUpdateViewModel.openUpdateDialog() }
                                )
                                val loggedOnCount = authenticatedState.activeDevices
                                    .count { it.active }
                                    .coerceAtLeast(1)
                                AccountPillAction(
                                    activeCount = loggedOnCount,
                                    isSyncing = syncStatus.isSyncing,
                                    onClick = {
                                        authViewModel.refreshActiveDevices()
                                        showAccountSheet = true
                                    }
                                )
                            },
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                titleContentColor = TextPrimary
                            )
                        )
                    },
                    homeBottomBar = {
                        CosmicBottomBar(
                            tabs = tabs,
                            selectedRoute = ROUTE_ANALYZE,
                            onSelectTab = { tab ->
                                if (tab.route == ROUTE_ASK_AI) {
                                    coroutineScope.launch {
                                        val engine = withContext(Dispatchers.IO) {
                                            GeminiAutomationBridge.getSavedAiEngine(context.applicationContext)
                                        }
                                        GeminiAutomationBridge.launchAiEngineWithAllStoredJsonReports(
                                            context = context,
                                            examRepository = container.examRepository,
                                            engine = engine
                                        )
                                    }
                                } else if (tab.route != ROUTE_ANALYZE) {
                                    navController.navigate(tab.route) {
                                        launchSingleTop = true
                                    }
                                }
                            }
                        )
                    }
                )
            }

            composable(ROUTE_REPORTS) {
                val reportsViewModel: ReportsViewModel = viewModel(
                    viewModelStoreOwner = rootViewModelStoreOwner,
                    factory = ReportsViewModel.Factory(container.examRepository, container.aiOrchestrator)
                )
                ReportsScreen(
                    viewModel = reportsViewModel,
                    onOpenReport = { reportId ->
                        navController.navigate("report_detail/$reportId") {
                            launchSingleTop = true
                        }
                    },
                    onGoToAnalyze = navigateBackToAnalyze,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                )
            }

            composable(
                route = ROUTE_REPORT_DETAIL,
                arguments = listOf(navArgument("reportId") { type = NavType.LongType })
            ) { backStackEntry ->
                val reportId = backStackEntry.arguments?.getLong("reportId") ?: 0L
                val reportsViewModel: ReportsViewModel = viewModel(
                    viewModelStoreOwner = rootViewModelStoreOwner,
                    factory = ReportsViewModel.Factory(container.examRepository, container.aiOrchestrator)
                )
                ReportDetailScreen(
                    reportId = reportId,
                    viewModel = reportsViewModel,
                    onBack = { navController.popBackStack() },
                    onAskAiAboutReport = { id ->
                        coroutineScope.launch {
                            val engine = withContext(Dispatchers.IO) {
                                GeminiAutomationBridge.getSavedAiEngine(context.applicationContext)
                            }
                            val reportTitle = container.examRepository.getReportOnce(id)?.title
                            GeminiAutomationBridge.launchAiEngineWithAllStoredJsonReports(
                                context = context,
                                examRepository = container.examRepository,
                                engine = engine,
                                focusedReportTitle = reportTitle
                            )
                        }
                    },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                )
            }

            composable(ROUTE_REVIEW) {
                val reviewViewModel: ReviewViewModel = viewModel(
                    viewModelStoreOwner = rootViewModelStoreOwner,
                    factory = ReviewViewModel.Factory(container.examRepository)
                )
                ReviewScreen(
                    viewModel = reviewViewModel,
                    onBack = navigateBackToAnalyze,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                )
            }

            composable(ROUTE_ASK_AI) {
                val studyChatViewModel: StudyChatViewModel = viewModel(
                    viewModelStoreOwner = rootViewModelStoreOwner,
                    factory = StudyChatViewModel.Factory(container.examRepository, container.aiOrchestrator)
                )
                AskAiScreen(
                    viewModel = studyChatViewModel,
                    onBack = navigateBackToAnalyze,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                )
            }
        }
    }

    if (showAccountSheet) {
        AccountSessionSheet(
            authSession = authenticatedState,
            syncStatus = syncStatus,
            showScoreGraph = showScoreGraph,
            deviceManagementError = deviceManagementError,
            onToggleScoreGraph = { enabled -> authViewModel.setShowScoreGraph(enabled) },
            onSignOutDevice = { deviceId -> authViewModel.signOutDevice(deviceId) },
            onSyncNow = { authViewModel.refreshCloudNow() },
            onClearDeviceError = { authViewModel.clearDeviceManagementError() },
            onOpenWindowsDownload = { appUpdateViewModel.openWindowsDownload() },
            onSignOut = { authViewModel.signOut() },
            onDismiss = { showAccountSheet = false }
        )
    }

    if (shouldAskGraphPermission) {
        AlertDialog(
            onDismissRequest = { authViewModel.answerGraphPermissionPrompt(false) },
            containerColor = MidnightSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = {
                AutoSizeText(
                    text = "Show Score Trend Graph?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    minFontSize = 14.sp,
                    preferredMaxLines = 2,
                    allowWrapFallback = true
                )
            },
            text = {
                Text(
                    text = "Do you want to display the Overall Score Trend graph on the Home screen? You can change this anytime in Active Devices."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { authViewModel.answerGraphPermissionPrompt(true) },
                    modifier = Modifier.testTag("allow_score_graph_button")
                ) {
                    Text("Allow Graph", color = PulseCyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { authViewModel.answerGraphPermissionPrompt(false) },
                    modifier = Modifier.testTag("hide_score_graph_button")
                ) {
                    Text("Keep Hidden", color = TextSecondary)
                }
            }
        )
    }

    if (showUpdateDialog) {
        AppUpdateModal(
            state = updateUiState,
            onCheckAgain = { appUpdateViewModel.checkForUpdates() },
            onStartDownload = { release -> appUpdateViewModel.startDownloadAndInstall(release) },
            onCancelDownload = { appUpdateViewModel.cancelDownload() },
            onInstallOrAllowPermission = { appUpdateViewModel.installOrRequestPermission() },
            onOpenBrowserUrl = { url ->
                val intent = container.appUpdateRepository.buildBrowserIntent(url)
                if (intent != null) {
                    runCatching { context.startActivity(intent) }
                        .onFailure { err ->
                            appUpdateViewModel.onInstallerLaunchFailed(
                                err.localizedMessage ?: "No browser app found to open this update link."
                            )
                        }
                } else {
                    appUpdateViewModel.onInstallerLaunchFailed("Update link must be a valid https:// URL.")
                }
            },
            onManualUrlDownload = { url ->
                appUpdateViewModel.startManualApkUpdate(url)
            },
            onDownloadWindowsExe = { url ->
                val resolvedUrl = com.example.update.FirebaseAppUpdateRepository.resolveWindowsDownloadUrl(url)
                val intent = resolvedUrl?.let { container.appUpdateRepository.buildBrowserIntent(it) }
                if (intent != null) {
                    runCatching { context.startActivity(intent) }
                        .onFailure { err ->
                            appUpdateViewModel.onInstallerLaunchFailed(
                                err.localizedMessage ?: "No browser app found to download the Windows installer."
                            )
                        }
                } else {
                    appUpdateViewModel.onInstallerLaunchFailed("Windows download link must be a valid https:// URL.")
                }
            },
            onDismiss = { appUpdateViewModel.dismissUpdateDialog() }
        )
    }
}

@Composable
private fun CosmicBottomBar(
    tabs: List<NavTab>,
    selectedRoute: String,
    onSelectTab: (NavTab) -> Unit
) {
    val topHairlineBrush = remember {
        Brush.horizontalGradient(
            listOf(
                PulseCyan.copy(alpha = 0.25f),
                NeonBlue.copy(alpha = 0.45f),
                VividPurple.copy(alpha = 0.30f)
            )
        )
    }
    val activeCapsuleBrush = remember {
        Brush.horizontalGradient(listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple))
    }
    val activeCapsuleBorder = remember {
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.7f), PulseCyan, VividPurple))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF060B1A))
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(topHairlineBrush)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = tab.route == selectedRoute
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .padding(vertical = 4.dp)
                        .testTag("nav_tab_${tab.route}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = if (selected) {
                            Modifier
                                .width(64.dp)
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(activeCapsuleBrush)
                                .border(1.dp, activeCapsuleBorder, RoundedCornerShape(16.dp))
                        } else {
                            Modifier
                                .width(64.dp)
                                .height(32.dp)
                        }
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) Color.White else TextPrimary.copy(alpha = 0.78f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    AutoSizeText(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) PulseCyan else TextSecondary,
                        textAlign = TextAlign.Center,
                        minFontSize = 8.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    if (selected) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(PulseCyan)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(5.5.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountPillAction(
    activeCount: Int,
    isSyncing: Boolean,
    onClick: () -> Unit
) {
    val borderBrush = rememberNeonBorderBrush()
    val bgBrush = remember {
        Brush.horizontalGradient(listOf(Color(0xFF0E2346), Color(0xFF171E47)))
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .padding(end = 6.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("open_account_sheet_button")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(bgBrush, RoundedCornerShape(999.dp))
                .border(1.25.dp, borderBrush, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.AccountCircle,
                contentDescription = "Manage Google Account & Devices",
                tint = PulseCyan,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            AutoSizeText(
                text = if (isSyncing) "Syncing" else "$activeCount On",
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                minFontSize = 8.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
        }
    }
}

internal fun shouldHideRootChrome(
    currentRoute: String?,
    isAnalyzeSubScreenActive: Boolean
): Boolean {
    val isAnalyzeHome = (currentRoute == null || currentRoute == ROUTE_ANALYZE) && !isAnalyzeSubScreenActive
    return !isAnalyzeHome
}
