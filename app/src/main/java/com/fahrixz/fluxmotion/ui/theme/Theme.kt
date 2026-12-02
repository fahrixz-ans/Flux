package com.fahrixz.fluxmotion.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FluxDarkColorScheme = darkColorScheme(
    primary = FluxViolet,
    onPrimary = FluxTextPrimary,
    primaryContainer = FluxVioletContainer,
    onPrimaryContainer = FluxLavenderSoft,
    secondary = FluxLavender,
    onSecondary = FluxBackground,
    secondaryContainer = FluxLavenderContainer,
    onSecondaryContainer = FluxLavenderSoft,
    tertiary = FluxEmerald,
    onTertiary = FluxBackground,
    background = FluxBackground,
    onBackground = FluxTextPrimary,
    surface = FluxSurface,
    onSurface = FluxTextPrimary,
    surfaceVariant = FluxSurfaceHigh,
    onSurfaceVariant = FluxTextSecondary,
    surfaceContainerLowest = FluxBackground,
    surfaceContainerLow = FluxSurfaceLow,
    surfaceContainer = FluxSurface,
    surfaceContainerHigh = FluxSurfaceHigh,
    surfaceContainerHighest = FluxSurfaceHighest,
    outline = FluxOutline,
    outlineVariant = FluxOutlineSubtle,
    error = FluxRose,
    onError = FluxTextPrimary,
    errorContainer = FluxRoseContainer,
    onErrorContainer = ColorErrorText
)

private val ColorErrorText
    get() = androidx.compose.ui.graphics.Color(0xFFFDA4AF)

val FluxShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun FluxMotionTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FluxDarkColorScheme,
        typography = FluxTypography,
        shapes = FluxShapes,
        content = content
    )
}
