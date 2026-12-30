package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class NeoNoticeDayUiTest {
    @get:Rule val compose = createComposeRule()
    private val date=LocalDate.of(2026,11,29)
    private var result = V11Database()
    @Test fun compactDayAddsHiddenNoticeWithoutCreatingNoteAndCanToggleVisibility() {
        compose.setContent {
            var db by remember { mutableStateOf(V11Database(calendars=listOf(AppCalendarV11("a","Work","#123456")))) }
            NeoEnvironment(NeoAppearance(language=NeoLanguage.ENGLISH),true,{}) {
                V11AppThemeProvider(V11AppTheme.TODO_SHIFT,V11Experience.PREMIUM) {
                    Box(Modifier.width(360.dp).height(600.dp)) {
                        V11DayDetailsScreen(date,db,emptyList(),"a",{}, { db=it;result=it })
                    }
                }
            }
        }
        listOf("Task","Errand","Reminder","Notice").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("Notice").performClick()
        compose.onNodeWithText("Add notice").assertExists()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Appointment note")
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Appointment note").assertExists()
        compose.runOnIdle {
            assertEquals(DayItemTypeV11.NOTICE,result.dayItems.single().type)
            assertFalse(result.dayItems.single().noticeOnCalendar)
        }
        compose.onNodeWithContentDescription("Show notice on calendar").performClick()
        compose.runOnIdle { assertTrue(result.dayItems.single().noticeOnCalendar) }
        compose.onNodeWithContentDescription("Edit").performClick()
        compose.onNodeWithText("Edit notice").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Options").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Confirm deletion").assertExists()
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle { assertTrue(result.dayItems.isEmpty()) }
    }
}
