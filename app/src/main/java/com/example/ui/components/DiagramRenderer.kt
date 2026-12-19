package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.icons.AccountTree
import com.example.ui.icons.AppIcons
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class LabelAnchor { START, MIDDLE, END }

sealed interface SvgPathCommand {
    data class MoveTo(val x: Float, val y: Float) : SvgPathCommand
    data class LineTo(val x: Float, val y: Float) : SvgPathCommand
    data class QuadTo(val cx: Float, val cy: Float, val x: Float, val y: Float) : SvgPathCommand
    data class CubicTo(val c1x: Float, val c1y: Float, val c2x: Float, val c2y: Float, val x: Float, val y: Float) : SvgPathCommand
    data object Close : SvgPathCommand
}

sealed interface DiagramPrimitive {
    data class Line(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val label: String = "",
        val isArrow: Boolean = false,
        val strokeColor: Color? = null,
        val strokeWidthNorm: Float = 1f,
        val dashed: Boolean = false
    ) : DiagramPrimitive

    data class Rect(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val label: String = "",
        val rx: Float = 0f,
        val ry: Float = 0f,
        val strokeColor: Color? = null,
        val fillColor: Color? = null,
        val strokeWidthNorm: Float = 1f,
        val dashed: Boolean = false
    ) : DiagramPrimitive

    data class Circle(
        val cx: Float,
        val cy: Float,
        val r: Float,
        val label: String = "",
        val strokeColor: Color? = null,
        val fillColor: Color? = null,
        val strokeWidthNorm: Float = 1f,
        val dashed: Boolean = false
    ) : DiagramPrimitive

    data class Ellipse(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        val strokeColor: Color? = null,
        val fillColor: Color? = null,
        val strokeWidthNorm: Float = 1f,
        val dashed: Boolean = false
    ) : DiagramPrimitive

    data class Curve(
        val x1: Float,
        val y1: Float,
        val cx: Float,
        val cy: Float,
        val x2: Float,
        val y2: Float,
        val label: String = ""
    ) : DiagramPrimitive

    data class Triangle(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val x3: Float,
        val y3: Float,
        val label: String = ""
    ) : DiagramPrimitive

    data class Polyline(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean = false,
        val isArrowEnd: Boolean = false,
        val strokeColor: Color? = null,
        val fillColor: Color? = null,
        val strokeWidthNorm: Float = 1f,
        val dashed: Boolean = false
    ) : DiagramPrimitive

    data class VectorPath(
        val commands: List<SvgPathCommand>,
        val strokeColor: Color? = null,
        val fillColor: Color? = null,
        val strokeWidthNorm: Float = 1f,
        val dashed: Boolean = false,
        val isArrowEnd: Boolean = false,
        val endSegment: Pair<Pair<Float, Float>, Pair<Float, Float>>? = null
    ) : DiagramPrimitive

    data class Label(
        val x: Float,
        val y: Float,
        val text: String,
        val anchor: LabelAnchor = LabelAnchor.MIDDLE,
        val color: Color? = null,
        val fontSizeSp: Float = 11f
    ) : DiagramPrimitive
}

sealed interface ParsedDiagram {
    data class VectorCanvas(
        val title: String,
        val primitives: List<DiagramPrimitive>,
        val aspectRatio: Float = 1.45f
    ) : ParsedDiagram
    data class Flowchart(val chains: List<List<String>>) : ParsedDiagram
    data class AsciiSchematic(val rawText: String) : ParsedDiagram
}

object DiagramSpecParser {

    private val TYPE_REGEX = Regex("""(?im)^TYPE\s*:\s*(.+)$""")
    private val ARROW_SPLIT_REGEX = Regex("""--+>|->""")
    private val NUM_REGEX = Regex("""[-+]?\d*\.?\d+""")
    private val SVG_TAG_SNIFF_REGEX = Regex("""<\s*(svg|path|line|circle|rect|ellipse|polygon|polyline|g)\b""", RegexOption.IGNORE_CASE)

