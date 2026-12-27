package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil
import androidx.media3.common.util.Util
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.EncryptionKey
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import java.math.BigInteger

/** Reads the lists that HLS stations send. */
@OptIn(UnstableApi::class)
internal object HlsPlaylistParser {
    private const val HEADER = "#EXTM3U"
    private const val VARIANT = "#EXT-X-STREAM-INF:"
    private const val RENDITION = "#EXT-X-MEDIA:"
    private const val TARGET_DURATION = "#EXT-X-TARGETDURATION:"
    private const val MEDIA_SEQUENCE = "#EXT-X-MEDIA-SEQUENCE:"
    private const val SEGMENT = "#EXTINF:"
    private const val BYTE_RANGE = "#EXT-X-BYTERANGE:"
    private const val DATE_TIME = "#EXT-X-PROGRAM-DATE-TIME:"
    private const val INITIALIZATION = "#EXT-X-MAP:"
    private const val KEY = "#EXT-X-KEY:"
    private const val DISCONTINUITY = "#EXT-X-DISCONTINUITY"
    private const val GAP = "#EXT-X-GAP"
    private const val END = "#EXT-X-ENDLIST"

    private const val DEFAULT_TARGET_DURATION_US = 10_000_000L
    private const val IV_SIZE = 16

    /** Such as `BANDWIDTH=64000,CODECS="mp4a.40.2,avc1"`. */
    private val ATTRIBUTE = Regex("""([A-Z0-9-]+)=("[^"]*"|[^",]*)""")
    private val TITLE = Regex("""title="([^"]*)"""", RegexOption.IGNORE_CASE)
    private val ARTIST = Regex("""artist="([^"]*)"""", RegexOption.IGNORE_CASE)
    private val NOT_A_TITLE = Regex("no desc|live|null|none|[0-9._-]*", RegexOption.IGNORE_CASE)

    fun isMultivariantPlaylist(text: String): Boolean = text.contains(VARIANT)

    /** Reads [text], which was found at [url]. */
    fun parseMultivariantPlaylist(url: String, text: String): HlsMultivariantPlaylist {
        val variants = mutableListOf<HlsMultivariantPlaylist.Variant>()
        val audios = mutableListOf<HlsMultivariantPlaylist.Rendition>()
        var variant: Map<String, String>? = null
        for (line in linesOf(text)) {
            when {
                line.startsWith(VARIANT) -> variant = attributesOf(line)
                line.startsWith(RENDITION) -> {
                    val rendition = attributesOf(line)
                    if (rendition["TYPE"] == "AUDIO") {
                        audios += HlsMultivariantPlaylist.Rendition(
                            url = rendition["URI"]?.let { UriUtil.resolve(url, it) },
                            groupId = rendition["GROUP-ID"],
                            isDefault = rendition["DEFAULT"] == "YES"
                        )
                    }
                }
                line.startsWith("#") -> Unit
                variant != null -> {
                    variants += HlsMultivariantPlaylist.Variant(
                        url = UriUtil.resolve(url, line),
                        bandwidth = variant["BANDWIDTH"]?.toIntOrNull() ?: 0,
                        codecs = variant["CODECS"],
                        audioGroupId = variant["AUDIO"]
                    )
                    variant = null
                }
            }
        }
        return HlsMultivariantPlaylist(variants, audios)
    }

    /** Reads [text], which was found at [url]. */
    fun parseMediaPlaylist(url: String, text: String): HlsMediaPlaylist {
        val segments = mutableListOf<Segment>()
        var targetDurationUs = DEFAULT_TARGET_DURATION_US
        var mediaSequence = 0L
        var hasEndTag = false

        // These stay the same until the list says otherwise
        var initialization: Segment? = null
        val keys = mutableListOf<Map<String, String>>()
        var isAfterKey = false

        // This goes on with the time
        var dateTimeUs: Long? = null

        // These are about the next piece only
        var info: String? = null
        var byteRange: String? = null
        var isDiscontinuity = false
        var hasGapTag = false

        for (line in linesOf(text)) {
            if (!line.startsWith(KEY)) isAfterKey = false
            val value = line.substringAfter(":")
            when {
                line.startsWith(TARGET_DURATION) -> targetDurationUs = durationUs(value) ?: DEFAULT_TARGET_DURATION_US
                line.startsWith(MEDIA_SEQUENCE) -> mediaSequence = value.toLongOrNull() ?: 0L
                line.startsWith(KEY) -> {
                    // Several in a row are the same key, for different kinds of players
                    if (!isAfterKey) keys.clear()
                    keys += attributesOf(line)
                    isAfterKey = true
                }
                line.startsWith(INITIALIZATION) -> {
                    val attributes = attributesOf(line)
                    val address = UriUtil.resolve(url, attributes["URI"].orEmpty())
                    initialization = Segment(dataSpec(address, attributes["BYTERANGE"], null), encryptionKey(url, keys, mediaSequence))
                }
                line.startsWith(SEGMENT) -> info = value
                line.startsWith(BYTE_RANGE) -> byteRange = value
                line.startsWith(DATE_TIME) -> dateTimeUs = dateTimeUs(value)
                line == DISCONTINUITY -> isDiscontinuity = true
                line == GAP -> hasGapTag = true
                line == END -> hasEndTag = true
                line.startsWith("#") -> Unit
                info != null -> {
                    val durationUs = durationUs(info.substringBefore(",")) ?: targetDurationUs
                    segments += Segment(
                        dataSpec = dataSpec(UriUtil.resolve(url, line), byteRange, segments.lastOrNull()?.dataSpec),
                        encryptionKey = encryptionKey(url, keys, mediaSequence),
                        mediaSequence = mediaSequence++,
                        durationUs = durationUs,
                        dateTimeUs = dateTimeUs,
                        title = title(info.substringAfter(",", "")),
                        initializationSegment = initialization,
                        isDiscontinuity = isDiscontinuity,
                        hasGapTag = hasGapTag
                    )
                    dateTimeUs = dateTimeUs?.plus(durationUs)
                    info = null
                    byteRange = null
                    isDiscontinuity = false
                    hasGapTag = false
                }
            }
        }
        return HlsMediaPlaylist(targetDurationUs, segments, hasEndTag)
    }

    private fun linesOf(text: String): List<String> {
        val lines = text.removePrefix("\uFEFF").lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.firstOrNull()?.startsWith(HEADER) != true) {
            throw ParserException.createForMalformedManifest("It isn't a playlist", null)
        }
        return lines
    }

    private fun attributesOf(line: String): Map<String, String> =
        ATTRIBUTE.findAll(line.substringAfter(":")).associate { it.groupValues[1] to it.groupValues[2].trim('"') }

    private fun durationUs(seconds: String): Long? =
        seconds.trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * C.MICROS_PER_SECOND).toLong() }

    private fun dateTimeUs(text: String): Long? = try {
        Util.msToUs(Util.parseXsDateTime(text))
    } catch (_: ParserException) {
        null
    }

    /** [byteRange] is like `size@position`. Without a position it goes on where [previous] ended. */
    private fun dataSpec(url: String, byteRange: String?, previous: DataSpec?): DataSpec {
        val length = byteRange?.substringBefore("@")?.trim()?.toLongOrNull() ?: return DataSpec(url)
        val position = byteRange.substringAfter("@", "").trim().toLongOrNull()
            ?: previous?.takeIf { it.url == url }?.length?.let { previous.position + it }
            ?: 0L
        return DataSpec(url, position, length)
    }

    private fun encryptionKey(url: String, keys: List<Map<String, String>>, mediaSequence: Long): EncryptionKey? {
        if (keys.all { it["METHOD"] == "NONE" }) return null
        val key = keys.find { it["METHOD"] == "AES-128" && it["KEYFORMAT"] in listOf(null, "identity") }
            ?: throw ParserException.createForManifestWithUnsupportedFeature("The audio is encrypted with ${keys.last()["METHOD"]}", null)
        val iv = key["IV"]?.drop(2)?.toBigIntegerOrNull(16) ?: mediaSequence.toBigInteger()
        return EncryptionKey(UriUtil.resolve(url, key["URI"].orEmpty()), iv.toIv())
    }

    private fun BigInteger.toIv(): ByteArray {
        val bytes = toByteArray().takeLast(IV_SIZE)
        return ByteArray(IV_SIZE - bytes.size) + bytes
    }

    /** Some stations write the song here, and others all kinds of things. */
    private fun title(text: String): String? {
        if (text.contains("title=", ignoreCase = true)) {
            val song = TITLE.find(text)?.groupValues?.get(1)?.trim()
            val artist = ARTIST.find(text)?.groupValues?.get(1)?.trim()
            return if (song.isNullOrEmpty()) null else if (artist.isNullOrEmpty()) song else "$artist - $song"
        }
        return text.trim().trim('"', '\'').takeUnless(NOT_A_TITLE::matches)
    }
}
