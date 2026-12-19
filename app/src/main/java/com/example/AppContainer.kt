package com.example

import android.content.Context
import com.example.ai.AiOrchestrator
import com.example.auth.AuthSessionManager
import com.example.data.local.AppDatabase
import com.example.data.remote.CloudSyncRepository
import com.example.data.repository.ExamRepository
import com.example.queue.AnalysisQueueManager
import com.example.update.FirebaseAppUpdateRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Process-wide singleton Moshi instance so Repositories, Orchestrator, and QueueManager
 * share one reflection/adapter cache instead of allocating multiple ~2 MB Moshi instances.
 */
object AppJson {
    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database by lazy { AppDatabase.getInstance(appContext) }

    val cloudSyncRepository by lazy { CloudSyncRepository(appContext, { database }, { AppJson.moshi }) }
    val appUpdateRepository by lazy { FirebaseAppUpdateRepository(appContext) }
    val authSessionManager by lazy {
        AuthSessionManager(
            context = appContext,
            onClearLocalUserData = { cloudSyncRepository.wipeAllLocalData() }
        )
    }

    val examRepository by lazy {
        ExamRepository(
            context = appContext,
            dao = database.examPulseDao(),
            moshi = AppJson.moshi,
            cloudSync = cloudSyncRepository
        )
    }
    val aiOrchestrator by lazy { AiOrchestrator(AppJson.moshi) }
    val analysisQueueManager by lazy {
        AnalysisQueueManager(
            appContext,
            database.examPulseDao(),
            examRepository,
            aiOrchestrator,
            AppJson.moshi
        )
    }

    companion object {
        @Volatile
        private var INSTANCE: AppContainer? = null

        fun getInstance(context: Context): AppContainer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppContainer(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
