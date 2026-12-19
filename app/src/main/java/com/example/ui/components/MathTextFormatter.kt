package com.example.ui.components

import android.util.LruCache
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.em
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.TextPrimary

/**
 * Converts LaTeX & mathematical notation into readable Unicode and styled Compose AnnotatedStrings.
 * Handles inline `$...$`, block `$$...$$`, `\(...\)`, `\[...\]`, `\frac{a}{b}`, `\sqrt{x}`,
 * Greek symbols, calculus/logic symbols, chemical arrows, superscripts `^{...}` and subscripts `_{...}`.
 */
object MathTextFormatter {

    private data class CacheKey(val raw: String, val accentArgb: ULong)
    private val annotatedCache = LruCache<CacheKey, AnnotatedString>(256)

    private val SUPER_BRACE_REGEX = Regex("""\^\{([^}]+)\}""")
    private val SUPER_SINGLE_REGEX = Regex("""\^([A-Za-z0-9+\-])""")
    private val SUB_BRACE_REGEX = Regex("""_\{([^}]+)\}""")
    private val SUB_SINGLE_REGEX = Regex("""_([A-Za-z0-9])""")
    private val MULTI_SPACE_REGEX = Regex("[ \\t]{2,}")
    private val FRAC_REGEX = Regex("""\\(?:d|t)?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}""")
    private val NTH_ROOT_REGEX = Regex("""\\sqrt\s*\[([^\]]+)\]\s*\{([^{}]+)\}""")
    private val SQRT_REGEX = Regex("""\\sqrt\s*\{([^{}]+)\}""")
    private val VEC_REGEX = Regex("""\\vec\s*\{([^{}]+)\}""")
    private val BAR_REGEX = Regex("""\\bar\s*\{([^{}]+)\}""")
    private val HAT_REGEX = Regex("""\\hat\s*\{([^{}]+)\}""")
    private val DECORATOR_REGEX = Regex("""\\(?:text|mathrm|mathbf|textit|mathit|operatorname)\s*\{([^{}]+)\}""")

    private val latexReplacements = listOf(
        // Multi-char operators & arrows
        "\\Longleftrightarrow" to "⟺",
        "\\Leftrightarrow" to "⇔",
        "\\Longrightarrow" to "⟹",
        "\\Rightarrow" to "⇒",
        "\\Leftarrow" to "⇐",
        "\\rightarrow" to "→",
        "\\leftarrow" to "←",
        "\\leftrightarrow" to "↔",
        "\\rightleftharpoons" to "⇌",
        "\\implies" to "⟹",
        "\\iff" to "⟺",
        "\\mapsto" to "↦",
        "\\to" to "→",
        // Comparison & equality
        "\\approx" to "≈",
        "\\equiv" to "≡",
        "\\cong" to "≅",
        "\\propto" to "∝",
        "\\neq" to "≠",
        "\\ne" to "≠",
        "\\leq" to "≤",
        "\\le" to "≤",
        "\\geq" to "≥",
        "\\ge" to "≥",
        "\\ll" to "≪",
        "\\gg" to "≫",
        "\\sim" to "∼",
        // Arithmetic & sets
        "\\times" to "×",
        "\\cdot" to "·",
        "\\div" to "÷",
        "\\pm" to "±",
        "\\mp" to "∓",
        "\\infty" to "∞",
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\notin" to "∉",
        "\\in" to "∈",
        "\\subseteq" to "⊆",
        "\\subset" to "⊂",
        "\\supseteq" to "⊇",
        "\\supset" to "⊃",
        "\\cup" to "∪",
        "\\cap" to "∩",
        "\\emptyset" to "∅",
        "\\therefore" to "∴",
        "\\because" to "∵",
        "\\angle" to "∠",
        "\\perp" to "⊥",
        "\\parallel" to "∥",
        "\\triangle" to "△",
        "\\degree" to "°",
        "\\circ" to "°",
        "\\sum" to "∑",
        "\\prod" to "∏",
        "\\int" to "∫",
        "\\oint" to "∮",
        "\\prime" to "′",
        "\\ldots" to "…",
        "\\cdots" to "⋯",
        // Uppercase Greek
        "\\Delta" to "Δ",
        "\\Sigma" to "Σ",
        "\\Omega" to "Ω",
        "\\Theta" to "Θ",
        "\\Lambda" to "Λ",
        "\\Gamma" to "Γ",
        "\\Phi" to "Φ",
        "\\Psi" to "Ψ",
        "\\Pi" to "Π",
        "\\Xi" to "Ξ",
        // Lowercase Greek
        "\\alpha" to "α",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\varepsilon" to "ε",
        "\\epsilon" to "ε",
        "\\zeta" to "ζ",
        "\\eta" to "η",
        "\\theta" to "θ",
        "\\iota" to "ι",
        "\\kappa" to "κ",
        "\\lambda" to "λ",
        "\\mu" to "μ",
        "\\nu" to "ν",
        "\\xi" to "ξ",
        "\\pi" to "π",
        "\\rho" to "ρ",
        "\\sigma" to "σ",
        "\\tau" to "τ",
        "\\upsilon" to "υ",
        "\\varphi" to "φ",
        "\\phi" to "φ",
        "\\chi" to "χ",
        "\\psi" to "ψ",
        "\\omega" to "ω",
        // Formatting wrappers to strip cleanly
        "\\left(" to "(",
        "\\right)" to ")",
        "\\left[" to "[",
        "\\right]" to "]",
        "\\left\\{" to "{",
        "\\right\\}" to "}",
        "\\left|" to "|",
        "\\right|" to "|",
        "\\," to " ",
        "\\;" to " ",
        "\\:" to " ",
        "\\quad" to "  ",
        "\\%" to "%"
    )

