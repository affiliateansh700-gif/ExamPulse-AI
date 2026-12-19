package com.example.ui.components

import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.PulseCyanSoft
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

sealed interface StudyMarkdownBlock {
    data class Heading(val level: Int, val text: String) : StudyMarkdownBlock
    data class Paragraph(val text: String) : StudyMarkdownBlock
    data class BulletItem(val text: String) : StudyMarkdownBlock
    data class NumberedItem(val numberLabel: String, val text: String) : StudyMarkdownBlock
    data class BlockQuote(val text: String) : StudyMarkdownBlock
    data class CodeBlock(val language: String, val code: String) : StudyMarkdownBlock
    data class MathBlock(val expression: String) : StudyMarkdownBlock
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : StudyMarkdownBlock
    data object Divider : StudyMarkdownBlock
}

private val INLINE_TOKEN_REGEX = Regex("""(`[^`\n]+`|\*\*[^*\n]+\*\*|\*[^*\n]+\*)""")

object StudyMarkdownParser {

    private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.+)$")
    private val BULLET_REGEX = Regex("^[-*•]\\s+(.+)$")
    private val NUM_REGEX = Regex("^(\\d+[.)])\\s+(.+)$")
    private val parsedBlocksCache = LruCache<String, List<StudyMarkdownBlock>>(64)

    fun parse(markdown: String, enableCache: Boolean = true): List<StudyMarkdownBlock> {
        if (enableCache && markdown.length <= 8192) {
            parsedBlocksCache.get(markdown)?.let { return it }
        }
        val lines = markdown.replace("\r\n", "\n").lines()
        val blocks = mutableListOf<StudyMarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isBlank()) {
                i++
                continue
            }

            // 1. Fenced code block ```lang ... ```
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                blocks.add(StudyMarkdownBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n")))
                continue
            }

            // 2. Display math block $$ ... $$ or \[ ... \]
            if ((trimmed.startsWith("$$") || trimmed.startsWith("\\[")) &&
                (trimmed.endsWith("$$") || trimmed.endsWith("\\]")) &&
                trimmed.length > 4
            ) {
                val inner = trimmed
                    .removePrefix("$$").removeSuffix("$$")
                    .removePrefix("\\[").removeSuffix("\\]")
                    .trim()
                blocks.add(StudyMarkdownBlock.MathBlock(inner))
                i++
                continue
            }
            if (trimmed == "$$" || trimmed == "\\[") {
                val mathLines = mutableListOf<String>()
                i++
                while (i < lines.size && lines[i].trim() != "$$" && lines[i].trim() != "\\]") {
                    mathLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                blocks.add(StudyMarkdownBlock.MathBlock(mathLines.joinToString("\n").trim()))
                continue
            }

            // 3. Horizontal rule
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                blocks.add(StudyMarkdownBlock.Divider)
                i++
                continue
            }

            // 4. Markdown headings # .. ####
            val headingMatch = HEADING_REGEX.find(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val title = headingMatch.groupValues[2].trim()
                blocks.add(StudyMarkdownBlock.Heading(level = level, text = title))
                i++
                continue
            }

            // 5. Markdown table (header + separator row |---|)
            if (trimmed.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
                val headers = parseTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotBlank()) {
                    rows.add(parseTableRow(lines[i]))
                    i++
                }
                blocks.add(StudyMarkdownBlock.TableBlock(headers = headers, rows = rows))
                continue
            }

            // 6. Blockquote > ...
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                blocks.add(StudyMarkdownBlock.BlockQuote(quoteLines.joinToString("\n")))
                continue
            }

            // 7. Bullet item (- , * , • )
            val bulletMatch = BULLET_REGEX.find(trimmed)
            if (bulletMatch != null) {
                blocks.add(StudyMarkdownBlock.BulletItem(bulletMatch.groupValues[1].trim()))
                i++
                continue
            }

            // 8. Numbered list item (1. , 2) )
            val numMatch = NUM_REGEX.find(trimmed)
            if (numMatch != null) {
                blocks.add(
                    StudyMarkdownBlock.NumberedItem(
                        numberLabel = numMatch.groupValues[1],
                        text = numMatch.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            // 9. Standard paragraph (merge consecutive plain lines)
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i].trim()
                if (cur.isBlank() ||
                    cur.startsWith("#") ||
                    cur.startsWith("```") ||
                    cur.startsWith(">") ||
                    cur == "---" || cur == "***" || cur == "___" ||
                    cur == "$$" || cur == "\\[" ||
                    BULLET_REGEX.matches(cur) ||
                    NUM_REGEX.matches(cur) ||
                    (cur.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1]))
                ) {
                    break
                }
                paraLines.add(cur)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(StudyMarkdownBlock.Paragraph(paraLines.joinToString(" ")))
            } else {
                i++
            }
        }
        if (enableCache && markdown.length <= 8192) {
            parsedBlocksCache.put(markdown, blocks)
        }
        return blocks
    }

    private fun isTableSeparator(line: String): Boolean {
        val t = line.trim()
        return t.contains("|") && t.contains("-") &&
            t.replace("|", "").replace("-", "").replace(":", "").trim().isEmpty()
    }

    private fun parseTableRow(line: String): List<String> {
        return line.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split("|")
            .map { it.trim() }
    }
}

