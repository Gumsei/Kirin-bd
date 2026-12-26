package com.raman.coverflix.ui

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Brand colours taken from the Reikai icon: brush-stroke red, ink black and paper white. */
private val BrandRed = Color(0xFFF4161A)
/** The accent: red, or blue while the hidden Kirin theme is on. */
val ReikaiRed: Color get() = if (KirinMode.on) KirinBlue else BrandRed
val ReikaiWhite = Color(0xFFF7F6F4)
val MoviesRed: Color get() = ReikaiRed
val AnimeYellow: Color get() = ReikaiRed
val LiveCyan: Color get() = ReikaiRed
val ProfileWhite = ReikaiWhite
/** Every tab, Profile and Settings included, uses the icon's red. */
val TabAccents: List<Color> get() = List(4) { ReikaiRed }

val DefaultSeedColor = BrandRed

object BrandDark {
    val background = Color(0xFF101116)
    val surface = Color(0xFF191B23)
    val elevated = Color(0xFF222531)
    val outline = Color(0xFF343744)
    val accent = Color(0xFFA9BEFF)
    val secondary = Color(0xFF899BCB)
    val textPrimary = Color(0xFFF2F3F8)
    val textSecondary = Color(0xFFA0A3B0)
}

enum class ThemeMode { LIGHT, DARK, AMOLED }

/** Accent for the "custom colour" hue slider. */
fun accentFromHue(hue: Float): Color = hsl(hue, 0.72f, 0.58f)

fun Color.hueDegrees(): Float = toHsl().h

class ThemePreset(val id: String, val label: String, val seed: Color)

val ThemePresets: List<ThemePreset> = listOf(
    ThemePreset("reikai", "KIRIN", BrandRed),
    ThemePreset("mono", "Mono", Color(0xFFF2F2F3)),
    ThemePreset("violet", "Violet", Color(0xFFA78BFA)),
    ThemePreset("indigo", "Indigo", Color(0xFF818CF8)),
    ThemePreset("sky", "Sky", Color(0xFF38BDF8)),
    ThemePreset("emerald", "Emerald", Color(0xFF34D399)),
    ThemePreset("amber", "Amber", Color(0xFFFBBF24)),
    ThemePreset("ember", "Ember", Color(0xFFFB923C)),
    ThemePreset("rose", "Rose", Color(0xFFFB7185)),
    ThemePreset("lime", "Lime", Color(0xFFA4C400)),
    ThemePreset("green", "Green", Color(0xFF60A917)),
    ThemePreset("retro-emerald", "Retro Emerald", Color(0xFF008A00)),
    ThemePreset("teal", "Teal", Color(0xFF00ABA9)),
    ThemePreset("cyan", "Cyan", Color(0xFF1BA1E2)),
    ThemePreset("cobalt", "Cobalt", Color(0xFF0050EF)),
    ThemePreset("retro-indigo", "Retro Indigo", Color(0xFF6A00FF)),
    ThemePreset("retro-violet", "Retro Violet", Color(0xFFAA00FF)),
    ThemePreset("pink", "Pink", Color(0xFFF472D0)),
    ThemePreset("magenta", "Magenta", Color(0xFFD80073)),
    ThemePreset("crimson", "Crimson", Color(0xFFA20025)),
    ThemePreset("red", "Red", Color(0xFFE51400)),
    ThemePreset("orange", "Orange", Color(0xFFFA6800)),
    ThemePreset("retro-amber", "Retro Amber", Color(0xFFF0A30A)),
    ThemePreset("yellow", "Yellow", Color(0xFFE3C800)),
    ThemePreset("brown", "Brown", Color(0xFF825A2C)),
    ThemePreset("olive", "Olive", Color(0xFF6D8764)),
    ThemePreset("steel", "Steel", Color(0xFF647687)),
    ThemePreset("mauve", "Mauve", Color(0xFF76608A)),
    ThemePreset("taupe", "Taupe", Color(0xFF87794E)),
)

enum class ThemeChoice(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED");

    companion object {
        /** Dark-only. The default (nothing saved yet) is AMOLED black, like the Reikai icon; "DARK" is regular dark. */
        fun fromName(name: String?): ThemeChoice = if (name == null || name == AMOLED.name) AMOLED else DARK
    }
}

val DynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private class Hsl(val h: Float, val s: Float, val l: Float)

private fun Color.toHsl(): Hsl {
    val r = red
    val g = green
    val b = blue
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d < 1e-5f) return Hsl(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-5f)
    var h = when {
        mx == r -> ((g - b) / d) % 6f
        mx == g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    if (h < 0f) h += 360f
    return Hsl(h, s.coerceIn(0f, 1f), l)
}

