package com.example.auth

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.ai.ensureFirebaseAndAppCheckInitialized
import com.example.data.remote.DeviceSessionDto
import com.example.data.remote.OperationType
import com.example.data.remote.UserProfileDto
import com.example.data.remote.awaitResult
import com.example.data.remote.handleFirestoreError
import com.example.data.remote.userFriendlyFirestoreMessage
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "AuthSessionManager"
private const val PREFS_DEVICE_SESSION = "exampulse_device_session"
private const val KEY_DEVICE_ID = "persistent_device_id"
private const val KEY_LAST_SYNCED_UID = "last_synced_uid"
private const val KEY_SESSION_TOKEN_PREFIX = "session_token_"
private const val KEY_SHOW_SCORE_GRAPH_PREFIX = "show_score_graph_"
private const val KEY_GRAPH_PROMPT_ANSWERED_PREFIX = "graph_prompt_answered_"

sealed interface AuthSessionState {
    data object Checking : AuthSessionState
    data class SignedOut(
        val bannerMessage: String? = null,
        val errorMessage: String? = null,
        val isSigningIn: Boolean = false
    ) : AuthSessionState

    data class Authenticated(
        val uid: String,
        val email: String,
        val displayName: String,
        val currentDeviceId: String,
        val currentDeviceName: String,
        val activeDevices: List<DeviceSessionDto> = emptyList()
    ) : AuthSessionState
}

