package com.exmore.app.v11.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.NeoAppearance
import com.exmore.app.v11.NeoLanguage
import com.exmore.app.v11.NeoSmartStore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class NoteFolderCardRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun folderRowShowsItsBodyInsideAnUnboundedLazyItemAndReceivesClicks() {
        var opens = 0
        render(asRow = true, locked = false, onOpen = { opens++ })
        val name = compose.onNodeWithText("Receipts", useUnmergedTree = true)
        name.assertIsDisplayed()
        compose.onNodeWithText("2 items", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Folder options", useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("Receipts") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun gridCardStillDisplaysItsTitleAndProtectedFolderDoesNotShowCount() {
        render(asRow = false, locked = true)
        compose.onNodeWithText("Receipts", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Locked", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("2 items", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun render(asRow: Boolean, locked: Boolean, onOpen: () -> Unit = {}) {
        compose.setContent {
            NeoEnvironment(NeoAppearance(language = NeoLanguage.ENGLISH), true, {}) {
                MaterialTheme {
                    LazyColumn(Modifier.width(280.dp).height(400.dp)) {
                        item {
                            NeoNoteFolderCard(
                                folder = NeoSmartStore.NoteFolder("receipt-folder", "Receipts", locked = locked),
                                count = if (locked) -1 else 2,
                                onOpen = onOpen, onEdit = {}, onChild = {}, onMove = {}, onDelete = {},
                                modifier = if (asRow) Modifier else Modifier.width(115.dp).height(142.dp),
                                asRow = asRow,
                            )
                        }
                    }
                }
            }
        }
    }
}