private fun hsl(h: Float, s: Float, l: Float): Color {
    val hh = ((h % 360f) + 360f) % 360f
    val ll = l.coerceIn(0f, 1f)
    val c = (1f - abs(2f * ll - 1f)) * s.coerceIn(0f, 1f)
    val x = c * (1f - abs((hh / 60f) % 2f - 1f))
    val m = ll - c / 2f
    val r: Float
    val g: Float
    val b: Float
    when {
        hh < 60f -> { r = c; g = x; b = 0f }
        hh < 120f -> { r = x; g = c; b = 0f }
        hh < 180f -> { r = 0f; g = c; b = x }
        hh < 240f -> { r = 0f; g = x; b = c }
        hh < 300f -> { r = x; g = 0f; b = c }
        else -> { r = c; g = 0f; b = x }
    }
    return Color(
        (r + m).coerceIn(0f, 1f),
        (g + m).coerceIn(0f, 1f),
        (b + m).coerceIn(0f, 1f)
    )
}

private class SurfaceLadder(
    val bg: Color, val lowest: Color, val low: Color, val container: Color,
    val high: Color, val highest: Color,
    val outline: Color, val outlineVariant: Color,
    val onSurface: Color, val onSurfaceVariant: Color,
    val surfaceVariant: Color
)

private fun surfaceLadder(hue: Float, sat: Float, mode: ThemeMode): SurfaceLadder {
    fun n(l: Float, sMul: Float = 1f) = hsl(hue, sat * sMul, l)
    return when (mode) {
        ThemeMode.LIGHT -> SurfaceLadder(
            bg = n(0.935f), lowest = Color.White, low = n(0.985f, 0.6f), container = n(0.968f),
            high = n(0.996f, 0.4f), highest = n(0.948f),
            outline = n(0.42f, 0.6f), outlineVariant = n(0.835f, 0.8f),
            onSurface = n(0.09f), onSurfaceVariant = n(0.27f, 0.7f),
            surfaceVariant = n(0.90f)
        )
        ThemeMode.AMOLED -> SurfaceLadder(
            bg = Color.Black, lowest = Color.Black, low = n(0.050f), container = n(0.080f),
            high = n(0.118f), highest = n(0.165f),
            outline = n(0.58f, 0.7f), outlineVariant = n(0.26f, 0.7f),
            onSurface = n(0.93f), onSurfaceVariant = n(0.80f, 0.7f),
            surfaceVariant = n(0.20f)
        )
        ThemeMode.DARK -> SurfaceLadder(
            bg = n(0.068f), lowest = n(0.042f), low = n(0.098f), container = n(0.128f),
            high = n(0.170f), highest = n(0.220f),
            outline = n(0.60f, 0.7f), outlineVariant = n(0.29f, 0.7f),
            onSurface = n(0.93f), onSurfaceVariant = n(0.80f, 0.7f),
            surfaceVariant = n(0.22f)
        )
    }
}

/**
 * Applies one tonal surface ladder to a scheme. Material 3 components read every surface role, so the ladder
 * also fills surfaceDim / surfaceBright; otherwise those keep the stock baseline-purple values and any
 * component that uses them looks off-palette. Works identically for light, dark and AMOLED.
 */
private fun ColorScheme.withLadder(l: SurfaceLadder): ColorScheme {
    val isDark = l.bg.luminance() < 0.5f
    val dim = if (isDark) l.lowest else lerp(l.highest, l.outlineVariant, 0.55f)
    val bright = if (isDark) lerp(l.highest, l.onSurface, 0.06f) else l.lowest
    return copy(
        surfaceDim = dim, surfaceBright = bright
    ).withLadderRoles(l)
}

private fun ColorScheme.withLadderRoles(l: SurfaceLadder): ColorScheme = copy(
    background = l.bg, onBackground = l.onSurface,
    surface = l.bg, onSurface = l.onSurface,
    surfaceVariant = l.surfaceVariant, onSurfaceVariant = l.onSurfaceVariant,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = l.lowest, surfaceContainerLow = l.low, surfaceContainer = l.container,
    surfaceContainerHigh = l.high, surfaceContainerHighest = l.highest,
    inverseSurface = l.onSurface, inverseOnSurface = l.bg,
    outline = l.outline, outlineVariant = l.outlineVariant,
    scrim = Color.Black
)

private val NeutralDark = SurfaceLadder(
    bg = Color(0xFF131419), lowest = Color(0xFF0E0F13), low = Color(0xFF1A1B21), container = Color(0xFF202229),
    high = Color(0xFF292B33), highest = Color(0xFF333640),
    outline = Color(0xFF626571), outlineVariant = Color(0xFF363944),
    onSurface = Color(0xFFF1F1F4), onSurfaceVariant = Color(0xFFADAFBA), surfaceVariant = Color(0xFF292B33)
)
private val NeutralAmoled = SurfaceLadder(
    bg = Color.Black, lowest = Color.Black, low = Color(0xFF0D0D10), container = Color(0xFF151518),
    high = Color(0xFF202024), highest = Color(0xFF2A2A30),
    outline = Color(0xFF5A5A62), outlineVariant = Color(0xFF2A2A30),
    onSurface = Color.White, onSurfaceVariant = Color(0xFFA5A5AA), surfaceVariant = Color(0xFF202024)
)

