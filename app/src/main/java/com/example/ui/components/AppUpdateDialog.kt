package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.icons.AppIcons
import com.example.ui.icons.SaveAlt
import com.example.ui.icons.Shield
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenBorder
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedBorder
import com.example.ui.theme.WrongRedContainer
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateUiState
import com.example.update.FirebaseAppUpdateRepository
import java.util.Locale

@Composable
fun UpdateTopBarPillAction(
    hasUpdate: Boolean,
    isDownloading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderBrush = remember(hasUpdate) {
        if (hasUpdate) {
            Brush.horizontalGradient(listOf(CorrectGreen, PulseCyan))
        } else {
            Brush.horizontalGradient(listOf(PulseCyan, NeonBlue, ElectricIndigo))
        }
    }
    val bgBrush = remember(hasUpdate) {
        if (hasUpdate) {
            Brush.horizontalGradient(listOf(Color(0xFF0C3027), Color(0xFF0E2346)))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF0E2346), Color(0xFF171E47)))
        }
    }
    val pillLabel = stringResource(R.string.update_pill_label)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("home_update_button")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(bgBrush, RoundedCornerShape(999.dp))
                .border(1.25.dp, borderBrush, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp)
        ) {
            if (isDownloading) {
                CircularProgressIndicator(
                    color = PulseCyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(15.dp)
                )
            } else {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = AppIcons.SaveAlt,
                        contentDescription = "Check and install app updates",
                        tint = if (hasUpdate) CorrectGreen else PulseCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    if (hasUpdate) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(CorrectGreen)
                                .testTag("home_update_badge_dot")
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(5.dp))
            AutoSizeText(
                text = pillLabel,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (hasUpdate) CorrectGreen else TextPrimary,
                minFontSize = 8.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
        }
    }
}

