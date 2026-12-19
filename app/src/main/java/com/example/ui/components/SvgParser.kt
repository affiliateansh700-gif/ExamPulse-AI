package com.example.ui.components

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.PulseCyan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

internal data class SvgMatrix(
    val a: Float = 1f,
    val b: Float = 0f,
    val c: Float = 0f,
    val d: Float = 1f,
    val e: Float = 0f,
    val f: Float = 0f
) {
    fun map(x: Float, y: Float): Pair<Float, Float> =
        Pair(a * x + c * y + e, b * x + d * y + f)

    fun times(other: SvgMatrix): SvgMatrix = SvgMatrix(
        a = a * other.a + c * other.b,
        b = b * other.a + d * other.b,
        c = a * other.c + c * other.d,
        d = b * other.c + d * other.d,
        e = a * other.e + c * other.f + e,
        f = b * other.e + d * other.f + f
    )

    fun approxScale(): Float {
        val sx = sqrt(a * a + b * b)
        val sy = sqrt(c * c + d * d)
        return ((sx + sy) / 2f).coerceAtLeast(0.01f)
    }

    companion object {
        val IDENTITY = SvgMatrix()

        fun translate(tx: Float, ty: Float = 0f) = SvgMatrix(1f, 0f, 0f, 1f, tx, ty)
        fun scale(sx: Float, sy: Float = sx) = SvgMatrix(sx, 0f, 0f, sy, 0f, 0f)
        fun rotate(deg: Float, cx: Float = 0f, cy: Float = 0f): SvgMatrix {
            val rad = deg * (PI / 180.0)
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val r = SvgMatrix(cosA, sinA, -sinA, cosA, 0f, 0f)
            return if (cx == 0f && cy == 0f) r else translate(cx, cy).times(r).times(translate(-cx, -cy))
        }
    }
}

private data class SvgStyleState(
    val strokeAttr: String? = null,
    val fillAttr: String? = null,
    val strokeWidth: Float = 1.8f,
    val strokeDashArray: String? = null,
    val strokeOpacity: Float = 1f,
    val fillOpacity: Float = 1f,
    val textAnchor: LabelAnchor = LabelAnchor.MIDDLE,
    val fontSizePx: Float = 12f,
    val markerEnd: String? = null
)

private data class SvgGroupFrame(
    val tagName: String,
    val matrix: SvgMatrix,
    val style: SvgStyleState,
    val inDefs: Boolean
)

internal data class SvgParseOutput(
    val primitives: List<DiagramPrimitive>,
    val aspectRatio: Float
)

internal object SvgParser {

