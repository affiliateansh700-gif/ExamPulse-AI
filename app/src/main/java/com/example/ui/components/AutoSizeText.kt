package com.example.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

@Stable
private class AutoSizeHolder(baseSize: TextUnit) {
    var fontSize by mutableStateOf(baseSize)
    var allowFullWrap by mutableStateOf(false)
    var lastMaxWidth: Int = -1
    var resizeSteps: Int = 0
}

/**
 * Dynamically scales font size down to fit available space without ever truncating with "...".
 * If text is very long and still overflows at [minFontSize], wraps cleanly onto full lines when
 * [allowWrapFallback] is enabled so the complete text is always readable and never hidden.
 */
@Composable
fun AutoSizeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    minFontSize: TextUnit = 9.sp,
    preferredMaxLines: Int = 1,
    allowWrapFallback: Boolean = true
) {
    AutoSizeTextImpl(
        textKey = text,
        modifier = modifier,
        style = style,
        fontSize = fontSize,
        letterSpacing = letterSpacing,
        minFontSize = minFontSize,
        preferredMaxLines = preferredMaxLines,
        allowWrapFallback = allowWrapFallback
    ) { effectiveStyle, maxLines, softWrap, onLayout ->
        Text(
            text = text,
            modifier = modifier,
            color = color,
            style = effectiveStyle,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            overflow = TextOverflow.Clip,
            onTextLayout = onLayout
        )
    }
}

@Composable
fun AutoSizeText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    minFontSize: TextUnit = 9.sp,
    preferredMaxLines: Int = 1,
    allowWrapFallback: Boolean = true
) {
    AutoSizeTextImpl(
        textKey = text,
        modifier = modifier,
        style = style,
        fontSize = fontSize,
        letterSpacing = letterSpacing,
        minFontSize = minFontSize,
        preferredMaxLines = preferredMaxLines,
        allowWrapFallback = allowWrapFallback
    ) { effectiveStyle, maxLines, softWrap, onLayout ->
        Text(
            text = text,
            modifier = modifier,
            color = color,
            style = effectiveStyle,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            overflow = TextOverflow.Clip,
            onTextLayout = onLayout
        )
    }
}

