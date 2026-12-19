package com.example.export

import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestReportEntity
import java.io.File

enum class PdfExportScope(val label: String, val subtitle: String) {
    WEAK_ONLY(
        label = "Wrong & Skipped",
        subtitle = "Focus on missed questions"
    ),
    ALL_QUESTIONS(
        label = "All Questions",
        subtitle = "Full test breakdown"
    );

    fun filterQuestions(questions: List<QuestionAnalysisEntity>): List<QuestionAnalysisEntity> {
        return when (this) {
            WEAK_ONLY -> questions.filter {
                it.markStatus != com.example.data.local.MarkStatus.CORRECT
            }
            ALL_QUESTIONS -> questions
        }
    }
}

data class CloudQuestionWeaknessNote(
    val questionNumber: Int,
    val diagnosis: String,
    val actionTip: String
)

data class CloudWeaknessSummary(
    val executiveSummary: String,
    val topFocusAreas: List<String>,
    val revisionStrategy: List<String>,
    val questionNotes: List<CloudQuestionWeaknessNote>,
    val generatedByModel: String = "Cloud AI (Gemini)"
) {
    fun noteFor(questionNumber: Int): CloudQuestionWeaknessNote? {
        return questionNotes.firstOrNull { it.questionNumber == questionNumber }
    }
}

fun interface WeaknessSummaryCloudGenerator {
    suspend fun generateWeaknessSummaryForPdf(
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>,
        scope: PdfExportScope,
        onStatusUpdate: ((String) -> Unit)?
    ): Result<CloudWeaknessSummary>
}

sealed interface PdfExportUiState {
    data object Idle : PdfExportUiState

    data class Generating(
        val scope: PdfExportScope,
        val statusMessage: String
    ) : PdfExportUiState

    data class Ready(
        val pdfFile: File,
        val scope: PdfExportScope,
        val summary: CloudWeaknessSummary,
        val questionCount: Int,
        val pageCount: Int,
        val fileSizeBytes: Long
    ) : PdfExportUiState

    data class Error(
        val scope: PdfExportScope,
        val message: String
    ) : PdfExportUiState
}
