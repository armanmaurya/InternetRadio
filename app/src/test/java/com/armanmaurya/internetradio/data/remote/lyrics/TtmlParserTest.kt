package com.armanmaurya.internetradio.data.remote.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TtmlParserTest {

    @Test
    fun `keeps spaces that sit between word spans and joins touching syllables`() {
        // Apple Music TTML, as Better Lyrics and Unison serve it.
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="27.395" end="28.960"><span begin="27.395" end="27.549">I</span> <span begin="27.549" end="27.740">been</span> <span begin="27.740" end="28.077">e</span><span begin="28.077" end="28.960">nough</span></p></div></body></tt>"""

        val line = TtmlParser.parse(ttml).single()

        assertEquals("I been enough", line.text)
        assertEquals(listOf("I ", "been ", "e", "nough"), line.words?.map { it.text })
    }

    @Test
    fun `keeps backing vocals apart from the main line, without their brackets`() {
        // From "Blinding Lights" as Better Lyrics serves it.
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="2:20.059" end="2:23.809"><span begin="2:20.059" end="2:20.353">calling</span> <span begin="2:20.353" end="2:20.726">back</span> <span begin="2:21.445" end="2:22.261">know</span> <span ttm:role="x-bg"><span begin="2:21.720" end="2:22.154">(Back</span> <span begin="2:22.154" end="2:22.295">to</span> <span begin="2:22.889" end="2:23.809">know)</span></span></p></div></body></tt>"""

        val line = TtmlParser.parse(ttml).single()

        assertEquals("calling back know", line.text)
        assertEquals(listOf("calling ", "back ", "know "), line.words?.map { it.text })
        assertEquals(listOf("Back ", "to ", "know"), line.backgroundWords?.map { it.text })
        assertEquals(141720L, line.backgroundWords?.first()?.startMs)
        assertEquals("Back to know", line.backgroundText)
        assertEquals("calling back know (Back to know)", line.textWithBackground)

        val background = line.backgroundLine()
        assertEquals(141720L, background?.timestampMs)
        assertEquals(143809L, background?.endMs)
        assertEquals("Back to know", background?.text)
    }

    @Test
    fun `a line of only backing vocals becomes an ordinary line`() {
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="10.000" end="12.000"><span ttm:role="x-bg"><span begin="10.000" end="11.000">(Oh</span> <span begin="11.000" end="12.000">oh)</span></span></p></div></body></tt>"""

        val line = TtmlParser.parse(ttml).single()

        assertEquals("Oh oh", line.text)
        assertEquals(2, line.words?.size)
        assertNull(line.backgroundWords)
    }

    @Test
    fun `parses standard ttml with lines and spans`() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="00:15.30" end="00:18.40">
                    <span begin="00:15.30" end="00:16.10">Never </span>
                    <span begin="00:16.10" end="00:16.80">gonna </span>
                    <span begin="00:16.80" end="00:17.50">give </span>
                    <span begin="00:17.50" end="00:18.40">you up</span>
                  </p>
                  <p begin="00:19.00">
                    <span>Never gonna let you down</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val lines = TtmlParser.parse(ttml)
        assertEquals(2, lines.size)

        val line1 = lines[0]
        assertEquals(15300L, line1.timestampMs)
        assertEquals("Never gonna give you up", line1.text)
        assertNotNull(line1.words)
        assertEquals(4, line1.words?.size)
        assertEquals("Never ", line1.words?.get(0)?.text)
        assertEquals(15300L, line1.words?.get(0)?.startMs)
        assertEquals(16100L, line1.words?.get(0)?.endMs)

        val line2 = lines[1]
        assertEquals(19000L, line2.timestampMs)
        assertEquals("Never gonna let you down", line2.text)
    }

    @Test
    fun `parses timestamp formats accurately`() {
        assertEquals(83456L, TtmlParser.parseTimestampMs("01:23.456"))
        assertEquals(3661200L, TtmlParser.parseTimestampMs("01:01:01.200"))
        assertEquals(12340L, TtmlParser.parseTimestampMs("12.34s"))
        assertNull(TtmlParser.parseTimestampMs(""))
    }
}
