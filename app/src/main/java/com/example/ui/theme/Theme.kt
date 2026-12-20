package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SemanticStatusColors(
    val success: Color = EmeraldSuccess,
    val successContainer: Color = EmeraldContainer,
    val onSuccessContainer: Color = OnEmeraldContainer,
    val warning: Color = AmberWarning,
    val warningContainer: Color = AmberContainer,
    val onWarningContainer: Color = OnAmberContainer,
    val codeSurface: Color = CodeSurface,
    val codeInk: Color = CodeInk
)

val LocalSemanticStatusColors = staticCompositionLocalOf { SemanticStatusColors() }

private val ArmVirtLightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = OnCobaltPrimary,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = OnCobaltContainer,
    secondary = SlateSecondary,
    onSecondary = OnSlateSecondary,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = OnSlateSecondaryContainer,
    tertiary = CyanTertiary,
    onTertiary = OnCyanTertiary,
    tertiaryContainer = CyanContainer,
    onTertiaryContainer = OnCyanContainer,
    background = AlabasterBackground,
    onBackground = InkOnSurface,
    surface = AlabasterBackground,
    onSurface = InkOnSurface,
    surfaceVariant = SurfaceLow,
    onSurfaceVariant = InkOnSurfaceVariant,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = SurfaceMedium,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHighest,
    outline = HairlineOutline,
    outlineVariant = HairlineOutlineVariant,
    error = CrimsonError,
    onError = OnCrimsonError,
    errorContainer = CrimsonContainer,
    onErrorContainer = OnCrimsonContainer
)

private val ArmVirtShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ArmVirtTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalSemanticStatusColors provides SemanticStatusColors()
    ) {
        MaterialTheme(
            colorScheme = ArmVirtLightColorScheme,
            typography = ArmVirtTypography,
            shapes = ArmVirtShapes,
            content = content
        )
    }
}

object ArmVirtThemeTokens {
    val statusColors: SemanticStatusColors
        @Composable get() = LocalSemanticStatusColors.current
}
