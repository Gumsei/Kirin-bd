@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.raman.coverflix.ui

import android.app.Activity
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.core.view.WindowCompat

/** Compact, corner ladder (no expressive super-rounding). */
val CoverFlixShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

/**
 * Theming: graphite surface ladder + one adaptive accent (custom seed colour or Android
 * wallpaper colours), Light / Dark / AMOLED / System, user-selectable font and text scale, expressive or simple motion.
 * Everything is driven by [FlixUiPrefs].
 */
@Composable
fun CoverFlixTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { FlixUiPrefs.init(context); KirinMode.init(context) }

    val mode = flixThemeMode()

    val useWallpaper = FlixUiPrefs.dynamicColor && DynamicColorAvailable
    val seed = FlixUiPrefs.seed
    val configuration = LocalConfiguration.current
    val kirin = KirinMode.on
    val colorScheme = remember(mode, useWallpaper, seed, configuration, kirin) {
        if (kirin) ottColorScheme(KirinBlue, mode) else (if (useWallpaper) wallpaperColorScheme(context, mode) else null) ?: seedColorScheme(seed, mode)
    }

    val font = FlixUiPrefs.appFont
    val scale = FlixUiPrefs.fontScale
    val typography = remember(font, scale) { flixTypography(font).scaledBy(scale) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findHostWindow() ?: return@SideEffect
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }
            window.setBackgroundDrawable(ColorDrawable(colorScheme.background.toArgb()))
            val controller = WindowCompat.getInsetsController(window, view)
            val light = colorScheme.background.luminance() > 0.5f
            controller.isAppearanceLightStatusBars = light
            controller.isAppearanceLightNavigationBars = light
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = CoverFlixShapes,
        content = { CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) { content() } }
    )
}

/** White status / navigation bar icons. */
fun keepBarIconsLight(window: android.view.Window) {
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = false
        isAppearanceLightNavigationBars = false
    }
}

private fun Context.findHostWindow(): android.view.Window? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is Activity) return c.window
        c = c.baseContext
    }
    return null
}

private fun TextStyle.scaled(f: Float) = copy(
    fontSize = fontSize * f,
    lineHeight = if (lineHeight.isSpecified) lineHeight * f else lineHeight
)

/** Applies the user's text-scale setting to every role, emphasized variants included. */
private fun Typography.scaledBy(f: Float): Typography {
    if (f == 1f) return this
    return copy(
        displayLarge = displayLarge.scaled(f), displayMedium = displayMedium.scaled(f), displaySmall = displaySmall.scaled(f),
        headlineLarge = headlineLarge.scaled(f), headlineMedium = headlineMedium.scaled(f), headlineSmall = headlineSmall.scaled(f),
        titleLarge = titleLarge.scaled(f), titleMedium = titleMedium.scaled(f), titleSmall = titleSmall.scaled(f),
        bodyLarge = bodyLarge.scaled(f), bodyMedium = bodyMedium.scaled(f), bodySmall = bodySmall.scaled(f),
        labelLarge = labelLarge.scaled(f), labelMedium = labelMedium.scaled(f), labelSmall = labelSmall.scaled(f),
        displayLargeEmphasized = displayLargeEmphasized.scaled(f), displayMediumEmphasized = displayMediumEmphasized.scaled(f),
        displaySmallEmphasized = displaySmallEmphasized.scaled(f),
        headlineLargeEmphasized = headlineLargeEmphasized.scaled(f), headlineMediumEmphasized = headlineMediumEmphasized.scaled(f),
        headlineSmallEmphasized = headlineSmallEmphasized.scaled(f),
        titleLargeEmphasized = titleLargeEmphasized.scaled(f), titleMediumEmphasized = titleMediumEmphasized.scaled(f),
        titleSmallEmphasized = titleSmallEmphasized.scaled(f),
        bodyLargeEmphasized = bodyLargeEmphasized.scaled(f), bodyMediumEmphasized = bodyMediumEmphasized.scaled(f),
        bodySmallEmphasized = bodySmallEmphasized.scaled(f),
        labelLargeEmphasized = labelLargeEmphasized.scaled(f), labelMediumEmphasized = labelMediumEmphasized.scaled(f),
        labelSmallEmphasized = labelSmallEmphasized.scaled(f),
    )
}

/** Dark only: regular dark, or pure black when the user turns AMOLED on. */
fun flixThemeMode(): ThemeMode = if (FlixUiPrefs.themeChoice == ThemeChoice.AMOLED) ThemeMode.AMOLED else ThemeMode.DARK

/** Brand mode = the default Reikai theme (no custom accent / Material You): each tab gets its own icon colour. */
val brandThemeActive: Boolean get() = FlixUiPrefs.seed.copy(alpha = 1f) == DefaultSeedColor && !FlixUiPrefs.dynamicColor

/** Re-colours a tab: every tab (Profile and Settings too) uses the Reikai red. */
@Composable
fun TabTheme(tab: Int, content: @Composable () -> Unit) {
    if (!brandThemeActive) { content(); return }
    val mode = flixThemeMode()
    val scheme = remember(tab, mode, KirinMode.on) { ottColorScheme(TabAccents[tab.coerceIn(0, TabAccents.lastIndex)], mode) }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground) { content() }
    }
}
