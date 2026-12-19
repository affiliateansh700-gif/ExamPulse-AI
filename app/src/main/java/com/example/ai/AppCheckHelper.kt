package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp

private const val TAG = "AppCheckInit"
private val APP_CHECK_LOCK = Any()

@Volatile
private var appCheckInstalled = false

fun configureAppCheck(context: Context, intent: Intent?) {
    ensureFirebaseAndAppCheckInitialized(context, intent)
}

fun ensureFirebaseAndAppCheckInitialized(
    context: Context,
    intent: Intent? = null
) {
    if (appCheckInstalled) return
    synchronized(APP_CHECK_LOCK) {
        if (appCheckInstalled) return
        val appCtx = context.applicationContext ?: context
        try {
            if (FirebaseApp.getApps(appCtx).isEmpty()) {
                FirebaseApp.initializeApp(appCtx)
            }
            installPlatformAppCheckProvider(appCtx, intent)
            appCheckInstalled = true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Firebase App Check", t)
        }
    }
}
