package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FluentDarkColorScheme = darkColorScheme(
    primary = FluentAzurePrimary,
    onPrimary = FluentAzureOnPrimary,
    primaryContainer = FluentAzureContainer,
    onPrimaryContainer = FluentAzureOnContainer,
    secondary = FluentCyanSecondary,
    onSecondary = Color(0xFF002438),
    secondaryContainer = FluentDarkSurfaceElevated,
    onSecondaryContainer = FluentDarkOnSurface,
    tertiary = FluentVioletTertiary,
    onTertiary = Color(0xFF0E1638),
    background = FluentDarkBackground,
    onBackground = FluentDarkOnSurface,
    surface = FluentDarkSurface,
    onSurface = FluentDarkOnSurface,
    surfaceVariant = FluentDarkSurfaceVariant,
    onSurfaceVariant = FluentDarkOnSurfaceMuted,
    surfaceContainerLowest = FluentDarkBackground,
    surfaceContainerLow = FluentDarkSurface,
    surfaceContainer = FluentDarkSurfaceVariant,
    surfaceContainerHigh = FluentDarkSurfaceElevated,
    surfaceContainerHighest = Color(0xFF26354C),
    outline = FluentDarkOutline,
    outlineVariant = FluentDarkOutlineSubtle,
    error = StatusErrorColor,
    onError = Color(0xFF3E000A),
    errorContainer = Color(0xFF42121A),
    onErrorContainer = Color(0xFFFFD9DE),
)

private val FluentLightColorScheme = lightColorScheme(
    primary = FluentLightPrimary,
    onPrimary = FluentLightOnPrimary,
    primaryContainer = FluentLightPrimaryContainer,
    onPrimaryContainer = FluentLightOnPrimaryContainer,
    secondary = Color(0xFF005A9E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EEF8),
    onSecondaryContainer = FluentLightOnSurface,
    tertiary = Color(0xFF4B5CD6),
    onTertiary = Color.White,
    background = FluentLightBackground,
    onBackground = FluentLightOnSurface,
    surface = FluentLightSurface,
    onSurface = FluentLightOnSurface,
    surfaceVariant = FluentLightSurfaceVariant,
    onSurfaceVariant = FluentLightOnSurfaceMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFEEF3F9),
    surfaceContainerHigh = Color(0xFFE4ECF5),
    surfaceContainerHighest = Color(0xFFD9E4F0),
    outline = FluentLightOutline,
    outlineVariant = Color(0xFFDCE5F0),
    error = Color(0xFFC42B1C),
    onError = Color.White,
    errorContainer = Color(0xFFFDE7E9),
    onErrorContainer = Color(0xFF5C0B05),
)

val FluentShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun WinDroidTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) FluentDarkColorScheme else FluentLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = WinDroidTypography,
        shapes = FluentShapes,
        content = content,
    )
}
