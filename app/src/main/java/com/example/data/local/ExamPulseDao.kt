package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExamPulseDao {

    @Query("SELECT * FROM test_reports ORDER BY CASE WHEN testDate > 0 THEN testDate ELSE createdAt END DESC, createdAt DESC")
    fun getAllReports(): Flow<List<TestReportEntity>>

    @Query("SELECT * FROM test_reports ORDER BY CASE WHEN testDate > 0 THEN testDate ELSE createdAt END DESC, createdAt DESC")
    suspend fun getAllReportsOnce(): List<TestReportEntity>

    @Query("UPDATE test_reports SET testDate = :testDate WHERE id = :reportId")
    suspend fun updateReportTestDate(reportId: Long, testDate: Long)

    @Query("SELECT * FROM test_reports WHERE id = :reportId")
    fun getReportById(reportId: Long): Flow<TestReportEntity?>

    @Query("SELECT * FROM test_reports WHERE id = :reportId")
    suspend fun getReportByIdOnce(reportId: Long): TestReportEntity?

    @Query("SELECT * FROM question_analyses WHERE reportId = :reportId ORDER BY questionNumber ASC")
    fun getQuestionsForReport(reportId: Long): Flow<List<QuestionAnalysisEntity>>

    @Query("SELECT * FROM question_analyses WHERE reportId = :reportId ORDER BY questionNumber ASC")
    suspend fun getQuestionsForReportOnce(reportId: Long): List<QuestionAnalysisEntity>

    @Query("SELECT * FROM question_analyses ORDER BY reportId ASC, questionNumber ASC")
    suspend fun getAllQuestionsOnce(): List<QuestionAnalysisEntity>

    @Query("SELECT * FROM test_reports WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getReportByCloudIdOnce(cloudId: String): TestReportEntity?

    @Query("SELECT * FROM chat_messages WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getChatMessageByCloudIdOnce(cloudId: String): ChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: TestReportEntity): Long

    @Update
    suspend fun updateReport(report: TestReportEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<QuestionAnalysisEntity>)

    @Update
    suspend fun updateQuestion(question: QuestionAnalysisEntity)

    @Update
    suspend fun updateQuestions(questions: List<QuestionAnalysisEntity>)

    @Transaction
    suspend fun updateQuestionAndReport(
        question: QuestionAnalysisEntity,
        report: TestReportEntity
    ) {
        updateQuestion(question)
        updateReport(report)
    }

    @Transaction
    suspend fun saveFullReport(
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>
    ): Long {
        val uniqueQuestions = questions.distinctBy { it.questionNumber }
        val existingByCloudId = if (report.cloudId.isNotBlank()) {
            getReportByCloudIdOnce(report.cloudId)
        } else {
            null
        }
        val targetId = if (existingByCloudId != null) {
            updateReport(report.copy(id = existingByCloudId.id))
            deleteQuestionsForReport(existingByCloudId.id)
            existingByCloudId.id
        } else {
            insertReport(report)
        }
        val linkedQuestions = uniqueQuestions.map { it.copy(id = 0L, reportId = targetId) }
        insertQuestions(linkedQuestions)
        return targetId
    }

    @Transaction
    suspend fun replaceFullReport(
        existingReportId: Long,
        updatedReport: TestReportEntity,
        questions: List<QuestionAnalysisEntity>
    ): Long {
        val uniqueQuestions = questions.distinctBy { it.questionNumber }
        updateReport(updatedReport.copy(id = existingReportId))
        deleteQuestionsForReport(existingReportId)
        insertQuestions(uniqueQuestions.map { it.copy(id = 0L, reportId = existingReportId) })
        return existingReportId
    }

    @Query("DELETE FROM question_analyses WHERE reportId = :reportId")
    suspend fun deleteQuestionsForReport(reportId: Long)

    @Transaction
    suspend fun replaceQuestionsForReport(
        reportId: Long,
        questions: List<QuestionAnalysisEntity>
    ) {
        val uniqueQuestions = questions.distinctBy { it.questionNumber }
        deleteQuestionsForReport(reportId)
        insertQuestions(uniqueQuestions.map { it.copy(id = 0L, reportId = reportId) })
    }

    @Query("DELETE FROM test_reports WHERE id = :reportId")
    suspend fun deleteReport(reportId: Long)

    @Query("DELETE FROM test_reports WHERE id IN (:reportIds)")
    suspend fun deleteReportsByIds(reportIds: List<Long>)

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun getAllChatMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages WHERE id IN (:ids)")
    suspend fun deleteChatMessagesByIds(ids: List<Long>)

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatHistory()

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    suspend fun getAllChatMessagesOnce(): List<ChatMessageEntity>

    // Analysis Queue
    @Query("SELECT * FROM analysis_queue ORDER BY queuedAt DESC")
    fun getAllQueueItems(): Flow<List<AnalysisQueueEntity>>

    @Query("SELECT * FROM analysis_queue ORDER BY queuedAt ASC")
    suspend fun getAllQueueItemsOnce(): List<AnalysisQueueEntity>

    @Query("SELECT * FROM analysis_queue WHERE status IN ('QUEUED', 'WAITING_FOR_LIMITS', 'PROCESSING') ORDER BY queuedAt ASC")
    suspend fun getPendingQueueItems(): List<AnalysisQueueEntity>

    @Query("SELECT COUNT(*) FROM analysis_queue WHERE status = 'QUEUED' OR (status = 'WAITING_FOR_LIMITS' AND retryCount < 6)")
    suspend fun countRetryableQueueItems(): Int

    @Query("SELECT * FROM analysis_queue WHERE status = 'QUEUED' OR (status = 'WAITING_FOR_LIMITS' AND retryCount < 6) ORDER BY queuedAt ASC")
    suspend fun getRetryableQueueItems(): List<AnalysisQueueEntity>

    @Query("SELECT * FROM analysis_queue WHERE id = :id")
    suspend fun getQueueItemById(id: Long): AnalysisQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItem(item: AnalysisQueueEntity): Long

    @Update
    suspend fun updateQueueItem(item: AnalysisQueueEntity)

    @Query("DELETE FROM analysis_queue WHERE id = :id")
    suspend fun deleteQueueItem(id: Long)

    @Query("UPDATE analysis_queue SET status = :status, statusDetail = :detail WHERE id = :id")
    suspend fun updateQueueStatus(id: Long, status: QueueStatus, detail: String)

    // Chapter Reviews (Offline Class 11 & 12 JSON Reviews)
    @Query("SELECT * FROM chapter_reviews ORDER BY updatedAt DESC")
    fun getAllChapterReviews(): Flow<List<ChapterReviewEntity>>

    @Query("SELECT * FROM chapter_reviews ORDER BY updatedAt DESC")
    suspend fun getAllChapterReviewsOnce(): List<ChapterReviewEntity>

    @Query("SELECT * FROM chapter_reviews WHERE chapterId = :chapterId")
    suspend fun getChapterReviewByIdOnce(chapterId: String): ChapterReviewEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapterReview(review: ChapterReviewEntity)

    @Query("DELETE FROM chapter_reviews WHERE chapterId = :chapterId")
    suspend fun deleteChapterReview(chapterId: String)

    @Query("DELETE FROM question_analyses")
    suspend fun deleteAllQuestions()

    @Query("DELETE FROM test_reports")
    suspend fun deleteAllReports()

    @Query("DELETE FROM analysis_queue")
    suspend fun deleteAllQueueItems()

    @Query("DELETE FROM chapter_reviews")
    suspend fun deleteAllChapterReviews()
}