private val inlineFormattedCache = LruCache<String, AnnotatedString>(256)

/**
 * Combines inline Markdown (**bold**, *italic*, `code`) with MathTextFormatter LaTeX styling.
 */
fun formatInlineMarkdownAndMath(
    raw: String,
    mathAccentColor: Color = PulseCyan,
    codeColor: Color = PulseCyan,
    enableCache: Boolean = true
): AnnotatedString {
    if (raw.isBlank()) return AnnotatedString("")
    if (!raw.contains('`') && !raw.contains('*')) {
        return MathTextFormatter.formatToAnnotatedString(raw, mathAccentColor)
    }
    val useCache = enableCache && mathAccentColor == PulseCyan && codeColor == PulseCyan && raw.length <= 1536
    if (useCache) {
        inlineFormattedCache.get(raw)?.let { return it }
    }

    // Tokenize inline **bold**, *italic*, and `code` segments while running MathTextFormatter on text spans
    val result = buildAnnotatedString {
        var lastIndex = 0
        for (match in INLINE_TOKEN_REGEX.findAll(raw)) {
            if (match.range.first > lastIndex) {
                val plainSegment = raw.substring(lastIndex, match.range.first)
                append(MathTextFormatter.formatToAnnotatedString(plainSegment, mathAccentColor))
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                    val inner = token.substring(1, token.length - 1)
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            color = codeColor,
                            background = MidnightElevated,
                            fontWeight = FontWeight.Medium
                        )
                    ) {
                        append(" $inner ")
                    }
                }
                token.startsWith("**") && token.endsWith("**") && token.length >= 4 -> {
                    val inner = token.substring(2, token.length - 2)
                    val formattedInner = MathTextFormatter.formatToAnnotatedString(inner, mathAccentColor)
                    val start = length
                    append(formattedInner)
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary), start, length)
                }
                token.startsWith("*") && token.endsWith("*") && token.length >= 2 -> {
                    val inner = token.substring(1, token.length - 1)
                    val formattedInner = MathTextFormatter.formatToAnnotatedString(inner, mathAccentColor)
                    val start = length
                    append(formattedInner)
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                }
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < raw.length) {
            append(MathTextFormatter.formatToAnnotatedString(raw.substring(lastIndex), mathAccentColor))
        }
    }
    if (useCache) {
        inlineFormattedCache.put(raw, result)
    }
    return result
}

