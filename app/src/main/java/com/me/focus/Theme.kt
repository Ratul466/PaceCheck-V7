package com.me.focus

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/** The only spacing values used in the app (8dp grid). */
object Space {
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
}

/** Colors with a fixed meaning (status and category) that Material's scheme has no slot for. */
@Immutable
data class PaceColors(
    val good: Color,
    val warn: Color,
    val bad: Color,
    val study: Color,
    val rest: Color,
    val idle: Color,
    val other: Color
)

private val LightPace = PaceColors(
    good = Color(0xFF1B7F4F),
    warn = Color(0xFF8F5F00),
    bad = Color(0xFFBA1A1A),
    study = Color(0xFF1E5FD0),
    rest = Color(0xFF1B7F4F),
    idle = Color(0xFF8F5F00),
    other = Color(0xFF7A48B0)
)

private val DarkPace = PaceColors(
    good = Color(0xFF6DD58C),
    warn = Color(0xFFF2B84B),
    bad = Color(0xFFFFB4AB),
    study = Color(0xFF8AB4FF),
    rest = Color(0xFF7BD5A5),
    idle = Color(0xFFF0C15A),
    other = Color(0xFFC8A6F2)
)

val LocalPaceColors = staticCompositionLocalOf { DarkPace }

// ------------------------------------------------------------------ palettes

/** The handful of colours a palette is built from; the full Material scheme is derived from them. */
@Immutable
data class Tones(
    val accent: Color,
    val onAccent: Color,
    val bg: Color,
    val lowest: Color,
    val low: Color,
    val mid: Color,
    val high: Color,
    val highest: Color,
    val text: Color,
    val textVariant: Color,
    val outline: Color,
    val outlineVariant: Color
)

class PaletteDef(val id: String, val name: String, val light: Tones, val dark: Tones)

/** neutral near-black surfaces for OLED screens; the accent colour is untouched */
fun Tones.toPureBlack(): Tones = copy(
    bg = Color.Black,
    lowest = Color.Black,
    low = Color(0xFF0B0B0C),
    mid = Color(0xFF141415),
    high = Color(0xFF1D1D1F),
    highest = Color(0xFF28282A)
)

