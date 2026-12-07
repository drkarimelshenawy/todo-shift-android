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

    private fun open(section: NeoStudioSection): NeoAppearanceStore {
        val context = RuntimeEnvironment.getApplication()
        val store = NeoAppearanceStore(context)
        val initial = NeoAppearance(language = NeoLanguage.ENGLISH, reduceMotion = true)
        store.save(initial)
        val state = mutableStateOf(initial)
        ui.setContent {
            NeoEnvironment(state.value, true, { next -> store.save(next); state.value = next }) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    NeoAppearanceStudio({}, initialSection = section)
                }
            }
        }
        click("Hide preview")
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

    @Test fun identityBrightnessApplyDiscardAndSectionReset() {
        val store = open(NeoStudioSection.THEMES)
        val initial = store.load()
        for (name in listOf("Eye Comfort", "Minimal Light", "AMOLED", "Neo Luxury", "Dark Blue")) {
            choose("Identity", name)
        }
        assertEquals(initial, store.load())
        click("Apply")
        assertEquals(NeoBrightness.DARK, store.load().brightness)
        choose("Brightness", "Light")
        click("Discard")
        assertEquals(NeoBrightness.DARK, store.load().brightness)
        click("Reset this section")
        click("Apply")
        assertEquals(NeoBrightness.SYSTEM, store.load().brightness)
        assertEquals(NeoLanguage.ENGLISH, store.load().language)
    }

    @Test fun colorProfileCustomHexAndIntensityPersistAndInvalidHexCannotApply() {
        val store = open(NeoStudioSection.COLORS)
        choose("Color profile", "Ocean Depth")
        ui.onNodeWithText("Custom accent #RRGGBB").performScrollTo().performTextReplacement("#123")
        ui.onNodeWithText("Apply").assertIsNotEnabled()
        ui.onNodeWithText("Custom accent #RRGGBB").performTextReplacement("#123456")
        slider("Color intensity", .45f)
        click("Apply")
        assertEquals(NeoPalette.OCEAN_DEPTH, store.load().palette)
        assertEquals("#123456", store.load().accentHex)
        assertEquals(.45f, store.load().intensity, .01f)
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