    private val superscriptMap = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ'
    )

    private val subscriptMap = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'o' to 'ₒ', 'x' to 'ₓ', 'i' to 'ᵢ', 'n' to 'ₙ'
    )

    private fun hasAnyMathMarker(raw: String): Boolean {
        for (i in 0 until raw.length) {
            when (raw[i]) {
                '$', '\\', '^', '_' -> return true
            }
        }
        return false
    }

    /**
     * Converts raw LaTeX/math text into clean plain Unicode text (useful for notifications, exports, summaries).
     */
    fun formatToPlainReadable(raw: String): String {
        if (raw.isBlank()) return raw
        if (!hasAnyMathMarker(raw)) return raw.replace(MULTI_SPACE_REGEX, " ").trim()

        var s = raw
        if (s.contains("$$")) s = s.replace("$$", " ")
        if (s.indexOf('\\') != -1) {
            if (s.contains("\\[")) s = s.replace("\\[", " ")
            if (s.contains("\\]")) s = s.replace("\\]", " ")
            if (s.contains("\\(")) s = s.replace("\\(", "")
            if (s.contains("\\)")) s = s.replace("\\)", "")

            // Replace \frac{a}{b} -> (a)/(b) or a/b when simple
            s = replaceFractions(s)
            // Replace \sqrt[n]{x} -> ⁿ√(x) and \sqrt{x} -> √(x)
            s = replaceRoots(s)
            // Strip wrappers like \text{...}, \mathrm{...}, \mathbf{...}, \vec{x}
            s = replaceDecorators(s)

            if (s.indexOf('\\') != -1) {
                for ((cmd, symbol) in latexReplacements) {
                    if (s.contains(cmd)) {
                        s = s.replace(cmd, symbol)
                        if (s.indexOf('\\') == -1) break
                    }
                }
            }
        }

        // Convert simple superscripts & subscripts for plain string representation
        if (s.indexOf('^') != -1) {
            s = SUPER_BRACE_REGEX.replace(s) { m ->
                val inner = m.groupValues[1]
                if (inner.all { it in superscriptMap }) {
                    inner.map { superscriptMap[it]!! }.joinToString("")
                } else {
                    "^($inner)"
                }
            }
            s = SUPER_SINGLE_REGEX.replace(s) { m ->
                val ch = m.groupValues[1].first()
                superscriptMap[ch]?.toString() ?: "^$ch"
            }
        }
        if (s.indexOf('_') != -1) {
            s = SUB_BRACE_REGEX.replace(s) { m ->
                val inner = m.groupValues[1]
                if (inner.all { it in subscriptMap }) {
                    inner.map { subscriptMap[it]!! }.joinToString("")
                } else {
                    "_($inner)"
                }
            }
            s = SUB_SINGLE_REGEX.replace(s) { m ->
                val ch = m.groupValues[1].first()
                subscriptMap[ch]?.toString() ?: "_$ch"
            }
        }

        // Strip remaining single $ delimiters
        if (s.indexOf('$') != -1) {
            s = s.replace("$", "")
        }
        return s.replace(MULTI_SPACE_REGEX, " ").trim()
    }

    /**
     * Builds a styled Compose AnnotatedString with real superscripts, subscripts,
     * and subtle accent highlighting for mathematical expressions.
     */
    fun formatToAnnotatedString(
        raw: String,
        mathAccentColor: Color = PulseCyan
    ): AnnotatedString {
        if (raw.isBlank()) return AnnotatedString("")
        if (!hasAnyMathMarker(raw)) return AnnotatedString(raw)

        val cacheKey = if (raw.length <= 512) CacheKey(raw, mathAccentColor.value) else null
        if (cacheKey != null) {
            synchronized(annotatedCache) {
                annotatedCache.get(cacheKey)?.let { return it }
            }
        }

        // First tokenize inline math regions ($...$, \(...\), $$...$$, \[...\])
        val normalized = normalizeLatexCommands(raw)

        val result = buildAnnotatedString {
            var i = 0
            while (i < normalized.length) {
                val ch = normalized[i]
                when {
                    // Handle $...$ or $$...$$ math spans
                    ch == '$' -> {
                        val isDouble = (i + 1 < normalized.length && normalized[i + 1] == '$')
                        val startDelimLen = if (isDouble) 2 else 1
                        val closeIdx = normalized.indexOf(if (isDouble) "$$" else "$", i + startDelimLen)
                        if (closeIdx != -1) {
                            val mathContent = normalized.substring(i + startDelimLen, closeIdx)
                            appendStyledMathSegment(mathContent, mathAccentColor)
                            i = closeIdx + startDelimLen
                        } else {
                            append(ch)
                            i++
                        }
                    }
                    // Handle direct superscripts outside $...$
                    ch == '^' && i + 1 < normalized.length -> {
                        i = appendScriptToken(normalized, i + 1, isSuper = true, accentColor = null)
                    }
                    // Handle direct subscripts outside $...$
                    ch == '_' && i + 1 < normalized.length -> {
                        i = appendScriptToken(normalized, i + 1, isSuper = false, accentColor = null)
                    }
                    else -> {
                        append(ch)
                        i++
                    }
                }
            }
        }
        if (cacheKey != null) {
            synchronized(annotatedCache) {
                annotatedCache.put(cacheKey, result)
            }
        }
        return result
    }

    private fun AnnotatedString.Builder.appendStyledMathSegment(
        segment: String,
        accentColor: Color
    ) {
        val start = length
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            when {
                ch == '^' && i + 1 < segment.length -> {
                    i = appendScriptToken(segment, i + 1, isSuper = true, accentColor = accentColor)
                }
                ch == '_' && i + 1 < segment.length -> {
                    i = appendScriptToken(segment, i + 1, isSuper = false, accentColor = accentColor)
                }
                else -> {
                    append(ch)
                    i++
                }
            }
        }
        val end = length
        if (end > start) {
            addStyle(
                SpanStyle(
                    color = accentColor,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Medium
                ),
                start,
                end
            )
        }
    }

    private fun AnnotatedString.Builder.appendScriptToken(
        source: String,
        startIdx: Int,
        isSuper: Boolean,
        accentColor: Color?
    ): Int {
        val (token, nextIndex) = if (source[startIdx] == '{') {
            val closeBrace = findMatchingBrace(source, startIdx)
            if (closeBrace != -1) {
                source.substring(startIdx + 1, closeBrace) to (closeBrace + 1)
            } else {
                source[startIdx].toString() to (startIdx + 1)
            }
        } else {
            source[startIdx].toString() to (startIdx + 1)
        }

        val start = length
        append(token)
        val end = length
        addStyle(
            SpanStyle(
                baselineShift = if (isSuper) BaselineShift.Superscript else BaselineShift.Subscript,
                fontSize = 0.75.em,
                fontWeight = FontWeight.Medium,
                color = accentColor ?: Color.Unspecified
            ),
            start,
            end
        )
        return nextIndex
    }

    private fun normalizeLatexCommands(raw: String): String {
        if (raw.indexOf('\\') == -1) return raw

        var s = raw
        if (s.contains("\\[")) s = s.replace("\\[", "$$")
        if (s.contains("\\]")) s = s.replace("\\]", "$$")
        if (s.contains("\\(")) s = s.replace("\\(", "$")
        if (s.contains("\\)")) s = s.replace("\\)", "$")

        s = replaceFractions(s)
        s = replaceRoots(s)
        s = replaceDecorators(s)

        if (s.indexOf('\\') != -1) {
            for ((cmd, symbol) in latexReplacements) {
                if (s.contains(cmd)) {
                    s = s.replace(cmd, symbol)
                    if (s.indexOf('\\') == -1) break
                }
            }
        }
        return s
    }

    private fun replaceFractions(input: String): String {
        if (!input.contains("frac")) return input
        var s = input
        // Repeat up to 4 passes for nested fractions
        repeat(4) {
            if (!s.contains("frac{") && !s.contains("frac ")) return@repeat
            s = FRAC_REGEX.replace(s) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                val numFormatted = if (num.length <= 3 && !num.contains(" ")) num else "($num)"
                val denFormatted = if (den.length <= 3 && !den.contains(" ")) den else "($den)"
                "$numFormatted/$denFormatted"
            }
        }
        return s
    }

    private fun replaceRoots(input: String): String {
        if (!input.contains("\\sqrt")) return input
        var s = input
        if (s.contains("\\sqrt[") || s.contains("\\sqrt [")) {
            s = NTH_ROOT_REGEX.replace(s) { m ->
                val n = m.groupValues[1].trim()
                val body = m.groupValues[2].trim()
                "^${n}√($body)"
            }
        }
        repeat(3) {
            if (!s.contains("\\sqrt")) return@repeat
            s = SQRT_REGEX.replace(s) { m ->
                val body = m.groupValues[1].trim()
                "√($body)"
            }
        }
        return s
    }

    private fun replaceDecorators(input: String): String {
        var s = input
        if (s.contains("\\vec")) {
            s = VEC_REGEX.replace(s) { "${it.groupValues[1]}⃗" }
        }
        if (s.contains("\\bar")) {
            s = BAR_REGEX.replace(s) { "${it.groupValues[1]}̄" }
        }
        if (s.contains("\\hat")) {
            s = HAT_REGEX.replace(s) { "${it.groupValues[1]}̂" }
        }
        if (s.contains("\\text") || s.contains("\\math") || s.contains("\\operator")) {
            s = DECORATOR_REGEX.replace(s) { it.groupValues[1] }
        }
        return s
    }

    private fun findMatchingBrace(text: String, openIndex: Int): Int {
        var depth = 0
        for (idx in openIndex until text.length) {
            when (text[idx]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return idx
                }
            }
        }
        return -1
    }
}

@Composable
fun MathFormattedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = TextPrimary,
    mathAccentColor: Color = PulseCyan
) {
    val formatted = remember(text, mathAccentColor) {
        MathTextFormatter.formatToAnnotatedString(text, mathAccentColor = mathAccentColor)
    }
    Text(
        text = formatted,
        style = style,
        color = color,
        modifier = modifier
    )
}
