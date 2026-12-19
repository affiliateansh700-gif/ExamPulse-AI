package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.local.MarkStatus
import com.example.data.local.QuestionAnalysisEntity
import com.example.data.local.TestDateParser
import com.example.data.local.TestReportEntity
import com.example.data.local.effectiveTestDateMillis
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal interface PdfPageSession {
    val canvas: Canvas
}

internal interface PdfDocumentBackend : AutoCloseable {
    fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageSession
    fun finishPage(page: PdfPageSession)
    fun writeTo(outputStream: OutputStream)
    override fun close()
}

private class AndroidPdfDocumentBackend : PdfDocumentBackend {
    private val document = PdfDocument()

    override fun startPage(width: Int, height: Int, pageNumber: Int): PdfPageSession {
        val pageInfo = PdfDocument.PageInfo.Builder(width, height, pageNumber).create()
        val nativePage = document.startPage(pageInfo)
        return AndroidPdfPageSession(nativePage)
    }

    override fun finishPage(page: PdfPageSession) {
        val androidPage = page as AndroidPdfPageSession
        document.finishPage(androidPage.raw)
    }

    override fun writeTo(outputStream: OutputStream) {
        document.writeTo(outputStream)
    }

    override fun close() {
        document.close()
    }
}

private class AndroidPdfPageSession(val raw: PdfDocument.Page) : PdfPageSession {
    override val canvas: Canvas
        get() = raw.canvas
}

data class GeneratedPdfResult(
    val file: File,
    val pageCount: Int,
    val questionCount: Int,
    val fileSizeBytes: Long
)

object WeaknessReportPdfGenerator {
    internal var documentBackendFactory: () -> PdfDocumentBackend = { AndroidPdfDocumentBackend() }

