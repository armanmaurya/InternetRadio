package com.armanmaurya.internetradio.core.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFormatUtilsTest {

    private fun fromBytes(vararg bytes: Int) =
        AudioFormatUtils.audioFormatFromMagicBytes(ByteArray(bytes.size) { bytes[it].toByte() })

    @Test
    fun `the first bytes tell the format`() {
        assertEquals(AudioFormat.FLAC, fromBytes(0x66, 0x4C, 0x61, 0x43))
        assertEquals(AudioFormat.OGG, fromBytes(0x4F, 0x67, 0x67, 0x53))
        for (second in listOf(0xF0, 0xF1, 0xF8, 0xF9)) assertEquals(AudioFormat.AAC, fromBytes(0xFF, second, 0x50, 0x80))
        for (second in listOf(0xFB, 0xFA, 0xF3, 0xF2, 0xE3)) assertEquals(AudioFormat.MP3, fromBytes(0xFF, second, 0x90, 0x44))
    }

    @Test
    fun `the server tells when the stream starts in the middle of a frame`() {
        assertEquals(AudioFormat.UNKNOWN, fromBytes(0x1B, 0x2E, 0x59, 0x93))
        assertEquals(AudioFormat.MP3, AudioFormatUtils.audioFormatFromContentType("audio/mpeg"))
        assertEquals(AudioFormat.AAC, AudioFormatUtils.audioFormatFromContentType("audio/aacp"))
        assertEquals(AudioFormat.OGG, AudioFormatUtils.audioFormatFromContentType("application/ogg"))
        assertEquals(AudioFormat.UNKNOWN, AudioFormatUtils.audioFormatFromContentType(""))
    }
}