@Composable
fun AppUpdateModal(
    state: AppUpdateUiState,
    onCheckAgain: () -> Unit,
    onStartDownload: (AppReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallOrAllowPermission: () -> Unit,
    onOpenBrowserUrl: (String) -> Unit = {},
    onManualUrlDownload: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var copiedTemplate by remember(state) { mutableStateOf(false) }
    var manualApkUrl by remember {
        mutableStateOf(FirebaseAppUpdateRepository.DEFAULT_RELEASE_APK_URL)
    }
    var showManualUrlBox by remember(state) {
        mutableStateOf(state is AppUpdateUiState.NotConfigured)
    }
    var manualUrlError by remember(manualApkUrl) { mutableStateOf<String?>(null) }
    val databaseId = stringResource(R.string.firestore_database_id)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightCard,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.SaveAlt,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    AutoSizeText(
                        text = stringResource(R.string.update_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 14.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = stringResource(R.string.update_developer_credit),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = PulseCyan.copy(alpha = 0.85f),
                    modifier = Modifier
                        .padding(start = 30.dp)
                        .testTag("update_developer_credit")
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VersionStatusCard(
                    installedLabel = "v${state.currentVersionName} (Build ${state.currentVersionCode})",
                    targetLabel = when (state) {
                        is AppUpdateUiState.UpdateAvailable -> "v${state.release.latestVersionName} (Build ${state.release.latestVersionCode})"
                        is AppUpdateUiState.Downloading -> "v${state.release.latestVersionName} (Build ${state.release.latestVersionCode})"
                        is AppUpdateUiState.ReadyToInstall -> "v${state.release.latestVersionName} (Build ${state.release.latestVersionCode})"
                        is AppUpdateUiState.UpToDate -> state.release?.let {
                            "v${it.latestVersionName} (Build ${it.latestVersionCode})"
                        }
                        else -> null
                    },
                    targetTitle = if (state is AppUpdateUiState.UpToDate) "Published" else "New Version"
                )

                when (state) {
                    is AppUpdateUiState.Idle,
                    is AppUpdateUiState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .testTag("update_checking_indicator")
                        ) {
                            CircularProgressIndicator(
                                color = PulseCyan,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Checking Firestore for the latest ExamPulse AI release…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    is AppUpdateUiState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CorrectGreenContainer,
                            border = BorderStroke(1.dp, CorrectGreenBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_up_to_date_card")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = CorrectGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "You are on the latest version",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = CorrectGreen
                                    )
                                    val notes = state.release?.releaseNotes.orEmpty()
                                    if (notes.isNotBlank()) {
                                        Text(
                                            text = notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                    state.release?.let { rel ->
                                        Text(
                                            text = "To roll out a newer build, raise latestVersionCode above Build ${state.currentVersionCode} (currently ${rel.latestVersionCode}) in Firestore.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted
                                        )
                                    }
                                }
                            }
                        }
                        ManualApkUpdateToggleSection(
                            expanded = showManualUrlBox,
                            onToggle = { showManualUrlBox = !showManualUrlBox },
                            url = manualApkUrl,
                            onUrlChange = { manualApkUrl = it },
                            errorText = manualUrlError,
                            onDownloadClick = {
                                if (FirebaseAppUpdateRepository.isValidHttpsApkUrl(manualApkUrl)) {
                                    manualUrlError = null
                                    onManualUrlDownload(manualApkUrl.trim())
                                } else {
                                    manualUrlError = "Enter a valid https:// APK, Google Drive, or Dropbox link."
                                }
                            }
                        )
                    }

                    is AppUpdateUiState.NotConfigured -> {
                        val templateJson = remember(state.currentVersionCode, state.currentVersionName) {
                            FirebaseAppUpdateRepository.buildReleaseSetupTemplate(
                                nextVersionCode = state.currentVersionCode + 1,
                                nextVersionName = "${state.currentVersionCode}.1"
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MidnightElevated,
                            border = BorderStroke(1.dp, MidnightBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_not_configured_card")
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = if (state.documentMissing) {
                                        "Release config not created yet"
                                    } else {
                                        "Release config needs a fix"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = state.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MidnightCard,
                                    border = BorderStroke(1.dp, MidnightBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Text(
                                            text = "DB: $databaseId",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            color = TextMuted
                                        )
                                        Text(
                                            text = "Path: app_config/latest_release",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            color = PulseCyan,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = templateJson,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            color = TextPrimary
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(templateJson))
                                        copiedTemplate = true
                                    },
                                    border = BorderStroke(1.dp, if (copiedTemplate) CorrectGreenBorder else PulseCyan.copy(alpha = 0.7f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("update_copy_config_button")
                                ) {
                                    AutoSizeText(
                                        text = if (copiedTemplate) "Copied JSON Template" else "Copy Config JSON",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (copiedTemplate) CorrectGreen else PulseCyan,
                                        minFontSize = 9.5.sp,
                                        preferredMaxLines = 1,
                                        allowWrapFallback = false
                                    )
                                }
                            }
                        }
                        DirectApkLinkCard(
                            url = manualApkUrl,
                            onUrlChange = { manualApkUrl = it },
                            errorText = manualUrlError,
                            onDownloadClick = {
                                if (FirebaseAppUpdateRepository.isValidHttpsApkUrl(manualApkUrl)) {
                                    manualUrlError = null
                                    onManualUrlDownload(manualApkUrl.trim())
                                } else {
                                    manualUrlError = "Enter a valid https:// APK, Google Drive, or Dropbox link."
                                }
                            }
                        )
                    }

                    is AppUpdateUiState.UpdateAvailable -> {
                        ReleaseDetailsCard(
                            release = state.release,
                            modifier = Modifier.testTag("update_available_card")
                        )
                        Text(
                            text = "Note: Android requires the new APK to use the same signing key as the installed app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }

                    is AppUpdateUiState.Downloading -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_downloading_section")
                        ) {
                            Text(
                                text = "Downloading v${state.release.latestVersionName}…",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = PulseCyan
                            )
                            if (state.progress >= 0f) {
                                LinearProgressIndicator(
                                    progress = { state.progress.coerceIn(0f, 1f) },
                                    color = PulseCyan,
                                    trackColor = MidnightElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                                val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
                                val sizeText = "${formatMegabytes(state.downloadedBytes)} / ${formatMegabytes(state.totalBytes)}"
                                Text(
                                    text = "$pct% • $sizeText",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = TextSecondary
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = PulseCyan,
                                    trackColor = MidnightElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                                Text(
                                    text = "${formatMegabytes(state.downloadedBytes)} downloaded",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    is AppUpdateUiState.ReadyToInstall -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.needsUnknownSourcesPermission) PulseCyanContainer else CorrectGreenContainer,
                            border = BorderStroke(
                                1.dp,
                                if (state.needsUnknownSourcesPermission) PulseCyan else CorrectGreenBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_ready_card")
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.needsUnknownSourcesPermission) {
                                        AppIcons.Shield
                                    } else {
                                        Icons.Filled.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = if (state.needsUnknownSourcesPermission) PulseCyan else CorrectGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (state.needsUnknownSourcesPermission) {
                                            "Allow app installs to finish updating"
                                        } else {
                                            "APK verified and ready to install"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (state.needsUnknownSourcesPermission) PulseCyan else CorrectGreen
                                    )
                                    Text(
                                        text = state.infoMessage ?: if (state.needsUnknownSourcesPermission) {
                                            "Tap Allow & Install, turn on \"Allow from this source\" in Android Settings, then return to launch the installer."
                                        } else {
                                            "Tap Install Now to open the Android package installer for v${state.release.latestVersionName}."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    is AppUpdateUiState.Error -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = WrongRedContainer,
                                border = BorderStroke(1.dp, WrongRedBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_error_card")
                            ) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = WrongRed,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            state.fallbackBrowserUrl?.takeIf {
                                it.startsWith("https://", ignoreCase = true)
                            }?.let { url ->
                                OutlinedButton(
                                    onClick = { onOpenBrowserUrl(url) },
                                    border = BorderStroke(1.dp, PulseCyan),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("update_open_browser_button")
                                ) {
                                    AutoSizeText(
                                        text = "Open Link in Browser",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = PulseCyan,
                                        minFontSize = 9.5.sp,
                                        preferredMaxLines = 1,
                                        allowWrapFallback = false
                                    )
                                }
                            }
                            ManualApkUpdateToggleSection(
                                expanded = showManualUrlBox,
                                onToggle = { showManualUrlBox = !showManualUrlBox },
                                url = manualApkUrl,
                                onUrlChange = { manualApkUrl = it },
                                errorText = manualUrlError,
                                onDownloadClick = {
                                    if (FirebaseAppUpdateRepository.isValidHttpsApkUrl(manualApkUrl)) {
                                        manualUrlError = null
                                        onManualUrlDownload(manualApkUrl.trim())
                                    } else {
                                        manualUrlError = "Enter a valid https:// APK, Google Drive, or Dropbox link."
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is AppUpdateUiState.UpdateAvailable -> {
                    Button(
                        onClick = { onStartDownload(state.release) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = Color(0xFF041122)
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("update_download_button")
                    ) {
                        AutoSizeText(
                            text = "Download & Install",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF041122),
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }

                is AppUpdateUiState.Downloading -> {
                    OutlinedButton(
                        onClick = onCancelDownload,
                        border = BorderStroke(1.dp, WrongRedBorder),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("update_cancel_button")
                    ) {
                        AutoSizeText(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = WrongRed,
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }

                is AppUpdateUiState.ReadyToInstall -> {
                    Button(
                        onClick = onInstallOrAllowPermission,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.needsUnknownSourcesPermission) PulseCyan else CorrectGreen,
                            contentColor = Color(0xFF041122)
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag(
                                if (state.needsUnknownSourcesPermission) {
                                    "update_allow_install_button"
                                } else {
                                    "update_install_now_button"
                                }
                            )
                    ) {
                        AutoSizeText(
                            text = if (state.needsUnknownSourcesPermission) "Allow & Install" else "Install Now",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF041122),
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }

                is AppUpdateUiState.Error -> {
                    Button(
                        onClick = {
                            val last = state.lastRelease
                            if (last != null) {
                                onStartDownload(last)
                            } else {
                                onCheckAgain()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PulseCyan,
                            contentColor = Color(0xFF041122)
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("update_retry_button")
                    ) {
                        AutoSizeText(
                            text = "Retry",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF041122),
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }

                is AppUpdateUiState.UpToDate,
                is AppUpdateUiState.NotConfigured -> {
                    TextButton(
                        onClick = onCheckAgain,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("update_check_again_button")
                    ) {
                        Text(
                            text = "Check Again",
                            color = PulseCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                is AppUpdateUiState.Idle,
                is AppUpdateUiState.Checking -> Unit
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("update_close_button")
            ) {
                Text(
                    text = if (state is AppUpdateUiState.Downloading) "Hide" else "Close",
                    color = TextSecondary
                )
            }
        }
    )
}

@Composable
private fun VersionStatusCard(
    installedLabel: String,
    targetLabel: String?,
    targetTitle: String = "New Version"
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MidnightElevated,
        border = BorderStroke(1.dp, MidnightBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Installed",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
                Text(
                    text = installedLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFamily,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (!targetLabel.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = targetTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = PulseCyan
                    )
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFamily,
                        color = CorrectGreen,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseDetailsCard(
    release: AppReleaseInfo,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PulseCyanContainer,
        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.65f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoSizeText(
                    text = "Update v${release.latestVersionName} Ready",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = PulseCyan,
                    minFontSize = 11.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = true,
                    modifier = Modifier.weight(1f)
                )
                if (release.fileSizeBytes > 0L) {
                    Text(
                        text = formatMegabytes(release.fileSizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = TextSecondary
                    )
                }
            }
            Text(
                text = release.releaseNotes.ifBlank {
                    "Includes the latest improvements, stability updates, and fixes."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

@Composable
private fun ManualApkUpdateToggleSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    url: String,
    onUrlChange: (String) -> Unit,
    errorText: String?,
    onDownloadClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = onToggle,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("update_toggle_manual_url_button")
        ) {
            AutoSizeText(
                text = if (expanded) "Hide Direct APK Link" else "Install from Direct APK Link",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = PulseCyan,
                minFontSize = 9.5.sp,
                preferredMaxLines = 1,
                allowWrapFallback = false
            )
        }
        if (expanded) {
            DirectApkLinkCard(
                url = url,
                onUrlChange = onUrlChange,
                errorText = errorText,
                onDownloadClick = onDownloadClick
            )
        }
    }
}

@Composable
private fun DirectApkLinkCard(
    url: String,
    onUrlChange: (String) -> Unit,
    errorText: String?,
    onDownloadClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MidnightElevated,
        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("update_manual_url_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = "Install from Direct APK Link",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = "Paste an HTTPS .apk URL, Google Drive share link, or Dropbox link to download and install right now.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                placeholder = {
                    Text(
                        text = "https://.../app-release.apk",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                },
                singleLine = true,
                isError = errorText != null,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PulseCyan,
                    unfocusedBorderColor = MidnightBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = PulseCyan,
                    errorBorderColor = WrongRed
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("update_manual_url_input")
            )
            if (errorText != null) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.labelSmall,
                    color = WrongRed
                )
            }
            Button(
                onClick = onDownloadClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PulseCyan,
                    contentColor = Color(0xFF041122)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("update_manual_download_button")
            ) {
                AutoSizeText(
                    text = "Download & Install APK",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF041122),
                    minFontSize = 9.5.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }
        }
    }
}
