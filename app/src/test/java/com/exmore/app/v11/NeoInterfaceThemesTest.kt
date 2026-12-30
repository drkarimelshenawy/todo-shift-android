package com.exmore.app.v11

import androidx.compose.ui.graphics.Color
import com.exmore.app.v11.ui.neoColorScheme
import com.exmore.app.v11.ui.neoContrastRatio
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class NeoInterfaceThemesTest {
    @Test fun legacyPayloadAndPaletteRemainUnchanged() {
        val legacy=NeoAppearance(brightness=NeoBrightness.LIGHT,palette=NeoPalette.NILE_JADE,
            accentHex="#125544",cornerRadius=22)
        val old=Neo4AppearanceCodec.encode(legacy).apply { remove("interfaceTheme");remove("themeVisuals") }
        assertEquals(legacy,Neo4AppearanceCodec.decode(old))
        val unknown=JSONObject(old.toString()).put("interfaceTheme","FUTURE_UNKNOWN")
        assertEquals(legacy,Neo4AppearanceCodec.decode(unknown))
        val mono=legacy.withInterfaceTheme(NeoInterfaceTheme.MONO)
        val before=neoColorScheme(legacy,false)
        val after=neoColorScheme(mono.withInterfaceTheme(NeoInterfaceTheme.LEGACY),false)
        assertEquals(before.background,after.background)
        assertEquals(before.primary,after.primary)
        assertEquals(before.surface,after.surface)
    }
    @Test fun switchAndReloadRetainIndependentVisualsAndSharedNavigation() {
        val legacy=NeoAppearance(brightness=NeoBrightness.DARK,palette=NeoPalette.NILE_JADE,cornerRadius=22,
            language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,transition=NeoTransition.FLIP,
            optionalTransitions=true,shiftPaints=mapOf(ShiftKind.MORNING to NeoShiftPaint(first="#123456")))
        val mono=legacy.withInterfaceTheme(NeoInterfaceTheme.MONO).copy(brightness=NeoBrightness.LIGHT,
            accentHex="#505050",cornerRadius=12,customImageFile="neo4-theme-mono.jpg")
        val glass=mono.withInterfaceTheme(NeoInterfaceTheme.MIDNIGHT_GLASS).copy(brightness=NeoBrightness.AMOLED,
            accentHex="#70A5FC",cardOpacity=.85f,customImageFile="neo4-theme-glass.jpg")
        val store=NeoAppearanceStore(RuntimeEnvironment.getApplication())
        store.save(glass)
        val restored=store.load()
        assertEquals(glass,restored)
        assertEquals(setOf("neo4-theme-mono.jpg","neo4-theme-glass.jpg"),restored.themeImageFiles().toSet())
        val m=restored.withInterfaceTheme(NeoInterfaceTheme.MONO)
        assertEquals(NeoThemeVisuals.from(mono),NeoThemeVisuals.from(m))
        val l=m.withInterfaceTheme(NeoInterfaceTheme.LEGACY)
        assertEquals(NeoThemeVisuals.from(legacy),NeoThemeVisuals.from(l))
        val g=l.withInterfaceTheme(NeoInterfaceTheme.MIDNIGHT_GLASS)
        assertEquals(NeoThemeVisuals.from(glass),NeoThemeVisuals.from(g))
        assertEquals(legacy.shiftPaints,g.shiftPaints)
        assertEquals(legacy.transition,g.transition)
        assertEquals(legacy.motionMillis,g.motionMillis)
        assertEquals(legacy.uiDirection,g.uiDirection)
        assertEquals(NeoLanguage.ARABIC,g.language)
    }
    @Test fun bothIdentitiesHaveReadableRolesInEveryLightingModeAndWithCustomAccents() {
        for (theme in listOf(NeoInterfaceTheme.MONO,NeoInterfaceTheme.MIDNIGHT_GLASS))
            for (mode in NeoBrightness.entries)
                for (systemDark in listOf(false,true))
                    for (custom in listOf("","#FFFFFF","#000000","#E41970","#0055FF")) {
                        val c=neoColorScheme(neoThemeDefaults(theme).copy(brightness=mode,accentHex=custom),systemDark)
                        val pairs=listOf(c.onPrimary to c.primary,c.onSecondary to c.secondary,
                            c.onPrimaryContainer to c.primaryContainer,c.onSecondaryContainer to c.secondaryContainer,
                            c.onBackground to c.background,c.onSurface to c.surface,c.onSurfaceVariant to c.surfaceVariant,
                            c.primary to c.primaryContainer,c.secondary to c.surface,c.onError to c.error,
                            c.onErrorContainer to c.errorContainer,c.inverseOnSurface to c.inverseSurface,
                            c.onSurface to c.surfaceContainerHighest)
                        pairs.forEach { (fg,bg)->assertTrue("$theme/$mode/$custom: $fg on $bg",neoContrastRatio(fg,bg)>=4.5f) }
                        if(mode==NeoBrightness.AMOLED) assertEquals(Color.Black,c.background)
                    }
    }
    @Test fun defaultIdentitiesAreDistinctAndMonoIsNeutralWithoutAUserAccent() {
        for(mode in listOf(NeoBrightness.LIGHT,NeoBrightness.DARK)) {
            val mono=neoColorScheme(neoThemeDefaults(NeoInterfaceTheme.MONO).copy(brightness=mode),false)
            val glass=neoColorScheme(neoThemeDefaults(NeoInterfaceTheme.MIDNIGHT_GLASS).copy(brightness=mode),false)
            val old=neoColorScheme(NeoAppearance(brightness=mode),false)
            assertNotEquals(mono.background,glass.background)
            assertNotEquals(glass.primary,old.primary)
            listOf(mono.primary,mono.background,mono.surface,mono.secondary).forEach {
                assertEquals(it.red,it.green,.01f);assertEquals(it.green,it.blue,.01f)
            }
        }
    }
}