@Composable
fun FormattedStudyResponse(
    text: String,
    modifier: Modifier = Modifier,
    baseColor: Color = TextPrimary,
    baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    enableCache: Boolean = true
) {
    val blocks = remember(text, enableCache) { StudyMarkdownParser.parse(text, enableCache = enableCache) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is StudyMarkdownBlock.Heading -> {
                    val (style, color) = when (block.level) {
                        1 -> TextStyle(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            lineHeight = 25.sp
                        ) to PulseCyan
                        2 -> TextStyle(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 23.sp
                        ) to TextPrimary
                        else -> TextStyle(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp,
                            lineHeight = 21.sp
                        ) to PulseCyan
                    }
                    val formatted = remember(block.text, enableCache) {
                        formatInlineMarkdownAndMath(block.text, enableCache = enableCache)
                    }
                    Text(
                        text = formatted,
                        style = style,
                        color = color,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is StudyMarkdownBlock.Paragraph -> {
                    val formatted = remember(block.text, enableCache) {
                        formatInlineMarkdownAndMath(block.text, enableCache = enableCache)
                    }
                    Text(
                        text = formatted,
                        style = baseStyle,
                        color = baseColor
                    )
                }

                is StudyMarkdownBlock.BulletItem -> {
                    val formatted = remember(block.text, enableCache) {
                        formatInlineMarkdownAndMath(block.text, enableCache = enableCache)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = baseStyle,
                            fontWeight = FontWeight.Bold,
                            color = PulseCyan,
                            modifier = Modifier.padding(end = 8.dp, top = 0.dp)
                        )
                        Text(
                            text = formatted,
                            style = baseStyle,
                            color = baseColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is StudyMarkdownBlock.NumberedItem -> {
                    val formatted = remember(block.text, enableCache) {
                        formatInlineMarkdownAndMath(block.text, enableCache = enableCache)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.numberLabel,
                            style = baseStyle,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFamily,
                            color = ElectricIndigo,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = formatted,
                            style = baseStyle,
                            color = baseColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is StudyMarkdownBlock.BlockQuote -> {
                    val formatted = remember(block.text, enableCache) {
                        formatInlineMarkdownAndMath(block.text, enableCache = enableCache)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ElectricIndigoSoft.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(ElectricIndigo)
                            )
                            Text(
                                text = formatted,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                is StudyMarkdownBlock.MathBlock -> {
                    val formatted = remember(block.expression) {
                        MathTextFormatter.formatToAnnotatedString("$${block.expression}$", PulseCyan)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PulseCyanSoft.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = formatted,
                                style = MaterialTheme.typography.bodyLarge,
                                fontFamily = JetBrainsMonoFamily,
                                color = PulseCyan
                            )
                        }
                    }
                }

                is StudyMarkdownBlock.CodeBlock -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightBg,
                        border = BorderStroke(1.dp, MidnightBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            if (block.language.isNotBlank()) {
                                Surface(
                                    color = MidnightElevated,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = block.language.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PulseCyan,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Text(
                                text = block.code,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = JetBrainsMonoFamily,
                                color = TextPrimary,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            )
                        }
                    }
                }

                is StudyMarkdownBlock.TableBlock -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightSurface,
                        border = BorderStroke(1.dp, MidnightBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(8.dp)
                        ) {
                            // Header row
                            Row(
                                modifier = Modifier
                                    .background(MidnightElevated, RoundedCornerShape(8.dp))
                                    .padding(vertical = 8.dp, horizontal = 6.dp)
                            ) {
                                block.headers.forEach { header ->
                                    val formattedHeader = remember(header) { formatInlineMarkdownAndMath(header) }
                                    Text(
                                        text = formattedHeader,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = PulseCyan,
                                        modifier = Modifier
                                            .width(130.dp)
                                            .padding(horizontal = 6.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            block.rows.forEachIndexed { idx, rowCells ->
                                Row(
                                    modifier = Modifier
                                        .background(
                                            if (idx % 2 == 1) MidnightElevated.copy(alpha = 0.35f) else Color.Transparent,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .padding(vertical = 6.dp, horizontal = 6.dp)
                                ) {
                                    val cellCount = block.headers.size.coerceAtLeast(rowCells.size)
                                    for (c in 0 until cellCount) {
                                        val cellText = rowCells.getOrNull(c).orEmpty()
                                        val formattedCell = remember(cellText) { formatInlineMarkdownAndMath(cellText) }
                                        Text(
                                            text = formattedCell,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                            modifier = Modifier
                                                .width(130.dp)
                                                .padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                StudyMarkdownBlock.Divider -> {
                    HorizontalDivider(
                        color = MidnightBorder,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}
