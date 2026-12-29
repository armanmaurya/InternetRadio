package com.armanmaurya.internetradio.ui.shared.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Where synced lyrics are in the song. [songTimeMs] and [contentAlpha] change many times a second:
 * read them while drawing, not while composing.
 */
class SyncedLyricsPlayback internal constructor(
    val activeIndex: Int,
    val songTimeMs: () -> Long,
    val contentAlpha: () -> Float
)

/**
 * Runs the lyrics clock and keeps the line being sung centred in [listState].
 *
 * @param isFollowPaused leaves the list where the user scrolled it; following resumes when false.
 * @param yieldToScroll skips centring while the list is already moving, so a touch scroll isn't
 * interrupted. Turn it off when scrolling by hand sets [isFollowPaused] instead.
 * @param awaitActive suspends while the lyrics can't be seen, to stop the clock.
 */
@Composable
fun rememberSyncedLyricsPlayback(
    lines: List<Lyrics.Line>,
    listState: LazyListState,
    trackStartTime: Long,
    syncOffsetMs: Long,
    isPlaying: Boolean,
    playbackSpeed: Float,
    getCurrentPosition: () -> Long,
    isFollowPaused: Boolean = false,
    yieldToScroll: Boolean = true,
    awaitActive: suspend () -> Unit = {}
): SyncedLyricsPlayback {
    val currentTimeMsState = remember { mutableLongStateOf(0L) }
    var activeIndex by remember(trackStartTime) { mutableIntStateOf(0) }

    // Lyrics can be replaced mid-song when a better version arrives: hide the swap behind a short
    // fade and open the new lines at the one being sung. A new song simply starts at the top.
    val contentAlpha = remember { Animatable(1f) }
    var shownLines by remember { mutableStateOf(lines) }
    LaunchedEffect(lines, trackStartTime) {
        val isReplacement = shownLines !== lines
        shownLines = lines
        if (isReplacement) contentAlpha.snapTo(0f)

        val songTime = getCurrentPosition() - trackStartTime + syncOffsetMs
        val index = lines.indexOfLast { songTime >= it.timestampMs }.coerceAtLeast(0)
        activeIndex = index
        if (index == 0) {
            listState.scrollToItem(0)
        } else {
            listState.scrollToItem(index, scrollOffset = -(listState.layoutInfo.viewportSize.height / 2))
        }

        if (isReplacement) {
            contentAlpha.animateTo(1f, tween(durationMillis = 400))
        }
    }

    LaunchedEffect(lines, trackStartTime, isPlaying, playbackSpeed) {
        var lastRawPos = getCurrentPosition()
        currentTimeMsState.longValue = lastRawPos - trackStartTime

        if (!isPlaying) {
            while (true) {
                awaitActive()
                val rawPos = getCurrentPosition()
                if (rawPos != lastRawPos) {
                    lastRawPos = rawPos
                    currentTimeMsState.longValue = rawPos - trackStartTime
                }
                delay(50)
            }
        } else {
            val speed = playbackSpeed.coerceAtLeast(0.1f)
            var smoothedPosMs = lastRawPos.toDouble()
            var prevNanos = System.nanoTime()
            while (true) {
                awaitActive()
                delay(16)
                val nowNanos = System.nanoTime()
                val elapsedMs = ((nowNanos - prevNanos) / 1_000_000.0).coerceIn(0.0, 50.0)
                prevNanos = nowNanos

                val rawPos = getCurrentPosition()
                smoothedPosMs = smoothPosition(smoothedPosMs, rawPos, lastRawPos, elapsedMs, speed)
                lastRawPos = rawPos
                currentTimeMsState.longValue = smoothedPosMs.toLong() - trackStartTime
            }
        }
    }

    val derivedIndex by remember(lines, syncOffsetMs) {
        derivedStateOf {
            val adjustedTime = currentTimeMsState.longValue + syncOffsetMs
            lines.indexOfLast { adjustedTime >= it.timestampMs }.coerceAtLeast(0)
        }
    }

    LaunchedEffect(derivedIndex, isFollowPaused) {
        activeIndex = derivedIndex
        if (isFollowPaused || (yieldToScroll && listState.isScrollInProgress)) return@LaunchedEffect
        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val itemInfo = layoutInfo.visibleItemsInfo.find { it.index == activeIndex }

        if (itemInfo != null) {
            val center = layoutInfo.viewportStartOffset + (viewportHeight / 2)
            val itemCenter = itemInfo.offset + (itemInfo.size / 2)
            listState.animateScrollBy(
                value = (itemCenter - center).toFloat(),
                animationSpec = tween(durationMillis = 800, easing = LinearOutSlowInEasing)
            )
        } else {
            listState.animateScrollToItem(index = activeIndex, scrollOffset = -(viewportHeight / 2))
        }
    }

    return SyncedLyricsPlayback(
        activeIndex = activeIndex,
        songTimeMs = { currentTimeMsState.longValue + syncOffsetMs },
        contentAlpha = { contentAlpha.value }
    )
}

/**
 * The player reports its position in steps. Moves [smoothedMs] on by the time that passed, pulled
 * gently towards [rawMs], so the highlight glides; a seek jumps straight there.
 */
internal fun smoothPosition(
    smoothedMs: Double,
    rawMs: Long,
    lastRawMs: Long,
    elapsedMs: Double,
    speed: Float
): Double {
    val isSeekJump = abs(rawMs - smoothedMs) > 250.0 || rawMs < lastRawMs - 50L
    val upperBound = rawMs + 80.0
    return when {
        isSeekJump -> rawMs.toDouble()
        smoothedMs >= upperBound -> smoothedMs
        else -> {
            val advanced = smoothedMs + elapsedMs * speed
            val locked = advanced + (rawMs - advanced) * 0.12
            locked.coerceIn(smoothedMs, upperBound)
        }
    }
}
