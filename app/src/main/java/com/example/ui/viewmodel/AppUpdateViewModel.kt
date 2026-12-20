package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateSource
import com.example.update.AppUpdateUiState
import com.example.update.UpdateCheckResult
import com.example.update.UpdateDownloadException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AppUpdateSideEffect {
    data object RequestUnknownSourcesPermission : AppUpdateSideEffect
    data class LaunchPackageInstaller(val apkFile: File) : AppUpdateSideEffect
}

class AppUpdateViewModel(
    private val updateSource: AppUpdateSource
) : ViewModel() {

    private val _uiState = MutableStateFlow<AppUpdateUiState>(
        AppUpdateUiState.Idle(
            currentVersionName = updateSource.currentVersionName,
            currentVersionCode = updateSource.currentVersionCode
        )
    )
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private val _hasAvailableUpdate = MutableStateFlow(false)
    val hasAvailableUpdate: StateFlow<Boolean> = _hasAvailableUpdate.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _sideEffects = MutableSharedFlow<AppUpdateSideEffect>(extraBufferCapacity = 4)
    val sideEffects: SharedFlow<AppUpdateSideEffect> = _sideEffects.asSharedFlow()

    private var downloadJob: Job? = null
    private var lastBackgroundCheckUid: String? = null

    fun checkInBackgroundIfNeeded(uid: String) {
        if (uid.isBlank() || lastBackgroundCheckUid == uid) return
        lastBackgroundCheckUid = uid
        viewModelScope.launch {
            when (val result = updateSource.checkLatestRelease()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _hasAvailableUpdate.value = true
                    if (_uiState.value is AppUpdateUiState.Idle) {
                        _uiState.value = AppUpdateUiState.Idle(
                            currentVersionName = updateSource.currentVersionName,
                            currentVersionCode = updateSource.currentVersionCode,
                            availableRelease = result.release
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _hasAvailableUpdate.value = false
                }
                is UpdateCheckResult.NotConfigured,
                is UpdateCheckResult.Error -> Unit
            }
        }
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
        val current = _uiState.value
        if (current !is AppUpdateUiState.Downloading && current !is AppUpdateUiState.ReadyToInstall) {
            checkForUpdates()
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun openWindowsDownload() {
        _showUpdateDialog.value = true
        val current = _uiState.value
        val hasCachedWindowsUrl = when (current) {
            is AppUpdateUiState.UpdateAvailable -> current.release.hasWindowsExe()
            is AppUpdateUiState.UpToDate -> current.release?.hasWindowsExe() == true
            is AppUpdateUiState.Idle -> current.availableRelease?.hasWindowsExe() == true
            is AppUpdateUiState.Downloading -> current.release.hasWindowsExe()
            is AppUpdateUiState.ReadyToInstall -> current.release.hasWindowsExe()
            is AppUpdateUiState.Error -> current.lastRelease?.hasWindowsExe() == true
            is AppUpdateUiState.Checking,
            is AppUpdateUiState.NotConfigured -> false
        }
        if (!hasCachedWindowsUrl &&
            current !is AppUpdateUiState.Downloading &&
            current !is AppUpdateUiState.ReadyToInstall
        ) {
            checkForUpdates()
        }
    }

    fun checkForUpdates() {
        if (_uiState.value is AppUpdateUiState.Downloading) return
        viewModelScope.launch {
            _uiState.value = AppUpdateUiState.Checking(
                currentVersionName = updateSource.currentVersionName,
                currentVersionCode = updateSource.currentVersionCode
            )
            when (val result = updateSource.checkLatestRelease()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _hasAvailableUpdate.value = true
                    _uiState.value = AppUpdateUiState.UpdateAvailable(
                        currentVersionName = updateSource.currentVersionName,
                        currentVersionCode = updateSource.currentVersionCode,
                        release = result.release
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    _hasAvailableUpdate.value = false
                    _uiState.value = AppUpdateUiState.UpToDate(
                        currentVersionName = updateSource.currentVersionName,
                        currentVersionCode = updateSource.currentVersionCode,
                        release = result.release
                    )
                }
                is UpdateCheckResult.NotConfigured -> {
                    _hasAvailableUpdate.value = false
                    _uiState.value = AppUpdateUiState.NotConfigured(
                        currentVersionName = updateSource.currentVersionName,
                        currentVersionCode = updateSource.currentVersionCode,
                        reason = result.reason,
                        documentMissing = result.documentMissing
                    )
                }
                is UpdateCheckResult.Error -> {
                    _uiState.value = AppUpdateUiState.Error(
                        currentVersionName = updateSource.currentVersionName,
                        currentVersionCode = updateSource.currentVersionCode,
                        message = result.message
                    )
                }
            }
        }
    }

    fun startManualApkUpdate(rawUrl: String) {
        val manualRelease = com.example.update.FirebaseAppUpdateRepository.buildManualRelease(
            rawUrl = rawUrl,
            currentVersionCode = updateSource.currentVersionCode
        )
        if (manualRelease == null) {
            _uiState.value = AppUpdateUiState.Error(
                currentVersionName = updateSource.currentVersionName,
                currentVersionCode = updateSource.currentVersionCode,
                message = "Please enter a valid https:// APK, Google Drive, or Dropbox link."
            )
            return
        }
        startDownloadAndInstall(manualRelease)
    }

    fun startDownloadAndInstall(release: AppReleaseInfo) {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            val initialTotal = release.fileSizeBytes.takeIf { it > 0L } ?: -1L
            _uiState.value = AppUpdateUiState.Downloading(
                currentVersionName = updateSource.currentVersionName,
                currentVersionCode = updateSource.currentVersionCode,
                release = release,
                progress = if (initialTotal > 0L) 0f else -1f,
                downloadedBytes = 0L,
                totalBytes = initialTotal
            )

            try {
                val result = updateSource.downloadApk(release) { downloaded, total ->
                    val fraction = if (total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        -1f
                    }
                    _uiState.value = AppUpdateUiState.Downloading(
                        currentVersionName = updateSource.currentVersionName,
                        currentVersionCode = updateSource.currentVersionCode,
                        release = release,
                        progress = fraction,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                }

                result.fold(
                    onSuccess = { apkFile ->
                        val needsPermission = !updateSource.canInstallPackages()
                        _uiState.value = AppUpdateUiState.ReadyToInstall(
                            currentVersionName = updateSource.currentVersionName,
                            currentVersionCode = updateSource.currentVersionCode,
                            release = release,
                            apkFilePath = apkFile.absolutePath,
                            needsUnknownSourcesPermission = needsPermission
                        )
                        if (needsPermission) {
                            _sideEffects.tryEmit(AppUpdateSideEffect.RequestUnknownSourcesPermission)
                        } else {
                            _sideEffects.tryEmit(AppUpdateSideEffect.LaunchPackageInstaller(apkFile))
                        }
                    },
                    onFailure = { err ->
                        val fallbackUrl = (err as? UpdateDownloadException)?.fallbackBrowserUrl
                            ?: release.apkUrl.takeIf { it.startsWith("https://", ignoreCase = true) }
                        _uiState.value = AppUpdateUiState.Error(
                            currentVersionName = updateSource.currentVersionName,
                            currentVersionCode = updateSource.currentVersionCode,
                            message = err.message ?: "Failed to download the update APK.",
                            lastRelease = release,
                            fallbackBrowserUrl = fallbackUrl
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun cancelDownload() {
        val current = _uiState.value
        downloadJob?.cancel()
        downloadJob = null
        updateSource.cleanupCachedUpdates()
        if (current is AppUpdateUiState.Downloading) {
            _uiState.value = AppUpdateUiState.UpdateAvailable(
                currentVersionName = updateSource.currentVersionName,
                currentVersionCode = updateSource.currentVersionCode,
                release = current.release
            )
        }
    }

    fun installOrRequestPermission() {
        val current = _uiState.value as? AppUpdateUiState.ReadyToInstall ?: return
        val apkFile = File(current.apkFilePath)
        if (!apkFile.exists()) {
            _uiState.value = AppUpdateUiState.Error(
                currentVersionName = updateSource.currentVersionName,
                currentVersionCode = updateSource.currentVersionCode,
                message = "Downloaded APK was cleared. Please download the update again.",
                lastRelease = current.release
            )
            return
        }
        val needsPermission = !updateSource.canInstallPackages()
        if (needsPermission) {
            _uiState.value = current.copy(needsUnknownSourcesPermission = true, infoMessage = null)
            _sideEffects.tryEmit(AppUpdateSideEffect.RequestUnknownSourcesPermission)
        } else {
            _uiState.value = current.copy(needsUnknownSourcesPermission = false, infoMessage = null)
            _sideEffects.tryEmit(AppUpdateSideEffect.LaunchPackageInstaller(apkFile))
        }
    }

    fun onUnknownSourcesSettingsResult() {
        val current = _uiState.value as? AppUpdateUiState.ReadyToInstall ?: return
        val granted = updateSource.canInstallPackages()
        if (granted) {
            val apkFile = File(current.apkFilePath)
            if (apkFile.exists()) {
                _uiState.value = current.copy(
                    needsUnknownSourcesPermission = false,
                    infoMessage = "Permission granted. Launching Android installer…"
                )
                _sideEffects.tryEmit(AppUpdateSideEffect.LaunchPackageInstaller(apkFile))
            } else {
                _uiState.value = AppUpdateUiState.Error(
                    currentVersionName = updateSource.currentVersionName,
                    currentVersionCode = updateSource.currentVersionCode,
                    message = "Downloaded APK was cleared. Please download again.",
                    lastRelease = current.release
                )
            }
        } else {
            _uiState.value = current.copy(
                needsUnknownSourcesPermission = true,
                infoMessage = "Enable \"Allow from this source\" in Android Settings to install the update."
            )
        }
    }

    fun onInstallerLaunchFailed(reason: String?) {
        val current = _uiState.value
        val release = (current as? AppUpdateUiState.ReadyToInstall)?.release
        _uiState.value = AppUpdateUiState.Error(
            currentVersionName = updateSource.currentVersionName,
            currentVersionCode = updateSource.currentVersionCode,
            message = reason?.takeIf { it.isNotBlank() }
                ?: "Could not open Android Package Installer for this APK.",
            lastRelease = release
        )
    }

    fun resetOnSignOut() {
        downloadJob?.cancel()
        downloadJob = null
        lastBackgroundCheckUid = null
        _hasAvailableUpdate.value = false
        _showUpdateDialog.value = false
        _uiState.value = AppUpdateUiState.Idle(
            currentVersionName = updateSource.currentVersionName,
            currentVersionCode = updateSource.currentVersionCode
        )
    }

    class Factory(private val updateSource: AppUpdateSource) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppUpdateViewModel(updateSource) as T
        }
    }
}
