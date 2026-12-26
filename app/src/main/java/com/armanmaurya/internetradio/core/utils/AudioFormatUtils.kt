package com.armanmaurya.internetradio.core.utils

enum class AudioFormat(val extension: String) {
    MP3("mp3"), AAC("aac"), OGG("ogg"), FLAC("flac"), UNKNOWN("aac")
}

object AudioFormatUtils {

    fun isHlsContentType(ct: String): Boolean {
        val c = ct.lowercase()
        return c.contains("mpegurl") || c.contains("m3u")
    }

    fun isHlsUrl(url: String): Boolean {
        return url.contains(".m3u8", ignoreCase = true) || url.contains(".mpd", ignoreCase = true)
    }

    fun audioFormatFromMagicBytes(b: ByteArray): AudioFormat {
        if (b.size < 2) return AudioFormat.UNKNOWN
        return when {
            // OGG: "OggS"
            b.size >= 4 && b[0] == 0x4F.toByte() && b[1] == 0x67.toByte() &&
            b[2] == 0x67.toByte() && b[3] == 0x53.toByte() -> AudioFormat.OGG

            // FLAC: "fLaC"
            b.size >= 4 && b[0] == 0x66.toByte() && b[1] == 0x4C.toByte() &&
            b[2] == 0x61.toByte() && b[3] == 0x43.toByte() -> AudioFormat.FLAC

            // AAC ADTS: FF F0, F1, F8 or F9 (MPEG-4 or 2, with or without a checksum)
            b[0] == 0xFF.toByte() && (b[1].toInt() and 0xF6) == 0xF0 -> AudioFormat.AAC

            // MP3 ID3 header: "ID3"
            b.size >= 3 && b[0] == 0x49.toByte() && b[1] == 0x44.toByte() &&
            b[2] == 0x33.toByte() -> AudioFormat.MP3

            // MP3 sync word: 11 bits set, then a known version, then layer 3
            b[0] == 0xFF.toByte() && (b[1].toInt() and 0xE6) == 0xE2 &&
            (b[1].toInt() and 0x18) != 0x08 -> AudioFormat.MP3

            else -> AudioFormat.UNKNOWN
        }
    }

    fun audioFormatFromContentType(contentType: String): AudioFormat {
        val type = contentType.lowercase()
        return when {
            type.contains("aac") -> AudioFormat.AAC
            type.contains("mpeg") || type.contains("mp3") -> AudioFormat.MP3
            type.contains("ogg") || type.contains("opus") -> AudioFormat.OGG
            else -> AudioFormat.UNKNOWN
        }
    }
}
