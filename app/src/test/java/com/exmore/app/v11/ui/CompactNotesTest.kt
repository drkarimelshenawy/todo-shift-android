package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.exmore.app.v11.NeoAppearance
import com.exmore.app.v11.NeoLanguage
import com.exmore.app.v11.V11Database
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class CompactNotesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allFiveDestinationsAreReachable() {
        val selected = mutableListOf<Int>()
        compose.setContent {
            NeoEnvironment(NeoAppearance(language = NeoLanguage.ENGLISH), true, {}) {
                MaterialTheme { V11PremiumBottomBar(0) { selected.add(it) } }
            }
        }
        listOf("Finance", "Tasks", "Calendar", "Notes", "Settings").forEach {
            compose.onNodeWithText(it).assertIsDisplayed().performClick()
        }
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf(1, 4, 0, 2, 3), selected) }
    }

    @Test fun unlockedLibraryHasOneMenuAndAllCreateOptions() {
        compose.setContent {
            NeoEnvironment(NeoAppearance(language = NeoLanguage.ENGLISH), true, {}) {
                MaterialTheme {
                    CompositionLocalProvider(LocalNotesHeader provides remember { NotesHeaderSlot() }) {
                        Column {
                            Neo4CompactHeader("Notes", false, false, true, {}, {}, {}, {}, false, {}, "Notes")
                            NeoPremiumTasksScreen(V11Database(), emptyList(), {}, "notes", null, {}, fixedNotesTab = true)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("ExMore  Notes").assertIsDisplayed()
        compose.onNodeWithText("Notes").assertDoesNotExist()
        compose.onNodeWithContentDescription("Options and sorting").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("demo")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription("Add note or folder").performClick()
        compose.onNodeWithText("Standard note").assertExists()
        compose.onNodeWithText("A4 document").assertExists()
        compose.onNodeWithText("Create folder").performClick()
        compose.onNode(hasSetTextAction()).assertExists()
    }
}
