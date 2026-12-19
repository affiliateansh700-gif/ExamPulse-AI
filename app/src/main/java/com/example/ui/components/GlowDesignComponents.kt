package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.GlowCardBottom
import com.example.ui.theme.GlowCardTop
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import kotlin.math.cos
import kotlin.math.sin

val NeonBorderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple)
val NeonHorizontalGradientColors = listOf(PulseCyan, NeonBlue, VividPurple)

@Composable
fun rememberNeonBorderBrush(): Brush = remember {
    Brush.linearGradient(
        colors = listOf(
            PulseCyan.copy(alpha = 0.92f),
            NeonBlue.copy(alpha = 0.85f),
            VividPurple.copy(alpha = 0.90f)
        )
    )
}

@Composable
fun rememberGlowCardFillBrush(): Brush = remember {
    Brush.verticalGradient(
        colors = listOf(GlowCardTop, GlowCardBottom)
    )
}

fun Modifier.cosmicBackground(): Modifier = this.drawWithCache {
    val bgTopGlow = Brush.radialGradient(
        colors = listOf(
            Color(0xFF0E214D).copy(alpha = 0.55f),
            Color(0xFF061026).copy(alpha = 0.25f),
            Color.Transparent
        ),
        center = Offset(size.width * 0.5f, size.height * 0.14f),
        radius = size.maxDimension * 0.65f
    )
    val bgBottomGlow = Brush.radialGradient(
        colors = listOf(
            ElectricIndigo.copy(alpha = 0.16f),
            Color.Transparent
        ),
        center = Offset(size.width * 0.5f, size.height * 0.88f),
        radius = size.maxDimension * 0.55f
    )
    onDrawBehind {
        drawRect(MidnightBg)
        drawRect(bgTopGlow)
        drawRect(bgBottomGlow)
    }
}

@Composable
fun GlowingGradientCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    borderColors: List<Color> = NeonBorderColors,
    fillColors: List<Color> = listOf(GlowCardTop, GlowCardBottom),
    glowAlpha: Float = 0.22f,
    borderWidth: Dp = 1.25.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fillBrush = remember(fillColors) { Brush.verticalGradient(fillColors) }
    val borderBrush = remember(borderColors) { Brush.linearGradient(borderColors) }

    val clickableMod = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .drawWithCache {
                val radiusPx = cornerRadius.toPx()
                val glowStrokePx = 4.dp.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)
                val glowBrush = Brush.linearGradient(
                    colors = borderColors.map { it.copy(alpha = glowAlpha) }
                )
                onDrawBehind {
                    if (glowAlpha > 0f) {
                        drawRoundRect(
                            brush = glowBrush,
                            cornerRadius = cr,
                            style = Stroke(width = glowStrokePx)
                        )
                    }
                }
            }
            .clip(shape)
            .background(brush = fillBrush, shape = shape)
            .border(width = borderWidth, brush = borderBrush, shape = shape)
            .then(clickableMod),
        content = content
    )
}

