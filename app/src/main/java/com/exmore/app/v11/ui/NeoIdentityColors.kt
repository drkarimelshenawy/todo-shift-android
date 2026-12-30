package com.exmore.app.v11.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.exmore.app.v11.*

internal fun neoContrastRatio(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x,y)+.05f)/(minOf(x,y)+.05f)
}

/** Colors are opaque tokens; glass is a controlled surface treatment, not a blur of text. */
internal fun neoIdentityColors(p: NeoAppearance, dark: Boolean): ColorScheme {
    val mono = p.interfaceTheme == NeoInterfaceTheme.MONO
    val amoled = p.brightness == NeoBrightness.AMOLED
    val bg = if (amoled) Color.Black else if (mono) {
        if (dark) Color(0xFF101010) else Color(0xFFF3F3F3)
    } else if (dark) Color(0xFF0B1428) else Color(0xFFEAF1FC)
    val surface = if (mono) {
        if (dark) Color(0xFF1D1D1D) else Color.White
    } else if (dark) Color(0xFF172640) else Color(0xFFF8FBFF)
    val ink = if (mono) {
        if (dark) Color(0xFFF5F5F5) else Color(0xFF171717)
    } else if (dark) Color(0xFFEAF2FF) else Color(0xFF10233F)
    val muted = if (mono) {
        if (dark) Color(0xFFC0C0C0) else Color(0xFF515151)
    } else if (dark) Color(0xFFB9CCE6) else Color(0xFF435A79)
    val fallbackAccent = if (mono) {
        if (dark) Color(0xFFF0F0F0) else Color(0xFF252525)
    } else if (dark) Color(0xFFA2C7FF) else Color(0xFF174EAD)
    val raw = if (p.accentHex.isBlank()) fallbackAccent else
        runCatching { Color(android.graphics.Color.parseColor(p.accentHex)) }.getOrDefault(fallbackAccent)
    val variant = if (mono) {
        if (dark) Color(0xFF292929) else Color(0xFFE9E9E9)
    } else if (dark) Color(0xFF223552) else Color(0xFFDFEAF9)
    val container = lerp(variant, raw, .04f + p.intensity*.06f)
    val secondaryContainer = lerp(variant, fallbackAccent, .045f)
    fun legible(color: Color): Color {
        var adjusted = color
        val target = if (dark) Color.White else Color.Black
        repeat(32) {
            if (listOf(bg,surface,variant,container,secondaryContainer).all { neoContrastRatio(adjusted,it) >= 4.5f }) return adjusted
            adjusted = lerp(adjusted,target,.12f)
        }
        return target
    }
    val accent = legible(raw)
    val secondary = legible(if (mono) muted else if (dark) Color(0xFFBCD4FF) else Color(0xFF315A93))
    val outline = if (mono) {
        if (dark) Color(0xFF929292) else Color(0xFF777777)
    } else if (dark) Color(0xFF819DBE) else Color(0xFF637D9D)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary=accent,onPrimary=neoInkOn(accent),primaryContainer=container,onPrimaryContainer=ink,
        secondary=secondary,onSecondary=neoInkOn(secondary),secondaryContainer=secondaryContainer,onSecondaryContainer=ink,
        tertiary=accent,onTertiary=neoInkOn(accent),tertiaryContainer=container,onTertiaryContainer=ink,
        background=bg,onBackground=ink,surface=surface,onSurface=ink,surfaceVariant=variant,onSurfaceVariant=muted,
        surfaceTint=accent,surfaceDim=bg,surfaceBright=variant, surfaceContainerLowest=bg,
        surfaceContainerLow=surface,surfaceContainer=lerp(surface,variant,.40f),
        surfaceContainerHigh=variant,surfaceContainerHighest=lerp(variant,ink,.045f),
        outline=outline,outlineVariant=if (mono) lerp(surface,outline,.45f) else lerp(surface,outline,.65f),
        inverseSurface=ink,inverseOnSurface=surface,inversePrimary=if (mono) { if (dark) Color(0xFF252525) else Color(0xFFF0F0F0) } else if (dark) Color(0xFF174EAD) else Color(0xFFA2C7FF),
        error=if(dark) Color(0xFFFFABB1) else Color(0xFFAA2039),
        onError=if(dark) Color(0xFF450015) else Color.White,
        errorContainer=if(dark) Color(0xFF451724) else Color(0xFFFFDCE2),
        onErrorContainer=if(dark) Color(0xFFFFDCE2) else Color(0xFF451724),
    )
}
