package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.auth.AuthSessionState
import com.example.data.remote.CloudSyncStatus
import com.example.ui.components.AutoSizeText
import com.example.ui.icons.AppIcons
import com.example.ui.icons.Assessment
import com.example.ui.icons.CloudDone
import com.example.ui.icons.Computer
import com.example.ui.icons.Devices
import com.example.ui.icons.Logout
import com.example.ui.icons.PhoneAndroid
import com.example.ui.icons.Sync
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.CorrectGreenBorder
import com.example.ui.theme.CorrectGreenContainer
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WeakAmberContainer
import com.example.ui.theme.WrongRed
import com.example.ui.theme.WrongRedBorder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSessionSheet(
    authSession: AuthSessionState.Authenticated,
    syncStatus: CloudSyncStatus,
    showScoreGraph: Boolean,
    deviceManagementError: String? = null,
    onToggleScoreGraph: (Boolean) -> Unit,
    onSignOutDevice: (String) -> Unit,
    onSyncNow: () -> Unit = {},
    onClearDeviceError: () -> Unit = {},
    onOpenWindowsDownload: () -> Unit = {},
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialChar = authSession.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "U"
    val activeDevices = authSession.activeDevices.filter { it.active }
    val displayedCount = activeDevices.size.coerceAtLeast(1)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MidnightSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Account Header Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ElectricIndigoSoft,
                        border = BorderStroke(1.dp, ElectricIndigo),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initialChar,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PulseCyan
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoSizeText(
                            text = authSession.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            minFontSize = 11.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = true
                        )
                        if (authSession.email.isNotBlank()) {
                            AutoSizeText(
                                text = authSession.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                minFontSize = 9.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = true
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (syncStatus.isSyncing) PulseCyanContainer else CorrectGreenContainer,
                        border = BorderStroke(
                            1.dp,
                            if (syncStatus.isSyncing) PulseCyan else CorrectGreenBorder
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            if (syncStatus.isSyncing) {
                                CircularProgressIndicator(
                                    color = PulseCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(12.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = AppIcons.CloudDone,
                                    contentDescription = "Synced",
                                    tint = CorrectGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            AutoSizeText(
                                text = when {
                                    syncStatus.isSyncing -> "Syncing…"
                                    syncStatus.lastSyncedAt > 0L -> "Synced"
                                    else -> "On-Open Sync"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (syncStatus.isSyncing) PulseCyan else CorrectGreen,
                                minFontSize = 8.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false
                            )
                        }
                    }
                }
            }

            // On-Demand Cloud Sync Row (replaces continuous idle background listeners)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        AutoSizeText(
                            text = "Cloud Sync (On Demand)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = true
                        )
                        val syncSubtitle = when {
                            syncStatus.isSyncing -> "Refreshing data from cloud…"
                            syncStatus.lastSyncedAt > 0L -> {
                                val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                                "Last synced ${fmt.format(Date(syncStatus.lastSyncedAt))} • No background polling"
                            }
                            else -> "Syncs on open or tap • No background polling"
                        }
                        AutoSizeText(
                            text = syncSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            minFontSize = 9.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true
                        )
                    }
                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !syncStatus.isSyncing,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (syncStatus.isSyncing) MidnightBorder else PulseCyan.copy(alpha = 0.75f)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .height(48.dp)
                            .testTag("sync_now_button")
                    ) {
                        if (syncStatus.isSyncing) {
                            CircularProgressIndicator(
                                color = PulseCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.Sync,
                                contentDescription = "Sync now",
                                tint = PulseCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoSizeText(
                            text = if (syncStatus.isSyncing) "Syncing" else "Sync Now",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (syncStatus.isSyncing) TextSecondary else PulseCyan,
                            minFontSize = 9.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = false
                        )
                    }
                }
            }

            if (!syncStatus.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WeakAmberContainer,
                    border = BorderStroke(1.dp, WeakAmber.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = syncStatus.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = WeakAmber,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!deviceManagementError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WeakAmberContainer,
                    border = BorderStroke(1.dp, WrongRedBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp)
                    ) {
                        Text(
                            text = deviceManagementError,
                            style = MaterialTheme.typography.bodySmall,
                            color = WrongRed,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearDeviceError) {
                            Text("OK", color = TextPrimary)
                        }
                    }
                }
            }

            // Score Trend Graph Visibility Toggle inside Active Devices popup
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Assessment,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoSizeText(
                            text = "Show Score Graph",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            minFontSize = 10.sp,
                            preferredMaxLines = 1,
                            allowWrapFallback = true
                        )
                        AutoSizeText(
                            text = if (showScoreGraph) {
                                "Overall Score Trend graph is visible on Home"
                            } else {
                                "Score Trend graph is hidden on Home"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            minFontSize = 9.5.sp,
                            preferredMaxLines = 2,
                            allowWrapFallback = true
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = showScoreGraph,
                        onCheckedChange = onToggleScoreGraph,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MidnightBg,
                            checkedTrackColor = PulseCyan,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = MidnightElevated,
                            uncheckedBorderColor = MidnightBorder
                        ),
                        modifier = Modifier.testTag("toggle_score_graph_switch")
                    )
                }
            }

            // Connected Active Devices Section (all logged-on devices shown, no cap)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = AppIcons.Devices,
                        contentDescription = null,
                        tint = PulseCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoSizeText(
                        text = "Active Devices",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        minFontSize = 11.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MidnightElevated,
                    border = BorderStroke(1.dp, MidnightBorder)
                ) {
                    AutoSizeText(
                        text = "$displayedCount Logged On",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = PulseCyan,
                        minFontSize = 8.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (activeDevices.isEmpty()) {
                    DeviceItemCard(
                        deviceName = authSession.currentDeviceName,
                        isCurrentDevice = true,
                        onLogOutDevice = {
                            onDismiss()
                            onSignOut()
                        },
                        logoutTestTag = "sign_out_device_${authSession.currentDeviceId}"
                    )
                } else {
                    activeDevices.forEach { dev ->
                        val targetId = dev.docId.ifBlank { dev.deviceId }
                        val isMine = targetId == authSession.currentDeviceId
                        DeviceItemCard(
                            deviceName = dev.deviceName.ifBlank { "Android Device" },
                            isCurrentDevice = isMine,
                            onLogOutDevice = {
                                if (isMine) {
                                    onDismiss()
                                    onSignOut()
                                } else {
                                    onSignOutDevice(targetId)
                                }
                            },
                            logoutTestTag = "sign_out_device_$targetId"
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenWindowsDownload()
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("account_download_windows_button")
            ) {
                Icon(
                    imageVector = AppIcons.Computer,
                    contentDescription = "Download for Windows",
                    tint = PulseCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = stringResource(R.string.download_windows_exe),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = PulseCyan,
                    minFontSize = 9.5.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onSignOut()
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, WrongRedBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = AppIcons.Logout,
                    contentDescription = "Sign Out",
                    tint = WrongRed,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeText(
                    text = "Sign Out This Device",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = WrongRed,
                    minFontSize = 10.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }
        }
    }
}

@Composable
private fun DeviceItemCard(
    deviceName: String,
    isCurrentDevice: Boolean,
    onLogOutDevice: () -> Unit,
    logoutTestTag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MidnightCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (isCurrentDevice) PulseCyan.copy(alpha = 0.6f) else MidnightBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.PhoneAndroid,
                contentDescription = null,
                tint = if (isCurrentDevice) PulseCyan else TextMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                AutoSizeText(
                    text = deviceName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    minFontSize = 10.sp,
                    preferredMaxLines = 2,
                    allowWrapFallback = true
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AutoSizeText(
                        text = if (isCurrentDevice) "This device • Logged on" else "Logged on",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isCurrentDevice) PulseCyan else TextSecondary,
                        minFontSize = 8.5.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = true
                    )
                    if (isCurrentDevice) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PulseCyanContainer
                        ) {
                            Text(
                                text = "YOU",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = PulseCyan,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onLogOutDevice,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, WrongRedBorder),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .height(48.dp)
                    .testTag(logoutTestTag)
            ) {
                Icon(
                    imageVector = AppIcons.Logout,
                    contentDescription = "Log out $deviceName",
                    tint = WrongRed,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                AutoSizeText(
                    text = "Log out",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = WrongRed,
                    minFontSize = 8.5.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }
        }
    }
}
