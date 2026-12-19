package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.auth.AuthSessionManager
import com.example.auth.AuthSessionState
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.CloudSyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AuthViewModel(
    private val authSessionManager: AuthSessionManager,
    private val cloudSyncRepository: CloudSyncRepository
) : ViewModel() {

    val sessionState: StateFlow<AuthSessionState> = authSessionManager.sessionState
    val syncStatus: StateFlow<CloudSyncStatus> = cloudSyncRepository.syncStatus
    val showScoreGraph: StateFlow<Boolean> = authSessionManager.showScoreGraph
    val shouldAskGraphPermission: StateFlow<Boolean> = authSessionManager.shouldAskGraphPermission
    val deviceManagementError: StateFlow<String?> = authSessionManager.deviceManagementError

    private var initializeStarted = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.sessionState.collect { state ->
                when (state) {
                    is AuthSessionState.Authenticated -> {
                        cloudSyncRepository.startSync(state.uid)
                    }
                    is AuthSessionState.SignedOut -> {
                        cloudSyncRepository.stopSync()
                    }
                    AuthSessionState.Checking -> Unit
                }
            }
        }
    }

    fun initialize(activityContext: Context) {
        if (initializeStarted) return
        initializeStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.initialize(activityContext)
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.signInWithGoogle(activityContext)
        }
    }

    fun signOut() {
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.signOutManually()
        }
    }

    fun signOutDevice(deviceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.signOutDevice(deviceId)
        }
    }

    fun answerGraphPermissionPrompt(allow: Boolean) {
        authSessionManager.answerGraphPermissionPrompt(allow)
    }

    fun setShowScoreGraph(enabled: Boolean) {
        authSessionManager.setShowScoreGraph(enabled)
    }

    fun refreshCloudNow() {
        cloudSyncRepository.refreshNow()
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.refreshActiveDevicesAndVerifySession()
        }
    }

    fun refreshActiveDevices() {
        viewModelScope.launch(Dispatchers.IO) {
            authSessionManager.refreshActiveDevicesAndVerifySession()
        }
    }

    fun clearDeviceManagementError() {
        authSessionManager.clearDeviceManagementError()
    }

    fun clearSignedOutBanner() {
        authSessionManager.clearSignedOutBanner()
    }

    class Factory(
        private val authSessionManager: AuthSessionManager,
        private val cloudSyncRepository: CloudSyncRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(authSessionManager, cloudSyncRepository) as T
        }
    }
}
