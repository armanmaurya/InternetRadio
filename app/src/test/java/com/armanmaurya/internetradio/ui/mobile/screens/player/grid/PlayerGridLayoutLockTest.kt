package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class PlayerGridLayoutLockTest {

    @get:Rule
    val compose = createComposeRule()

    private val initialLayout = PlayerGridDefaults.defaultStationLayout(isWidescreen = false)
    private var layout by mutableStateOf(initialLayout)
    private var isEditMode by mutableStateOf(false)
    private var isLocked by mutableStateOf(true)
    private val haptics = mutableListOf<HapticFeedbackType>()

    private fun setGrid() {
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                    PlayerGridContainer(
                        layout = layout,
                        spec = PlayerGridDefaults.compactSpec(),
                        catalog = PlayerGridDefaults.stationCatalog,
                        isEditMode = isEditMode,
                        onEnterEditMode = { isEditMode = true },
                        onExitEditMode = { isEditMode = false },
                        onLayoutChange = { layout = it },
                        onResetLayout = {},
                        pagerUserScrollEnabled = true,
                        isLayoutLocked = isLocked,
                        onLayoutLockedChange = { isLocked = it },
                        modifier = Modifier.fillMaxSize()
                    ) { widget ->
                        Text(text = widget.type.name, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun holdAndDragCollapse() {
        compose.onNodeWithText("COLLAPSE").performTouchInput {
            down(center)
            advanceEventTime(650L)
            moveBy(Offset(width * 1.2f, 0f))
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun `holding and dragging while locked opens edit mode without moving the widget`() {
        setGrid()
        holdAndDragCollapse()

        assertTrue(isEditMode)
        assertEquals(initialLayout, layout)
        assertEquals(1, haptics.count { it == HapticFeedbackType.Reject })
        compose.onNodeWithTag("player_grid_lock_button").assertIsDisplayed().assertIsOn()
    }

    @Test
    fun `trying to move a widget in locked edit mode vibrates and changes nothing`() {
        isEditMode = true
        setGrid()
        holdAndDragCollapse()

        assertEquals(initialLayout, layout)
        assertEquals(listOf(HapticFeedbackType.Reject), haptics)
    }

    @Test
    fun `locked edit mode hides every editing control`() {
        isEditMode = true
        setGrid()
        compose.onNodeWithText("COLLAPSE").performTouchInput { click() }
        compose.waitForIdle()

        compose.onAllNodesWithContentDescription("Remove widget").assertCountEquals(0)
        compose.onAllNodesWithText("Add Widget").assertCountEquals(0)
        compose.onAllNodesWithText("Add Page").assertCountEquals(0)
        compose.onNodeWithText("Done").assertIsDisplayed()
    }

    @Test
    fun `unlocking lets widgets move and locking again clears the selection`() {
        isEditMode = true
        setGrid()
        compose.onNodeWithTag("player_grid_lock_button").performClick()
        compose.waitForIdle()
        assertFalse(isLocked)
        compose.onNodeWithTag("player_grid_lock_button").assertIsOff()
        compose.onNodeWithText("Add Widget").assertIsDisplayed()

        holdAndDragCollapse()
        assertEquals(1, layout.items.first { it.id == "st_collapse" }.col)
        assertFalse(HapticFeedbackType.Reject in haptics)
        compose.onNodeWithContentDescription("Remove widget").assertExists()

        compose.onNodeWithTag("player_grid_lock_button").performClick()
        compose.waitForIdle()
        assertTrue(isLocked)
        compose.onAllNodesWithContentDescription("Remove widget").assertCountEquals(0)
    }
}
