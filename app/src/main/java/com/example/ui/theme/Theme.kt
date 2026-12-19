package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val MidnightDarkColorScheme = darkColorScheme(
    primary = ElectricIndigo,
    onPrimary = TextPrimary,
    primaryContainer = ElectricIndigoSoft,
    onPrimaryContainer = TextPrimary,
    secondary = PulseCyan,
    onSecondary = MidnightBg,
    secondaryContainer = PulseCyanSoft,
    onSecondaryContainer = PulseCyan,
    tertiary = WeakAmber,
    onTertiary = MidnightBg,
    tertiaryContainer = WeakAmberContainer,
    onTertiaryContainer = WeakAmber,
    background = MidnightBg,
    onBackground = TextPrimary,
    surface = MidnightSurface,
    onSurface = TextPrimary,
    surfaceVariant = MidnightCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightCard,
    surfaceContainerHigh = MidnightElevated,
    outline = MidnightBorder,
    outlineVariant = MidnightBorder.copy(alpha = 0.5f),
    error = WrongRed,
    onError = TextPrimary,
    errorContainer = WrongRedContainer,
    onErrorContainer = WrongRed
)

val MidnightShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ExamPulseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MidnightDarkColorScheme,
        typography = Typography,
        shapes = MidnightShapes,
        content = content
    )
}
