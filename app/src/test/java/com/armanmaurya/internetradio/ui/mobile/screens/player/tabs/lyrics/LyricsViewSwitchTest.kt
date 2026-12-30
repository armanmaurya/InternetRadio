package com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.lyrics

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.test.junit4.createComposeRule
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Synced and plain lyrics are both on screen while one replaces the other. When they shared a
 * scroll position, a song past its 30th line made them move each other forever: the app froze.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class LyricsViewSwitchTest {

    @get:Rule
    val compose = createComposeRule()

    private val lyrics = LyricsUiState.Success(
        Lyrics(
            plainLyrics = null,
            syncedLyrics = List(70) { index ->
                Lyrics.Line(timestampMs = index * 4000L, text = "Line $index of a song with quite a few words in it")
            },
            providerInfo = LyricsProviderInfo("kugou", "KuGou"),
            locatorToken = "1",
            trackTitle = "Song",
            artistName = "Artist"
        )
    )
    private val listState = LazyListState()
    private var trackStartTime by mutableStateOf<Long?>(null)

    @Test
    fun `switching from synced to plain lyrics late in a song settles`() {
        showLyrics(startTime = 0L)
        assertTrue("the synced lyrics should be past line 30", listState.firstVisibleItemIndex > 30)

        switchTo(startTime = null)
    }

    @Test
    fun `switching from plain to synced lyrics late in a song settles`() {
        showLyrics(startTime = null)

        switchTo(startTime = 0L)

        assertTrue("the synced lyrics should be past line 30", listState.firstVisibleItemIndex > 30)
    }

    /** Lyrics are synced only while the start of the song is known. The song is at line 50. */
    private fun showLyrics(startTime: Long?) {
        trackStartTime = startTime
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LyricsTab(
                listState = listState,
                nestedScrollConnection = object : NestedScrollConnection {},
                lyricsUiState = lyrics,
                trackStartTime = trackStartTime,
                syncOffsetMs = 0L,
                isPlaying = false,
                getCurrentPosition = { 200_000L },
                onSyncOffsetChange = {}
            )
        }
        advanceFrames(120)
    }

    /** Fails when the switch never settles, instead of hanging the whole test run. */
    private fun switchTo(startTime: Long?) {
        var writes = 0
        val observer = Snapshot.registerGlobalWriteObserver {
            check(++writes < MAX_WRITES) { "The lyrics views keep moving each other" }
        }
        try {
            compose.runOnUiThread { trackStartTime = startTime }
            advanceFrames(60)
        } finally {
            observer.dispose()
        }
    }

    private fun advanceFrames(count: Int) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private companion object {
        /** Far more than a switch needs, and reached within seconds when it loops. */
        const val MAX_WRITES = 50_000
    }
}
