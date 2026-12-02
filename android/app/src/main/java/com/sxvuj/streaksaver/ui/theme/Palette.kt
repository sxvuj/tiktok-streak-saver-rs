package com.sxvuj.streaksaver.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The nine "Basic colors" of the Colors screen. [Blue] is the built-in Fitbit palette from Theme.kt;
 * the others are generated from their [hue] by [accentScheme].
 *
 * [swatch] is the color shown on the picker. [chromaScale] tones the palette down (Grey is nearly
 * neutral).
 */
enum class Accent(
    val key: String,
    val label: String,
    val swatch: Color,
    val hue: Double,
    val chromaScale: Double = 1.0,
) {
    Blue("blue", "Blue", Color(0xFF2B63DB), 262.8),
    Cyan("cyan", "Cyan", Color(0xFF00A7C4), 216.0),
    Green("green", "Green", Color(0xFF2E9E4F), 149.0),
    Yellow("yellow", "Yellow", Color(0xFFE5B400), 89.0),
    Orange("orange", "Orange", Color(0xFFF57C00), 53.5),
    Red("red", "Red", Color(0xFFD93025), 29.0),
    Pink("pink", "Pink", Color(0xFFE0408A), 357.0),
    Purple("purple", "Purple", Color(0xFF7E57C2), 298.0),
    Grey("grey", "Grey", Color(0xFF78909C), 250.0, chromaScale = 0.07);

    companion object {
        fun fromKey(key: String?): Accent = entries.firstOrNull { it.key == key } ?: Blue
    }
}

// --- Tonal palettes in OKLCH ---------------------------------------------------------------------
//
// Material 3 builds its schemes from tonal palettes in HCT. There is no HCT library in this app, so
// the palettes are cut in OKLCH instead: for a neutral color, OKLab lightness is (tone + 16) / 116,
// which makes "tone" line up with Material's tone numbers. Chroma that does not fit in sRGB is
// reduced until it does. The result matches Material's baseline closely (blue tone 40 comes out as
// #335AAA, neutral tone 90 as #DEE3EB).

private fun toneToLightness(tone: Double): Double {
    val y = if (tone > 8.0) ((tone + 16.0) / 116.0).pow(3.0) else tone / 903.2963
    return y.pow(1.0 / 3.0)
}

/** OKLab to linear sRGB. */
private fun linearRgb(lightness: Double, a: Double, b: Double): DoubleArray {
    val l = lightness + 0.3963377774 * a + 0.2158037573 * b
    val m = lightness - 0.1055613458 * a - 0.0638541728 * b
    val s = lightness - 0.0894841775 * a - 1.2914855480 * b
    val lc = l * l * l
    val mc = m * m * m
    val sc = s * s * s
    return doubleArrayOf(
        4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc,
        -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc,
        -0.0041960863 * lc - 0.7034186147 * mc + 1.7076147010 * sc,
    )
}

private fun inGamut(rgb: DoubleArray): Boolean = rgb.all { it >= -1e-4 && it <= 1.0 + 1e-4 }

private fun encodeSrgb(linear: Double): Float {
    val c = linear.coerceIn(0.0, 1.0)
    val v = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
    return v.toFloat()
}

private fun tonalColor(hue: Double, chroma: Double, tone: Double): Color {
    val lightness = toneToLightness(tone)
    val radians = hue * PI / 180.0
    val wanted = if (tone >= 99.5) 0.0 else chroma
    fun at(c: Double) = linearRgb(lightness, c * cos(radians), c * sin(radians))

    var used = wanted
    if (!inGamut(at(wanted))) {
        var low = 0.0
        var high = wanted
        repeat(30) {
            val mid = (low + high) / 2.0
            if (inGamut(at(mid))) low = mid else high = mid
        }
        used = low
    }
    val rgb = at(used)
    return Color(encodeSrgb(rgb[0]), encodeSrgb(rgb[1]), encodeSrgb(rgb[2]))
}

/** A Material 3 color scheme (tonal spot style) for [accent], following the role to tone table of the spec. */
fun accentScheme(accent: Accent, dark: Boolean): ColorScheme {
    val hue = accent.hue
    val scale = accent.chromaScale
    fun primary(tone: Double) = tonalColor(hue, 0.135 * scale, tone)
    fun secondary(tone: Double) = tonalColor(hue, 0.055 * scale, tone)
    fun tertiary(tone: Double) = tonalColor((hue + 60.0) % 360.0, 0.085 * scale, tone)
    fun neutral(tone: Double) = tonalColor(hue, 0.012, tone)
    fun neutralVariant(tone: Double) = tonalColor(hue, 0.020, tone)

    return if (dark) {
        darkColorScheme(
            primary = primary(80.0),
            onPrimary = primary(20.0),
            primaryContainer = primary(30.0),
            onPrimaryContainer = primary(90.0),
            inversePrimary = primary(40.0),
            secondary = secondary(80.0),
            onSecondary = secondary(20.0),
            secondaryContainer = secondary(30.0),
            onSecondaryContainer = secondary(90.0),
            tertiary = tertiary(80.0),
            onTertiary = tertiary(20.0),
            tertiaryContainer = tertiary(30.0),
            onTertiaryContainer = tertiary(90.0),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            background = neutral(6.0),
            onBackground = neutral(90.0),
            surface = neutral(6.0),
            onSurface = neutral(90.0),
            surfaceVariant = neutralVariant(30.0),
            onSurfaceVariant = neutralVariant(80.0),
            surfaceTint = primary(80.0),
            inverseSurface = neutral(90.0),
            inverseOnSurface = neutral(20.0),
            outline = neutralVariant(60.0),
            outlineVariant = neutralVariant(30.0),
            surfaceBright = neutral(24.0),
            surfaceDim = neutral(6.0),
            surfaceContainerLowest = neutral(4.0),
            surfaceContainerLow = neutral(10.0),
            surfaceContainer = neutral(12.0),
            surfaceContainerHigh = neutral(17.0),
            surfaceContainerHighest = neutral(22.0),
        )
    } else {
        lightColorScheme(
            primary = primary(40.0),
            onPrimary = primary(100.0),
            primaryContainer = primary(90.0),
            onPrimaryContainer = primary(10.0),
            inversePrimary = primary(80.0),
            secondary = secondary(40.0),
            onSecondary = secondary(100.0),
            secondaryContainer = secondary(90.0),
            onSecondaryContainer = secondary(10.0),
            tertiary = tertiary(40.0),
            onTertiary = tertiary(100.0),
            tertiaryContainer = tertiary(90.0),
            onTertiaryContainer = tertiary(10.0),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            background = neutral(98.0),
            onBackground = neutral(10.0),
            surface = neutral(98.0),
            onSurface = neutral(10.0),
            surfaceVariant = neutralVariant(90.0),
            onSurfaceVariant = neutralVariant(30.0),
            surfaceTint = primary(40.0),
            inverseSurface = neutral(20.0),
            inverseOnSurface = neutral(95.0),
            outline = neutralVariant(50.0),
            outlineVariant = neutralVariant(80.0),
            surfaceBright = neutral(98.0),
            surfaceDim = neutral(87.0),
            surfaceContainerLowest = neutral(100.0),
            surfaceContainerLow = neutral(96.0),
            surfaceContainer = neutral(94.0),
            surfaceContainerHigh = neutral(92.0),
            surfaceContainerHighest = neutral(90.0),
        )
    }
}
