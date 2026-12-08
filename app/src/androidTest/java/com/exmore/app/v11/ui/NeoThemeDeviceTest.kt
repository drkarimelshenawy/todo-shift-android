package com.exmore.app.v11.ui

import android.os.ParcelFileDescriptor
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.exmore.app.v11.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NeoThemeDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun applyLightThemeAndVisitEnglishTabs() = review(false, NeoBrightness.LIGHT)
    @Test fun applyDarkThemeAndVisitArabicTabs() = review(true, NeoBrightness.DARK)

    @Test fun previewKeepsSystemBarsOnTheAppliedTheme() {
        val light = NeoAppearance(palette = NeoPalette.NILE_JADE, brightness = NeoBrightness.LIGHT)
        val dark = light.copy(brightness = NeoBrightness.DARK)
        val applied = mutableStateOf(light)
        rule.setContent {
            NeoEnvironment(applied.value, true, {}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT, V11Experience.PREMIUM) {
                    Neo4ThemePreview(if (applied.value == light) dark else light, 1f)
                }
            }
        }
        rule.runOnIdle {
            val window = rule.activity.window
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertTrue(bars.isAppearanceLightStatusBars)
            assertTrue(bars.isAppearanceLightNavigationBars)
            applied.value = dark
        }
        rule.runOnIdle {
            val window = rule.activity.window
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertFalse(bars.isAppearanceLightStatusBars)
            assertFalse(bars.isAppearanceLightNavigationBars)
        }
    }

    private fun review(arabic: Boolean, brightness: NeoBrightness) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = NeoAppearanceStore(context)
        val previous = store.load()
        val initial = previous.copy(
            palette = NeoPalette.CHAMPAGNE_GOLD, accentHex = "", brightness = brightness,
            language = if (arabic) NeoLanguage.ARABIC else NeoLanguage.ENGLISH,
            uiDirection = if (arabic) NeoDirection.RTL else NeoDirection.LTR,
            reduceMotion = true
        )
        val name = if (arabic) "راحة العين" else "Eye Comfort"
        val settings = if (arabic) "الإعدادات" else "Settings"
        val language = if (arabic) "ar" else "en"
        fun tab(title: String) = rule.onNode(hasText(title) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        try {
            store.save(initial)
            rule.setContent { V11Home() }
            rule.waitUntil(30_000) { rule.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
            tab(settings).performClick()
            rule.onNodeWithText(if (arabic) "المظهر والتصميم" else "Appearance & Design").performScrollTo().performClick()
            rule.onNodeWithText(if (arabic) "إخفاء المعاينة" else "Hide preview").performScrollTo().performClick()
            val selector = when (brightness) {
                NeoBrightness.DARK -> "Dark Blue"
                NeoBrightness.AMOLED -> "AMOLED Black"
                NeoBrightness.SYSTEM -> "Auto"
                NeoBrightness.LIGHT -> "Light"
            }
            fun brightnessButton(label: String) =
                rule.onAllNodesWithText(label, substring = arabic).onFirst()
            if (brightness != NeoBrightness.LIGHT) {
                brightnessButton(selector).performScrollTo().performClick()
                rule.onNodeWithText(if (arabic) "فاتح" else "Light", substring = arabic).performClick()
            }
            rule.onNodeWithText("NeoLuxury", substring = arabic).performScrollTo().performClick()
            rule.onNodeWithText(name, substring = arabic).performClick()
            if (brightness != NeoBrightness.LIGHT) {
                brightnessButton("Light").performScrollTo().performClick()
                rule.onNodeWithText(selector, substring = arabic).performClick()
            }
            assertEquals(initial, store.load())
            rule.onNodeWithText(if (arabic) "تطبيق" else "Apply").performClick()
            rule.waitUntil(20_000) { store.load().palette == NeoPalette.NILE_JADE }
            assertEquals(brightness, store.load().brightness)
            rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            val pages = if (arabic) listOf("التقويم", "المهام والملاحظات", "المستحقات", "الإدارة المالية", settings)
                        else listOf("Calendar", "Tasks & Notes", "Salary", "Cash Book", settings)
            for ((index, page) in pages.withIndex()) {
                tab(page).performClick().assertIsSelected()
                if (index == 1) {
                    val notes = if (arabic) "الملاحظات" else "Notes"
                    rule.onAllNodesWithText(notes).onFirst().performClick()
                }
                rule.waitForIdle()
                capture("$language-$index")
                if (arabic && index == 0) {
                    val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                    try {
                        // The 8dp gutter beside the floating bar must follow the dark window.
                        val gutter = bitmap.getPixel(1, (bitmap.height * .94f).toInt())
                        assertTrue("Light gutter around dark navigation", android.graphics.Color.luminance(gutter) < .1f)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } catch (failure: Throwable) {
            android.util.Log.e("NileJadeReview", rule.onRoot().printToString(), failure)
            capture("$language-failure")
            throw failure
        } finally {
            store.save(previous)
        }
    }

    private fun capture(name: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String): String =
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }
        val directory = "/sdcard/Download/nile-jade"
        val path = "$directory/$name.png"
        shell("mkdir -p $directory")
        shell("screencap -p $path")
        assertTrue("Missing screenshot $path", (shell("stat -c %s $path").trim().toLongOrNull() ?: 0L) > 0L)
    }
}
