package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class ExamPulseConverters {
    @TypeConverter
    fun fromMarkStatus(status: MarkStatus): String = status.name

    @TypeConverter
    fun toMarkStatus(value: String): MarkStatus =
        runCatching { MarkStatus.valueOf(value) }.getOrDefault(MarkStatus.UNMARKED)

    @TypeConverter
    fun fromQueueStatus(status: QueueStatus): String = status.name

    @TypeConverter
    fun toQueueStatus(value: String): QueueStatus =
        runCatching { QueueStatus.valueOf(value) }.getOrDefault(QueueStatus.QUEUED)
}

@Database(
    entities = [
        TestReportEntity::class,
        QuestionAnalysisEntity::class,
        ChatMessageEntity::class,
        AnalysisQueueEntity::class,
        ChapterReviewEntity::class
    ],
    version = 8,
    exportSchema = false
)
@TypeConverters(ExamPulseConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun examPulseDao(): ExamPulseDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE question_analyses ADD COLUMN diagramSpec TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chapter_reviews` (
                        `chapterId` TEXT NOT NULL,
                        `chapterName` TEXT NOT NULL,
                        `classLevel` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `weakTopicsJson` TEXT NOT NULL,
                        `reviseTopicsJson` TEXT NOT NULL,
                        `practiceQuestionsCount` INTEGER NOT NULL,
                        `rawJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`chapterId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE test_reports ADD COLUMN testDate INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_test_reports_testDate_createdAt` ON `test_reports` (`testDate`, `createdAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_messages_timestamp` ON `chat_messages` (`timestamp`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_analysis_queue_status_queuedAt` ON `analysis_queue` (`status`, `queuedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chapter_reviews_updatedAt` ON `chapter_reviews` (`updatedAt`)"
                )
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE test_reports ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "UPDATE test_reports SET cloudId = 'rep_' || id WHERE cloudId = ''"
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "UPDATE chat_messages SET cloudId = 'msg_' || id WHERE cloudId = ''"
                )
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ensure non-empty cloudIds before enforcing uniqueness
                db.execSQL("UPDATE test_reports SET cloudId = 'rep_' || id WHERE TRIM(cloudId) = ''")
                db.execSQL("UPDATE chat_messages SET cloudId = 'msg_' || id WHERE TRIM(cloudId) = ''")

                // Preserve any non-blank diagramSpec from duplicate question rows before pruning collisions
                db.execSQL(
                    """
                    UPDATE question_analyses
                    SET diagramSpec = COALESCE(
                        (SELECT q2.diagramSpec FROM question_analyses q2
                         WHERE q2.reportId = question_analyses.reportId
                           AND q2.questionNumber = question_analyses.questionNumber
                           AND q2.diagramSpec != ''
                         LIMIT 1),
                        diagramSpec
                    )
                    WHERE diagramSpec = ''
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    DELETE FROM question_analyses
                    WHERE id NOT IN (
                        SELECT MIN(id) FROM question_analyses GROUP BY reportId, questionNumber
                    )
                    """.trimIndent()
                )

                // Deduplicate identical cloudIds in test_reports & chat_messages
                db.execSQL(
                    """
                    DELETE FROM test_reports
                    WHERE id NOT IN (
                        SELECT MIN(id) FROM test_reports GROUP BY cloudId
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    DELETE FROM chat_messages
                    WHERE id NOT IN (
                        SELECT MIN(id) FROM chat_messages GROUP BY cloudId
                    )
                    """.trimIndent()
                )

                // Enforce unique constraints going forward
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_test_reports_cloudId` ON `test_reports` (`cloudId`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_question_analyses_reportId_questionNumber` ON `question_analyses` (`reportId`, `questionNumber`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_messages_cloudId` ON `chat_messages` (`cloudId`)"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "exampulse_local.db"
                )
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .fallbackToDestructiveMigration()
                .build().also { INSTANCE = it }
            }
        }
    }
}
