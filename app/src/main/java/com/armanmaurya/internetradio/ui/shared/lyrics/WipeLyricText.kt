package com.armanmaurya.internetradio.ui.shared.lyrics

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.sungFraction
import kotlin.math.abs

/** A lyric line whose sung part fills with [filledColor] word by word (or as a sweep without word timing). */
@Composable
fun WipeLyricText(
    line: Lyrics.Line,
    nextTimestampMs: Long?,
    songTimeMs: () -> Long,
    style: TextStyle,
    fontWeight: FontWeight,
    textAlign: TextAlign,
    filledColor: Color,
    unfilledColor: Color,
    modifier: Modifier = Modifier
) {
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val displayText = line.text.ifBlank { "♪" }
    val wordRanges = remember(line, nextTimestampMs) {
        resolveWordRanges(line, nextTimestampMs)
    }

    Text(
        text = displayText,
        style = style,
        fontWeight = fontWeight,
        color = Color.Black, // Fully opaque mask so SrcIn preserves the fill color's alpha!
        textAlign = textAlign,
        onTextLayout = { textLayoutResult = it },
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent() // Draw the opaque black text mask
                val currentSongTime = songTimeMs()
                val hasWords = wordRanges.isNotEmpty()
                val isBeforeStart = if (hasWords) {
                    currentSongTime < wordRanges.first().startMs
                } else {
                    line.sungFraction(currentSongTime, nextTimestampMs) <= 0f
                }

                if (isBeforeStart) {
                    drawRect(color = unfilledColor, blendMode = BlendMode.SrcIn)
                } else if (hasWords && currentSongTime >= wordRanges.last().endMs) {
                    drawRect(color = filledColor, blendMode = BlendMode.SrcIn)
                } else {
                    val layoutResult = textLayoutResult ?: return@drawWithContent
                    val lineCount = layoutResult.lineCount
                    val split = if (hasWords) {
                        resolveWordWipeSplit(wordRanges, currentSongTime, layoutResult, displayText.length)
                    } else {
                        null
                    } ?: resolveLineWipeSplit(
                        progress = line.sungFraction(currentSongTime, nextTimestampMs),
                        layoutResult = layoutResult
                    )

                    val currentLine = split.lineIndex.coerceIn(0, lineCount - 1)
                    val currentLeft = layoutResult.getLineLeft(currentLine)
                    val currentRight = layoutResult.getLineRight(currentLine)
                    val clampedSplitX = split.splitX.coerceIn(currentLeft, currentRight)

                    val filledPath = Path().apply {
                        for (i in 0 until currentLine) {
                            addRect(
                                Rect(
                                    layoutResult.getLineLeft(i), layoutResult.getLineTop(i),
                                    layoutResult.getLineRight(i), layoutResult.getLineBottom(i)
                                )
                            )
                        }
                        if (split.isRtl) {
                            addRect(
                                Rect(
                                    clampedSplitX, layoutResult.getLineTop(currentLine),
                                    currentRight, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        } else {
                            addRect(
                                Rect(
                                    currentLeft, layoutResult.getLineTop(currentLine),
                                    clampedSplitX, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        }
                    }

                    val unfilledPath = Path().apply {
                        if (split.isRtl) {
                            addRect(
                                Rect(
                                    currentLeft, layoutResult.getLineTop(currentLine),
                                    clampedSplitX, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        } else {
                            addRect(
                                Rect(
                                    clampedSplitX, layoutResult.getLineTop(currentLine),
                                    currentRight, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        }
                        for (i in (currentLine + 1) until lineCount) {
                            addRect(
                                Rect(
                                    layoutResult.getLineLeft(i), layoutResult.getLineTop(i),
                                    layoutResult.getLineRight(i), layoutResult.getLineBottom(i)
                                )
                            )
                        }
                    }

                    clipPath(filledPath) {
                        drawRect(color = filledColor, blendMode = BlendMode.SrcIn)
                    }
                    clipPath(unfilledPath) {
                        drawRect(color = unfilledColor, blendMode = BlendMode.SrcIn)
                    }
                }
            }
    )
}

internal data class TimedWordRange(
    val startOffset: Int,
    val endOffset: Int,
    val startMs: Long,
    val endMs: Long
)

private const val DEFAULT_FALLBACK_LINE_MS = 5_000L
private const val DEFAULT_FALLBACK_WORD_MS = 500L

/**
 * Maps a line's timed [Lyrics.Word] entries onto character ranges within [Lyrics.Line.text].
 * Returns an empty list if the line has no word timings or cannot be matched to [Lyrics.Line.text].
 */
internal fun resolveWordRanges(
    line: Lyrics.Line,
    nextLineStartMs: Long?
): List<TimedWordRange> {
    val words = line.words
    if (words.isNullOrEmpty() || line.text.isBlank()) return emptyList()

    val lineEndMs = line.endMs ?: nextLineStartMs ?: (line.timestampMs + DEFAULT_FALLBACK_LINE_MS)
    val ranges = ArrayList<TimedWordRange>(words.size)
    var cursor = 0

    for (i in words.indices) {
        val word = words[i]
        val token = word.text.trim()
        if (token.isEmpty()) continue

        val matchIdx = line.text.indexOf(token, startIndex = cursor, ignoreCase = true)
        if (matchIdx < 0) return emptyList()

        val endOffset = matchIdx + token.length
        val rawEndMs = word.endMs
            ?: words.getOrNull(i + 1)?.startMs
            ?: lineEndMs.takeIf { it > word.startMs }
            ?: (word.startMs + DEFAULT_FALLBACK_WORD_MS)
        val endMs = rawEndMs.coerceAtLeast(word.startMs + 1L)

        ranges.add(
            TimedWordRange(
                startOffset = matchIdx,
                endOffset = endOffset,
                startMs = word.startMs,
                endMs = endMs
            )
        )
        cursor = endOffset
    }

    return ranges
}

private data class WipeSplit(
    val lineIndex: Int,
    val splitX: Float,
    val isRtl: Boolean
)

private fun resolveWordWipeSplit(
    ranges: List<TimedWordRange>,
    timeMs: Long,
    layoutResult: TextLayoutResult,
    textLength: Int
): WipeSplit? {
    if (ranges.isEmpty() || textLength <= 0) return null

    val activeIdx = ranges.indexOfLast { timeMs >= it.startMs }.coerceAtLeast(0)
    val active = ranges[activeIdx]
    val duration = (active.endMs - active.startMs).coerceAtLeast(1L)
    val wordProgress = ((timeMs - active.startMs).toFloat() / duration).coerceIn(0f, 1f)

    val startChar = active.startOffset.coerceIn(0, textLength - 1)
    val endChar = (active.endOffset - 1).coerceIn(startChar, textLength - 1)
    val startLine = layoutResult.getLineForOffset(startChar)
    val endLine = layoutResult.getLineForOffset(endChar)
    val isRtl = layoutResult.getParagraphDirection(startLine) == ResolvedTextDirection.Rtl

    if (startLine == endLine) {
        val startBox = layoutResult.getBoundingBox(startChar)
        val endBox = layoutResult.getBoundingBox(endChar)
        val splitX = if (isRtl) {
            startBox.right - (startBox.right - endBox.left) * wordProgress
        } else {
            startBox.left + (endBox.right - startBox.left) * wordProgress
        }
        return WipeSplit(lineIndex = startLine, splitX = splitX, isRtl = isRtl)
    }

    val charSpan = (active.endOffset - active.startOffset).coerceAtLeast(1)
    val charPos = active.startOffset + charSpan * wordProgress
    val charIdx = charPos.toInt().coerceIn(startChar, endChar)
    val charFrac = (charPos - charIdx).coerceIn(0f, 1f)
    val charBox = layoutResult.getBoundingBox(charIdx)
    val charLine = layoutResult.getLineForOffset(charIdx)
    val charIsRtl = layoutResult.getParagraphDirection(charLine) == ResolvedTextDirection.Rtl
    val splitX = if (charIsRtl) {
        charBox.right - (charBox.right - charBox.left) * charFrac
    } else {
        charBox.left + (charBox.right - charBox.left) * charFrac
    }
    return WipeSplit(lineIndex = charLine, splitX = splitX, isRtl = charIsRtl)
}

private fun resolveLineWipeSplit(
    progress: Float,
    layoutResult: TextLayoutResult
): WipeSplit {
    val lineCount = layoutResult.lineCount
    var totalWidth = 0f
    val lineWidths = FloatArray(lineCount)
    for (i in 0 until lineCount) {
        val w = abs(layoutResult.getLineRight(i) - layoutResult.getLineLeft(i))
        lineWidths[i] = w
        totalWidth += w
    }

    val targetWidth = progress * totalWidth
    var accumulatedWidth = 0f
    var currentLine = (lineCount - 1).coerceAtLeast(0)
    var lineProgress = 1f

    for (i in 0 until lineCount) {
        val w = lineWidths[i]
        if (accumulatedWidth + w >= targetWidth || i == lineCount - 1) {
            currentLine = i
            lineProgress = if (w > 0f) ((targetWidth - accumulatedWidth) / w).coerceIn(0f, 1f) else 1f
            break
        }
        accumulatedWidth += w
    }

    val isRtl = layoutResult.getParagraphDirection(currentLine) == ResolvedTextDirection.Rtl
    val currentLeft = layoutResult.getLineLeft(currentLine)
    val currentRight = layoutResult.getLineRight(currentLine)
    val splitX = if (isRtl) {
        currentRight - (currentRight - currentLeft) * lineProgress
    } else {
        currentLeft + (currentRight - currentLeft) * lineProgress
    }
    return WipeSplit(lineIndex = currentLine, splitX = splitX, isRtl = isRtl)
}