@Composable
private fun AutoSizeTextImpl(
    textKey: Any,
    modifier: Modifier,
    style: TextStyle,
    fontSize: TextUnit,
    letterSpacing: TextUnit,
    minFontSize: TextUnit,
    preferredMaxLines: Int,
    allowWrapFallback: Boolean,
    content: @Composable (
        effectiveStyle: TextStyle,
        maxLines: Int,
        softWrap: Boolean,
        onTextLayout: (TextLayoutResult) -> Unit
    ) -> Unit
) {
    val densityFontScale = LocalDensity.current.fontScale
    val baseFontSize = when {
        fontSize.isSpecified -> fontSize
        style.fontSize.isSpecified -> style.fontSize
        else -> 14.sp
    }
    val baseLetterSpacing = if (letterSpacing.isSpecified) letterSpacing else style.letterSpacing
    val safeMinSp = minFontSize.value.coerceAtMost(baseFontSize.value).coerceAtLeast(6.5f)
    val hardFloorSp = minOf(safeMinSp, 6.0f).coerceAtLeast(5.5f)

    val holder = remember(
        textKey,
        style,
        baseFontSize,
        baseLetterSpacing,
        preferredMaxLines,
        minFontSize,
        allowWrapFallback,
        densityFontScale
    ) {
        AutoSizeHolder(baseFontSize)
    }

    val currentFontSize = holder.fontSize
    val allowFullWrap = holder.allowFullWrap

    val effectiveStyle = remember(style, currentFontSize, baseFontSize, baseLetterSpacing) {
        val ratio = if (baseFontSize.value > 0f) {
            (currentFontSize.value / baseFontSize.value).coerceIn(0.35f, 1.0f)
        } else {
            1.0f
        }
        val scaledLetterSpacing = if (baseLetterSpacing.isSpecified && ratio < 0.999f) {
            (baseLetterSpacing.value * ratio).sp
        } else {
            baseLetterSpacing
        }
        if (currentFontSize == baseFontSize && style.fontSize.isSpecified && scaledLetterSpacing == style.letterSpacing) {
            style
        } else {
            val lineHeight = if (style.lineHeight.isSpecified && baseFontSize.value > 0f) {
                (style.lineHeight.value * ratio).coerceAtLeast(currentFontSize.value * 1.18f).sp
            } else {
                (currentFontSize.value * 1.22f).sp
            }
            style.copy(
                fontSize = currentFontSize,
                lineHeight = lineHeight,
                letterSpacing = scaledLetterSpacing
            )
        }
    }

    content(
        effectiveStyle,
        if (allowFullWrap) Int.MAX_VALUE else preferredMaxLines,
        allowFullWrap || preferredMaxLines > 1
    ) { result ->
        val measuredMaxWidth = result.layoutInput.constraints.maxWidth
        if (holder.lastMaxWidth != -1 && measuredMaxWidth > holder.lastMaxWidth + 8 &&
            (holder.fontSize != baseFontSize || holder.allowFullWrap)
        ) {
            holder.lastMaxWidth = measuredMaxWidth
            holder.fontSize = baseFontSize
            holder.allowFullWrap = false
            holder.resizeSteps = 0
            return@content
        }
        holder.lastMaxWidth = measuredMaxWidth

        val overflows = result.hasVisualOverflow ||
            result.didOverflowWidth ||
            result.didOverflowHeight

        if (!overflows) return@content

        val canShrinkBeforeWrap = holder.fontSize.value > safeMinSp + 0.3f && holder.resizeSteps < 5
        if (canShrinkBeforeWrap) {
            holder.resizeSteps++
            val targetSp = computeNextStepSp(
                result = result,
                currentSp = holder.fontSize.value,
                floorSp = safeMinSp,
                preferredMaxLines = preferredMaxLines,
                measuredMaxWidth = measuredMaxWidth
            )
            holder.fontSize = targetSp.sp
        } else if (allowWrapFallback && !holder.allowFullWrap) {
            holder.allowFullWrap = true
            val wrapSp = maxOf(
                safeMinSp,
                minOf(holder.fontSize.value, maxOf(11.0f, baseFontSize.value * 0.82f))
            ).coerceAtMost(baseFontSize.value)
            holder.fontSize = wrapSp.sp
        } else if (holder.fontSize.value > hardFloorSp + 0.3f && holder.resizeSteps < 7) {
            holder.resizeSteps++
            val targetSp = computeNextStepSp(
                result = result,
                currentSp = holder.fontSize.value,
                floorSp = hardFloorSp,
                preferredMaxLines = if (holder.allowFullWrap) Int.MAX_VALUE else preferredMaxLines,
                measuredMaxWidth = measuredMaxWidth
            )
            holder.fontSize = targetSp.sp
        }
    }
}

private fun computeNextStepSp(
    result: TextLayoutResult,
    currentSp: Float,
    floorSp: Float,
    preferredMaxLines: Int,
    measuredMaxWidth: Int
): Float {
    if (preferredMaxLines == 1 && result.lineCount > 0 && measuredMaxWidth > 0 && measuredMaxWidth != Int.MAX_VALUE) {
        val lineSpan = result.getLineRight(0) - result.getLineLeft(0)
        val lineWidth = maxOf(lineSpan, result.size.width.toFloat())
        if (lineWidth > measuredMaxWidth.toFloat()) {
            val proportional = currentSp * (measuredMaxWidth.toFloat() / lineWidth) * 0.96f
            return proportional.coerceIn(floorSp, (currentSp - 0.35f).coerceAtLeast(floorSp))
        }
    }
    return (currentSp * 0.82f).coerceAtLeast(floorSp)
}