    private const val PAGE_WIDTH = 595 // A4 width in pt (72 dpi)
    private const val PAGE_HEIGHT = 842 // A4 height in pt (72 dpi)
    private const val MARGIN_X = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)
    private const val TOP_MARGIN_NEXT_PAGE = 48f
    private const val BOTTOM_LIMIT = PAGE_HEIGHT - 44f

    // High-contrast print palette with ExamPulse Midnight Cosmic header accent
    private val COLOR_HEADER_BG = Color.rgb(11, 18, 43)
    private val COLOR_CYAN = Color.rgb(0, 198, 224)
    private val COLOR_INDIGO = Color.rgb(79, 70, 229)
    private val COLOR_WHITE = Color.WHITE
    private val COLOR_INK = Color.rgb(15, 23, 42)
    private val COLOR_SLATE = Color.rgb(71, 85, 105)
    private val COLOR_MUTED = Color.rgb(100, 116, 139)
    private val COLOR_BORDER = Color.rgb(203, 213, 225)
    private val COLOR_CARD_BG = Color.rgb(248, 250, 252)
    private val COLOR_SUMMARY_BG = Color.rgb(238, 246, 255)
    private val COLOR_SUMMARY_BORDER = Color.rgb(147, 197, 253)
    private val COLOR_CORRECT_BG = Color.rgb(220, 252, 231)
    private val COLOR_CORRECT_FG = Color.rgb(22, 101, 52)
    private val COLOR_WRONG_BG = Color.rgb(254, 226, 226)
    private val COLOR_WRONG_FG = Color.rgb(153, 27, 27)
    private val COLOR_SKIP_BG = Color.rgb(254, 243, 199)
    private val COLOR_SKIP_FG = Color.rgb(146, 64, 14)

    fun generatePdf(
        context: Context,
        report: TestReportEntity,
        questions: List<QuestionAnalysisEntity>,
        scope: PdfExportScope,
        summary: CloudWeaknessSummary
    ): GeneratedPdfResult {
        val scopedQuestions = scope.filterQuestions(questions).sortedBy { it.questionNumber }
        val outputDir = File(context.cacheDir, "shared_pdfs").apply { mkdirs() }
        pruneOldExportedPdfs(outputDir)

        val slug = report.title
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
            .ifBlank { "test_report" }
        val scopeSlug = if (scope == PdfExportScope.WEAK_ONLY) "weakness" else "full"
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outputFile = File(outputDir, "exampulse_${slug}_${scopeSlug}_$timestamp.pdf")

        val pdfDocument = documentBackendFactory()
        val state = PdfLayoutState(
            document = pdfDocument,
            reportTitle = report.title.ifBlank { "Test Report" },
            generatedBy = summary.generatedByModel
        )

        try {
            state.startFirstPage(
                report = report,
                scope = scope,
                summary = summary,
                includedCount = scopedQuestions.size
            )
            state.drawExecutiveSummary(summary)
            state.drawFocusAndStrategy(summary)
            state.drawQuestionSectionHeader(scopedQuestions.size, scope)

            scopedQuestions.forEach { q ->
                state.drawQuestionCard(q, summary.noteFor(q.questionNumber))
            }

            state.finishAllPages()

            FileOutputStream(outputFile).use { out ->
                pdfDocument.writeTo(out)
            }
        } finally {
            pdfDocument.close()
        }

        return GeneratedPdfResult(
            file = outputFile,
            pageCount = state.completedPages.size.coerceAtLeast(1),
            questionCount = scopedQuestions.size,
            fileSizeBytes = outputFile.length()
        )
    }

    fun buildSharePdfIntent(
        context: Context,
        pdfFile: File,
        reportTitle: String
    ): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$reportTitle — Weakness Summary PDF")
            putExtra(
                Intent.EXTRA_TEXT,
                "ExamPulse AI cloud-generated question-by-question weakness summary for $reportTitle."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, "Share Weakness PDF Report").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun printPdfFile(
        context: Context,
        pdfFile: File,
        jobName: String
    ): Result<Unit> {
        return runCatching {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: throw IllegalStateException("Android Print Service is unavailable on this device.")
            val cleanJobName = jobName.ifBlank { "ExamPulse Weakness Summary" }.take(64)
            printManager.print(
                cleanJobName,
                WeaknessPdfPrintAdapter(pdfFile, "$cleanJobName.pdf"),
                PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .build()
            )
        }
    }

    private fun pruneOldExportedPdfs(dir: File) {
        val existing = dir.listFiles { f ->
            f.isFile && f.name.startsWith("exampulse_") && f.name.endsWith(".pdf")
        }?.sortedByDescending { it.lastModified() }.orEmpty()
        existing.drop(6).forEach { runCatching { it.delete() } }
    }

    private class PdfLayoutState(
        private val document: PdfDocumentBackend,
        private val reportTitle: String,
        private val generatedBy: String
    ) {
        val completedPages = mutableListOf<PdfPageSession>()
        private var currentPage: PdfPageSession? = null
        private var canvas: Canvas = Canvas()
        private var y = MARGIN_X
        private var pageNumber = 0

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

        fun startFirstPage(
            report: TestReportEntity,
            scope: PdfExportScope,
            summary: CloudWeaknessSummary,
            includedCount: Int
        ) {
            beginNewPage(isFirstPage = true)
            val dateLabel = TestDateParser.formatMediumDate(report.effectiveTestDateMillis())
            val exportedOn = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())

            // Deep cosmic hero banner (compact so it stays crisp and ink-friendly)
            val headerRect = RectF(0f, 0f, PAGE_WIDTH.toFloat(), 116f)
            fillPaint.color = COLOR_HEADER_BG
            canvas.drawRect(headerRect, fillPaint)
            fillPaint.color = COLOR_CYAN
            canvas.drawRect(0f, 112f, PAGE_WIDTH.toFloat(), 116f, fillPaint)

            textPaint.apply {
                color = COLOR_CYAN
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText("EXAMPULSE AI  •  CLOUD-GENERATED WEAKNESS REPORT", MARGIN_X, 28f, textPaint)

            textPaint.apply {
                color = COLOR_WHITE
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val titleLayout = buildLayout(reportTitle, textPaint, CONTENT_WIDTH.toInt(), maxLines = 2)
            canvas.save()
            canvas.translate(MARGIN_X, 38f)
            titleLayout.draw(canvas)
            canvas.restore()

            val metaY = 96f
            textPaint.apply {
                color = Color.rgb(203, 213, 225)
                textSize = 9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val metaLine = "${report.subject.ifBlank { "General" }}  •  Exam: $dateLabel  •  Scope: ${scope.label} ($includedCount Qs)  •  Exported: $exportedOn"
            canvas.drawText(metaLine.take(102), MARGIN_X, metaY, textPaint)

            y = 132f

            // KPI Score Strip
            val total = report.totalQuestions.coerceAtLeast(1)
            val scorePct = report.accuracyPercent.roundToInt().coerceIn(0, 100)
            val kpiGap = 8f
            val kpiWidth = (CONTENT_WIDTH - (kpiGap * 3f)) / 4f
            val kpiHeight = 52f
            drawKpiBox(MARGIN_X, y, kpiWidth, kpiHeight, "SCORE", "$scorePct%", COLOR_INDIGO, COLOR_SUMMARY_BG)
            drawKpiBox(MARGIN_X + kpiWidth + kpiGap, y, kpiWidth, kpiHeight, "CORRECT", "${report.correctCount}", COLOR_CORRECT_FG, COLOR_CORRECT_BG)
            drawKpiBox(MARGIN_X + (kpiWidth + kpiGap) * 2f, y, kpiWidth, kpiHeight, "WRONG", "${report.wrongCount}", COLOR_WRONG_FG, COLOR_WRONG_BG)
            drawKpiBox(MARGIN_X + (kpiWidth + kpiGap) * 3f, y, kpiWidth, kpiHeight, "SKIPPED", "${report.skippedCount}", COLOR_SKIP_FG, COLOR_SKIP_BG)
            y += kpiHeight + 8f

            // Distribution bar
            val barRect = RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + 6f)
            fillPaint.color = COLOR_BORDER
            canvas.drawRoundRect(barRect, 3f, 3f, fillPaint)
            val cW = (report.correctCount.toFloat() / total) * CONTENT_WIDTH
            val wW = (report.wrongCount.toFloat() / total) * CONTENT_WIDTH
            var bx = MARGIN_X
            if (cW > 0f) {
                fillPaint.color = COLOR_CORRECT_FG
                canvas.drawRect(bx, y, bx + cW, y + 6f, fillPaint)
                bx += cW
            }
            if (wW > 0f) {
                fillPaint.color = COLOR_WRONG_FG
                canvas.drawRect(bx, y, bx + wW, y + 6f, fillPaint)
                bx += wW
            }
            val sW = (MARGIN_X + CONTENT_WIDTH) - bx
            if (sW > 0f) {
                fillPaint.color = COLOR_SKIP_FG
                canvas.drawRect(bx, y, bx + sW, y + 6f, fillPaint)
            }
            y += 18f

            // Subtle cloud attribution note
            textPaint.apply {
                color = COLOR_MUTED
                textSize = 8f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            }
            canvas.drawText("Summary synthesized via $generatedBy", MARGIN_X, y, textPaint)
            y += 10f
        }

        private fun drawKpiBox(
            left: Float,
            top: Float,
            width: Float,
            height: Float,
            label: String,
            value: String,
            accentColor: Int,
            bgColor: Int
        ) {
            val rect = RectF(left, top, left + width, top + height)
            fillPaint.color = bgColor
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
            strokePaint.color = accentColor
            strokePaint.strokeWidth = 0.75f
            canvas.drawRoundRect(rect, 8f, 8f, strokePaint)

            textPaint.apply {
                color = accentColor
                textSize = 7.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(label, left + 10f, top + 16f, textPaint)

            textPaint.apply {
                color = accentColor
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(value, left + 10f, top + 40f, textPaint)
        }

        fun drawExecutiveSummary(summary: CloudWeaknessSummary) {
            textPaint.apply {
                color = COLOR_INK
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val cleaned = cleanForPrint(summary.executiveSummary)
            val bodyLayout = buildLayout(cleaned, textPaint, (CONTENT_WIDTH - 24f).toInt())
            val boxHeight = 32f + bodyLayout.height + 12f
            ensureSpace(boxHeight + 10f)

            val rect = RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + boxHeight)
            fillPaint.color = COLOR_SUMMARY_BG
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
            strokePaint.color = COLOR_SUMMARY_BORDER
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(rect, 8f, 8f, strokePaint)

            textPaint.apply {
                color = COLOR_INDIGO
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText("CLOUD AI EXECUTIVE SUMMARY", MARGIN_X + 12f, y + 18f, textPaint)

            textPaint.apply {
                color = COLOR_INK
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            canvas.save()
            canvas.translate(MARGIN_X + 12f, y + 26f)
            bodyLayout.draw(canvas)
            canvas.restore()

            y += boxHeight + 12f
        }

        fun drawFocusAndStrategy(summary: CloudWeaknessSummary) {
            if (summary.topFocusAreas.isEmpty() && summary.revisionStrategy.isEmpty()) return

            val colGap = 12f
            val colWidth = (CONTENT_WIDTH - colGap) / 2f
            val leftText = summary.topFocusAreas.joinToString("\n") { "• ${cleanForPrint(it)}" }
            val rightText = summary.revisionStrategy.mapIndexed { idx, s -> "${idx + 1}. ${cleanForPrint(s)}" }.joinToString("\n")

            textPaint.apply {
                color = COLOR_SLATE
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val innerW = (colWidth - 20f).toInt()
            val leftLayout = buildLayout(leftText.ifBlank { "No priority areas listed." }, textPaint, innerW)
            val rightLayout = buildLayout(rightText.ifBlank { "No strategy steps listed." }, textPaint, innerW)
            val cardHeight = maxOf(leftLayout.height, rightLayout.height) + 34f
            ensureSpace(cardHeight + 12f)

            drawTitledListCard(MARGIN_X, y, colWidth, cardHeight, "TOP FOCUS AREAS", COLOR_WRONG_FG, leftLayout)
            drawTitledListCard(MARGIN_X + colWidth + colGap, y, colWidth, cardHeight, "REVISION STRATEGY", COLOR_CORRECT_FG, rightLayout)
            y += cardHeight + 14f
        }

        private fun drawTitledListCard(
            left: Float,
            top: Float,
            width: Float,
            height: Float,
            title: String,
            titleColor: Int,
            layout: StaticLayout
        ) {
            val rect = RectF(left, top, left + width, top + height)
            fillPaint.color = COLOR_CARD_BG
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.8f
            canvas.drawRoundRect(rect, 8f, 8f, strokePaint)

            textPaint.apply {
                color = titleColor
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(title, left + 10f, top + 16f, textPaint)

            canvas.save()
            canvas.translate(left + 10f, top + 24f)
            layout.draw(canvas)
            canvas.restore()
        }

        fun drawQuestionSectionHeader(count: Int, scope: PdfExportScope) {
            ensureSpace(34f)
            textPaint.apply {
                color = COLOR_INK
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText("Question-by-Question Breakdown ($count • ${scope.label})", MARGIN_X, y + 14f, textPaint)
            fillPaint.color = COLOR_CYAN
            canvas.drawRect(MARGIN_X, y + 20f, MARGIN_X + CONTENT_WIDTH, y + 21.5f, fillPaint)
            y += 30f
        }

        fun drawQuestionCard(
            question: QuestionAnalysisEntity,
            note: CloudQuestionWeaknessNote?
        ) {
            val innerW = (CONTENT_WIDTH - 22f).toInt()
            val (statusLabel, badgeBg, badgeFg) = when (question.markStatus) {
                MarkStatus.CORRECT -> Triple("CORRECT", COLOR_CORRECT_BG, COLOR_CORRECT_FG)
                MarkStatus.WRONG -> Triple("WRONG", COLOR_WRONG_BG, COLOR_WRONG_FG)
                MarkStatus.UNMARKED -> Triple("SKIPPED", COLOR_SKIP_BG, COLOR_SKIP_FG)
            }

            textPaint.apply {
                color = COLOR_INK
                textSize = 9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val qBody = cleanForPrint(question.questionSummary.ifBlank { "Question ${question.questionNumber}" }).take(360)
            val qLayout = buildLayout(qBody, textPaint, innerW)

            val ansText = "Official Answer: ${cleanForPrint(question.officialAnswer.ifBlank { "-" }).take(140)}"
            textPaint.apply {
                color = COLOR_INDIGO
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val ansLayout = buildLayout(ansText, textPaint, innerW)

            val diagnosisText = note?.diagnosis?.takeIf { it.isNotBlank() }?.let { "Cloud Diagnosis: ${cleanForPrint(it)}" }
                ?: question.explanation.takeIf { it.isNotBlank() }?.let { "Explanation: ${cleanForPrint(it).take(260)}" }
            val tipText = note?.actionTip?.takeIf { it.isNotBlank() }?.let { "Action Tip: ${cleanForPrint(it)}" }

            textPaint.apply {
                color = COLOR_SLATE
                textSize = 8.3f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val diagLayout = diagnosisText?.let { buildLayout(it, textPaint, innerW - 12) }
            val tipLayout = tipText?.let { buildLayout(it, textPaint, innerW - 12) }

            val insightBoxHeight = if (diagLayout != null || tipLayout != null) {
                var h = 10f
                if (diagLayout != null) h += diagLayout.height
                if (diagLayout != null && tipLayout != null) h += 4f
                if (tipLayout != null) h += tipLayout.height
                h + 8f
            } else {
                0f
            }

            val totalHeight = 28f + qLayout.height + 6f + ansLayout.height +
                (if (insightBoxHeight > 0f) 6f + insightBoxHeight else 0f) + 10f

            ensureSpace(totalHeight + 8f)

            // Outer card
            val cardRect = RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + totalHeight)
            fillPaint.color = COLOR_WHITE
            canvas.drawRoundRect(cardRect, 8f, 8f, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 0.8f
            canvas.drawRoundRect(cardRect, 8f, 8f, strokePaint)

            // Left status bar accent
            fillPaint.color = badgeFg
            canvas.drawRoundRect(RectF(MARGIN_X, y, MARGIN_X + 4f, y + totalHeight), 4f, 4f, fillPaint)

            // Header row: Q# badge + status pill + topic/difficulty
            var cursorX = MARGIN_X + 12f
            textPaint.apply {
                color = COLOR_INK
                textSize = 10f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val qLabel = "Q${question.questionNumber}"
            canvas.drawText(qLabel, cursorX, y + 17f, textPaint)
            cursorX += textPaint.measureText(qLabel) + 8f

            textPaint.apply {
                color = badgeFg
                textSize = 7.3f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val pillW = textPaint.measureText(statusLabel) + 12f
            val pillRect = RectF(cursorX, y + 7f, cursorX + pillW, y + 20f)
            fillPaint.color = badgeBg
            canvas.drawRoundRect(pillRect, 4f, 4f, fillPaint)
            canvas.drawText(statusLabel, cursorX + 6f, y + 16.2f, textPaint)
            cursorX += pillW + 10f

            textPaint.apply {
                color = COLOR_MUTED
                textSize = 8.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val topicMeta = "${question.topic.ifBlank { "General" }}  •  ${question.difficulty.ifBlank { "Medium" }}"
            canvas.drawText(topicMeta.take(58), cursorX, y + 16.5f, textPaint)

            var cy = y + 28f

            // Question text
            canvas.save()
            canvas.translate(MARGIN_X + 12f, cy)
            qLayout.draw(canvas)
            canvas.restore()
            cy += qLayout.height + 5f

            // Official answer
            canvas.save()
            canvas.translate(MARGIN_X + 12f, cy)
            ansLayout.draw(canvas)
            canvas.restore()
            cy += ansLayout.height + 6f

            // Cloud diagnosis / action tip box
            if (insightBoxHeight > 0f) {
                val insightRect = RectF(MARGIN_X + 12f, cy, MARGIN_X + CONTENT_WIDTH - 10f, cy + insightBoxHeight)
                fillPaint.color = COLOR_CARD_BG
                canvas.drawRoundRect(insightRect, 6f, 6f, fillPaint)
                strokePaint.color = COLOR_SUMMARY_BORDER
                strokePaint.strokeWidth = 0.6f
                canvas.drawRoundRect(insightRect, 6f, 6f, strokePaint)

                var iy = cy + 6f
                if (diagLayout != null) {
                    canvas.save()
                    canvas.translate(MARGIN_X + 18f, iy)
                    diagLayout.draw(canvas)
                    canvas.restore()
                    iy += diagLayout.height + 4f
                }
                if (tipLayout != null) {
                    canvas.save()
                    canvas.translate(MARGIN_X + 18f, iy)
                    tipLayout.draw(canvas)
                    canvas.restore()
                }
            }

            y += totalHeight + 8f
        }

        private fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > BOTTOM_LIMIT) {
                finishCurrentPage()
                beginNewPage(isFirstPage = false)
            }
        }

        private fun beginNewPage(isFirstPage: Boolean) {
            pageNumber++
            val page = document.startPage(PAGE_WIDTH, PAGE_HEIGHT, pageNumber)
            currentPage = page
            canvas = page.canvas
            fillPaint.color = COLOR_WHITE
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), fillPaint)

            if (!isFirstPage) {
                textPaint.apply {
                    color = COLOR_MUTED
                    textSize = 8f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("ExamPulse AI  •  ${reportTitle.take(56)}", MARGIN_X, 24f, textPaint)
                fillPaint.color = COLOR_BORDER
                canvas.drawRect(MARGIN_X, 30f, MARGIN_X + CONTENT_WIDTH, 31f, fillPaint)
                y = TOP_MARGIN_NEXT_PAGE
            } else {
                y = MARGIN_X
            }
        }

        private fun drawFooter(pageNum: Int) {
            fillPaint.color = COLOR_BORDER
            canvas.drawRect(MARGIN_X, PAGE_HEIGHT - 30f, MARGIN_X + CONTENT_WIDTH, PAGE_HEIGHT - 29.2f, fillPaint)
            textPaint.apply {
                color = COLOR_MUTED
                textSize = 7.8f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            canvas.drawText("Generated with ExamPulse AI • Printable Weakness Summary", MARGIN_X, PAGE_HEIGHT - 16f, textPaint)
            val pageTag = "Page $pageNum"
            val pw = textPaint.measureText(pageTag)
            canvas.drawText(pageTag, PAGE_WIDTH - MARGIN_X - pw, PAGE_HEIGHT - 16f, textPaint)
        }

        private fun finishCurrentPage() {
            val page = currentPage ?: return
            drawFooter(pageNumber)
            document.finishPage(page)
            completedPages.add(page)
            currentPage = null
        }

        fun finishAllPages() {
            finishCurrentPage()
        }

        private fun buildLayout(
            text: String,
            paint: TextPaint,
            widthPx: Int,
            maxLines: Int = Int.MAX_VALUE
        ): StaticLayout {
            val safeWidth = widthPx.coerceAtLeast(16)
            return StaticLayout.Builder
                .obtain(text, 0, text.length, paint, safeWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.5f, 1.0f)
                .setIncludePad(false)
                .setMaxLines(maxLines)
                .build()
        }

        private fun cleanForPrint(raw: String): String {
            return raw
                .replace("$$", "")
                .replace("$", "")
                .replace("**", "")
                .replace("\\cdot", "·")
                .replace("\\times", "×")
                .replace("\\pm", "±")
                .replace("\\le", "≤")
                .replace("\\ge", "≥")
                .replace("\\neq", "≠")
                .replace("\\rightarrow", "→")
                .replace("\\to", "→")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }

    private class WeaknessPdfPrintAdapter(
        private val pdfFile: File,
        private val fileName: String
    ) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(fileName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            try {
                FileInputStream(pdfFile).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback.onWriteCancelled()
                                return
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.localizedMessage ?: "Failed to print PDF report.")
            }
        }
    }
}
