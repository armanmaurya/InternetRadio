package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.mobile.components.RecordingFileItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class RecordingRowSelectTest {

    @get:Rule
    val compose = createComposeRule()

    private var selections = 0

    private fun setRow(onSelect: (() -> Unit)?) {
        compose.setContent {
            MaterialTheme {
                RecordingFileItem(recording = recording, onClick = {}, onDelete = {}, onSelect = onSelect)
            }
        }
        compose.onNodeWithContentDescription("More options").performClick()
    }

    @Test
    fun `menu offers select when supported`() {
        setRow(onSelect = { selections++ })
        compose.onNodeWithText("Select").performClick()
        assertEquals(1, selections)
    }

    @Test
    fun `menu has no select elsewhere`() {
        setRow(onSelect = null)
        compose.onAllNodesWithText("Select").assertCountEquals(0)
    }

    private val recording = RecordingFile(
        fileName = "show.mp3",
        file = File("/recordings/Station/show.mp3"),
        uri = Uri.parse("content://recordings/show"),
        lastModified = 0L,
        sizeBytes = 1024L
    )
}
