package com.exmore.app.v11.ui

import androidx.compose.runtime.mutableStateOf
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
@Config(sdk=[28])
@LooperMode(LooperMode.Mode.PAUSED)
class NeoIdentityThemeUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun themePickerPreviewApplyAndSwitchBack() {
        val initial=NeoAppearance(language=NeoLanguage.ENGLISH,uiDirection=NeoDirection.LTR)
        val state=mutableStateOf(initial)
        val store=NeoAppearanceStore(RuntimeEnvironment.getApplication())
        store.save(initial)
        ui.setContent {
            NeoEnvironment(state.value,true,{ store.save(it);state.value=it }) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT,V11Experience.PREMIUM) {
                    NeoAppearanceStudio({})
                }
            }
        }
        ui.onNodeWithText("Hide preview").performClick()
        fun choose(title:String,option:String) {
            ui.onNodeWithTag("studio-choice-$title").performScrollTo().performClick()
            ui.onNodeWithTag("studio-option-$title-$option").performScrollTo().performClick()
        }
        choose("Interface theme","Mono")
        choose("Lighting","Light")
        assertEquals(initial,store.load())
        ui.onNodeWithText("Apply").performClick()
        assertEquals(NeoInterfaceTheme.MONO,store.load().interfaceTheme)
        choose("Interface theme","Midnight Glass")
        choose("Lighting","Dark")
        ui.onNodeWithText("Apply").performClick()
        assertEquals(NeoBrightness.DARK,store.load().brightness)
        choose("Interface theme","Mono")
        ui.onNodeWithText("Apply").performClick()
        assertEquals(NeoBrightness.LIGHT,store.load().brightness)
        assertEquals(NeoInterfaceTheme.MONO,store.load().interfaceTheme)
    }

    @Test fun previewUsesBothIdentitiesAndDirections() {
        val state=mutableStateOf(neoThemeDefaults(NeoInterfaceTheme.MONO).copy(language=NeoLanguage.ENGLISH,uiDirection=NeoDirection.LTR))
        ui.setContent {
            NeoEnvironment(state.value,true,{}) {
                Neo4ThemePreview(state.value,1f)
            }
        }
        ui.onNodeWithText("Live preview").assertExists()
        ui.onNodeWithText("ExMore",substring=true).assertExists()
        ui.runOnIdle { state.value=neoThemeDefaults(NeoInterfaceTheme.MIDNIGHT_GLASS).copy(
            brightness=NeoBrightness.DARK,language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,gridDirection=NeoDirection.RTL) }
        ui.onNodeWithText("معاينة حية").assertExists()
        ui.onNodeWithTag("studio-choice-المكوّن").performClick()
        ui.onNodeWithTag("studio-option-المكوّن-التقويم").performClick()
        ui.onNodeWithText("معاينة حية").assertExists()
    }
}