    fun parse(rawSpec: String): ParsedDiagram? {
        val clean = rawSpec.replace("\r\n", "\n").trim()
        if (clean.isBlank() || clean.equals("none", ignoreCase = true) || clean.equals("null", ignoreCase = true)) {
            return null
        }

        // 1. Full SVG vector specification (svg / path / primitives / groups / transforms / markers)
        if (SVG_TAG_SNIFF_REGEX.containsMatchIn(clean)) {
            val svgOut = SvgParser.parse(clean)
            if (svgOut.primitives.isNotEmpty()) {
                return ParsedDiagram.VectorCanvas(
                    title = "SVG Vector",
                    primitives = svgOut.primitives,
                    aspectRatio = svgOut.aspectRatio
                )
            }
        }

        // 2. ExamPulse structured text vector DSL (LINE:, ARROW:, RECT:, CIRCLE:, CURVE:, TRIANGLE:, TEXT:)
        val vectorPrims = parseVectorDsl(clean)
        if (vectorPrims.isNotEmpty()) {
            val typeTitle = TYPE_REGEX.find(clean)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotBlank() } ?: "Question Diagram"
            return ParsedDiagram.VectorCanvas(typeTitle, vectorPrims, aspectRatio = 1.45f)
        }

        // 3. Mermaid / arrow flowchart chains (e.g., "[A] -> [B] -> [C]")
        val lines = clean.lines().map { it.trim() }.filter { it.isNotBlank() }
        val arrowChains = lines.mapNotNull { line ->
            if ((line.contains("-->") || line.contains("->")) && !line.contains("+---")) {
                val parts = line.split(ARROW_SPLIT_REGEX)
                    .map { it.trim().removeSurrounding("[", "]").removeSurrounding("(", ")").trim() }
                    .filter { it.isNotBlank() }
                if (parts.size >= 2) parts else null
            } else null
        }
        if (arrowChains.isNotEmpty()) {
            return ParsedDiagram.Flowchart(arrowChains)
        }

        // 4. Fallback: ASCII / Unicode schematic art rendered crisply in a monospace blueprint box
        return ParsedDiagram.AsciiSchematic(clean)
    }

    private fun parseVectorDsl(text: String): List<DiagramPrimitive> {
        val list = mutableListOf<DiagramPrimitive>()

        text.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isBlank()) return@forEach
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) return@forEach

            val cmd = line.substring(0, colonIdx).trim().uppercase()
            val rest = line.substring(colonIdx + 1).trim()
            val pipeIdx = rest.indexOf('|')
            val coordsPart = if (pipeIdx >= 0) rest.substring(0, pipeIdx).trim() else rest
            val labelPart = if (pipeIdx >= 0) rest.substring(pipeIdx + 1).trim() else ""
            val nums = NUM_REGEX.findAll(coordsPart).mapNotNull { it.value.toFloatOrNull() }.toList()

            when (cmd) {
                "LINE", "ARROW" -> if (nums.size >= 4) {
                    list.add(
                        DiagramPrimitive.Line(
                            x1 = nums[0].coerceIn(0f, 100f),
                            y1 = nums[1].coerceIn(0f, 100f),
                            x2 = nums[2].coerceIn(0f, 100f),
                            y2 = nums[3].coerceIn(0f, 100f),
                            label = labelPart,
                            isArrow = cmd == "ARROW"
                        )
                    )
                }
                "RECT", "BOX" -> if (nums.size >= 4) {
                    list.add(
                        DiagramPrimitive.Rect(
                            x = nums[0].coerceIn(0f, 100f),
                            y = nums[1].coerceIn(0f, 100f),
                            w = nums[2].coerceIn(1f, 100f),
                            h = nums[3].coerceIn(1f, 100f),
                            label = labelPart
                        )
                    )
                }
                "CIRCLE" -> if (nums.size >= 3) {
                    list.add(
                        DiagramPrimitive.Circle(
                            cx = nums[0].coerceIn(0f, 100f),
                            cy = nums[1].coerceIn(0f, 100f),
                            r = nums[2].coerceIn(1f, 50f),
                            label = labelPart
                        )
                    )
                }
                "CURVE", "ARC" -> if (nums.size >= 6) {
                    list.add(
                        DiagramPrimitive.Curve(
                            x1 = nums[0].coerceIn(0f, 100f),
                            y1 = nums[1].coerceIn(0f, 100f),
                            cx = nums[2].coerceIn(0f, 100f),
                            cy = nums[3].coerceIn(0f, 100f),
                            x2 = nums[4].coerceIn(0f, 100f),
                            y2 = nums[5].coerceIn(0f, 100f),
                            label = labelPart
                        )
                    )
                }
                "TRIANGLE" -> if (nums.size >= 6) {
                    list.add(
                        DiagramPrimitive.Triangle(
                            x1 = nums[0].coerceIn(0f, 100f),
                            y1 = nums[1].coerceIn(0f, 100f),
                            x2 = nums[2].coerceIn(0f, 100f),
                            y2 = nums[3].coerceIn(0f, 100f),
                            x3 = nums[4].coerceIn(0f, 100f),
                            y3 = nums[5].coerceIn(0f, 100f),
                            label = labelPart
                        )
                    )
                }
                "TEXT", "LABEL" -> if (nums.size >= 2 && labelPart.isNotBlank()) {
                    list.add(
                        DiagramPrimitive.Label(
                            x = nums[0].coerceIn(0f, 100f),
                            y = nums[1].coerceIn(0f, 100f),
                            text = labelPart
                        )
                    )
                }
            }
        }
        return list
    }
}

