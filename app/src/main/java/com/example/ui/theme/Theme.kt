package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    AUTO,
    LIGHT,
    DARK
}

private val EditorialDarkColorScheme = darkColorScheme(
    primary = EditorialDarkCobalt,
    onPrimary = EditorialDarkOnCobalt,
    primaryContainer = EditorialDarkCobaltWash,
    onPrimaryContainer = EditorialDarkOnCobaltWash,
    secondary = EditorialDarkVermilion,
    onSecondary = EditorialDarkOnVermilion,
    secondaryContainer = EditorialDarkVermilionWash,
    onSecondaryContainer = EditorialDarkOnVermilionWash,
    tertiary = EditorialDarkSpruce,
    onTertiary = EditorialDarkOnSpruce,
    tertiaryContainer = EditorialDarkSpruceWash,
    onTertiaryContainer = EditorialDarkOnSpruceWash,
    background = EditorialDarkBg,
    onBackground = EditorialDarkInk,
    surface = EditorialDarkSurface,
    onSurface = EditorialDarkInk,
    surfaceVariant = EditorialDarkSurfaceRecessed,
    onSurfaceVariant = EditorialDarkMuted,
    surfaceContainerLowest = EditorialDarkSurfaceLowest,
    surfaceContainerLow = EditorialDarkSurfaceLow,
    surfaceContainer = EditorialDarkSurfaceRecessed,
    surfaceContainerHigh = EditorialDarkSurfaceHigh,
    outline = EditorialDarkRuleStrong,
    outlineVariant = EditorialDarkRule,
    error = EditorialErrorRed
)

private val EditorialLightColorScheme = lightColorScheme(
    primary = EditorialCobalt,
    onPrimary = EditorialOnCobalt,
    primaryContainer = EditorialCobaltWash,
    onPrimaryContainer = EditorialOnCobaltWash,
    secondary = EditorialVermilion,
    onSecondary = EditorialOnVermilion,
    secondaryContainer = EditorialVermilionWash,
    onSecondaryContainer = EditorialOnVermilionWash,
    tertiary = EditorialSpruce,
    onTertiary = EditorialOnSpruce,
    tertiaryContainer = EditorialSpruceWash,
    onTertiaryContainer = EditorialOnSpruceWash,
    background = EditorialLightBg,
    onBackground = EditorialLightInk,
    surface = EditorialLightSurface,
    onSurface = EditorialLightInk,
    surfaceVariant = EditorialLightSurfaceRecessed,
    onSurfaceVariant = EditorialLightMuted,
    surfaceContainerLowest = EditorialLightSurfaceLowest,
    surfaceContainerLow = EditorialLightSurfaceLow,
    surfaceContainer = EditorialLightSurfaceRecessed,
    surfaceContainerHigh = EditorialLightSurfaceHigh,
    outline = EditorialLightRuleStrong,
    outlineVariant = EditorialLightRule,
    error = EditorialErrorRed
)

val KlyvoShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun KlyvopkgTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> EditorialDarkColorScheme
        else -> EditorialLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = KlyvoTypography,
        shapes = KlyvoShapes,
        content = content
    )
}
