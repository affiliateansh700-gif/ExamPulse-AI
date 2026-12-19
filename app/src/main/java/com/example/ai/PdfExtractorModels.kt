package com.example.ai

import android.content.Context
import android.net.Uri
import com.squareup.moshi.JsonClass
import java.io.File

data class PdfDocumentPayload(
    val uriString: String,
    val fileName: String,
    val sizeBytes: Long,
    val bytes: ByteArray = ByteArray(0),
    val cachedFilePath: String? = null
) {
    val sizeLabel: String
        get() {
            val kb = sizeBytes / 1024.0
            return if (kb >= 1024.0) {
                String.format("%.1f MB", kb / 1024.0)
            } else {
                String.format("%.0f KB", kb.coerceAtLeast(1.0))
            }
        }

    /**
     * Resolves PDF bytes on demand without keeping multi-MB arrays pinned in ViewModel UI state.
     */
    fun resolveBytes(context: Context? = null): ByteArray {
        if (bytes.isNotEmpty()) return bytes
        if (!cachedFilePath.isNullOrBlank()) {
            val file = File(cachedFilePath)
            if (file.exists() && file.length() > 0L) {
                return file.readBytes()
            }
        }
        if (context != null && uriString.isNotBlank()) {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                val f = File(uri.path!!)
                if (f.exists()) return f.readBytes()
            }
            return context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
        }
        return ByteArray(0)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PdfDocumentPayload) return false
        return uriString == other.uriString &&
            fileName == other.fileName &&
            sizeBytes == other.sizeBytes &&
            cachedFilePath == other.cachedFilePath &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = uriString.hashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + sizeBytes.hashCode()
        result = 31 * result + (cachedFilePath?.hashCode() ?: 0)
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

@JsonClass(generateAdapter = true)
data class ExtractedQuestion(
    val questionNumber: Int,
    val topic: String,
    val difficulty: String,
    val officialAnswer: String,
    val questionSummary: String
)

@JsonClass(generateAdapter = true)
data class ExtractedTestPaper(
    val detectedTitle: String,
    val detectedSubject: String,
    val totalQuestions: Int,
    val questions: List<ExtractedQuestion>
)

@JsonClass(generateAdapter = true)
data class QuestionExplanationItem(
    val questionNumber: Int,
    val explanation: String
)

@JsonClass(generateAdapter = true)
data class DiagnosticWeakTopicPayload(
    val topic: String,
    val severity: String,
    val mistakePattern: String,
    val recommendation: String
)

@JsonClass(generateAdapter = true)
data class DiagnosticStudyStepPayload(
    val priority: Int,
    val title: String,
    val actionDetail: String,
    val estimatedMinutes: Int
)

@JsonClass(generateAdapter = true)
data class DiagnosticReportPayload(
    val summaryInsight: String,
    val weakTopics: List<DiagnosticWeakTopicPayload>,
    val studyPlan: List<DiagnosticStudyStepPayload>,
    val questionExplanations: List<QuestionExplanationItem>
)

data class AiExecutionResult<T>(
    val data: T,
    val engineLabel: String,
    val usedFallback: Boolean,
    val fallbackReason: String? = null
)