private data class LabelKey(
    val raw: String,
    val colorArgb: Int,
    val fontSizeSp: Float
)

@Composable
fun DiagramCanvasCard(
    diagramSpec: String,
    modifier: Modifier = Modifier
) {
    val parsed = remember(diagramSpec) { DiagramSpecParser.parse(diagramSpec) } ?: return
    val textMeasurer = rememberTextMeasurer()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MidnightBg,
        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = AppIcons.AccountTree,
                    contentDescription = "Question diagram",
                    tint = PulseCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when (parsed) {
                        is ParsedDiagram.VectorCanvas -> "Diagram (${parsed.title})"
                        is ParsedDiagram.Flowchart -> "Process / Circuit Diagram"
                        is ParsedDiagram.AsciiSchematic -> "Schematic Diagram"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PulseCyan
                )
            }

            when (parsed) {
                is ParsedDiagram.VectorCanvas -> {
                    val reusablePath = remember { Path() }
                    val measuredLabels = remember(parsed, textMeasurer) {
                        val map = HashMap<LabelKey, TextLayoutResult>()
                        parsed.primitives.forEach { primitive ->
                            val (raw, color, fontSp) = when (primitive) {
                                is DiagramPrimitive.Line -> Triple(primitive.label, Color(0xFFF1F5F9), 11f)
                                is DiagramPrimitive.Rect -> Triple(primitive.label, Color(0xFFF1F5F9), 11f)
                                is DiagramPrimitive.Circle -> Triple(primitive.label, Color(0xFFF1F5F9), 11f)
                                is DiagramPrimitive.Curve -> Triple(primitive.label, Color(0xFFF1F5F9), 11f)
                                is DiagramPrimitive.Triangle -> Triple(primitive.label, Color(0xFFF1F5F9), 11f)
                                is DiagramPrimitive.Label -> Triple(
                                    primitive.text,
                                    primitive.color ?: Color(0xFFF1F5F9),
                                    primitive.fontSizeSp
                                )
                                is DiagramPrimitive.Ellipse,
                                is DiagramPrimitive.Polyline,
                                is DiagramPrimitive.VectorPath -> Triple("", Color(0xFFF1F5F9), 11f)
                            }
                            if (raw.isNotBlank()) {
                                val key = LabelKey(raw, color.hashCode(), fontSp)
                                if (!map.containsKey(key)) {
                                    val formatted = MathTextFormatter.formatToPlainReadable(raw)
                                    map[key] = textMeasurer.measure(
                                        text = formatted,
                                        style = TextStyle(
                                            color = color,
                                            fontSize = fontSp.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                        map
                    }

                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0A1220), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        val aspect = parsed.aspectRatio.coerceIn(0.65f, 2.2f)
                        val idealH = (maxWidth / aspect).coerceIn(170.dp, 310.dp)
                        val idealW = (idealH * aspect).coerceAtMost(maxWidth)

                        Spacer(
                            modifier = Modifier
                                .width(idealW)
                                .height(idealH)
                                .drawWithCache {
                                    val gridSteps = 10
                                    val gridVertStart = Array(gridSteps - 1) { i ->
                                        Offset((size.width * (i + 1)) / gridSteps, 0f)
                                    }
                                    val gridVertEnd = Array(gridSteps - 1) { i ->
                                        Offset((size.width * (i + 1)) / gridSteps, size.height)
                                    }
                                    val gridHorizStart = Array(gridSteps - 1) { i ->
                                        Offset(0f, (size.height * (i + 1)) / gridSteps)
                                    }
                                    val gridHorizEnd = Array(gridSteps - 1) { i ->
                                        Offset(size.width, (size.height * (i + 1)) / gridSteps)
                                    }
                                    onDrawBehind {
                                        for (idx in gridVertStart.indices) {
                                            drawLine(DIAGRAM_GRID_COLOR, gridVertStart[idx], gridVertEnd[idx], strokeWidth = 1f)
                                            drawLine(DIAGRAM_GRID_COLOR, gridHorizStart[idx], gridHorizEnd[idx], strokeWidth = 1f)
                                        }
                                        parsed.primitives.forEach { primitive ->
                                            drawDiagramPrimitive(primitive, measuredLabels, reusablePath)
                                        }
                                    }
                                }
                        )
                    }
                }

                is ParsedDiagram.Flowchart -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                    ) {
                        parsed.chains.forEach { chain ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                chain.forEachIndexed { idx, nodeLabel ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MidnightElevated,
                                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.8f))
                                    ) {
                                        Text(
                                            text = MathTextFormatter.formatToPlainReadable(nodeLabel),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextPrimary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    if (idx < chain.lastIndex) {
                                        Text(
                                            text = "  ➔  ",
                                            color = PulseCyan,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is ParsedDiagram.AsciiSchematic -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0A1220), RoundedCornerShape(10.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = parsed.rawText,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

private val DIAGRAM_GRID_COLOR = Color(0xFF17243A)
private val DIAGRAM_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val DIAGRAM_STROKE_35_ROUND = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val DIAGRAM_STROKE_4_ROUND = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val DIAGRAM_FILL_RECT = ElectricIndigo.copy(alpha = 0.22f)
private val DIAGRAM_FILL_SHAPE = ElectricIndigo.copy(alpha = 0.2f)

private fun DrawScope.drawArrowHead(color: Color, from: Offset, to: Offset, strokePx: Float) {
    val dx = (to.x - from.x).toDouble()
    val dy = (to.y - from.y).toDouble()
    if (dx * dx + dy * dy < 1e-4) return
    val angle = atan2(dy, dx)
    val headLen = (strokePx * 3.8f).coerceIn(11f, 20f)
    val spread = Math.toRadians(28.0)
    val p1 = Offset(
        (to.x - headLen * cos(angle - spread)).toFloat(),
        (to.y - headLen * sin(angle - spread)).toFloat()
    )
    val p2 = Offset(
        (to.x - headLen * cos(angle + spread)).toFloat(),
        (to.y - headLen * sin(angle + spread)).toFloat()
    )
    drawLine(color, to, p1, strokeWidth = strokePx, cap = StrokeCap.Round)
    drawLine(color, to, p2, strokeWidth = strokePx, cap = StrokeCap.Round)
}

private fun DrawScope.drawDiagramPrimitive(
    primitive: DiagramPrimitive,
    measuredLabels: Map<LabelKey, TextLayoutResult>,
    reusablePath: Path
) {
    fun px(x: Float) = (x / 100f) * size.width
    fun py(y: Float) = (y / 100f) * size.height
    fun strokeFor(norm: Float, dashed: Boolean): Stroke {
        val widthPx = (3.5f * norm).coerceIn(2f, 9f)
        return Stroke(
            width = widthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) DIAGRAM_DASH_EFFECT else null
        )
    }

    fun drawAnchoredLabel(
        xPx: Float,
        yPx: Float,
        raw: String,
        anchor: LabelAnchor = LabelAnchor.MIDDLE,
        color: Color = Color(0xFFF1F5F9),
        fontSizeSp: Float = 11f
    ) {
        if (raw.isBlank()) return
        val layout = measuredLabels[LabelKey(raw, color.hashCode(), fontSizeSp)] ?: return
        val rawX = when (anchor) {
            LabelAnchor.START -> xPx
            LabelAnchor.MIDDLE -> xPx - layout.size.width / 2f
            LabelAnchor.END -> xPx - layout.size.width
        }
        val drawX = rawX.coerceIn(2f, (size.width - layout.size.width - 2f).coerceAtLeast(2f))
        val drawY = (yPx - layout.size.height / 2f).coerceIn(2f, (size.height - layout.size.height - 2f).coerceAtLeast(2f))
        drawText(layout, topLeft = Offset(drawX, drawY))
    }

    when (primitive) {
        is DiagramPrimitive.Line -> {
            val color = primitive.strokeColor ?: PulseCyan
            val start = Offset(px(primitive.x1), py(primitive.y1))
            val end = Offset(px(primitive.x2), py(primitive.y2))
            val widthPx = (3.8f * primitive.strokeWidthNorm).coerceIn(2f, 9f)
            drawLine(
                color = color,
                start = start,
                end = end,
                strokeWidth = widthPx,
                cap = StrokeCap.Round,
                pathEffect = if (primitive.dashed) DIAGRAM_DASH_EFFECT else null
            )
            if (primitive.isArrow) {
                drawArrowHead(color, start, end, widthPx)
            }
            if (primitive.label.isNotBlank()) {
                drawAnchoredLabel((start.x + end.x) / 2f, ((start.y + end.y) / 2f) - 16f, primitive.label)
            }
        }

        is DiagramPrimitive.Rect -> {
            val topLeft = Offset(px(primitive.x), py(primitive.y))
            val rectSize = Size((primitive.w / 100f) * size.width, (primitive.h / 100f) * size.height)
            val fill = primitive.fillColor ?: DIAGRAM_FILL_RECT
            val stroke = primitive.strokeColor
            val rxPx = (primitive.rx / 100f) * size.width
            val ryPx = (primitive.ry / 100f) * size.height
            if (rxPx > 0.5f || ryPx > 0.5f) {
                val cr = CornerRadius(rxPx, ryPx)
                drawRoundRect(fill, topLeft, rectSize, cornerRadius = cr)
                if (stroke != null) {
                    drawRoundRect(stroke, topLeft, rectSize, cornerRadius = cr, style = strokeFor(primitive.strokeWidthNorm, primitive.dashed))
                }
            } else {
                drawRect(fill, topLeft, rectSize)
                if (stroke != null) {
                    drawRect(stroke, topLeft, rectSize, style = strokeFor(primitive.strokeWidthNorm, primitive.dashed))
                }
            }
            if (primitive.label.isNotBlank()) {
                drawAnchoredLabel(topLeft.x + rectSize.width / 2f, topLeft.y + rectSize.height / 2f, primitive.label)
            }
        }

        is DiagramPrimitive.Circle -> {
            val center = Offset(px(primitive.cx), py(primitive.cy))
            val radius = ((primitive.r / 100f) * minOf(size.width, size.height)).coerceAtLeast(2.5f)
            val fill = primitive.fillColor ?: DIAGRAM_FILL_SHAPE
            drawCircle(fill, radius = radius, center = center)
            primitive.strokeColor?.let { stroke ->
                drawCircle(stroke, radius = radius, center = center, style = strokeFor(primitive.strokeWidthNorm, primitive.dashed))
            }
            if (primitive.label.isNotBlank()) {
                drawAnchoredLabel(center.x, center.y, primitive.label)
            }
        }

        is DiagramPrimitive.Ellipse -> {
            val rxPx = (primitive.rx / 100f) * size.width
            val ryPx = (primitive.ry / 100f) * size.height
            val topLeft = Offset(px(primitive.cx) - rxPx, py(primitive.cy) - ryPx)
            val ovalSize = Size(rxPx * 2f, ryPx * 2f)
            primitive.fillColor?.let { fill -> drawOval(fill, topLeft, ovalSize) }
            primitive.strokeColor?.let { stroke ->
                drawOval(stroke, topLeft, ovalSize, style = strokeFor(primitive.strokeWidthNorm, primitive.dashed))
            }
        }

        is DiagramPrimitive.Curve -> {
            reusablePath.reset()
            reusablePath.moveTo(px(primitive.x1), py(primitive.y1))
            reusablePath.quadraticBezierTo(px(primitive.cx), py(primitive.cy), px(primitive.x2), py(primitive.y2))
            drawPath(reusablePath, color = PulseCyan, style = DIAGRAM_STROKE_4_ROUND)
            if (primitive.label.isNotBlank()) {
                drawAnchoredLabel(px(primitive.cx), py(primitive.cy) - 14f, primitive.label)
            }
        }

        is DiagramPrimitive.Triangle -> {
            val p1 = Offset(px(primitive.x1), py(primitive.y1))
            val p2 = Offset(px(primitive.x2), py(primitive.y2))
            val p3 = Offset(px(primitive.x3), py(primitive.y3))
            reusablePath.reset()
            reusablePath.moveTo(p1.x, p1.y)
            reusablePath.lineTo(p2.x, p2.y)
            reusablePath.lineTo(p3.x, p3.y)
            reusablePath.close()
            drawPath(reusablePath, color = DIAGRAM_FILL_SHAPE)
            drawPath(reusablePath, color = PulseCyan, style = DIAGRAM_STROKE_35_ROUND)
            if (primitive.label.isNotBlank()) {
                drawAnchoredLabel((p1.x + p2.x + p3.x) / 3f, (p1.y + p2.y + p3.y) / 3f, primitive.label)
            }
        }

        is DiagramPrimitive.Polyline -> {
            if (primitive.points.size >= 2) {
                reusablePath.reset()
                reusablePath.moveTo(px(primitive.points[0].first), py(primitive.points[0].second))
                for (k in 1 until primitive.points.size) {
                    reusablePath.lineTo(px(primitive.points[k].first), py(primitive.points[k].second))
                }
                if (primitive.closed) reusablePath.close()
                primitive.fillColor?.let { fill -> drawPath(reusablePath, color = fill) }
                primitive.strokeColor?.let { stroke ->
                    val style = strokeFor(primitive.strokeWidthNorm, primitive.dashed)
                    drawPath(reusablePath, color = stroke, style = style)
                    if (primitive.isArrowEnd && !primitive.closed) {
                        val last = primitive.points.last()
                        val prev = primitive.points[primitive.points.lastIndex - 1]
                        drawArrowHead(stroke, Offset(px(prev.first), py(prev.second)), Offset(px(last.first), py(last.second)), style.width)
                    }
                }
            }
        }

        is DiagramPrimitive.VectorPath -> {
            if (primitive.commands.isNotEmpty()) {
                reusablePath.reset()
                primitive.commands.forEach { cmd ->
                    when (cmd) {
                        is SvgPathCommand.MoveTo -> reusablePath.moveTo(px(cmd.x), py(cmd.y))
                        is SvgPathCommand.LineTo -> reusablePath.lineTo(px(cmd.x), py(cmd.y))
                        is SvgPathCommand.QuadTo -> reusablePath.quadraticBezierTo(px(cmd.cx), py(cmd.cy), px(cmd.x), py(cmd.y))
                        is SvgPathCommand.CubicTo -> reusablePath.cubicTo(px(cmd.c1x), py(cmd.c1y), px(cmd.c2x), py(cmd.c2y), px(cmd.x), py(cmd.y))
                        is SvgPathCommand.Close -> reusablePath.close()
                    }
                }
                primitive.fillColor?.let { fill -> drawPath(reusablePath, color = fill) }
                primitive.strokeColor?.let { stroke ->
                    val style = strokeFor(primitive.strokeWidthNorm, primitive.dashed)
                    drawPath(reusablePath, color = stroke, style = style)
                    if (primitive.isArrowEnd && primitive.endSegment != null) {
                        val (s, e) = primitive.endSegment
                        drawArrowHead(stroke, Offset(px(s.first), py(s.second)), Offset(px(e.first), py(e.second)), style.width)
                    }
                }
            }
        }

        is DiagramPrimitive.Label -> {
            drawAnchoredLabel(
                xPx = px(primitive.x),
                yPx = py(primitive.y),
                raw = primitive.text,
                anchor = primitive.anchor,
                color = primitive.color ?: Color(0xFFF1F5F9),
                fontSizeSp = primitive.fontSizeSp
            )
        }
    }
}