@Composable
fun GlowingCircleBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Back to Analyze"
) {
    val borderBrush = rememberNeonBorderBrush()
    val fillBrush = remember {
        Brush.linearGradient(listOf(Color(0xFF0E2347), Color(0xFF161942)))
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(48.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.3.dp, borderBrush),
            modifier = Modifier
                .size(42.dp)
                .background(fillBrush, CircleShape)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = contentDescription,
                    tint = PulseCyan,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun GlowingSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    inputTestTag: String,
    modifier: Modifier = Modifier
) {
    val borderBrush = remember(query.isNotBlank()) {
        if (query.isNotBlank()) {
            Brush.horizontalGradient(listOf(PulseCyan, ElectricIndigo, VividPurple))
        } else {
            Brush.horizontalGradient(
                listOf(
                    PulseCyan.copy(alpha = 0.72f),
                    NeonBlue.copy(alpha = 0.68f),
                    VividPurple.copy(alpha = 0.78f)
                )
            )
        }
    }
    val bgBrush = remember {
        Brush.horizontalGradient(listOf(Color(0xFF0B1C38), Color(0xFF141840)))
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bgBrush)
            .border(width = 1.25.dp, brush = borderBrush, shape = RoundedCornerShape(24.dp))
            .padding(start = 14.dp, end = 2.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = "Search",
            tint = PulseCyan.copy(alpha = 0.9f),
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.weight(1f)
        ) {
            if (query.isEmpty()) {
                AutoSizeText(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary.copy(alpha = 0.85f),
                    minFontSize = 9.sp,
                    preferredMaxLines = 1,
                    allowWrapFallback = false
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                cursorBrush = SolidColor(PulseCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(inputTestTag)
            )
        }
        if (query.isNotBlank()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Clear Search",
                    tint = TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun ExamPulseWaveLogo(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val midY = h * 0.56f
                val pulsePath = Path().apply {
                    moveTo(w * 0.04f, midY)
                    lineTo(w * 0.25f, midY)
                    lineTo(w * 0.36f, h * 0.32f)
                    lineTo(w * 0.46f, h * 0.78f)
                    lineTo(w * 0.58f, h * 0.14f)
                    lineTo(w * 0.69f, h * 0.88f)
                    lineTo(w * 0.78f, h * 0.46f)
                    lineTo(w * 0.84f, midY)
                    lineTo(w * 0.96f, midY)
                }
                val glowStroke = Stroke(
                    width = (w * 0.14f).coerceAtLeast(3.dp.toPx()),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val coreStroke = Stroke(
                    width = (w * 0.085f).coerceAtLeast(2.dp.toPx()),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val glowBrush = Brush.horizontalGradient(
                    listOf(
                        PulseCyan.copy(alpha = 0.28f),
                        NeonBlue.copy(alpha = 0.28f),
                        VividPurple.copy(alpha = 0.28f)
                    )
                )
                val coreBrush = Brush.horizontalGradient(
                    listOf(PulseCyan, Color(0xFF1CB5FF), ElectricIndigo, VividPurple)
                )
                onDrawBehind {
                    drawPath(path = pulsePath, brush = glowBrush, style = glowStroke)
                    drawPath(path = pulsePath, brush = coreBrush, style = coreStroke)
                }
            }
    )
}

@Composable
fun ExamPulseWordmark(
    fontSize: TextUnit = 22.sp,
    modifier: Modifier = Modifier
) {
    val styled = remember(fontSize) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold)) {
                append("Exam")
            }
            withStyle(SpanStyle(color = PulseCyan, fontWeight = FontWeight.Bold)) {
                append("Pulse")
            }
        }
    }
    AutoSizeText(
        text = styled,
        fontFamily = SpaceGroteskFamily,
        fontSize = fontSize,
        minFontSize = 11.sp,
        preferredMaxLines = 1,
        allowWrapFallback = false,
        modifier = modifier
    )
}

@Composable
fun ChatGptVectorIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val r = this.size.minDimension / 2f
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val stroke = Stroke(
                    width = (this.size.minDimension * 0.105f).coerceAtLeast(1.4.dp.toPx()),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                val petalRadius = r * 0.44f
                val orbitRadius = r * 0.40f
                val hexPoints = List(6) { i ->
                    val angle = Math.toRadians((i * 60 - 90).toDouble())
                    Offset(
                        cx + (r * 0.28f * cos(angle)).toFloat(),
                        cy + (r * 0.28f * sin(angle)).toFloat()
                    )
                }
                val innerHex = Path().apply {
                    moveTo(hexPoints[0].x, hexPoints[0].y)
                    for (i in 1..5) lineTo(hexPoints[i].x, hexPoints[i].y)
                    close()
                }
                val loopOffsets = List(6) { i ->
                    val angle = Math.toRadians((i * 60 - 60).toDouble())
                    Offset(
                        cx + (orbitRadius * cos(angle)).toFloat(),
                        cy + (orbitRadius * sin(angle)).toFloat()
                    )
                }
                onDrawBehind {
                    drawPath(innerHex, color = tint, style = stroke)
                    loopOffsets.forEach { centerPt ->
                        drawCircle(
                            color = tint,
                            radius = petalRadius,
                            center = centerPt,
                            style = stroke
                        )
                    }
                }
            }
    )
}

@Composable
fun GoogleGLogoBadge(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val cx = w / 2f
                val cy = h / 2f
                val gRadius = w * 0.30f
                val strokePx = w * 0.135f
                val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Butt)
                val arcSize = Size(gRadius * 2f, gRadius * 2f)
                val topLeft = Offset(cx - gRadius, cy - gRadius)
                onDrawBehind {
                    drawCircle(color = Color.White, radius = w / 2f, center = Offset(cx, cy))
                    // Red top arc
                    drawArc(
                        color = Color(0xFFEA4335),
                        startAngle = 215f,
                        sweepAngle = 105f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle
                    )
                    // Yellow left arc
                    drawArc(
                        color = Color(0xFFFBBC05),
                        startAngle = 138f,
                        sweepAngle = 82f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle
                    )
                    // Green bottom arc
                    drawArc(
                        color = Color(0xFF34A853),
                        startAngle = 42f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle
                    )
                    // Blue right arc + crossbar
                    drawArc(
                        color = Color(0xFF4285F4),
                        startAngle = -5f,
                        sweepAngle = 52f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle
                    )
                    drawLine(
                        color = Color(0xFF4285F4),
                        start = Offset(cx - w * 0.02f, cy),
                        end = Offset(cx + gRadius + strokePx * 0.45f, cy),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Butt
                    )
                }
            }
    )
}
