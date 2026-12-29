package com.armanmaurya.internetradio.ui.tv.screens.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvLyricsPanelTest {

    @get:Rule
    val compose = createComposeRule()

    private var uiState by mutableStateOf<LyricsUiState>(LyricsUiState.Loading)
    private var trackStartTime by mutableStateOf<Long?>(0L)
    private var syncOffsetMs by mutableLongStateOf(0L)

    private fun lyrics(withWords: Boolean) = LyricsUiState.Success(
        Lyrics(
            plainLyrics = null,
            syncedLyrics = listOf(
                Lyrics.Line(
                    timestampMs = 0L,
                    text = "First line",
                    // No spaces inside the words: the text shown must still come from the line.
                    words = if (withWords) listOf(Lyrics.Word(0L, 500L, "First"), Lyrics.Word(500L, 900L, "line")) else null
                ),
                Lyrics.Line(timestampMs = 60_000L, text = "Second line")
            ),
            providerInfo = LyricsProviderInfo("kugou", "KuGou")
        )
    )

    private fun show() {
        compose.setContent {
            TvInternetRadioTheme {
                TvLyricsPanel(
                    lyricsUiState = uiState,
                    trackStartTime = trackStartTime,
                    syncOffsetMs = syncOffsetMs,
                    isPlaying = false,
                    getCurrentPosition = { 700L },
                    onSyncOffsetChange = { syncOffsetMs = it }
                )
            }
        }
        settle()
    }

    /** Lets the fades between lyrics finish. */
    private fun settle() = compose.mainClock.advanceTimeBy(1_000L)

    private fun button(text: String) =
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText(text)), useUnmergedTree = true)

    private fun press(text: String) {
        button(text).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    @Test
    fun `word synced lyrics show the line's own text`() {
        uiState = lyrics(withWords = true)
        show()
        compose.onNodeWithText("First line").assertIsDisplayed()
        button("Word").assertIsDisplayed()
    }

    @Test
    fun `the sync button switches between synced and plain`() {
        uiState = lyrics(withWords = false)
        show()

        press("Line")
        compose.onNodeWithText("First line\nSecond line").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delay Lyrics").assertDoesNotExist()

        press("Plain")
        compose.onNodeWithText("First line").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delay Lyrics").assertIsDisplayed()
    }

    @Test
    fun `the sync button shows the offset once it is changed`() {
        uiState = lyrics(withWords = false)
        show()
        compose.onNodeWithContentDescription("Fast Forward Lyrics").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(500L, syncOffsetMs)
        button("+0.5s").assertIsDisplayed()
    }

    @Test
    fun `lyrics that cannot sync have no sync controls`() {
        trackStartTime = null
        uiState = lyrics(withWords = false)
        show()
        compose.onNodeWithText("First line\nSecond line").assertIsDisplayed()
        button("Plain").assertDoesNotExist()
        compose.onNodeWithContentDescription("Delay Lyrics").assertDoesNotExist()
    }

    @Test
    fun `lyrics replace the loading state when they arrive`() {
        show()
        uiState = lyrics(withWords = false)
        settle()
        compose.onNodeWithText("First line").assertIsDisplayed()
    }
}
