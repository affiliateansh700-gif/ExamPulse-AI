package com.example.update

import androidx.annotation.Keep

@Keep
data class AppReleaseInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val releaseNotes: String = "",
    val sha256: String = "",
    val fileSizeBytes: Long = 0L,
    val mandatory: Boolean = false,
    val isManualUpdate: Boolean = false,
    val windowsExeUrl: String = "",
    val windowsVersionName: String = "",
    val windowsNotes: String = "",
    val windowsFileSizeBytes: Long = 0L
) {
    fun isNewerThan(installedVersionCode: Int): Boolean {
        return latestVersionCode > installedVersionCode && apkUrl.isNotBlank()
    }

    fun hasWindowsExe(): Boolean {
        return windowsExeUrl.isNotBlank()
    }
}

class UpdateDownloadException(
    override val message: String,
    val fallbackBrowserUrl: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val release: AppReleaseInfo?) : UpdateCheckResult()
    data class NotConfigured(
        val reason: String = DEFAULT_NOT_CONFIGURED_REASON,
        val documentMissing: Boolean = true
    ) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()

    companion object {
        const val DEFAULT_NOT_CONFIGURED_REASON =
            "Document app_config/latest_release was not found in Firestore."
    }
}

sealed interface AppUpdateUiState {
    val currentVersionName: String
    val currentVersionCode: Int

    data class Idle(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val availableRelease: AppReleaseInfo? = null
    ) : AppUpdateUiState

    data class Checking(
        override val currentVersionName: String,
        override val currentVersionCode: Int
    ) : AppUpdateUiState

    data class UpToDate(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val release: AppReleaseInfo? = null
    ) : AppUpdateUiState

    data class NotConfigured(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val reason: String = UpdateCheckResult.DEFAULT_NOT_CONFIGURED_REASON,
        val documentMissing: Boolean = true
    ) : AppUpdateUiState

    data class UpdateAvailable(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val release: AppReleaseInfo
    ) : AppUpdateUiState

    data class Downloading(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val release: AppReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateUiState

    data class ReadyToInstall(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val release: AppReleaseInfo,
        val apkFilePath: String,
        val needsUnknownSourcesPermission: Boolean,
        val infoMessage: String? = null
    ) : AppUpdateUiState

    data class Error(
        override val currentVersionName: String,
        override val currentVersionCode: Int,
        val message: String,
        val lastRelease: AppReleaseInfo? = null,
        val fallbackBrowserUrl: String? = null
    ) : AppUpdateUiState
}
