package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

enum class MarkStatus {
    UNMARKED, // Considered Skipped
    CORRECT,  // Green box
    WRONG     // Red box
}

enum class QueueStatus {
    QUEUED,
    PROCESSING,
    WAITING_FOR_LIMITS,
    COMPLETED,
    FAILED
}

@JsonClass(generateAdapter = true)
data class WeakTopicItem(
    val topic: String,
    val totalQuestions: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val skippedCount: Int,
    val accuracyPercent: Int,
    val severity: String, // "CRITICAL", "NEEDS_WORK", "MODERATE", "STRONG"
    val mistakePattern: String,
    val recommendation: String
)

@JsonClass(generateAdapter = true)
data class StudyPlanStep(
    val priority: Int,
    val title: String,
    val actionDetail: String,
    val estimatedMinutes: Int
)

@Entity(
    tableName = "test_reports",
    indices = [
        Index(value = ["testDate", "createdAt"], name = "index_test_reports_testDate_createdAt"),
        Index(value = ["cloudId"], unique = true, name = "index_test_reports_cloudId")
    ]
)
data class TestReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subject: String,
    val createdAt: Long = System.currentTimeMillis(),
    val questionPaperName: String,
    val answerKeyName: String,
    val totalQuestions: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val skippedCount: Int,
    val accuracyPercent: Double,
    val summaryInsight: String,
    val weakTopicsJson: String,
    val studyPlanJson: String,
    val aiEngineUsed: String,
    val testDate: Long = 0L,
    val cloudId: String = UUID.randomUUID().toString()
)

fun TestReportEntity.effectiveTestDateMillis(): Long {
    if (testDate > 0L) return testDate
    return TestDateParser.extractBestDateMillis(
        title,
        summaryInsight,
        questionPaperName,
        answerKeyName
    ) ?: createdAt
}

@Entity(
    tableName = "question_analyses",
    foreignKeys = [
        ForeignKey(
            entity = TestReportEntity::class,
            parentColumns = ["id"],
            childColumns = ["reportId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["reportId"]),
        Index(value = ["reportId", "questionNumber"], unique = true, name = "index_question_analyses_reportId_questionNumber")
    ]
)
data class QuestionAnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reportId: Long,
    val questionNumber: Int,
    val questionSummary: String,
    val topic: String,
    val difficulty: String,
    val officialAnswer: String,
    val markStatus: MarkStatus,
    val explanation: String,
    val diagramSpec: String = ""
)

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["timestamp"], name = "index_chat_messages_timestamp"),
        Index(value = ["cloudId"], unique = true, name = "index_chat_messages_cloudId")
    ]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reportId: Long? = null,
    val role: String, // "USER" or "MODEL"
    val content: String,
    val engineUsed: String,
    val timestamp: Long = System.currentTimeMillis(),
    val cloudId: String = UUID.randomUUID().toString()
)

@Entity(
    tableName = "analysis_queue",
    indices = [Index(value = ["status", "queuedAt"], name = "index_analysis_queue_status_queuedAt")]
)
data class AnalysisQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subject: String,
    val questionPaperFileName: String,
    val questionPaperFilePath: String,
    val answerKeyFileName: String,
    val answerKeyFilePath: String,
    val status: QueueStatus = QueueStatus.QUEUED,
    val userMarksJson: String? = null,
    val totalQuestions: Int = 0,
    val retryCount: Int = 0,
    val statusDetail: String = "Queued for analysis",
    val queuedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val generatedReportId: Long? = null
)

@Entity(
    tableName = "chapter_reviews",
    indices = [Index(value = ["updatedAt"], name = "index_chapter_reviews_updatedAt")]
)
data class ChapterReviewEntity(
    @PrimaryKey val chapterId: String,
    val chapterName: String,
    val classLevel: String,
    val subject: String,
    val weakTopicsJson: String,
    val reviseTopicsJson: String,
    val practiceQuestionsCount: Int,
    val rawJson: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
