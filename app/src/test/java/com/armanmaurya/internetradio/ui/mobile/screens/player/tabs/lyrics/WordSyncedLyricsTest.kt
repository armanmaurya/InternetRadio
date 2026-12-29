package com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.lyrics

import androidx.compose.ui.graphics.Color
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.ui.shared.lyrics.TimedWordRange
import com.armanmaurya.internetradio.ui.shared.lyrics.resolveWordRanges
import org.junit.Assert.assertEquals
import org.junit.Test

class WordSyncedLyricsTest {

    @Test
    fun `highlights words progressively based on song time`() {
        val line = Lyrics.Line(
            timestampMs = 1000L,
            text = "Never gonna give",
            words = listOf(
                Lyrics.Word(startMs = 1000L, endMs = 1500L, text = "Never "),
                Lyrics.Word(startMs = 1500L, endMs = 2000L, text = "gonna "),
                Lyrics.Word(startMs = 2000L, endMs = 3000L, text = "give")
            )
        )

        val primary = Color.Red
        val dim = Color.Gray

        // Before any word starts
        val resultBefore = buildWordSyncedAnnotatedString(line, currentSongTime = 500L, primaryColor = primary, dimColor = dim)
        assertEquals("Never gonna give", resultBefore.text)
        assertEquals(3, resultBefore.spanStyles.size)
        // All words should have dim color
        resultBefore.spanStyles.forEach { span ->
            assertEquals(dim, span.item.color)
        }

        // When first word is sung (time = 1200L)
        val result1 = buildWordSyncedAnnotatedString(line, currentSongTime = 1200L, primaryColor = primary, dimColor = dim)
        assertEquals(primary, result1.spanStyles[0].item.color)
        assertEquals(dim, result1.spanStyles[1].item.color)
        assertEquals(dim, result1.spanStyles[2].item.color)

        // When second word is sung (time = 1800L)
        val result2 = buildWordSyncedAnnotatedString(line, currentSongTime = 1800L, primaryColor = primary, dimColor = dim)
        assertEquals(primary, result2.spanStyles[0].item.color)
        assertEquals(primary, result2.spanStyles[1].item.color)
        assertEquals(dim, result2.spanStyles[2].item.color)

        // When all words are sung (time = 2500L)
        val result3 = buildWordSyncedAnnotatedString(line, currentSongTime = 2500L, primaryColor = primary, dimColor = dim)
        assertEquals(primary, result3.spanStyles[0].item.color)
        assertEquals(primary, result3.spanStyles[1].item.color)
        assertEquals(primary, result3.spanStyles[2].item.color)
    }

    @Test
    fun `handles space concatenation when words lack trailing spaces`() {
        val line = Lyrics.Line(
            timestampMs = 1000L,
            text = "Never gonna give",
            words = listOf(
                Lyrics.Word(startMs = 1000L, endMs = 1500L, text = "Never"),
                Lyrics.Word(startMs = 1500L, endMs = 2000L, text = "gonna"),
                Lyrics.Word(startMs = 2000L, endMs = 3000L, text = "give")
            )
        )

        val result = buildWordSyncedAnnotatedString(line, currentSongTime = 1600L, primaryColor = Color.Blue, dimColor = Color.Gray)
        assertEquals("Never gonna give", result.text)
        assertEquals(Color.Blue, result.spanStyles[0].item.color)
        assertEquals(Color.Blue, result.spanStyles[1].item.color)
        assertEquals(Color.Gray, result.spanStyles[2].item.color)
    }

    @Test
    fun `resolveWordRanges maps words, syllables, and fallback endMs accurately`() {
        val line = Lyrics.Line(
            timestampMs = 1000L,
            text = "everything gonna give",
            words = listOf(
                Lyrics.Word(startMs = 1000L, endMs = null, text = "ev"),
                Lyrics.Word(startMs = 1200L, endMs = 1400L, text = "ery"),
                Lyrics.Word(startMs = 1400L, endMs = null, text = "thing "),
                Lyrics.Word(startMs = 1800L, endMs = null, text = "gonna"),
                Lyrics.Word(startMs = 2200L, endMs = null, text = "give")
            )
        )

        val ranges = resolveWordRanges(line, nextLineStartMs = 3000L)
        assertEquals(5, ranges.size)
        assertEquals(TimedWordRange(0, 2, 1000L, 1200L), ranges[0])
        assertEquals(TimedWordRange(2, 5, 1200L, 1400L), ranges[1])
        assertEquals(TimedWordRange(5, 10, 1400L, 1800L), ranges[2])
        assertEquals(TimedWordRange(11, 16, 1800L, 2200L), ranges[3])
        assertEquals(TimedWordRange(17, 21, 2200L, 3000L), ranges[4])
    }

    @Test
    fun `resolveWordRanges returns empty when line has no words or mismatch`() {
        val noWords = Lyrics.Line(timestampMs = 0L, text = "Plain line", words = null)
        assertEquals(emptyList<TimedWordRange>(), resolveWordRanges(noWords, nextLineStartMs = 2000L))

        val mismatched = Lyrics.Line(
            timestampMs = 0L,
            text = "Actual lyric text",
            words = listOf(Lyrics.Word(startMs = 0L, endMs = 500L, text = "Different"))
        )
        assertEquals(emptyList<TimedWordRange>(), resolveWordRanges(mismatched, nextLineStartMs = 2000L))
    }
}