/** Dark-only OTT scheme: neutral graphite surfaces (pure black for AMOLED) with one vivid [accent]. */
fun ottColorScheme(accent: Color, mode: ThemeMode): ColorScheme {
    val hs = accent.toHsl()
    val h = hs.h
    val k = if (hs.s < 0.12f) 0f else 1f // greys / white stay perfectly neutral (no tinted containers)
    val onAccent = when {
        k == 0f -> Color(0xFF121214)
        accent.luminance() > 0.40f -> Color(0xFF1B1400)
        else -> Color.White
    }
    return darkColorScheme(
        primary = accent, onPrimary = onAccent,
        primaryContainer = hsl(h, 0.55f * k, if (k == 0f) 0.24f else 0.22f), onPrimaryContainer = hsl(h, 0.95f * k, if (k == 0f) 0.94f else 0.88f),
        inversePrimary = hsl(h, 0.60f * k, 0.40f),
        secondary = hsl(h, 0.30f * k, 0.76f), onSecondary = hsl(h, 0.30f * k, 0.14f),
        secondaryContainer = hsl(h, 0.22f * k, 0.25f), onSecondaryContainer = hsl(h, 0.40f * k, 0.90f),
        tertiary = ReikaiWhite, onTertiary = Color(0xFF121214),
        tertiaryContainer = Color(0xFF2A2A2E), onTertiaryContainer = Color(0xFFF7F6F4),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    ).withLadder(if (mode == ThemeMode.AMOLED) NeutralAmoled else NeutralDark)
}

private fun brandColorScheme(mode: ThemeMode): ColorScheme = ottColorScheme(BrandRed, mode)

fun seedColorScheme(seed: Color, mode: ThemeMode): ColorScheme {
    if (seed.copy(alpha = 1f) == DefaultSeedColor) return brandColorScheme(mode)
    val hsl = seed.toHsl()
    val h = hsl.h
    val hue = if (hsl.s < 0.08f) 220f else h
    // Restrained saturation keeps every theme "rich but not neon": deep primaries in light, softened in dark,
    // with muted tonal containers (mint for green, and the matching soft tint for every other hue).
    val s = hsl.s.coerceIn(0.52f, 0.92f)
    val dark = mode != ThemeMode.LIGHT
    val tertiaryHue = hue + 80f

    fun p(l: Float, sMul: Float = 1f) = hsl(hue, s * sMul, l)
    fun sec(l: Float) = hsl(hue, s * 0.46f, l)
    fun ter(l: Float) = hsl(tertiaryHue, s * 0.85f, l)

    val ladder = surfaceLadder(hue, if (dark) 0.14f else 0.16f, mode)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val withRoles = if (dark) {
        base.copy(
            primary = p(0.80f, 0.95f), onPrimary = p(0.12f, 0.95f),
            primaryContainer = p(0.32f, 0.78f), onPrimaryContainer = p(0.93f, 0.90f),
            inversePrimary = p(0.34f),
            secondary = sec(0.78f), onSecondary = sec(0.20f),
            secondaryContainer = sec(0.34f), onSecondaryContainer = sec(0.92f),
            tertiary = ter(0.80f), onTertiary = ter(0.20f),
            tertiaryContainer = ter(0.28f), onTertiaryContainer = ter(0.90f),
            error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        base.copy(
            primary = p(0.30f, 0.95f), onPrimary = Color.White,
            primaryContainer = p(0.84f, 0.85f), onPrimaryContainer = p(0.10f),
            inversePrimary = p(0.78f, 0.85f),
            secondary = sec(0.38f), onSecondary = Color.White,
            secondaryContainer = sec(0.84f), onSecondaryContainer = sec(0.12f),
            tertiary = ter(0.36f), onTertiary = Color.White,
            tertiaryContainer = ter(0.90f), onTertiaryContainer = ter(0.14f),
            error = Color(0xFFBA1A1A), onError = Color.White,
            errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002)
        )
    }
    return withRoles.withLadder(ladder)
}

fun wallpaperColorScheme(context: Context, mode: ThemeMode): ColorScheme? {
    if (!DynamicColorAvailable) return null
    val scheme = if (mode == ThemeMode.LIGHT) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
    val surf = scheme.surfaceContainer.toHsl()
    val hue = if (surf.s < 0.04f) scheme.primary.toHsl().h else surf.h
    val sat = surf.s.coerceIn(0.10f, 0.22f)
    return scheme
        .withLadder(surfaceLadder(hue, sat, mode))
}
