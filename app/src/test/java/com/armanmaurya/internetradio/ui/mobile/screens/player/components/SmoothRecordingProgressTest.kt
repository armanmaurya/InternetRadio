package com.armanmaurya.internetradio.ui.mobile.screens.player.components

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.ui.mobile.screens.player.RecordingPlayerContent
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOverlayHost
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingPlayerData
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class SmoothRecordingProgressTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `computeRecordingFraction handles unknown duration and clamps bounds`() {
        assertEquals(0f, computeRecordingFraction(5_000.0, 0L), 0.0001f)
        assertEquals(0f, computeRecordingFraction(5_000.0, 1L), 0.0001f)
        assertEquals(0f, computeRecordingFraction(-500.0, 10_000L), 0.0001f)
        assertEquals(0.25f, computeRecordingFraction(2_500.0, 10_000L), 0.0001f)
        assertEquals(1f, computeRecordingFraction(15_000.0, 10_000L), 0.0001f)
    }

    @Test
    fun `tracker advances monotonically at 120Hz even with stepped position updates`() {
        val tracker = SmoothRecordingProgressTracker(initialPositionMs = 0L, initialDurationMs = 10_000L)
        var rawPos = 0L
        var nowNanos = 1_000_000_000L
        var prevFraction = tracker.fraction()

        // Simulate 30 frames at 120Hz (250ms total), with raw position updating every 25ms
        for (frame in 1..30) {
            val dtMs = 8.333
            nowNanos += 8_333_333L
            if (frame % 3 == 0) {
                rawPos += 25L
            }
            tracker.stepFrame(
                dtMs = dtMs,
                rawWallDeltaMs = dtMs,
                rawPositionMs = rawPos,
                durationMs = 10_000L,
                isPlaying = true,
                playbackSpeed = 1.0f,
                nowNanos = nowNanos
            )
            val currentFraction = tracker.fraction()
            assertTrue(
                "Expected strict forward progress at frame $frame: prev=$prevFraction, curr=$currentFraction",
                currentFraction > prevFraction
            )
            prevFraction = currentFraction
        }

        // After 250ms at 1.0x speed on 10_000ms recording, progress should be ~0.025
        assertEquals(0.025f, tracker.fraction(), 0.002f)
    }

    @Test
    fun `tracker scales smooth progression with playback speed`() {
        val fastTracker = SmoothRecordingProgressTracker(initialPositionMs = 0L, initialDurationMs = 20_000L)
        var rawPos = 0.0
        var nowNanos = 1_000_000_000L

        for (frame in 1..12) {
            val dtMs = 16.667
            nowNanos += 16_667_000L
            rawPos += dtMs * 2.0
            fastTracker.stepFrame(
                dtMs = dtMs,
                rawWallDeltaMs = dtMs,
                rawPositionMs = rawPos.toLong(),
                durationMs = 20_000L,
                isPlaying = true,
                playbackSpeed = 2.0f,
                nowNanos = nowNanos
            )
        }

        // 12 frames * 16.667ms * 2.0x = 400ms out of 20_000ms => ~0.02
        assertEquals(0.02f, fastTracker.fraction(), 0.002f)
    }

    @Test
    fun `tracker glides smoothly on forward and backward seek jumps without restarting`() {
        val tracker = SmoothRecordingProgressTracker(initialPositionMs = 10_000L, initialDurationMs = 60_000L)
        var nowNanos = 1_000_000_000L

        // Forward +5s jump
        tracker.stepFrame(
            dtMs = 16.667,
            rawWallDeltaMs = 16.667,
            rawPositionMs = 15_000L,
            durationMs = 60_000L,
            isPlaying = true,
            playbackSpeed = 1.0f,
            nowNanos = nowNanos
        )
        assertTrue(tracker.needsFrameLoop)
        val afterFirstFrame = tracker.smoothedPositionMs
        assertTrue("Expected partial glide after 1st frame, got $afterFirstFrame", afterFirstFrame > 10_000.0 && afterFirstFrame < 15_000.0)

        // Advance remaining ~167ms to finish 180ms glide
        var rawPos = 15_000.0
        for (i in 1..11) {
            nowNanos += 16_667_000L
            rawPos += 16.667
            tracker.stepFrame(
                dtMs = 16.667,
                rawWallDeltaMs = 16.667,
                rawPositionMs = rawPos.toLong(),
                durationMs = 60_000L,
                isPlaying = true,
                playbackSpeed = 1.0f,
                nowNanos = nowNanos
            )
        }
        assertFalse(tracker.needsFrameLoop)
        assertEquals(rawPos, tracker.smoothedPositionMs, 40.0)
    }

    @Test
    fun `tracker snaps cleanly on loop wrap-around and background resume`() {
        val tracker = SmoothRecordingProgressTracker(initialPositionMs = 58_500L, initialDurationMs = 60_000L)
        var nowNanos = 1_000_000_000L

        // Loop wrap back to 100ms from >85%
        tracker.stepFrame(
            dtMs = 16.667,
            rawWallDeltaMs = 16.667,
            rawPositionMs = 100L,
            durationMs = 60_000L,
            isPlaying = true,
            playbackSpeed = 1.0f,
            nowNanos = nowNanos
        )
        assertFalse(tracker.needsFrameLoop)
        assertEquals(100.0, tracker.smoothedPositionMs, 25.0)

        // Background suspension > 500ms snaps directly to live position
        nowNanos += 10_000_000_000L
        tracker.stepFrame(
            dtMs = 50.0,
            rawWallDeltaMs = 10_000.0,
            rawPositionMs = 10_100L,
            durationMs = 60_000L,
            isPlaying = true,
            playbackSpeed = 1.0f,
            nowNanos = nowNanos
        )
        assertFalse(tracker.needsFrameLoop)
        assertEquals(10_100.0, tracker.smoothedPositionMs, 1.0)
    }

    @Test
    fun `tracker holds scrub target across stale pre-seek position samples`() {
        val tracker = SmoothRecordingProgressTracker(initialPositionMs = 5_000L, initialDurationMs = 60_000L)
        var nowNanos = 1_000_000_000L

        tracker.onScrub(0.5f, 60_000L)
        assertEquals(0.5f, tracker.fraction(), 0.0001f)

        tracker.onScrubEnd(0.5f, 60_000L, nowNanos)
        // Stale sample still reporting 5_000ms right after release
        nowNanos += 16_667_000L
        tracker.stepFrame(
            dtMs = 16.667,
            rawWallDeltaMs = 16.667,
            rawPositionMs = 5_000L,
            durationMs = 60_000L,
            isPlaying = false,
            playbackSpeed = 1.0f,
            nowNanos = nowNanos
        )
        assertEquals(0.5f, tracker.fraction(), 0.001f)

        // Player settles at 30_000ms
        nowNanos += 16_667_000L
        tracker.stepFrame(
            dtMs = 16.667,
            rawWallDeltaMs = 16.667,
            rawPositionMs = 30_000L,
            durationMs = 60_000L,
            isPlaying = false,
            playbackSpeed = 1.0f,
            nowNanos = nowNanos
        )
        assertEquals(0.5f, tracker.fraction(), 0.001f)
    }

    @Test
    fun `tracker idle sample ignores tiny jitter and glides on paused seek`() {
        val tracker = SmoothRecordingProgressTracker(initialPositionMs = 10_000L, initialDurationMs = 60_000L)
        val nowNanos = 1_000_000_000L

        assertFalse(tracker.onIdleStateSample(10_020L, 60_000L, nowNanos))
        assertTrue(tracker.onIdleStateSample(15_000L, 60_000L, nowNanos))
        assertTrue(tracker.needsFrameLoop)
    }

    @Test
    fun `RecordingSeekBarSection advances smoothly and uses realtime position for skip buttons`() {
        var realtimePos = 20_000L
        var seekedTo: Long? = null
        var isPlaying by mutableStateOf(true)
        var currentPosMs by mutableLongStateOf(20_000L)
        val uri = Uri.parse("content://recordings/track1.mp3")

        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                RecordingSeekBarSection(
                    recordingUri = uri,
                    currentPositionMs = currentPosMs,
                    durationMs = 60_000L,
                    isPlaying = isPlaying,
                    playbackSpeed = 1.0f,
                    getCurrentPositionRealtime = { realtimePos },
                    onSeek = { seekedTo = it }
                )
            }
        }

        compose.onAllNodesWithText("00:20")[0].assertIsDisplayed()
        compose.onAllNodesWithText("01:00")[0].assertIsDisplayed()

        // Advance virtual frames smoothly (60fps) while realtime position advances
        for (i in 1..6) {
            realtimePos += 16L
            compose.mainClock.advanceTimeBy(16L)
        }

        // Forward 5s button should compute from realtimePos (~20_096ms) rather than stale 20_000ms
        compose.onNodeWithContentDescription("Forward 5 seconds").performClick()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(25_096L, seekedTo)

        isPlaying = false
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `MiniPlayerContent LinearProgressIndicator updates smoothly across frames`() {
        val recording = RecordingFile(
            fileName = "session.mp3",
            file = File("/tmp/session.mp3"),
            uri = Uri.parse("content://recordings/session.mp3"),
            lastModified = 1_000L,
            sizeBytes = 1024L,
            durationMs = 10_000L,
            stationName = "Jazz FM"
        )
        var realtimePos = 1_000L
        val recordingData = RecordingPlayerData(
            currentRecording = MutableStateFlow(recording),
            isPlaying = MutableStateFlow(true),
            currentPositionMs = MutableStateFlow(1_000L),
            durationMs = MutableStateFlow(10_000L),
            getPositionRealtime = { realtimePos },
            overlayHost = PlayerOverlayHost()
        )

        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                RecordingPlayerContent(
                    isWidescreen = false,
                    data = recordingData,
                    progress = { 0f },
                    onExpand = {}
                )
            }
        }

        compose.mainClock.advanceTimeByFrame()
        val progressMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val initialRange = compose.onNode(progressMatcher)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0.1f, initialRange.current, 0.02f)

        // Advance 30 frames (~500ms) smoothly while flow state currentPositionMs stays at 1_000ms
        for (i in 1..30) {
            realtimePos += 16L
            compose.mainClock.advanceTimeBy(16L)
        }

        val updatedRange = compose.onNode(progressMatcher)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
        assertTrue(
            "Expected smooth progress advance past 0.14f, got ${updatedRange.current}",
            updatedRange.current > 0.14f
        )
        assertEquals(0.148f, updatedRange.current, 0.015f)
    }
}
