package com.capstone.smartsubscriptiontracker.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Amber,
    onPrimary = Ink,
    primaryContainer = AmberSoft,
    onPrimaryContainer = Ink,
    secondary = Amber,
    onSecondary = Ink,
    secondaryContainer = AmberSoft,
    onSecondaryContainer = Ink,
    tertiary = Amber,
    onTertiary = Ink,
    tertiaryContainer = AmberSoft,
    onTertiaryContainer = Ink,
    background = White,
    onBackground = Ink,
    surface = White,
    onSurface = Ink,
    surfaceVariant = Gray50,
    onSurfaceVariant = Gray600,
    surfaceTint = White,
    surfaceContainerLowest = White,
    surfaceContainerLow = White,
    surfaceContainer = Gray50,
    surfaceContainerHigh = White,
    surfaceContainerHighest = Gray50,
    outline = Gray300,
    outlineVariant = Gray200
)

private val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = Ink,
    primaryContainer = AmberDeep,
    onPrimaryContainer = AmberSoft,
    secondary = Amber,
    onSecondary = Ink,
    secondaryContainer = AmberDeep,
    onSecondaryContainer = AmberSoft,
    tertiary = Amber,
    onTertiary = Ink,
    tertiaryContainer = AmberDeep,
    onTertiaryContainer = AmberSoft,
    background = Black,
    onBackground = White,
    surface = Black,
    onSurface = White,
    surfaceVariant = Night100,
    onSurfaceVariant = Night400,
    surfaceTint = White,
    surfaceContainerLowest = Black,
    surfaceContainerLow = Night100,
    surfaceContainer = Night100,
    surfaceContainerHigh = Night200,
    surfaceContainerHighest = Night200,
    outline = Night300,
    outlineVariant = Night200
)

// Light is the default. A Light/Dark switch in Settings will pass darkTheme later.
@Composable
fun SmartSubscriptionTrackerTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = Typography,
        content = content
    )
}