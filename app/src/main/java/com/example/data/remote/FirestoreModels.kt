package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "email" to email.take(320),
        "displayName" to displayName.take(160),
        "lastActiveAt" to FieldValue.serverTimestamp(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "email" to email.take(320),
        "displayName" to displayName.take(160),
        "lastActiveAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class DeviceSessionDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val sessionToken: String = "",
    val active: Boolean = false,
    val kickedByDeviceId: String = "",
    val kickedByDeviceName: String = "",
    val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "deviceId" to deviceId.take(128),
        "deviceName" to deviceName.ifBlank { "Android Device" }.take(120),
        "sessionToken" to sessionToken.take(128),
        "active" to active,
        "kickedByDeviceId" to kickedByDeviceId.take(128),
        "kickedByDeviceName" to kickedByDeviceName.take(120),
        "lastSeenAt" to FieldValue.serverTimestamp(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toReactivateUpdateMap(): Map<String, Any> = mapOf(
        "deviceName" to deviceName.ifBlank { "Android Device" }.take(120),
        "sessionToken" to sessionToken.take(128),
        "active" to true,
        "kickedByDeviceId" to "",
        "kickedByDeviceName" to "",
        "lastSeenAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class TestReportDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "",
    val questionPaperName: String = "",
    val answerKeyName: String = "",
    val totalQuestions: Int = 0,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val skippedCount: Int = 0,
    val accuracyPercent: Double = 0.0,
    val summaryInsight: String = "",
    val weakTopics: List<Map<String, Any>> = emptyList(),
    val studyPlan: List<Map<String, Any>> = emptyList(),
    val aiEngineUsed: String = "",
    val testDateMillis: Long = 0L,
    val clientCreatedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuestionAnalysisDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val reportId: String = "",
    val questionNumber: Int = 0,
    val questionSummary: String = "",
    val topic: String = "",
    val difficulty: String = "",
    val officialAnswer: String = "",
    val markStatus: String = "UNMARKED",
    val explanation: String = "",
    val diagramSpec: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessageDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val reportCloudId: String = "",
    val role: String = "USER",
    val content: String = "",
    val engineUsed: String = "",
    val clientTimestamp: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChapterReviewDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val chapterId: String = "",
    val chapterName: String = "",
    val classLevel: String = "",
    val subject: String = "",
    val weakTopics: List<String> = emptyList(),
    val reviseTopics: List<String> = emptyList(),
    val practiceQuestionsCount: Int = 0,
    val clientUpdatedAt: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPreferencesDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val selectedAiEngine: String = "Cloud AI",
    val customPromptTemplate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChapterCatalogSettingsDto(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val customChapters: List<Map<String, Any>> = emptyList(),
    val deletedChapterIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
