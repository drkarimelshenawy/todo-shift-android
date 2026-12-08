package com.exmore.app.v11.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.exmore.app.v11.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class AppearanceStudioOptionsTest {
    @get:Rule val ui = createComposeRule()

    private fun open(section: NeoStudioSection, language: NeoLanguage = NeoLanguage.ENGLISH): NeoAppearanceStore {
        val context = RuntimeEnvironment.getApplication()
        val store = NeoAppearanceStore(context)
        val initial = NeoAppearance(language = language, reduceMotion = true)
        store.save(initial)
        val state = mutableStateOf(initial)
        ui.setContent {
            NeoEnvironment(state.value, true, { next -> store.save(next); state.value = next }) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    NeoAppearanceStudio({}, initialSection = section)
                }
            }
        }
        if (language == NeoLanguage.ARABIC) ui.onNodeWithText("إخفاء المعاينة").performClick() else click("Hide preview")
        return store
    }

    private fun click(text: String) {
        val target = ui.onNodeWithText(text)
        if (text !in setOf("Apply", "Discard", "Hide preview")) target.performScrollTo()
        target.performClick()
    }

    private fun choose(control: String, option: String) {
        ui.onNodeWithTag("studio-choice-$control").performScrollTo().performClick()
        ui.onNodeWithTag("studio-option-$control-$option").performScrollTo().performClick()
    }

    private fun slider(control: String, value: Float) {
        ui.onNodeWithTag("studio-slider-$control").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
    }

    @Test fun lightingModesAndLightColorsAreOneSectionAndPersistIndependently() {
        val store = open(NeoStudioSection.THEMES)
        val initial = store.load()
        ui.onNodeWithText("Lighting & Colors").assertExists()
        ui.onNodeWithText("Colors").assertDoesNotExist()
        ui.onNodeWithText("Light colors").assertDoesNotExist()
        choose("Lighting", "Light")
        choose("Light colors", "Minimal Light")
        choose("Light colors", "NeoLuxury")
        choose("Light colors", "Eye Comfort")
        choose("Lighting", "Dark Blue")
        ui.onNodeWithText("Light colors").assertDoesNotExist()
        choose("Lighting", "AMOLED Black")
        ui.onNodeWithText("Light colors").assertDoesNotExist()
        assertEquals(initial, store.load())
        click("Apply")
        assertEquals(NeoBrightness.AMOLED, store.load().brightness)
        assertEquals(NeoPalette.NILE_JADE, store.load().palette)
        choose("Lighting", "Light")
        ui.onNodeWithText("Eye Comfort").assertExists()
        click("Discard")
        assertEquals(NeoBrightness.AMOLED, store.load().brightness)
        click("Reset this section")
        click("Apply")
        assertEquals(NeoBrightness.SYSTEM, store.load().brightness)
        assertEquals(NeoLanguage.ENGLISH, store.load().language)
    }

    @Test fun legacyColorSectionOpensCombinedArabicAndEnglishLabels() {
        open(NeoStudioSection.COLORS, NeoLanguage.ARABIC)
        ui.onNodeWithText("الإضاءة والألوان", substring = true).assertExists()
        ui.onNodeWithText("Lighting & Colors", substring = true).assertExists()
        ui.onNodeWithText("Auto", substring = true).performScrollTo().performClick()
        ui.onNodeWithText("Dark Blue", substring = true).assertExists()
        ui.onNodeWithText("أسود أموليد", substring = true).assertExists()
        ui.onNodeWithText("فاتح", substring = true).performClick()
        ui.onNodeWithText("Light colors", substring = true).assertExists()
    }

    @Test fun darkAndAmoledIgnoreTheLightVariantWithoutDestroyingIt() {
        val jade = NeoAppearance(palette = NeoPalette.NILE_JADE, accentHex = "#123456")
        val luxury = NeoAppearance(palette = NeoPalette.CHAMPAGNE_GOLD)
        for (mode in listOf(NeoBrightness.DARK, NeoBrightness.AMOLED, NeoBrightness.SYSTEM)) {
            val a = neoColorScheme(jade.copy(brightness = mode), systemDark = true)
            val b = neoColorScheme(luxury.copy(brightness = mode), systemDark = true)
            assertEquals(b.background, a.background)
            assertEquals(b.primary, a.primary)
        }
        assertNotEquals(
            neoColorScheme(jade.copy(brightness = NeoBrightness.LIGHT), false).background,
            neoColorScheme(luxury.copy(brightness = NeoBrightness.LIGHT), false).background,
        )
    }

    @Test fun backgroundAndAllSlidersSaveWithoutAffectingBranding() {
        val store = open(NeoStudioSection.BACKGROUND)
        choose("Background", "Gradient")
        choose("Background", "Image")
        choose("Illustration theme", "Forest Mist")
        ui.onNodeWithText("Choose personal photo").assertExists()
        slider("Horizontal crop", .7f)
        slider("Vertical crop", .3f)
        slider("Reading overlay", .34f)
        slider("Card opacity", .82f)
        slider("Glass strength", .36f)
        click("Apply")
        val a = store.load()
        assertEquals(NeoBackground.IMAGE, a.background)
        assertEquals(NeoImageTheme.FOREST_MIST, a.imageTheme)
        assertEquals(.7f, a.imagePositionX, .01f)
        assertEquals(.3f, a.imagePositionY, .01f)
        assertEquals(.34f, a.imageDim, .01f)
        assertEquals(.82f, a.cardOpacity, .01f)
        assertEquals(.36f, a.glassStrength, .01f)
        assertTrue(a.showBrand)
    }

    @Test fun typographyGeometryAndAppearanceSwitchesSave() {
        val store = open(NeoStudioSection.TYPE)
        choose("Layout preset", "Rich")
        choose("Typeface", "Geometric Condensed")
        slider("Text size", 1.2f)
        choose("Density", "Compact")
        choose("Surfaces", "Outlined")
        slider("Corner radius", 22f)
        choose("Icons", "Outlined")
        for (label in listOf("Optional visual effects", "Translucent surfaces", "Soft shadows", "Descriptions", "Header branding")) click(label)
        click("Apply")
        val a = store.load()
        assertEquals(NeoLayoutPreset.RICH, a.layoutPreset)
        assertEquals(NeoTypeface.GEOMETRIC, a.typeface)
        assertEquals(1.2f, a.fontScale, .01f)
        assertEquals(NeoDensity.COMPACT, a.density)
        assertEquals(NeoCardStyle.OUTLINED, a.cardStyle)
        assertEquals(22, a.cornerRadius)
        assertEquals(NeoIconStyle.OUTLINED, a.iconStyle)
        assertTrue(a.showEffects && a.glass && a.glow)
        assertFalse(a.showDescriptions || a.showBrand)
    }

    @Test fun motionControlsChangeEffectiveAnimation() {
        val store = open(NeoStudioSection.MOTION)
        choose("Transition", "Slide")
        choose("Speed", "Slow")
        choose("Motion level", "Expressive")
        click("Reduce Motion")
        click("Apply")
        val a = store.load()
        assertEquals(NeoTransition.SLIDE, a.transition)
        assertEquals(NeoSpeed.SLOW, a.transitionSpeed)
        assertEquals(2, a.motion)
        assertTrue(a.optionalTransitions)
        assertFalse(a.reduceMotion)
        assertTrue(a.motionMillis > 0)
        click("Enable transitions")
        click("Apply")
        assertEquals(0, store.load().motionMillis)
    }

    @Test fun startupSectionCanBeSelectedImmediatelyAndEachChoicePersists() {
        val store = NeoLaunchPreferences(RuntimeEnvironment.getApplication())
        ui.setContent {
            NeoEnvironment(NeoAppearance(language = NeoLanguage.ENGLISH), true, {}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    NeoLandingPreferencesUi()
                }
            }
        }
        for ((name, id) in listOf("Calendar" to 0, "Tasks" to 4, "Notes" to 2, "Cash Book" to 1, "Settings" to 3)) {
            val row = ui.onNodeWithText(name)
            row.assertExists().performClick()
            row.assertIsSelected()
            assertEquals(id, store.landingTab)
        }
    }
}