class AuthSessionManager(
    context: Context,
    private val onClearLocalUserData: suspend () -> Unit
) {
    private val appContext = context.applicationContext
    private val auth: FirebaseAuth by lazy { Firebase.auth }
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }
    private val credentialManager: CredentialManager by lazy {
        CredentialManager.create(appContext)
    }
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_DEVICE_SESSION, Context.MODE_PRIVATE)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeSessionToken: String? = null
    private val isSigningOut = AtomicBoolean(false)
    private var silentSignInAttempted = false

    private val _sessionState = MutableStateFlow<AuthSessionState>(AuthSessionState.Checking)
    val sessionState: StateFlow<AuthSessionState> = _sessionState.asStateFlow()

    private val _showScoreGraph = MutableStateFlow(false)
    val showScoreGraph: StateFlow<Boolean> = _showScoreGraph.asStateFlow()

    private val _shouldAskGraphPermission = MutableStateFlow(false)
    val shouldAskGraphPermission: StateFlow<Boolean> = _shouldAskGraphPermission.asStateFlow()

    private val _deviceManagementError = MutableStateFlow<String?>(null)
    val deviceManagementError: StateFlow<String?> = _deviceManagementError.asStateFlow()

    val currentDeviceId: String by lazy {
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrBlank()) {
            existing
        } else {
            val generated = "dev_${UUID.randomUUID().toString().replace("-", "")}"
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            generated
        }
    }

    val currentDeviceName: String by lazy {
        buildFriendlyDeviceName()
    }

    suspend fun initialize(activityContext: Context) {
        try {
            val currentUser = withContext(Dispatchers.IO) {
                ensureFirebaseAndAppCheckInitialized(appContext, null)
                auth.currentUser
            }
            if (currentUser != null) {
                resumeExistingFirebaseUser(currentUser)
            } else {
                _sessionState.value = AuthSessionState.SignedOut()
                if (!silentSignInAttempted) {
                    silentSignInAttempted = true
                    delay(350L)
                    trySilentAutoSignIn(activityContext)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (t.cause is CancellationException) throw t.cause as CancellationException
            Log.e(TAG, "Auth initialization failed cleanly", t)
            _sessionState.value = AuthSessionState.SignedOut(
                errorMessage = userFriendlyFirestoreMessage(t),
                isSigningIn = false
            )
        }
    }

    private suspend fun trySilentAutoSignIn(activityContext: Context) {
        try {
            val webClientId = withContext(Dispatchers.IO) {
                appContext.getString(R.string.default_web_client_id)
            }
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .setServerClientId(webClientId)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = withTimeoutOrNull(8_000L) {
                credentialManager.getCredential(
                    request = request,
                    context = activityContext
                )
            }
            if (result != null) {
                handleCredentialResponse(result, isExplicitNewSignIn = true)
            } else {
                Log.w(TAG, "Silent Credential Manager sign-in timed out after 8s")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Silent Google auto-sign-in cancelled by user", e)
        } catch (e: NoCredentialException) {
            Log.d(TAG, "No authorized Google credentials found for silent sign-in", e)
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Silent Credential Manager sign-in skipped: ${e.message}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            Log.w(TAG, "Silent sign-in unavailable", e)
        }
    }

    suspend fun signInWithGoogle(activityContext: Context) {
        val prevBanner = (_sessionState.value as? AuthSessionState.SignedOut)?.bannerMessage
        _sessionState.value = AuthSessionState.SignedOut(
            bannerMessage = prevBanner,
            errorMessage = null,
            isSigningIn = true
        )
        try {
            val webClientId = withContext(Dispatchers.IO) {
                appContext.getString(R.string.default_web_client_id)
            }
            val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build()

            val result = credentialManager.getCredential(
                request = request,
                context = activityContext
            )
            handleCredentialResponse(result, isExplicitNewSignIn = true)
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "User cancelled Google Sign-In sheet", e)
            _sessionState.value = AuthSessionState.SignedOut(
                bannerMessage = prevBanner,
                errorMessage = null,
                isSigningIn = false
            )
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google accounts available on device", e)
            _sessionState.value = AuthSessionState.SignedOut(
                bannerMessage = prevBanner,
                errorMessage = "No Google account found on this device. Please add a Google account in device settings.",
                isSigningIn = false
            )
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Credential Manager sign-in failed", e)
            _sessionState.value = AuthSessionState.SignedOut(
                bannerMessage = prevBanner,
                errorMessage = e.errorMessage?.toString()?.take(140) ?: "Google Sign-In could not be completed.",
                isSigningIn = false
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            Log.e(TAG, "Unexpected Google Sign-In failure", e)
            _sessionState.value = AuthSessionState.SignedOut(
                bannerMessage = prevBanner,
                errorMessage = userFriendlyFirestoreMessage(e),
                isSigningIn = false
            )
        }
    }

    private suspend fun handleCredentialResponse(
        result: GetCredentialResponse,
        isExplicitNewSignIn: Boolean
    ) {
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            try {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                val authResult = withContext(Dispatchers.IO) {
                    auth.signInWithCredential(firebaseCredential).awaitResult()
                }
                val user = authResult.user
                    ?: throw IllegalStateException("Google authentication succeeded without a user.")
                establishAuthenticatedSession(user, isExplicitNewSignIn = isExplicitNewSignIn)
            } catch (e: GoogleIdTokenParsingException) {
                Log.e(TAG, "Invalid Google ID token", e)
                _sessionState.value = AuthSessionState.SignedOut(
                    errorMessage = "Invalid Google ID token received.",
                    isSigningIn = false
                )
            }
        } else {
            _sessionState.value = AuthSessionState.SignedOut(
                errorMessage = "Unsupported credential type returned.",
                isSigningIn = false
            )
        }
    }

    private suspend fun resumeExistingFirebaseUser(user: FirebaseUser) {
        establishAuthenticatedSession(user, isExplicitNewSignIn = false)
    }

    private sealed interface EstablishOutcome {
        data class Kicked(val kickedByDeviceName: String) : EstablishOutcome
        data class Success(
            val newToken: String,
            val authState: AuthSessionState.Authenticated
        ) : EstablishOutcome
    }

    private suspend fun establishAuthenticatedSession(
        user: FirebaseUser,
        isExplicitNewSignIn: Boolean
    ) {
        val uid = user.uid
        val savedTokenRef = AtomicReference<String?>(null)
        try {
            val existingToken = withContext(Dispatchers.IO) {
                ensureFirebaseAndAppCheckInitialized(appContext, null)
                prefs.getString("$KEY_SESSION_TOKEN_PREFIX$uid", null)
            }
            savedTokenRef.set(existingToken)

            val outcome = withTimeoutOrNull(10_000L) {
                withContext(Dispatchers.IO) {
                    // If switching from a different Google account, clear local cache cleanly first
                    val previousUid = prefs.getString(KEY_LAST_SYNCED_UID, null)
                    if (previousUid != null && previousUid != uid) {
                        withContext(NonCancellable) {
                            onClearLocalUserData()
                        }
                    }

                    val sessionsCol = db.collection("users").document(uid).collection("sessions")
                    val userDocRef = db.collection("users").document(uid)

                    // Upsert user profile
                    val profileSnap = runCatching { userDocRef.get(Source.SERVER).awaitResult() }
                        .getOrElse { userDocRef.get().awaitResult() }
                val email = user.email.orEmpty()
                val displayName = user.displayName.orEmpty().ifBlank {
                    email.substringBefore("@").ifBlank { "Student" }
                }
                val profileDto = UserProfileDto(
                    userId = uid,
                    email = email,
                    displayName = displayName
                )
                if (!profileSnap.exists()) {
                    userDocRef.set(profileDto.toCreateMap()).awaitResult()
                } else {
                    userDocRef.update(profileDto.toUpdateMap()).awaitResult()
                }

                // Read sessions across the user's devices
                val existingSessionsSnap = runCatching { sessionsCol.get(Source.SERVER).awaitResult() }
                    .getOrElse { sessionsCol.get().awaitResult() }

                val allSessions = existingSessionsSnap.documents.mapNotNull { doc ->
                    doc.toObject(DeviceSessionDto::class.java)?.copy(docId = doc.id)
                }
                val deviceId = currentDeviceId
                val deviceName = currentDeviceName
                val myExistingDoc = allSessions.find { (it.deviceId.ifBlank { it.docId }) == deviceId }

                if (!isExplicitNewSignIn && !existingToken.isNullOrBlank()) {
                    // App restarted with existing Firebase user: check whether another phone logged this device out while closed
                    if (myExistingDoc != null && !myExistingDoc.active && myExistingDoc.sessionToken == existingToken) {
                        val kickedBy = myExistingDoc.kickedByDeviceName
                        Log.i(TAG, "Cold-start check detected session was logged out remotely by $kickedBy")
                        return@withContext EstablishOutcome.Kicked(kickedBy)
                    }
                }

                val newToken = if (!isExplicitNewSignIn &&
                    myExistingDoc != null &&
                    myExistingDoc.active &&
                    !existingToken.isNullOrBlank() &&
                    myExistingDoc.sessionToken == existingToken
                ) {
                    existingToken
                } else {
                    UUID.randomUUID().toString()
                }

                val myRef = sessionsCol.document(deviceId)
                val mySessionDto = DeviceSessionDto(
                    userId = uid,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    sessionToken = newToken,
                    active = true,
                    kickedByDeviceId = "",
                    kickedByDeviceName = ""
                )
                if (myExistingDoc != null) {
                    myRef.update(mySessionDto.toReactivateUpdateMap()).awaitResult()
                } else {
                    myRef.set(mySessionDto.toCreateMap()).awaitResult()
                }

                prefs.edit()
                    .putString(KEY_LAST_SYNCED_UID, uid)
                    .putString("$KEY_SESSION_TOKEN_PREFIX$uid", newToken)
                    .apply()

                val authState = AuthSessionState.Authenticated(
                    uid = uid,
                    email = email,
                    displayName = displayName,
                    currentDeviceId = deviceId,
                    currentDeviceName = deviceName,
                    activeDevices = buildInitialActiveList(allSessions, mySessionDto)
                )
                EstablishOutcome.Success(newToken = newToken, authState = authState)
                }
            } ?: throw IllegalStateException("Session check timed out. Check your internet connection and try again.")

            when (outcome) {
                is EstablishOutcome.Kicked -> {
                    forceRemoteSignOut(outcome.kickedByDeviceName)
                }
                is EstablishOutcome.Success -> {
                    syncGraphPreferenceStateForUser(uid, isExplicitNewSignIn)
                    activeSessionToken = outcome.newToken
                    _deviceManagementError.value = null
                    _sessionState.value = outcome.authState
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/sessions/$currentDeviceId", auth)
            val fallbackToken = savedTokenRef.get()
            if (!isExplicitNewSignIn && !fallbackToken.isNullOrBlank()) {
                // Device restarted offline with a previously valid session -> let user continue cleanly;
                // session will be verified on the next manual refresh or app open (zero idle listeners).
                val email = user.email.orEmpty()
                val displayName = user.displayName.orEmpty().ifBlank { "Student" }
                syncGraphPreferenceStateForUser(uid, isExplicitNewSignIn = false)
                activeSessionToken = fallbackToken
                _deviceManagementError.value = null
                _sessionState.value = AuthSessionState.Authenticated(
                    uid = uid,
                    email = email,
                    displayName = displayName,
                    currentDeviceId = currentDeviceId,
                    currentDeviceName = currentDeviceName
                )
            } else {
                // Fresh login failed to register session slot cleanly -> sign out cleanly
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { auth.signOut() }
                }
                _sessionState.value = AuthSessionState.SignedOut(
                    errorMessage = userFriendlyFirestoreMessage(e),
                    isSigningIn = false
                )
            }
        }
    }

    private fun syncGraphPreferenceStateForUser(uid: String, isExplicitNewSignIn: Boolean) {
        if (isExplicitNewSignIn) {
            prefs.edit()
                .putBoolean("$KEY_SHOW_SCORE_GRAPH_PREFIX$uid", false)
                .putBoolean("$KEY_GRAPH_PROMPT_ANSWERED_PREFIX$uid", false)
                .apply()
            _showScoreGraph.value = false
            _shouldAskGraphPermission.value = true
        } else {
            val answered = prefs.getBoolean("$KEY_GRAPH_PROMPT_ANSWERED_PREFIX$uid", false)
            val allowed = prefs.getBoolean("$KEY_SHOW_SCORE_GRAPH_PREFIX$uid", false)
            _showScoreGraph.value = if (answered) allowed else false
            _shouldAskGraphPermission.value = !answered
        }
    }

    fun answerGraphPermissionPrompt(allow: Boolean) {
        val uid = (_sessionState.value as? AuthSessionState.Authenticated)?.uid
            ?: runCatching { auth.currentUser?.uid }.getOrNull()
        if (!uid.isNullOrBlank()) {
            prefs.edit()
                .putBoolean("$KEY_SHOW_SCORE_GRAPH_PREFIX$uid", allow)
                .putBoolean("$KEY_GRAPH_PROMPT_ANSWERED_PREFIX$uid", true)
                .apply()
        }
        _showScoreGraph.value = allow
        _shouldAskGraphPermission.value = false
    }

    fun setShowScoreGraph(enabled: Boolean) {
        val uid = (_sessionState.value as? AuthSessionState.Authenticated)?.uid
            ?: runCatching { auth.currentUser?.uid }.getOrNull()
        if (!uid.isNullOrBlank()) {
            prefs.edit()
                .putBoolean("$KEY_SHOW_SCORE_GRAPH_PREFIX$uid", enabled)
                .putBoolean("$KEY_GRAPH_PROMPT_ANSWERED_PREFIX$uid", true)
                .apply()
        }
        _showScoreGraph.value = enabled
        _shouldAskGraphPermission.value = false
    }

    private fun buildInitialActiveList(
        existing: List<DeviceSessionDto>,
        mine: DeviceSessionDto
    ): List<DeviceSessionDto> {
        val remaining = existing.filter {
            val id = it.docId.ifBlank { it.deviceId }
            it.active && id != currentDeviceId
        }
        return listOf(mine.copy(docId = currentDeviceId)) + remaining
    }

    /**
     * One-shot check of active devices and current device status (called on open/refresh, never idle).
     */
    suspend fun refreshActiveDevicesAndVerifySession() {
        val current = _sessionState.value as? AuthSessionState.Authenticated ?: return
        val uid = current.uid
        val expectedToken = activeSessionToken
            ?: prefs.getString("$KEY_SESSION_TOKEN_PREFIX$uid", null)
        try {
            val snap = withTimeoutOrNull(8_000L) {
                withContext(Dispatchers.IO) {
                    db.collection("users").document(uid)
                        .collection("sessions")
                        .whereEqualTo("active", true)
                        .get()
                        .awaitResult()
                }
            } ?: return

            val list = snap.documents.mapNotNull { doc ->
                doc.toObject(DeviceSessionDto::class.java)?.copy(docId = doc.id)
            }
                .filter { it.active }
                .sortedByDescending { (it.docId.ifBlank { it.deviceId }) == currentDeviceId }

            if (!expectedToken.isNullOrBlank()) {
                val myDoc = withContext(Dispatchers.IO) {
                    db.collection("users").document(uid)
                        .collection("sessions").document(currentDeviceId)
                        .get()
                        .awaitResult()
                }
                if (myDoc.exists()) {
                    val remoteActive = myDoc.getBoolean("active") ?: false
                    val remoteToken = myDoc.getString("sessionToken").orEmpty()
                    val kickedBy = myDoc.getString("kickedByDeviceName").orEmpty()
                    if ((!remoteActive && remoteToken == expectedToken) ||
                        (!snap.metadata.isFromCache && (!remoteActive || remoteToken != expectedToken))
                    ) {
                        Log.w(TAG, "On-demand session check detected remote sign-out (by=$kickedBy)")
                        forceRemoteSignOut(kickedBy)
                        return
                    }
                }
            }

            val latest = _sessionState.value
            if (latest is AuthSessionState.Authenticated && latest.uid == uid) {
                _sessionState.value = latest.copy(activeDevices = list)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.LIST, "users/$uid/sessions", auth)
        }
    }

    suspend fun signOutDevice(targetDeviceId: String) {
        val cleanTargetId = targetDeviceId.trim()
        if (cleanTargetId.isBlank()) return
        if (cleanTargetId == currentDeviceId) {
            signOutManually()
            return
        }
        val uid = (_sessionState.value as? AuthSessionState.Authenticated)?.uid
            ?: auth.currentUser?.uid
            ?: return
        _deviceManagementError.value = null
        try {
            withTimeoutOrNull(8_000L) {
                withContext(Dispatchers.IO) {
                    db.collection("users").document(uid)
                        .collection("sessions").document(cleanTargetId)
                        .update(
                            mapOf(
                                "active" to false,
                                "kickedByDeviceId" to currentDeviceId,
                                "kickedByDeviceName" to currentDeviceName.take(120),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).awaitResult()
                }
            } ?: throw IllegalStateException("Timed out logging out device. Check your internet connection.")

            val current = _sessionState.value
            if (current is AuthSessionState.Authenticated && current.uid == uid) {
                _sessionState.value = current.copy(
                    activeDevices = current.activeDevices.filterNot {
                        val id = it.docId.ifBlank { it.deviceId }
                        id == cleanTargetId
                    }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.cause is CancellationException) throw e.cause as CancellationException
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/sessions/$cleanTargetId", auth)
            _deviceManagementError.value = userFriendlyFirestoreMessage(e)
        }
    }

    fun clearDeviceManagementError() {
        _deviceManagementError.value = null
    }

    fun clearSignedOutBanner() {
        val current = _sessionState.value
        if (current is AuthSessionState.SignedOut) {
            _sessionState.value = current.copy(bannerMessage = null, errorMessage = null)
        }
    }

    private suspend fun forceRemoteSignOut(kickedByDeviceName: String) {
        if (!isSigningOut.compareAndSet(false, true)) return
        try {
            withContext(NonCancellable + Dispatchers.IO) {
                activeSessionToken = null
                val uid = auth.currentUser?.uid
                if (uid != null) {
                    prefs.edit()
                        .remove("$KEY_SESSION_TOKEN_PREFIX$uid")
                        .remove("$KEY_SHOW_SCORE_GRAPH_PREFIX$uid")
                        .remove("$KEY_GRAPH_PROMPT_ANSWERED_PREFIX$uid")
                        .apply()
                }
                onClearLocalUserData()
                runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
                runCatching { auth.signOut() }
            }
            _showScoreGraph.value = false
            _shouldAskGraphPermission.value = false
            _deviceManagementError.value = null
            val byLabel = kickedByDeviceName.trim().takeIf { it.isNotBlank() }
                ?.let { " by $it" }
                .orEmpty()
            _sessionState.value = AuthSessionState.SignedOut(
                bannerMessage = "This device was logged out remotely$byLabel.",
                errorMessage = null,
                isSigningIn = false
            )
        } finally {
            isSigningOut.set(false)
        }
    }

    suspend fun signOutManually() {
        if (!isSigningOut.compareAndSet(false, true)) return
        try {
            withContext(NonCancellable + Dispatchers.IO) {
                activeSessionToken = null
                val uid = auth.currentUser?.uid
                if (uid != null) {
                    withTimeoutOrNull(4_000L) {
                        runCatching {
                            db.collection("users").document(uid)
                                .collection("sessions").document(currentDeviceId)
                                .update(
                                    mapOf(
                                        "active" to false,
                                        "kickedByDeviceId" to "",
                                        "kickedByDeviceName" to "",
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                ).awaitResult()
                        }
                    }
                    prefs.edit()
                        .remove("$KEY_SESSION_TOKEN_PREFIX$uid")
                        .remove("$KEY_SHOW_SCORE_GRAPH_PREFIX$uid")
                        .remove("$KEY_GRAPH_PROMPT_ANSWERED_PREFIX$uid")
                        .apply()
                }
                prefs.edit().remove(KEY_LAST_SYNCED_UID).apply()
                onClearLocalUserData()
                runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
                runCatching { auth.signOut() }
            }
            _showScoreGraph.value = false
            _shouldAskGraphPermission.value = false
            _deviceManagementError.value = null
            _sessionState.value = AuthSessionState.SignedOut(
                bannerMessage = "Signed out cleanly.",
                errorMessage = null,
                isSigningIn = false
            )
        } finally {
            isSigningOut.set(false)
        }
    }

    companion object {
        internal fun selectSessionsToKickOnLogin(
            activeSessions: List<DeviceSessionDto>,
            currentDeviceId: String
        ): List<DeviceSessionDto> = emptyList()

        internal fun filterActiveLoggedInDevices(
            sessions: List<DeviceSessionDto>,
            currentDeviceId: String
        ): List<DeviceSessionDto> {
            return sessions
                .filter { it.active }
                .sortedByDescending { (it.docId.ifBlank { it.deviceId }) == currentDeviceId }
        }

        private fun buildFriendlyDeviceName(): String {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            val combined = when {
                model.isBlank() && manufacturer.isBlank() -> "Android Phone"
                model.startsWith(manufacturer, ignoreCase = true) -> model
                manufacturer.isBlank() -> model
                else -> "$manufacturer $model"
            }
            return combined.replaceFirstChar { it.uppercase() }.take(120)
        }
    }
}
