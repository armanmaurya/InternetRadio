package com.armanmaurya.internetradio.data.remote.lyrics

import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics

object TtmlParser {
    private val pTagRegex = Regex("""<p\s+[^>]*begin="([^"]+)"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
    private val spanTagRegex = Regex("""<span\s+[^>]*begin="([^"]+)"(?:[^>]*end="([^"]+)")?[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val xmlTagRegex = Regex("""<[^>]+>""")

    // Backing vocals: `<span ttm:role="x-bg"><span begin..>(Back</span> <span ..>know)</span></span>`.
    private val backgroundRegex = Regex(
        """<span\s+[^>]*role=["']x-bg["'][^>]*>(.*?</span>)\s*</span>""",
        RegexOption.DOT_MATCHES_ALL
    )

    fun parse(ttmlContent: String): List<Lyrics.Line> {
        if (ttmlContent.isBlank()) return emptyList()
        val lines = mutableListOf<Lyrics.Line>()
        val pMatches = pTagRegex.findAll(ttmlContent)
        for (match in pMatches) {
            val beginStr = match.groupValues[1]
            val innerContent = match.groupValues[2]
            val lineStartMs = parseTimestampMs(beginStr) ?: continue

            val backgroundWords = backgroundRegex.findAll(innerContent)
                .flatMap { parseWords(it.groupValues[1], lineStartMs) }
                .toList()
                .withoutWrappingParentheses()
            val mainContent = innerContent.replace(backgroundRegex, " ")
            val words = parseWords(mainContent, lineStartMs)

            val mainText = if (words.isNotEmpty()) {
                words.joinToString("") { it.text }.trim()
            } else {
                unescapeXml(mainContent.replace(xmlTagRegex, "")).trim()
            }
            val line = when {
                mainText.isNotBlank() -> Lyrics.Line(
                    timestampMs = lineStartMs,
                    text = mainText,
                    words = words.takeIf { it.isNotEmpty() },
                    backgroundWords = backgroundWords.takeIf { it.isNotEmpty() }
                )
                // A line that is only backing vocals is shown as an ordinary line.
                backgroundWords.isNotEmpty() -> Lyrics.Line(
                    timestampMs = lineStartMs,
                    text = backgroundWords.joinToString("") { it.text }.trim(),
                    words = backgroundWords
                )
                else -> null
            }
            line?.let { lines.add(it) }
        }
        return lines.sortedBy { it.timestampMs }
    }

    private fun parseWords(content: String, lineStartMs: Long): List<Lyrics.Word> {
        val spanMatches = spanTagRegex.findAll(content).toList()
        return spanMatches.mapIndexedNotNull { index, span ->
            val spanBegin = span.groupValues[1]
            val spanEnd = span.groupValues[2].takeIf { it.isNotBlank() }
            // Word gaps live between spans (`<span>I</span> <span>been</span>`); syllables of one
            // word touch (`<span>e</span><span>nough</span>`). Keep the gap as a trailing space.
            val gapEnd = spanMatches.getOrNull(index + 1)?.range?.first ?: content.length
            val gap = content.substring(span.range.last + 1, gapEnd).replace(xmlTagRegex, "")
            val spanText = unescapeXml(span.groupValues[3].replace(xmlTagRegex, ""))
            val wordText = if (gap.isNotEmpty() && gap.isBlank() && !spanText.endsWith(" ")) "$spanText " else spanText
            if (wordText.isEmpty()) return@mapIndexedNotNull null
            Lyrics.Word(
                startMs = parseTimestampMs(spanBegin) ?: lineStartMs,
                endMs = spanEnd?.let { parseTimestampMs(it) },
                text = wordText
            )
        }
    }

    /** Backing vocals come wrapped as "(Back … know)"; they get their own line, so drop the brackets. */
    private fun List<Lyrics.Word>.withoutWrappingParentheses(): List<Lyrics.Word> {
        if (isEmpty()) return this
        val firstText = first().text
        val lastText = last().text
        if (!firstText.trimStart().startsWith("(") || !lastText.trimEnd().endsWith(")")) return this
        return mapIndexed { index, word ->
            var text = word.text
            if (index == 0) text = text.replaceFirst("(", "")
            if (index == lastIndex) {
                val close = text.lastIndexOf(')')
                text = text.removeRange(close, close + 1)
            }
            word.copy(text = text)
        }.filter { it.text.isNotBlank() }
    }

    fun parseTimestampMs(timeStr: String): Long? {
        val trimmed = timeStr.trim().removeSuffix("s")
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(":")
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val s = parts[2].toDouble()
                    ((h * 3600 + m * 60 + s) * 1000).toLong()
                }
                2 -> {
                    val m = parts[0].toLong()
                    val s = parts[2 - 1].toDouble()
                    ((m * 60 + s) * 1000).toLong()
                }
                1 -> {
                    (parts[0].toDouble() * 1000).toLong()
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun unescapeXml(text: String): String =
        text.replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
}