object Palettes {
    val all: List<PaletteDef> = listOf(
        PaletteDef(
            "ocean", "Ocean",
            light = Tones(
                Color(0xFF005AC1), Color(0xFFFFFFFF), Color(0xFFF9F9FF), Color(0xFFFFFFFF), Color(0xFFF3F3FA),
                Color(0xFFEDEDF4), Color(0xFFE7E8EE), Color(0xFFE2E2E9), Color(0xFF1A1B20), Color(0xFF44474F),
                Color(0xFF74777F), Color(0xFFC4C6D0)
            ),
            dark = Tones(
                Color(0xFFA9C7FF), Color(0xFF002F65), Color(0xFF111318), Color(0xFF0C0E13), Color(0xFF191C20),
                Color(0xFF1D2024), Color(0xFF282A2F), Color(0xFF33353A), Color(0xFFE2E2E9), Color(0xFFC4C6D0),
                Color(0xFF8E9099), Color(0xFF44474F)
            )
        ),
        PaletteDef(
            "catppuccin", "Catppuccin",
            // Latte
            light = Tones(
                Color(0xFF8839EF), Color(0xFFFFFFFF), Color(0xFFEFF1F5), Color(0xFFFFFFFF), Color(0xFFE6E9EF),
                Color(0xFFDCE0E8), Color(0xFFCCD0DA), Color(0xFFBCC0CC), Color(0xFF4C4F69), Color(0xFF6C6F85),
                Color(0xFF9CA0B0), Color(0xFFCCD0DA)
            ),
            // Mocha
            dark = Tones(
                Color(0xFFCBA6F7), Color(0xFF11111B), Color(0xFF1E1E2E), Color(0xFF181825), Color(0xFF272839),
                Color(0xFF313244), Color(0xFF45475A), Color(0xFF585B70), Color(0xFFCDD6F4), Color(0xFFA6ADC8),
                Color(0xFF6C7086), Color(0xFF45475A)
            )
        ),
        PaletteDef(
            "apple", "Green Apple",
            light = Tones(
                Color(0xFF2E7D32), Color(0xFFFFFFFF), Color(0xFFF6FBF2), Color(0xFFFFFFFF), Color(0xFFEFF6EA),
                Color(0xFFE8F0E3), Color(0xFFE0EADB), Color(0xFFD8E3D3), Color(0xFF171D16), Color(0xFF424D3F),
                Color(0xFF72806E), Color(0xFFC2CFBD)
            ),
            dark = Tones(
                Color(0xFF8EDB6B), Color(0xFF0B2A00), Color(0xFF101712), Color(0xFF0B110D), Color(0xFF161F18),
                Color(0xFF1B261D), Color(0xFF243126), Color(0xFF2E3D30), Color(0xFFE1EBDD), Color(0xFFB7C6B2),
                Color(0xFF7F9079), Color(0xFF3A4A3B)
            )
        ),
        PaletteDef(
            "lavender", "Lavender",
            light = Tones(
                Color(0xFF6B55C9), Color(0xFFFFFFFF), Color(0xFFFBF9FF), Color(0xFFFFFFFF), Color(0xFFF5F2FC),
                Color(0xFFEFEBF8), Color(0xFFE8E4F3), Color(0xFFE1DCEE), Color(0xFF1C1A24), Color(0xFF49455A),
                Color(0xFF7A7690), Color(0xFFCCC7DD)
            ),
            dark = Tones(
                Color(0xFFB8A9F5), Color(0xFF2A1B6E), Color(0xFF141220), Color(0xFF0F0D19), Color(0xFF1B1829),
                Color(0xFF211E30), Color(0xFF2B2840), Color(0xFF36334C), Color(0xFFE7E3F5), Color(0xFFC8C2DC),
                Color(0xFF928DA8), Color(0xFF484460)
            )
        ),
        PaletteDef(
            "rose", "Rose",
            light = Tones(
                Color(0xFFB83A5E), Color(0xFFFFFFFF), Color(0xFFFFF8F9), Color(0xFFFFFFFF), Color(0xFFFBEFF1),
                Color(0xFFF6E7EA), Color(0xFFF0DFE3), Color(0xFFEAD7DC), Color(0xFF22191C), Color(0xFF534347),
                Color(0xFF85737A), Color(0xFFD8C2C8)
            ),
            dark = Tones(
                Color(0xFFF5A3B8), Color(0xFF4A0A22), Color(0xFF1A1114), Color(0xFF130C0F), Color(0xFF21171B),
                Color(0xFF281D21), Color(0xFF33262B), Color(0xFF3E3036), Color(0xFFF2E3E7), Color(0xFFD4BFC5),
                Color(0xFF9C868D), Color(0xFF524147)
            )
        ),
        PaletteDef(
            "amber", "Amber",
            light = Tones(
                Color(0xFF8F5F00), Color(0xFFFFFFFF), Color(0xFFFFFBF2), Color(0xFFFFFFFF), Color(0xFFFAF4E6),
                Color(0xFFF4EDDD), Color(0xFFEEE5D2), Color(0xFFE7DDC8), Color(0xFF1F1B10), Color(0xFF4D4635),
                Color(0xFF7F7663), Color(0xFFD0C7AF)
            ),
            dark = Tones(
                Color(0xFFF2C25B), Color(0xFF3D2A00), Color(0xFF17130C), Color(0xFF100D08), Color(0xFF1F1A11),
                Color(0xFF262016), Color(0xFF31291B), Color(0xFF3C3322), Color(0xFFEFE6D2), Color(0xFFD1C6AB),
                Color(0xFF99907B), Color(0xFF4E4633)
            )
        )
    )

    fun byId(id: String): PaletteDef = all.firstOrNull { it.id == id } ?: all[0]
}

