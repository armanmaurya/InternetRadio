package com.armanmaurya.internetradio.ui.shared.lyrics

import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsDisplayStateTest {

    private val lines = listOf(Lyrics.Line(0L, "One"), Lyrics.Line(5_000L, "Two"))

    private fun success(plain: String? = null, synced: List<Lyrics.Line>? = null) =
        LyricsUiState.Success(plainLyrics = plain, syncedLyrics = synced)

    private fun resolve(state: LyricsUiState, trackStartTime: Long? = 0L, isSyncEnabled: Boolean = true) =
        resolveLyricsDisplayState(state, trackStartTime, isSyncEnabled)

    @Test
    fun `loading, error and not available pass through`() {
        assertEquals(LyricsDisplayState.Loading, resolve(LyricsUiState.Loading))
        assertEquals(LyricsDisplayState.Error, resolve(LyricsUiState.Error))
        assertEquals(LyricsDisplayState.NotAvailable, resolve(LyricsUiState.NotAvailable))
    }

    @Test
    fun `synced lyrics show synced while sync is on`() {
        assertEquals(LyricsDisplayState.Synced(lines, null), resolve(success(synced = lines)))
    }

    @Test
    fun `turning sync off shows the synced lines as plain text`() {
        assertEquals(
            LyricsDisplayState.Plain("One\nTwo", null),
            resolve(success(synced = lines), isSyncEnabled = false)
        )
    }

    @Test
    fun `without a track start time only plain text can show`() {
        val state = success(plain = "Words", synced = lines)
        assertEquals(LyricsDisplayState.Plain("Words", null), resolve(state, trackStartTime = null))
        assertFalse(state.canSync(trackStartTime = null))
        assertTrue(state.canSync(trackStartTime = 0L))
    }

    @Test
    fun `empty lyrics are not available`() {
        assertEquals(LyricsDisplayState.NotAvailable, resolve(success(plain = " ", synced = emptyList())))
        assertFalse(success(synced = emptyList()).canSync(trackStartTime = 0L))
    }

    @Test
    fun `word sync is found from the lines or the provider's lyrics`() {
        val wordLines = listOf(Lyrics.Line(0L, "One", words = listOf(Lyrics.Word(0L, 500L, "One"))))
        assertFalse(success(synced = lines).isWordSynced)
        assertTrue(success(synced = wordLines).isWordSynced)
        assertTrue(LyricsUiState.Success(Lyrics(null, wordLines, LyricsProviderInfo("a", "A"))).isWordSynced)
    }
}
