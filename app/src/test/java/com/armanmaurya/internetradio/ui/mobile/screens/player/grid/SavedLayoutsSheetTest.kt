package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** At the default screen size: at some others, Robolectric never settles with a text field in a dialog. */
@RunWith(RobolectricTestRunner::class)
class SavedLayoutsSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private val spec = PlayerGridDefaults.compactSpec()
    private val blank = PlayerGridLayout<StationWidgetType>(pageCount = 1, items = emptyList(), authoredSpec = spec)

    @Test
    fun `new layout suggests a free name and refuses one in use`() {
        var created: String? = null
        compose.setContent {
            SavedLayoutsBottomSheet(
                savedLayouts = listOf(
                    SavedPlayerLayout("a", "Custom", PlayerLayoutMode.STATION, blank, blank, updatedAt = 1L)
                ),
                activeLayoutId = "a",
                onDismiss = {},
                onSelectLayout = {},
                onRenameLayout = { _, _ -> },
                onDuplicateLayout = { _, _ -> },
                onCreateLayout = { created = it },
                onDeleteLayout = {},
                onExportSavedLayout = null,
                onExportAllLayouts = null,
                onImportLayouts = null
            )
        }
        compose.onNodeWithText("New layout").performClick()
        compose.onNodeWithText("Custom 2").assertIsDisplayed()

        compose.onNode(hasSetTextAction()).performTextReplacement("custom")
        compose.onNodeWithText("Name already in use").assertIsDisplayed()
        compose.onNodeWithText("Create").assertIsNotEnabled()

        compose.onNode(hasSetTextAction()).performTextReplacement("Studio")
        compose.onNodeWithText("Create").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals("Studio", created)
    }

    @Test
    fun `an empty page says how to start`() {
        compose.setContent {
            PlayerGridContainer(
                layout = blank,
                spec = spec,
                catalog = PlayerGridDefaults.stationCatalog,
                isEditMode = false,
                onEnterEditMode = {},
                onExitEditMode = {},
                onLayoutChange = {},
                onResetLayout = {},
                pagerUserScrollEnabled = true
            ) { Text(it.type.name) }
        }
        compose.onNodeWithText("Empty page. Add a widget to start").assertIsDisplayed()
    }
}
