package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "FirestoreSync"

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

data class FirestoreErrorInfo(
    val error: String,
    val code: String,
    val operationType: OperationType,
    val path: String,
    val userId: String?,
    val email: String?
)

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String,
    auth: FirebaseAuth? = null
) {
    val currentUser = auth?.currentUser
    val code = (exception as? FirebaseFirestoreException)?.code?.name ?: "UNKNOWN"
    val json = JSONObject().apply {
        put("error", exception.message ?: exception.javaClass.simpleName)
        put("code", code)
        put("operationType", operationType.name.lowercase())
        put("path", path)
        put("authInfo", JSONObject().apply {
            put("userId", currentUser?.uid ?: "")
            put("email", currentUser?.email ?: "")
            put("emailVerified", currentUser?.isEmailVerified ?: false)
            put("providerInfo", JSONArray().apply {
                currentUser?.providerData?.forEach { info ->
                    put(JSONObject().apply {
                        put("providerId", info.providerId)
                        put("displayName", info.displayName ?: "")
                        put("email", info.email ?: "")
                    })
                }
            })
        })
    }.toString()

    Log.e(TAG, "Firestore Error [$code] on ${operationType.name} $path: $json", exception)
}

fun userFriendlyFirestoreMessage(exception: Throwable): String {
    val code = (exception as? FirebaseFirestoreException)?.code
    return when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Permission denied while accessing cloud data. Please sign in again."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "Your Google session expired. Please sign in again."
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
            "Cloud connection unavailable. Changes will sync when internet returns."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            "Cloud request limit reached temporarily. Please wait a moment."
        else -> exception.localizedMessage?.take(140) ?: "Cloud sync failed."
    }
}