fun schemeOf(t: Tones, dark: Boolean): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = t.accent,
            onPrimary = t.onAccent,
            primaryContainer = lerp(t.bg, t.accent, 0.30f),
            onPrimaryContainer = t.text,
            secondary = lerp(t.accent, t.text, 0.30f),
            onSecondary = t.onAccent,
            secondaryContainer = t.highest,
            onSecondaryContainer = t.text,
            tertiary = lerp(t.accent, t.text, 0.55f),
            onTertiary = t.onAccent,
            background = t.bg,
            onBackground = t.text,
            surface = t.bg,
            onSurface = t.text,
            surfaceVariant = t.highest,
            onSurfaceVariant = t.textVariant,
            outline = t.outline,
            outlineVariant = t.outlineVariant,
            surfaceContainerLowest = t.lowest,
            surfaceContainerLow = t.low,
            surfaceContainer = t.mid,
            surfaceContainerHigh = t.high,
            surfaceContainerHighest = t.highest,
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        lightColorScheme(
            primary = t.accent,
            onPrimary = t.onAccent,
            primaryContainer = lerp(t.bg, t.accent, 0.18f),
            onPrimaryContainer = t.text,
            secondary = lerp(t.accent, t.text, 0.30f),
            onSecondary = t.onAccent,
            secondaryContainer = t.highest,
            onSecondaryContainer = t.text,
            tertiary = lerp(t.accent, t.text, 0.55f),
            onTertiary = t.onAccent,
            background = t.bg,
            onBackground = t.text,
            surface = t.bg,
            onSurface = t.text,
            surfaceVariant = t.highest,
            onSurfaceVariant = t.textVariant,
            outline = t.outline,
            outlineVariant = t.outlineVariant,
            surfaceContainerLowest = t.lowest,
            surfaceContainerLow = t.low,
            surfaceContainer = t.mid,
            surfaceContainerHigh = t.high,
            surfaceContainerHighest = t.highest,
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }

/** the tones a palette uses in the current mode, with pure black applied when asked for (dark only) */
fun tonesFor(def: PaletteDef, dark: Boolean, pureBlack: Boolean): Tones =
    if (dark) (if (pureBlack) def.dark.toPureBlack() else def.dark) else def.light

@Composable
fun resolveDark(a: Appearance): Boolean = when (a.mode) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

/** colours glide to their new values instead of jumping when the palette or mode changes */
@Composable
private fun ColorScheme.animated(): ColorScheme {
    val spec = tween<Color>(durationMillis = 350)

    @Composable
    fun a(c: Color): Color = animateColorAsState(c, spec, label = "scheme").value

    return copy(
        primary = a(primary),
        onPrimary = a(onPrimary),
        primaryContainer = a(primaryContainer),
        onPrimaryContainer = a(onPrimaryContainer),
        secondary = a(secondary),
        secondaryContainer = a(secondaryContainer),
        onSecondaryContainer = a(onSecondaryContainer),
        background = a(background),
        onBackground = a(onBackground),
        surface = a(surface),
        onSurface = a(onSurface),
        surfaceVariant = a(surfaceVariant),
        onSurfaceVariant = a(onSurfaceVariant),
        outline = a(outline),
        outlineVariant = a(outlineVariant),
        surfaceContainerLowest = a(surfaceContainerLowest),
        surfaceContainerLow = a(surfaceContainerLow),
        surfaceContainer = a(surfaceContainer),
        surfaceContainerHigh = a(surfaceContainerHigh),
        surfaceContainerHighest = a(surfaceContainerHighest),
        error = a(error),
        errorContainer = a(errorContainer),
        onErrorContainer = a(onErrorContainer)
    )
}

@Composable
fun PaceTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = resolveDark(appearance)
    val tones = tonesFor(Palettes.byId(appearance.palette), dark, appearance.pureBlack)
    CompositionLocalProvider(LocalPaceColors provides (if (dark) DarkPace else LightPace)) {
        MaterialTheme(
            colorScheme = schemeOf(tones, dark).animated(),
            content = content
        )
    }
}

/** a colour per factor, by its place in the factor list, so renamed and added factors keep a stable colour */
@Composable
fun categoryColor(category: String): Color {
    val c = LocalPaceColors.current
    val palette = listOf(c.study, c.rest, c.idle, c.other, c.good, c.warn)
    val i = FACTORS.indexOf(category)
    return if (i < 0) c.other else palette[i % palette.size]
}

@Composable
fun toneColor(tone: Tone): Color {
    val c = LocalPaceColors.current
    return when (tone) {
        Tone.GOOD -> c.good
        Tone.WARN -> c.warn
        Tone.BAD -> c.bad
        Tone.NEUTRAL -> MaterialTheme.colorScheme.primary
    }
}

/** colour for a percentage: green at or above goal, amber from 50%, red below */
@Composable
fun pctColor(pct: Int?, goal: Int): Color {
    val c = LocalPaceColors.current
    return when {
        pct == null -> MaterialTheme.colorScheme.outlineVariant
        pct >= goal -> c.good
        pct >= 50 -> c.warn
        else -> c.bad
    }
}