    private val COMMENT_REGEX = Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val TAG_REGEX = Regex("""<(/?)([A-Za-z0-9:_-]+)([^>]*)>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val ATTR_REGEX = Regex("""([A-Za-z0-9:_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val TRANSFORM_OP_REGEX = Regex("""([a-zA-Z]+)\s*\(([^)]*)\)""")
    private val FLOAT_REGEX = Regex("""[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")
    private val ENTITY_NUM_HEX_REGEX = Regex("""&#x([0-9a-fA-F]+);""")
    private val ENTITY_NUM_DEC_REGEX = Regex("""&#(\d+);""")
    private val INNER_TAG_REGEX = Regex("""<[^>]+>""")
    private val TSPAN_REGEX = Regex("""<tspan\b([^>]*)>(.*?)</tspan>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val DEFS_TAGS = setOf("defs", "clippath", "mask", "pattern", "lineargradient", "radialgradient")
    private val CONTAINER_TAGS = setOf("g", "svg", "symbol", "a")

    fun parse(rawSvg: String): SvgParseOutput {
        val svg = COMMENT_REGEX.replace(rawSvg, "")
        val rootAttrs = extractRootSvgAttributes(svg)
        val (minX, minY, vbW, vbH) = resolveViewBox(svg, rootAttrs)
        val aspectRatio = (vbW / vbH).coerceIn(0.65f, 2.2f)
        val normDiv = min(vbW, vbH).coerceAtLeast(1f)

        fun normX(x: Float): Float = ((x - minX) / vbW) * 100f
        fun normY(y: Float): Float = ((y - minY) / vbH) * 100f
        fun normDim(d: Float): Float = (d / normDiv) * 100f

        val primitives = mutableListOf<DiagramPrimitive>()
        val markerIds = mutableSetOf<String>()
        val stack = ArrayDeque<SvgGroupFrame>()
        stack.addLast(SvgGroupFrame("__root__", SvgMatrix.IDENTITY, SvgStyleState(), inDefs = false))

        var cursor = 0
        val matches = TAG_REGEX.findAll(svg).toList()
        var idx = 0
        while (idx < matches.size) {
            val m = matches[idx]
            val isClosing = m.groupValues[1] == "/"
            val tagName = m.groupValues[2].lowercase()
            val attrRaw = m.groupValues[3]
            val isSelfClosing = attrRaw.trimEnd().endsWith("/")
            val attrs = if (isClosing) emptyMap() else parseAttributes(attrRaw)

            val currentFrame = stack.last()

            if (isClosing) {
                if (stack.size > 1 && (tagName in CONTAINER_TAGS || tagName in DEFS_TAGS || tagName == "marker")) {
                    val matchIdx = stack.indexOfLast { it.tagName == tagName }
                    if (matchIdx > 0) {
                        while (stack.size > matchIdx) {
                            stack.removeLast()
                        }
                    }
                }
                idx++
                cursor = m.range.last + 1
                continue
            }

            if (tagName in DEFS_TAGS) {
                if (!isSelfClosing) {
                    stack.addLast(currentFrame.copy(tagName = tagName, inDefs = true))
                }
                idx++
                cursor = m.range.last + 1
                continue
            }

            if (tagName == "marker") {
                attrs["id"]?.trim()?.takeIf { it.isNotBlank() }?.let { markerIds.add(it) }
                if (!isSelfClosing) {
                    stack.addLast(currentFrame.copy(tagName = tagName, inDefs = true))
                }
                idx++
                cursor = m.range.last + 1
                continue
            }

            if (tagName in CONTAINER_TAGS) {
                val childMatrix = parseTransform(attrs["transform"])?.let { currentFrame.matrix.times(it) } ?: currentFrame.matrix
                val childStyle = mergeStyle(currentFrame.style, attrs, isText = false)
                if (!isSelfClosing) {
                    stack.addLast(SvgGroupFrame(tagName, childMatrix, childStyle, currentFrame.inDefs))
                }
                idx++
                cursor = m.range.last + 1
                continue
            }

            if (currentFrame.inDefs) {
                idx++
                cursor = m.range.last + 1
                continue
            }

            val localMatrix = parseTransform(attrs["transform"])?.let { currentFrame.matrix.times(it) } ?: currentFrame.matrix
            val style = mergeStyle(currentFrame.style, attrs, isText = tagName == "text" || tagName == "tspan")
            val hasArrowEnd = hasArrowMarker(style.markerEnd, markerIds)
            val strokeScale = localMatrix.approxScale()
            val strokeNorm = ((style.strokeWidth * strokeScale) / normDiv * 55f).coerceIn(0.6f, 4.5f)
            val isDashed = !style.strokeDashArray.isNullOrBlank() &&
                !style.strokeDashArray.equals("none", ignoreCase = true)

            when (tagName) {
                "line" -> {
                    val x1 = parseNumAttr(attrs["x1"]) ?: 0f
                    val y1 = parseNumAttr(attrs["y1"]) ?: 0f
                    val x2 = parseNumAttr(attrs["x2"]) ?: 0f
                    val y2 = parseNumAttr(attrs["y2"]) ?: 0f
                    val (tx1, ty1) = localMatrix.map(x1, y1)
                    val (tx2, ty2) = localMatrix.map(x2, y2)
                    val stroke = resolveStrokeColor(style, defaultIfUnset = PulseCyan)
                    if (stroke != null) {
                        primitives.add(
                            DiagramPrimitive.Line(
                                x1 = normX(tx1),
                                y1 = normY(ty1),
                                x2 = normX(tx2),
                                y2 = normY(ty2),
                                isArrow = hasArrowEnd,
                                strokeColor = stroke,
                                strokeWidthNorm = strokeNorm,
                                dashed = isDashed
                            )
                        )
                    }
                }

                "rect" -> {
                    val x = parseNumAttr(attrs["x"]) ?: 0f
                    val y = parseNumAttr(attrs["y"]) ?: 0f
                    val w = parseNumAttr(attrs["width"]) ?: 0f
                    val h = parseNumAttr(attrs["height"]) ?: 0f
                    val rx = parseNumAttr(attrs["rx"]) ?: parseNumAttr(attrs["ry"]) ?: 0f
                    val ry = parseNumAttr(attrs["ry"]) ?: rx
                    if (w > 0f && h > 0f) {
                        val isPureIdentityAxis = abs(localMatrix.b) < 1e-4f && abs(localMatrix.c) < 1e-4f
                        val isFullCanvasBg = x <= minX + 2f && y <= minY + 2f && w >= vbW * 0.9f && h >= vbH * 0.9f
                        if (!isFullCanvasBg) {
                            val stroke = resolveStrokeColor(style, defaultIfUnset = PulseCyan)
                            val fill = resolveFillColor(style, isSmallDot = false, defaultFill = ElectricIndigo.copy(alpha = 0.16f))
                            if (isPureIdentityAxis) {
                                val (tx1, ty1) = localMatrix.map(x, y)
                                val (tx2, ty2) = localMatrix.map(x + w, y + h)
                                val nx1 = normX(min(tx1, tx2))
                                val ny1 = normY(min(ty1, ty2))
                                val nx2 = normX(max(tx1, tx2))
                                val ny2 = normY(max(ty1, ty2))
                                primitives.add(
                                    DiagramPrimitive.Rect(
                                        x = nx1,
                                        y = ny1,
                                        w = (nx2 - nx1).coerceAtLeast(0.5f),
                                        h = (ny2 - ny1).coerceAtLeast(0.5f),
                                        rx = ((rx * strokeScale) / vbW) * 100f,
                                        ry = ((ry * strokeScale) / vbH) * 100f,
                                        strokeColor = stroke,
                                        fillColor = fill,
                                        strokeWidthNorm = strokeNorm,
                                        dashed = isDashed
                                    )
                                )
                            } else {
                                val pts = listOf(
                                    localMatrix.map(x, y),
                                    localMatrix.map(x + w, y),
                                    localMatrix.map(x + w, y + h),
                                    localMatrix.map(x, y + h)
                                ).map { (px, py) -> Pair(normX(px), normY(py)) }
                                primitives.add(
                                    DiagramPrimitive.Polyline(
                                        points = pts,
                                        closed = true,
                                        strokeColor = stroke,
                                        fillColor = fill,
                                        strokeWidthNorm = strokeNorm,
                                        dashed = isDashed
                                    )
                                )
                            }
                        }
                    }
                }

                "circle" -> {
                    val cx = parseNumAttr(attrs["cx"]) ?: 0f
                    val cy = parseNumAttr(attrs["cy"]) ?: 0f
                    val r = parseNumAttr(attrs["r"]) ?: 0f
                    if (r > 0f) {
                        val (tcx, tcy) = localMatrix.map(cx, cy)
                        val isSmallDot = r * strokeScale <= normDiv * 0.025f
                        val fill = resolveFillColor(
                            style,
                            isSmallDot = isSmallDot,
                            defaultFill = if (isSmallDot) PulseCyan else ElectricIndigo.copy(alpha = 0.16f)
                        )
                        val stroke = resolveStrokeColor(
                            style,
                            defaultIfUnset = if (isSmallDot && fill != null) null else PulseCyan
                        )
                        val sx = sqrt(localMatrix.a * localMatrix.a + localMatrix.b * localMatrix.b)
                        val sy = sqrt(localMatrix.c * localMatrix.c + localMatrix.d * localMatrix.d)
                        if (abs(sx - sy) < 0.05f) {
                            primitives.add(
                                DiagramPrimitive.Circle(
                                    cx = normX(tcx),
                                    cy = normY(tcy),
                                    r = normDim(r * sx),
                                    strokeColor = stroke,
                                    fillColor = fill,
                                    strokeWidthNorm = strokeNorm,
                                    dashed = isDashed
                                )
                            )
                        } else {
                            primitives.add(
                                DiagramPrimitive.Ellipse(
                                    cx = normX(tcx),
                                    cy = normY(tcy),
                                    rx = ((r * sx) / vbW) * 100f,
                                    ry = ((r * sy) / vbH) * 100f,
                                    strokeColor = stroke,
                                    fillColor = fill,
                                    strokeWidthNorm = strokeNorm,
                                    dashed = isDashed
                                )
                            )
                        }
                    }
                }

                "ellipse" -> {
                    val cx = parseNumAttr(attrs["cx"]) ?: 0f
                    val cy = parseNumAttr(attrs["cy"]) ?: 0f
                    val rx = parseNumAttr(attrs["rx"]) ?: 0f
                    val ry = parseNumAttr(attrs["ry"]) ?: 0f
                    if (rx > 0f && ry > 0f) {
                        val (tcx, tcy) = localMatrix.map(cx, cy)
                        val sx = sqrt(localMatrix.a * localMatrix.a + localMatrix.b * localMatrix.b)
                        val sy = sqrt(localMatrix.c * localMatrix.c + localMatrix.d * localMatrix.d)
                        val stroke = resolveStrokeColor(style, defaultIfUnset = PulseCyan)
                        val fill = resolveFillColor(style, isSmallDot = false, defaultFill = ElectricIndigo.copy(alpha = 0.16f))
                        if (abs(localMatrix.b) < 1e-4f && abs(localMatrix.c) < 1e-4f) {
                            primitives.add(
                                DiagramPrimitive.Ellipse(
                                    cx = normX(tcx),
                                    cy = normY(tcy),
                                    rx = ((rx * sx) / vbW) * 100f,
                                    ry = ((ry * sy) / vbH) * 100f,
                                    strokeColor = stroke,
                                    fillColor = fill,
                                    strokeWidthNorm = strokeNorm,
                                    dashed = isDashed
                                )
                            )
                        } else {
                            val pts = (0 until 32).map { step ->
                                val t = (step / 32.0) * 2.0 * PI
                                val px = cx + rx * cos(t).toFloat()
                                val py = cy + ry * sin(t).toFloat()
                                val (mx, my) = localMatrix.map(px, py)
                                Pair(normX(mx), normY(my))
                            }
                            primitives.add(
                                DiagramPrimitive.Polyline(
                                    points = pts,
                                    closed = true,
                                    strokeColor = stroke,
                                    fillColor = fill,
                                    strokeWidthNorm = strokeNorm,
                                    dashed = isDashed
                                )
                            )
                        }
                    }
                }

                "polyline", "polygon" -> {
                    val closed = tagName == "polygon"
                    val rawNums = parseFloatList(attrs["points"])
                    if (rawNums.size >= 4) {
                        val pts = mutableListOf<Pair<Float, Float>>()
                        var i = 0
                        while (i + 1 < rawNums.size) {
                            val (tx, ty) = localMatrix.map(rawNums[i], rawNums[i + 1])
                            pts.add(Pair(normX(tx), normY(ty)))
                            i += 2
                        }
                        val stroke = resolveStrokeColor(style, defaultIfUnset = PulseCyan)
                        val fill = if (closed) {
                            resolveFillColor(style, isSmallDot = false, defaultFill = ElectricIndigo.copy(alpha = 0.16f))
                        } else {
                            resolveFillColor(style, isSmallDot = false, defaultFill = null)
                        }
                        primitives.add(
                            DiagramPrimitive.Polyline(
                                points = pts,
                                closed = closed,
                                isArrowEnd = hasArrowEnd,
                                strokeColor = stroke,
                                fillColor = fill,
                                strokeWidthNorm = strokeNorm,
                                dashed = isDashed
                            )
                        )
                    }
                }

                "path" -> {
                    val d = attrs["d"] ?: ""
                    if (d.isNotBlank()) {
                        val compiled = compileSvgPath(d, localMatrix, ::normX, ::normY)
                        if (compiled.commands.isNotEmpty()) {
                            val hasClose = compiled.commands.any { it is SvgPathCommand.Close }
                            val fill = resolveFillColor(
                                style,
                                isSmallDot = false,
                                defaultFill = if (hasClose && style.fillAttr == null && style.strokeAttr == null) {
                                    ElectricIndigo.copy(alpha = 0.18f)
                                } else {
                                    null
                                }
                            )
                            val stroke = resolveStrokeColor(
                                style,
                                defaultIfUnset = if (fill != null && style.strokeAttr == null) null else PulseCyan
                            )
                            if (stroke != null || fill != null) {
                                primitives.add(
                                    DiagramPrimitive.VectorPath(
                                        commands = compiled.commands,
                                        strokeColor = stroke,
                                        fillColor = fill,
                                        strokeWidthNorm = strokeNorm,
                                        dashed = isDashed,
                                        isArrowEnd = hasArrowEnd,
                                        endSegment = compiled.endSegment
                                    )
                                )
                            }
                        }
                    }
                }

                "text" -> {
                    if (!isSelfClosing) {
                        val closeIdx = findClosingTagIndex(matches, idx + 1, "text")
                        val innerHtml = if (closeIdx > idx) {
                            svg.substring(m.range.last + 1, matches[closeIdx].range.first)
                        } else ""
                        val baseX = parseNumAttr(attrs["x"]) ?: 0f
                        val baseY = parseNumAttr(attrs["y"]) ?: 0f
                        val baseDx = parseNumAttr(attrs["dx"]) ?: 0f
                        val baseDy = parseNumAttr(attrs["dy"]) ?: 0f
                        val textColor = resolveTextColor(style)
                        val fontSp = (style.fontSizePx * (12f / max(normDiv / 20f, 8f))).coerceIn(9f, 15f)

                        val tspans = TSPAN_REGEX.findAll(innerHtml).toList()
                        if (tspans.isEmpty()) {
                            val textVal = decodeEntities(INNER_TAG_REGEX.replace(innerHtml, "")).trim()
                            if (textVal.isNotBlank()) {
                                val (tx, ty) = localMatrix.map(baseX + baseDx, baseY + baseDy)
                                primitives.add(
                                    DiagramPrimitive.Label(
                                        x = normX(tx),
                                        y = normY(ty),
                                        text = textVal,
                                        anchor = style.textAnchor,
                                        color = textColor,
                                        fontSizeSp = fontSp
                                    )
                                )
                            }
                        } else {
                            // Leading text before first tspan
                            val prefix = decodeEntities(
                                INNER_TAG_REGEX.replace(innerHtml.substring(0, tspans.first().range.first), "")
                            ).trim()
                            if (prefix.isNotBlank() && tspans.any { parseAttributes(it.groupValues[1])["y"] != null }) {
                                val (tx, ty) = localMatrix.map(baseX + baseDx, baseY + baseDy)
                                primitives.add(
                                    DiagramPrimitive.Label(
                                        x = normX(tx),
                                        y = normY(ty),
                                        text = prefix,
                                        anchor = style.textAnchor,
                                        color = textColor,
                                        fontSizeSp = fontSp
                                    )
                                )
                            }

                            var curX = baseX + baseDx
                            var curY = baseY + baseDy
                            val hasPositionedTspan = tspans.any {
                                val tAttrs = parseAttributes(it.groupValues[1])
                                tAttrs["x"] != null || tAttrs["y"] != null || tAttrs["dy"] != null
                            }
                            if (!hasPositionedTspan) {
                                val combined = decodeEntities(INNER_TAG_REGEX.replace(innerHtml, " "))
                                    .replace(Regex("""\s+"""), " ")
                                    .trim()
                                if (combined.isNotBlank()) {
                                    val (tx, ty) = localMatrix.map(curX, curY)
                                    primitives.add(
                                        DiagramPrimitive.Label(
                                            x = normX(tx),
                                            y = normY(ty),
                                            text = combined,
                                            anchor = style.textAnchor,
                                            color = textColor,
                                            fontSizeSp = fontSp
                                        )
                                    )
                                }
                            } else {
                                tspans.forEach { ts ->
                                    val tAttrs = parseAttributes(ts.groupValues[1])
                                    val tStyle = mergeStyle(style, tAttrs, isText = true)
                                    val content = decodeEntities(INNER_TAG_REGEX.replace(ts.groupValues[2], "")).trim()
                                    curX = (parseNumAttr(tAttrs["x"]) ?: curX) + (parseNumAttr(tAttrs["dx"]) ?: 0f)
                                    curY = (parseNumAttr(tAttrs["y"]) ?: curY) + (parseNumAttr(tAttrs["dy"]) ?: 0f)
                                    if (content.isNotBlank()) {
                                        val (tx, ty) = localMatrix.map(curX, curY)
                                        primitives.add(
                                            DiagramPrimitive.Label(
                                                x = normX(tx),
                                                y = normY(ty),
                                                text = content,
                                                anchor = tStyle.textAnchor,
                                                color = resolveTextColor(tStyle),
                                                fontSizeSp = fontSp
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        if (closeIdx > idx) {
                            idx = closeIdx + 1
                            cursor = matches[closeIdx].range.last + 1
                            continue
                        }
                    }
                }
            }

            idx++
            cursor = m.range.last + 1
        }

        return SvgParseOutput(primitives = primitives, aspectRatio = aspectRatio)
    }

    private fun findClosingTagIndex(matches: List<MatchResult>, startIdx: Int, targetTag: String): Int {
        var depth = 1
        for (i in startIdx until matches.size) {
            val m = matches[i]
            val name = m.groupValues[2].lowercase()
            if (name == targetTag) {
                val isClose = m.groupValues[1] == "/"
                val selfClose = m.groupValues[3].trimEnd().endsWith("/")
                if (isClose) {
                    depth--
                    if (depth == 0) return i
                } else if (!selfClose) {
                    depth++
                }
            }
        }
        return -1
    }

    private fun extractRootSvgAttributes(svg: String): Map<String, String> {
        val svgTag = TAG_REGEX.findAll(svg).firstOrNull {
            it.groupValues[1].isEmpty() && it.groupValues[2].equals("svg", ignoreCase = true)
        } ?: return emptyMap()
        return parseAttributes(svgTag.groupValues[3])
    }

    private fun resolveViewBox(svg: String, rootAttrs: Map<String, String>): List<Float> {
        val vbRaw = rootAttrs["viewBox"] ?: rootAttrs["viewbox"]
        if (!vbRaw.isNullOrBlank()) {
            val nums = parseFloatList(vbRaw)
            if (nums.size >= 4 && nums[2] > 0f && nums[3] > 0f) {
                return listOf(nums[0], nums[1], nums[2], nums[3])
            }
        }
        val w = parseNumAttr(rootAttrs["width"])?.takeIf { it > 0f }
        val h = parseNumAttr(rootAttrs["height"])?.takeIf { it > 0f }
        if (w != null && h != null) {
            return listOf(0f, 0f, w, h)
        }
        return if (svg.contains("320")) listOf(0f, 0f, 320f, 220f) else listOf(0f, 0f, 100f, 100f)
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        ATTR_REGEX.findAll(raw).forEach { m ->
            val key = m.groupValues[1]
            val value = m.groupValues[2].ifEmpty { m.groupValues[3] }
            map[key] = value
        }
        return map
    }

    private fun mergeStyle(parent: SvgStyleState, attrs: Map<String, String>, isText: Boolean): SvgStyleState {
        val css = LinkedHashMap<String, String>()
        attrs["style"]?.split(';')?.forEach { part ->
            val idx = part.indexOf(':')
            if (idx > 0) {
                val k = part.substring(0, idx).trim().lowercase()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty()) css[k] = v
            }
        }

        fun pick(name: String): String? = css[name] ?: attrs[name]

        val strokeAttr = pick("stroke") ?: parent.strokeAttr
        val fillAttr = pick("fill") ?: parent.fillAttr
        val strokeWidth = pick("stroke-width")?.let { parseNumAttr(it) } ?: parent.strokeWidth
        val strokeDashArray = pick("stroke-dasharray") ?: parent.strokeDashArray
        val strokeOpacity = pick("stroke-opacity")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: parent.strokeOpacity
        val fillOpacity = pick("fill-opacity")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: parent.fillOpacity
        val markerEnd = pick("marker-end") ?: if (isText) null else parent.markerEnd
        val fontSizePx = pick("font-size")?.let { parseNumAttr(it) } ?: parent.fontSizePx
        val anchorStr = pick("text-anchor")?.trim()?.lowercase()
        val textAnchor = when (anchorStr) {
            "start" -> LabelAnchor.START
            "end" -> LabelAnchor.END
            "middle" -> LabelAnchor.MIDDLE
            else -> parent.textAnchor
        }

        return SvgStyleState(
            strokeAttr = strokeAttr,
            fillAttr = fillAttr,
            strokeWidth = strokeWidth,
            strokeDashArray = strokeDashArray,
            strokeOpacity = strokeOpacity,
            fillOpacity = fillOpacity,
            textAnchor = textAnchor,
            fontSizePx = fontSizePx,
            markerEnd = markerEnd
        )
    }

    private fun parseTransform(raw: String?): SvgMatrix? {
        if (raw.isNullOrBlank()) return null
        var acc = SvgMatrix.IDENTITY
        var matched = false
        TRANSFORM_OP_REGEX.findAll(raw).forEach { m ->
            val op = m.groupValues[1].lowercase()
            val args = parseFloatList(m.groupValues[2])
            val next = when (op) {
                "translate" -> if (args.isNotEmpty()) SvgMatrix.translate(args[0], args.getOrElse(1) { 0f }) else null
                "scale" -> if (args.isNotEmpty()) SvgMatrix.scale(args[0], args.getOrElse(1) { args[0] }) else null
                "rotate" -> if (args.isNotEmpty()) SvgMatrix.rotate(args[0], args.getOrElse(1) { 0f }, args.getOrElse(2) { 0f }) else null
                "skewx" -> if (args.isNotEmpty()) SvgMatrix(1f, 0f, tan(args[0] * PI / 180.0).toFloat(), 1f, 0f, 0f) else null
                "skewy" -> if (args.isNotEmpty()) SvgMatrix(1f, tan(args[0] * PI / 180.0).toFloat(), 0f, 1f, 0f, 0f) else null
                "matrix" -> if (args.size >= 6) SvgMatrix(args[0], args[1], args[2], args[3], args[4], args[5]) else null
                else -> null
            }
            if (next != null) {
                acc = acc.times(next)
                matched = true
            }
        }
        return if (matched) acc else null
    }

    private fun hasArrowMarker(markerEnd: String?, knownMarkers: Set<String>): Boolean {
        if (markerEnd.isNullOrBlank() || markerEnd.equals("none", ignoreCase = true)) return false
        val lower = markerEnd.lowercase()
        if (lower.contains("arrow") || lower.contains("head") || lower.contains("triangle") || lower.contains("end")) {
            return true
        }
        return knownMarkers.any { markerEnd.contains(it, ignoreCase = true) }
    }

    private fun resolveStrokeColor(style: SvgStyleState, defaultIfUnset: Color?): Color? {
        val raw = style.strokeAttr?.trim()
        if (raw.isNullOrEmpty() || raw.equals("currentColor", ignoreCase = true)) {
            return defaultIfUnset?.let { it.copy(alpha = (it.alpha * style.strokeOpacity).coerceIn(0f, 1f)) }
        }
        if (raw.equals("none", ignoreCase = true) || raw.equals("transparent", ignoreCase = true)) {
            return null
        }
        val parsed = parseSvgColor(raw) ?: defaultIfUnset ?: return null
        val adapted = if (isDarkInk(parsed)) PulseCyan else parsed
        return adapted.copy(alpha = (adapted.alpha * style.strokeOpacity).coerceIn(0f, 1f))
    }

    private fun resolveFillColor(style: SvgStyleState, isSmallDot: Boolean, defaultFill: Color?): Color? {
        val raw = style.fillAttr?.trim()
        if (raw.isNullOrEmpty()) return defaultFill
        if (raw.equals("none", ignoreCase = true) || raw.equals("transparent", ignoreCase = true)) {
            return null
        }
        if (raw.equals("currentColor", ignoreCase = true)) {
            return if (isSmallDot) PulseCyan else ElectricIndigo.copy(alpha = 0.22f)
        }
        val parsed = parseSvgColor(raw) ?: return defaultFill
        val adapted = when {
            isDarkInk(parsed) && isSmallDot -> PulseCyan
            isDarkInk(parsed) -> ElectricIndigo.copy(alpha = 0.22f)
            isVeryLightBg(parsed) -> Color(0xFF1E293B).copy(alpha = 0.55f)
            style.fillAttr.equals(raw, ignoreCase = true) && style.fillOpacity >= 0.99f && parsed.alpha >= 0.99f && !isSmallDot ->
                parsed.copy(alpha = 0.26f)
            else -> parsed
        }
        return adapted.copy(alpha = (adapted.alpha * style.fillOpacity).coerceIn(0f, 1f))
    }

    private fun resolveTextColor(style: SvgStyleState): Color {
        val raw = style.fillAttr?.trim() ?: style.strokeAttr?.trim()
        if (raw.isNullOrEmpty() || raw.equals("none", ignoreCase = true) || raw.equals("currentColor", ignoreCase = true)) {
            return Color(0xFFF1F5F9)
        }
        val parsed = parseSvgColor(raw) ?: return Color(0xFFF1F5F9)
        return if (isDarkInk(parsed)) Color(0xFFF1F5F9) else parsed
    }

    private fun isDarkInk(c: Color): Boolean {
        val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        return lum < 0.22f
    }

    private fun isVeryLightBg(c: Color): Boolean {
        return c.red > 0.93f && c.green > 0.93f && c.blue > 0.93f
    }

    private fun parseSvgColor(raw: String): Color? {
        val s = raw.trim().lowercase()
        if (s.startsWith("#")) {
            val hex = s.drop(1)
            return when (hex.length) {
                3 -> {
                    val r = hex[0].toString().repeat(2).toIntOrNull(16) ?: return null
                    val g = hex[1].toString().repeat(2).toIntOrNull(16) ?: return null
                    val b = hex[2].toString().repeat(2).toIntOrNull(16) ?: return null
                    Color(r, g, b)
                }
                6 -> {
                    val rgb = hex.toLongOrNull(16) ?: return null
                    Color(0xFF000000L or rgb)
                }
                8 -> {
                    val argb = hex.toLongOrNull(16) ?: return null
                    Color(argb)
                }
                else -> null
            }
        }
        if (s.startsWith("rgb(") && s.endsWith(")")) {
            val parts = parseFloatList(s)
            if (parts.size >= 3) {
                return Color(
                    red = parts[0].toInt().coerceIn(0, 255),
                    green = parts[1].toInt().coerceIn(0, 255),
                    blue = parts[2].toInt().coerceIn(0, 255),
                    alpha = ((parts.getOrElse(3) { 1f }) * 255f).toInt().coerceIn(0, 255)
                )
            }
        }
        return NAMED_COLORS[s]
    }

    private fun parseNumAttr(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return FLOAT_REGEX.find(raw)?.value?.toFloatOrNull()
    }

    private fun parseFloatList(raw: String?): List<Float> {
        if (raw.isNullOrBlank()) return emptyList()
        return FLOAT_REGEX.findAll(raw).mapNotNull { it.value.toFloatOrNull() }.toList()
    }

    private fun decodeEntities(text: String): String {
        var out = text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&deg;", "°")
            .replace("&Omega;", "Ω")
            .replace("&omega;", "ω")
            .replace("&mu;", "μ")
            .replace("&theta;", "θ")
            .replace("&alpha;", "α")
            .replace("&beta;", "β")
            .replace("&gamma;", "γ")
            .replace("&Delta;", "Δ")
            .replace("&delta;", "δ")
            .replace("&pi;", "π")
            .replace("&lambda;", "λ")
            .replace("&sigma;", "σ")
            .replace("&phi;", "φ")
            .replace("&times;", "×")
            .replace("&minus;", "−")
            .replace("&plusmn;", "±")
            .replace("&rarr;", "→")
            .replace("&larr;", "←")
            .replace("&le;", "≤")
            .replace("&ge;", "≥")
        out = ENTITY_NUM_HEX_REGEX.replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull(16) ?: return@replace m.value
            code.toChar().toString()
        }
        out = ENTITY_NUM_DEC_REGEX.replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            code.toChar().toString()
        }
        return out
    }

    private val NAMED_COLORS = mapOf(
        "black" to Color(0xFF000000),
        "white" to Color(0xFFF1F5F9),
        "red" to Color(0xFFEF4444),
        "crimson" to Color(0xFFEF4444),
        "blue" to Color(0xFF38BDF8),
        "navy" to Color(0xFF60A5FA),
        "cyan" to Color(0xFF22D3EE),
        "aqua" to Color(0xFF22D3EE),
        "teal" to Color(0xFF2DD4BF),
        "green" to Color(0xFF22C55E),
        "lime" to Color(0xFF4ADE80),
        "yellow" to Color(0xFFFACC15),
        "gold" to Color(0xFFFBBF24),
        "orange" to Color(0xFFFB923C),
        "purple" to Color(0xFFA855F7),
        "magenta" to Color(0xFFE879F9),
        "pink" to Color(0xFFF472B6),
        "gray" to Color(0xFF94A3B8),
        "grey" to Color(0xFF94A3B8),
        "silver" to Color(0xFFCBD5E1)
    )
}

private data class CompiledPath(
    val commands: List<SvgPathCommand>,
    val endSegment: Pair<Pair<Float, Float>, Pair<Float, Float>>?
)

private fun compileSvgPath(
    d: String,
    matrix: SvgMatrix,
    normX: (Float) -> Float,
    normY: (Float) -> Float
): CompiledPath {
    val commands = mutableListOf<SvgPathCommand>()
    var curX = 0f
    var curY = 0f
    var subStartX = 0f
    var subStartY = 0f
    var prevCmd = ' '
    var prevCtrlX = 0f
    var prevCtrlY = 0f
    var prevMappedEnd = Pair(0f, 0f)
    var endSegment: Pair<Pair<Float, Float>, Pair<Float, Float>>? = null

    fun mapNorm(x: Float, y: Float): Pair<Float, Float> {
        val (mx, my) = matrix.map(x, y)
        return Pair(normX(mx), normY(my))
    }

    val n = d.length
    var i = 0

    fun skipSeparators() {
        while (i < n && (d[i].isWhitespace() || d[i] == ',')) i++
    }

    fun hasNextNumber(): Boolean {
        skipSeparators()
        if (i >= n) return false
        val ch = d[i]
        return ch.isDigit() || ch == '-' || ch == '+' || ch == '.'
    }

    fun readNumber(): Float? {
        skipSeparators()
        if (i >= n) return null
        val start = i
        if (d[i] == '+' || d[i] == '-') i++
        var seenDigit = false
        while (i < n && d[i].isDigit()) {
            seenDigit = true
            i++
        }
        if (i < n && d[i] == '.') {
            i++
            while (i < n && d[i].isDigit()) {
                seenDigit = true
                i++
            }
        }
        if (!seenDigit) {
            i = start
            return null
        }
        if (i < n && (d[i] == 'e' || d[i] == 'E')) {
            val expStart = i
            i++
            if (i < n && (d[i] == '+' || d[i] == '-')) i++
            var expDigits = false
            while (i < n && d[i].isDigit()) {
                expDigits = true
                i++
            }
            if (!expDigits) i = expStart
        }
        return d.substring(start, i).toFloatOrNull()
    }

    fun readFlag(): Boolean? {
        skipSeparators()
        if (i >= n) return null
        return when (d[i]) {
            '0' -> {
                i++
                false
            }
            '1' -> {
                i++
                true
            }
            else -> null
        }
    }

    var cmd = ' '
    while (i < n) {
        skipSeparators()
        if (i >= n) break
        val c = d[i]
        if (c.isLetter()) {
            cmd = c
            i++
        } else if (cmd == ' ') {
            i++
            continue
        }

        val upper = cmd.uppercaseChar()
        val isRel = cmd.isLowerCase()

        when (upper) {
            'M' -> {
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                curX = if (isRel) curX + x else x
                curY = if (isRel) curY + y else y
                subStartX = curX
                subStartY = curY
                val pt = mapNorm(curX, curY)
                commands.add(SvgPathCommand.MoveTo(pt.first, pt.second))
                prevMappedEnd = pt
                prevCtrlX = curX
                prevCtrlY = curY
                prevCmd = cmd
                // Implicit subsequent pairs after M/m are L/l
                cmd = if (isRel) 'l' else 'L'
            }

            'L' -> {
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                curX = if (isRel) curX + x else x
                curY = if (isRel) curY + y else y
                val pt = mapNorm(curX, curY)
                commands.add(SvgPathCommand.LineTo(pt.first, pt.second))
                endSegment = Pair(prevMappedEnd, pt)
                prevMappedEnd = pt
                prevCtrlX = curX
                prevCtrlY = curY
                prevCmd = cmd
            }

            'H' -> {
                val x = readNumber() ?: break
                curX = if (isRel) curX + x else x
                val pt = mapNorm(curX, curY)
                commands.add(SvgPathCommand.LineTo(pt.first, pt.second))
                endSegment = Pair(prevMappedEnd, pt)
                prevMappedEnd = pt
                prevCtrlX = curX
                prevCtrlY = curY
                prevCmd = cmd
            }

            'V' -> {
                val y = readNumber() ?: break
                curY = if (isRel) curY + y else y
                val pt = mapNorm(curX, curY)
                commands.add(SvgPathCommand.LineTo(pt.first, pt.second))
                endSegment = Pair(prevMappedEnd, pt)
                prevMappedEnd = pt
                prevCtrlX = curX
                prevCtrlY = curY
                prevCmd = cmd
            }

            'C' -> {
                val x1 = readNumber() ?: break
                val y1 = readNumber() ?: break
                val x2 = readNumber() ?: break
                val y2 = readNumber() ?: break
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                val ax1 = if (isRel) curX + x1 else x1
                val ay1 = if (isRel) curY + y1 else y1
                val ax2 = if (isRel) curX + x2 else x2
                val ay2 = if (isRel) curY + y2 else y2
                val ax = if (isRel) curX + x else x
                val ay = if (isRel) curY + y else y
                val p1 = mapNorm(ax1, ay1)
                val p2 = mapNorm(ax2, ay2)
                val pEnd = mapNorm(ax, ay)
                commands.add(SvgPathCommand.CubicTo(p1.first, p1.second, p2.first, p2.second, pEnd.first, pEnd.second))
                endSegment = Pair(p2, pEnd)
                prevMappedEnd = pEnd
                prevCtrlX = ax2
                prevCtrlY = ay2
                curX = ax
                curY = ay
                prevCmd = cmd
            }

            'S' -> {
                val x2 = readNumber() ?: break
                val y2 = readNumber() ?: break
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                val ax1 = if (prevCmd.uppercaseChar() in setOf('C', 'S')) 2f * curX - prevCtrlX else curX
                val ay1 = if (prevCmd.uppercaseChar() in setOf('C', 'S')) 2f * curY - prevCtrlY else curY
                val ax2 = if (isRel) curX + x2 else x2
                val ay2 = if (isRel) curY + y2 else y2
                val ax = if (isRel) curX + x else x
                val ay = if (isRel) curY + y else y
                val p1 = mapNorm(ax1, ay1)
                val p2 = mapNorm(ax2, ay2)
                val pEnd = mapNorm(ax, ay)
                commands.add(SvgPathCommand.CubicTo(p1.first, p1.second, p2.first, p2.second, pEnd.first, pEnd.second))
                endSegment = Pair(p2, pEnd)
                prevMappedEnd = pEnd
                prevCtrlX = ax2
                prevCtrlY = ay2
                curX = ax
                curY = ay
                prevCmd = cmd
            }

            'Q' -> {
                val x1 = readNumber() ?: break
                val y1 = readNumber() ?: break
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                val ax1 = if (isRel) curX + x1 else x1
                val ay1 = if (isRel) curY + y1 else y1
                val ax = if (isRel) curX + x else x
                val ay = if (isRel) curY + y else y
                val p1 = mapNorm(ax1, ay1)
                val pEnd = mapNorm(ax, ay)
                commands.add(SvgPathCommand.QuadTo(p1.first, p1.second, pEnd.first, pEnd.second))
                endSegment = Pair(p1, pEnd)
                prevMappedEnd = pEnd
                prevCtrlX = ax1
                prevCtrlY = ay1
                curX = ax
                curY = ay
                prevCmd = cmd
            }

            'T' -> {
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                val ax1 = if (prevCmd.uppercaseChar() in setOf('Q', 'T')) 2f * curX - prevCtrlX else curX
                val ay1 = if (prevCmd.uppercaseChar() in setOf('Q', 'T')) 2f * curY - prevCtrlY else curY
                val ax = if (isRel) curX + x else x
                val ay = if (isRel) curY + y else y
                val p1 = mapNorm(ax1, ay1)
                val pEnd = mapNorm(ax, ay)
                commands.add(SvgPathCommand.QuadTo(p1.first, p1.second, pEnd.first, pEnd.second))
                endSegment = Pair(p1, pEnd)
                prevMappedEnd = pEnd
                prevCtrlX = ax1
                prevCtrlY = ay1
                curX = ax
                curY = ay
                prevCmd = cmd
            }

            'A' -> {
                val rx = readNumber() ?: break
                val ry = readNumber() ?: break
                val xAxisRot = readNumber() ?: break
                val largeArc = readFlag() ?: break
                val sweep = readFlag() ?: break
                val x = readNumber() ?: break
                val y = readNumber() ?: break
                val ax = if (isRel) curX + x else x
                val ay = if (isRel) curY + y else y
                val cubics = arcToCubicBeziers(curX.toDouble(), curY.toDouble(), ax.toDouble(), ay.toDouble(), rx.toDouble(), ry.toDouble(), xAxisRot.toDouble(), largeArc, sweep)
                if (cubics.isEmpty()) {
                    val pEnd = mapNorm(ax, ay)
                    commands.add(SvgPathCommand.LineTo(pEnd.first, pEnd.second))
                    endSegment = Pair(prevMappedEnd, pEnd)
                    prevMappedEnd = pEnd
                } else {
                    cubics.forEach { c6 ->
                        val p1 = mapNorm(c6[0].toFloat(), c6[1].toFloat())
                        val p2 = mapNorm(c6[2].toFloat(), c6[3].toFloat())
                        val pEnd = mapNorm(c6[4].toFloat(), c6[5].toFloat())
                        commands.add(SvgPathCommand.CubicTo(p1.first, p1.second, p2.first, p2.second, pEnd.first, pEnd.second))
                        endSegment = Pair(p2, pEnd)
                        prevMappedEnd = pEnd
                    }
                }
                curX = ax
                curY = ay
                prevCtrlX = curX
                prevCtrlY = curY
                prevCmd = cmd
            }

            'Z' -> {
                commands.add(SvgPathCommand.Close)
                curX = subStartX
                curY = subStartY
                prevMappedEnd = mapNorm(curX, curY)
                prevCtrlX = curX
                prevCtrlY = curY
                prevCmd = cmd
                cmd = ' '
            }

            else -> {
                if (!hasNextNumber()) i++
            }
        }
    }

    return CompiledPath(commands, endSegment)
}

/**
 * Standard W3C SVG F.6.5 / F.6.6 elliptical arc parameterization into cubic Bezier segments.
 * Returns list of [c1x, c1y, c2x, c2y, endX, endY] arrays in local SVG coordinates.
 */
private fun arcToCubicBeziers(
    x0: Double,
    y0: Double,
    x: Double,
    y: Double,
    rxIn: Double,
    ryIn: Double,
    angleDeg: Double,
    largeArcFlag: Boolean,
    sweepFlag: Boolean
): List<DoubleArray> {
    if (abs(x0 - x) < 1e-6 && abs(y0 - y) < 1e-6) return emptyList()
    var rx = abs(rxIn)
    var ry = abs(ryIn)
    if (rx < 1e-6 || ry < 1e-6) return emptyList()

    val rad = Math.toRadians(angleDeg % 360.0)
    val cosPhi = cos(rad)
    val sinPhi = sin(rad)

    val dx2 = (x0 - x) / 2.0
    val dy2 = (y0 - y) / 2.0
    val x1p = cosPhi * dx2 + sinPhi * dy2
    val y1p = -sinPhi * dx2 + cosPhi * dy2

    var rxSq = rx * rx
    var rySq = ry * ry
    val x1pSq = x1p * x1p
    val y1pSq = y1p * y1p

    val lambda = x1pSq / rxSq + y1pSq / rySq
    if (lambda > 1.0) {
        val scale = sqrt(lambda)
        rx *= scale
        ry *= scale
        rxSq = rx * rx
        rySq = ry * ry
    }

    val sign = if (largeArcFlag == sweepFlag) -1.0 else 1.0
    val num = max(0.0, rxSq * rySq - rxSq * y1pSq - rySq * x1pSq)
    val den = (rxSq * y1pSq + rySq * x1pSq).coerceAtLeast(1e-12)
    val coef = sign * sqrt(num / den)
    val cxp = coef * ((rx * y1p) / ry)
    val cyp = coef * -((ry * x1p) / rx)

    val cx = cosPhi * cxp - sinPhi * cyp + (x0 + x) / 2.0
    val cy = sinPhi * cxp + cosPhi * cyp + (y0 + y) / 2.0

    fun vecAngle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
        val dot = ux * vx + uy * vy
        val len = sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy)).coerceAtLeast(1e-12)
        val a = acos((dot / len).coerceIn(-1.0, 1.0))
        return if (ux * vy - uy * vx < 0.0) -a else a
    }

    val theta1 = vecAngle(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    var dTheta = vecAngle(
        (x1p - cxp) / rx,
        (y1p - cyp) / ry,
        (-x1p - cxp) / rx,
        (-y1p - cyp) / ry
    )
    if (!sweepFlag && dTheta > 0) dTheta -= 2.0 * PI
    if (sweepFlag && dTheta < 0) dTheta += 2.0 * PI

    val segments = max(1, ceil(abs(dTheta) / (PI / 2.0)).toInt())
    val delta = dTheta / segments
    val alpha = (4.0 / 3.0) * tan(delta / 4.0)

    val out = ArrayList<DoubleArray>(segments)
    var t1 = theta1
    for (s in 0 until segments) {
        val t2 = t1 + delta
        val cosT1 = cos(t1)
        val sinT1 = sin(t1)
        val cosT2 = cos(t2)
        val sinT2 = sin(t2)

        val e1x = cosT1 - alpha * sinT1
        val e1y = sinT1 + alpha * cosT1
        val e2x = cosT2 + alpha * sinT2
        val e2y = sinT2 - alpha * cosT2

        fun toOrig(px: Double, py: Double): Pair<Double, Double> {
            val sx = rx * px
            val sy = ry * py
            return Pair(cx + cosPhi * sx - sinPhi * sy, cy + sinPhi * sx + cosPhi * sy)
        }

        val c1 = toOrig(e1x, e1y)
        val c2 = toOrig(e2x, e2y)
        val ep = if (s == segments - 1) Pair(x, y) else toOrig(cosT2, sinT2)
        out.add(doubleArrayOf(c1.first, c1.second, c2.first, c2.second, ep.first, ep.second))
        t1 = t2
    }
    return out
}
