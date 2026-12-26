package com.armanmaurya.internetradio.core.media.recorder.backend

import com.armanmaurya.internetradio.core.media.recorder.RecordingConfig
import com.armanmaurya.internetradio.core.media.recorder.RecordingSink
import com.armanmaurya.internetradio.core.media.recorder.RecorderException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URI
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class HlsStreamRecorder(
    private val okHttpClient: OkHttpClient
) {

    suspend fun record(
        config: RecordingConfig,
        sink: RecordingSink,
        onBytesWritten: (bytes: Long) -> Unit,
        onFileOpened: (stationFolderName: String, fileName: String) -> Unit = { _, _ -> },
        onTrackMetadata: (rawTrack: String, audioOffsetMs: Long) -> Unit = { _, _ -> },
        onAudioProgress: (audioDurationMs: Long) -> Unit = {},
        onReconnectingStateChanged: (Boolean) -> Unit = {}
    ) {
        var playlist = openStation(config)
            ?: throw RecorderException.StreamConnectionException(config.url, Exception("Failed to fetch HLS playlist"))

        var lastSequence = -1L
        val firstSegment = try {
            HlsPlaylistParser.parse(playlist.text, playlist.baseUrl).segments.lastOrNull()
        } catch (e: Exception) {
            throw RecorderException.PlaylistParseException("Failed to parse initial HLS playlist", e)
        } ?: throw RecorderException.StreamConnectionException(config.url, Exception("The HLS playlist is empty"))
        var initUrl = firstSegment.initUrl
        var init = initUrl?.let { url ->
            download(url, config.userAgent)
                ?: throw RecorderException.StreamConnectionException(url, Exception("Failed to fetch the MP4 header"))
        }
        // Its audio decides the kind of file, so it's needed before there is one
        var firstPiece: ByteArray? = downloadPiece(firstSegment, config.userAgent)
            ?: throw RecorderException.StreamConnectionException(firstSegment.url, Exception("Failed to fetch the first segment"))
        val copier = firstPiece?.let { HlsAudioCopier.create(init, it) }
        val ext = when {
            copier != null -> copier.extension
            init != null -> "m4a"
            firstSegment.url.contains(".aac") -> "aac"
            else -> "ts"
        }
        val outputStream = sink.open(ext) ?: run {
            throw RecorderException.SinkWriteException("Failed to open output sink for HLS extension: $ext")
        }
        sink.fileName?.let { onFileOpened(sink.safeStationName, it) }

        var totalWritten = 0L
        var accumulatedDurationMs = 0L
        var isReconnecting = false
        var failedSequence = -1L

        try {
            // Without a copier the pieces are saved as they are, which needs the header in front
            (copier?.fileStart ?: init)?.let(outputStream::write)
            while (currentCoroutineContext().isActive) {
                val current = HlsPlaylistParser.parse(playlist.text, playlist.baseUrl)

                // The station started counting again; without this nothing would ever be new
                val newest = current.segments.lastOrNull()?.mediaSequence
                if (newest != null && newest < lastSequence - current.segments.size) lastSequence = -1L

                val newSegs = if (lastSequence < 0) {
                    current.segments.takeLast(1)
                } else {
                    current.segments.filter { it.mediaSequence > lastSequence }
                }

                for (seg in newSegs) {
                    if (!currentCoroutineContext().isActive) break
                    if (seg.initUrl != null && seg.initUrl != initUrl) {
                        // Without it nothing after it can play, so try again on the next round
                        val newInit = download(seg.initUrl, config.userAgent) ?: break
                        // The same one can come back under a new address
                        if (!newInit.contentEquals(init)) {
                            if (copier == null) outputStream.write(newInit)
                            init = newInit
                        }
                        initUrl = seg.initUrl
                    }
                    val bytes = firstPiece ?: downloadPiece(seg, config.userAgent)
                    firstPiece = null
                    if (bytes == null) {
                        // One more round before leaving a gap; it may only be the network
                        if (seg.mediaSequence != failedSequence) {
                            failedSequence = seg.mediaSequence
                            break
                        }
                        lastSequence = seg.mediaSequence
                        continue
                    }
                    val segDurationMs = (seg.durationSeconds * 1000.0).toLong()
                    val trackTitle = HlsPlaylistParser.extractSegmentMetadata(bytes) ?: seg.title
                    if (!trackTitle.isNullOrBlank()) {
                        onTrackMetadata(trackTitle, accumulatedDurationMs)
                    }
                    val audio = try {
                        copier?.copy(init, bytes) ?: bytes
                    } catch (e: RecorderException) {
                        throw e
                    } catch (_: Exception) {
                        lastSequence = seg.mediaSequence
                        continue // A damaged piece
                    }
                    outputStream.write(audio)
                    copier?.lengthUpdate()?.let { (position, length) -> sink.overwrite(position, length) }
                    totalWritten += audio.size
                    accumulatedDurationMs += segDurationMs
                    onAudioProgress(accumulatedDurationMs)
                    onBytesWritten(audio.size.toLong())
                    lastSequence = seg.mediaSequence
                }

                if (!currentCoroutineContext().isActive) break
                delay((current.targetDurationSeconds * 500L).coerceAtLeast(2000L))

                playlist = fetchPlaylist(playlist.url, config.userAgent) ?: run {
                    isReconnecting = true
                    onReconnectingStateChanged(true)
                    attemptHlsReconnect(playlist.url, config)
                } ?: break

                if (isReconnecting) {
                    isReconnecting = false
                    onReconnectingStateChanged(false)
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException || e is RecorderException) throw e
            if (currentCoroutineContext().isActive) {
                throw RecorderException.StreamReadException("HLS segment recording error", e)
            }
        } finally {
            if (isReconnecting) {
                onReconnectingStateChanged(false)
            }
            if (totalWritten > 0) {
                sink.finishFile()
            } else {
                sink.discardFile()
            }
        }
    }

    private suspend fun attemptHlsReconnect(
        playlistUrl: String,
        config: RecordingConfig
    ): Playlist? {
        val startTime = System.currentTimeMillis()
        var currentDelay = config.minRetryDelayMs

        while (currentCoroutineContext().isActive) {
            val elapsed = System.currentTimeMillis() - startTime
            val maxRetry = config.getMaxRetryDuration()
            if (maxRetry >= 0 && elapsed >= maxRetry) {
                return null
            }

            delay(currentDelay)
            if (!currentCoroutineContext().isActive) return null

            // Playlists can expire, so if it's gone, start over from the station's own address
            val playlist = fetchPlaylist(playlistUrl, config.userAgent) ?: openStation(config)
            if (playlist != null) {
                return playlist
            }

            currentDelay = (currentDelay * 2).coerceAtMost(config.maxRetryDelayMs)
        }
        return null
    }

    /** [url] is where to ask for it again, and [baseUrl] where it was found, which its pieces are relative to. */
    private class Playlist(val url: String, val baseUrl: String, val text: String)

    /** The playlist with the pieces. Many stations first send one that lists their qualities. */
    private fun openStation(config: RecordingConfig): Playlist? {
        val playlist = fetchPlaylist(config.url, config.userAgent) ?: return null
        if (!HlsPlaylistParser.isMasterPlaylist(playlist.text)) return playlist
        val variantUrl = HlsPlaylistParser.getHighestQualityVariantUrl(playlist.text, playlist.baseUrl) ?: return playlist
        return fetchPlaylist(variantUrl, config.userAgent)
    }

    private fun fetchPlaylist(url: String, userAgent: String?): Playlist? = request(url, userAgent) { response ->
        // An address can look like a playlist's and give endless audio, or a simple list of other streams
        val isList = response.peekBody(PLAYLIST_START_SIZE).string().contains("#EXTM3U")
        val text = if (isList) response.body.string() else ""
        if (text.contains("#EXT-X-")) Playlist(url, response.request.url.toString(), text) else null
    }

    private suspend fun downloadPiece(segment: HlsPlaylistParser.HlsSegment, userAgent: String?): ByteArray? {
        repeat(DOWNLOAD_TRIES) { attempt ->
            if (attempt > 0) delay(RETRY_DELAY_MS * attempt)
            download(segment.url, userAgent)?.let { decrypt(it, segment, userAgent) }?.let { return it }
        }
        return null
    }

    private fun download(url: String, userAgent: String?): ByteArray? =
        request(url, userAgent) { it.body.bytes() }

    /** What [read] gets from the answer, or null if there is no good one. */
    private fun <T> request(url: String, userAgent: String?, read: (Response) -> T?): T? {
        return try {
            val reqBuilder = Request.Builder().url(url)
            if (!userAgent.isNullOrBlank()) {
                reqBuilder.header("User-Agent", userAgent)
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                // An error page isn't audio
                if (response.isSuccessful && !response.isWebPage) read(response) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private val keys = mutableMapOf<String, ByteArray>()

    /** [piece] as it was before the station encrypted it, if it did. Null without the right key. */
    private fun decrypt(piece: ByteArray, segment: HlsPlaylistParser.HlsSegment, userAgent: String?): ByteArray? {
        val key = segment.key ?: return piece
        val secret = keys[key.url] ?: download(key.url, userAgent)?.also { keys[key.url] = it } ?: return null
        val iv = key.iv ?: ByteBuffer.allocate(16).putLong(8, segment.mediaSequence).array()
        return try {
            Cipher.getInstance("AES/CBC/PKCS5Padding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), IvParameterSpec(iv))
                doFinal(piece)
            }
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private companion object {
        const val PLAYLIST_START_SIZE = 64L
        const val DOWNLOAD_TRIES = 3
        const val RETRY_DELAY_MS = 500L
    }
}

internal object HlsPlaylistParser {
    data class HlsSegment(
        val url: String,
        val mediaSequence: Long,
        val durationSeconds: Double = 10.0,
        val title: String? = null,
        /** For MP4 segments: the header that has to come before them in a file. */
        val initUrl: String? = null,
        val key: HlsKey? = null
    )

    /** How a segment is encrypted. Without an [iv], it is the segment's number. */
    class HlsKey(val url: String, val iv: ByteArray?)

    data class HlsPlaylist(val targetDurationSeconds: Int, val segments: List<HlsSegment>)

    fun parse(content: String, baseUrl: String): HlsPlaylist {
        val lines = content.lines()
        var targetDuration = 10
        var baseSeq = 0L
        var seqOffset = 0L
        val segments = mutableListOf<HlsSegment>()
        var expectSegment = false
        var pendingDuration = 10.0
        var pendingTitle: String? = null
        var initUrl: String? = null
        var key: HlsKey? = null

        for (line in lines) {
            val t = line.trim()
            when {
                t.startsWith("#EXT-X-TARGETDURATION:") ->
                    targetDuration = t.substringAfter(":").toIntOrNull() ?: 10
                t.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    baseSeq = t.substringAfter(":").toLongOrNull() ?: 0L
                t.startsWith("#EXT-X-MAP:") ->
                    initUrl = Regex("URI=\"([^\"]+)\"").find(t)?.groupValues?.get(1)?.let { resolveUrl(it, baseUrl) }
                t.startsWith("#EXT-X-KEY:") ->
                    key = parseKey(t, baseUrl)
                t.startsWith("#EXTINF:") -> {
                    expectSegment = true
                    val afterColon = t.substringAfter(":")
                    val durStr = afterColon.substringBefore(",").trim()
                    pendingDuration = durStr.toDoubleOrNull() ?: targetDuration.toDouble()
                    val rawTitle = if (afterColon.contains(",")) {
                        afterColon.substringAfter(",").trim()
                    } else ""
                    pendingTitle = parseExtInfTitle(rawTitle)
                }
                !t.startsWith("#") && t.isNotBlank() && expectSegment -> {
                    val absUrl = resolveUrl(t, baseUrl)
                    segments.add(HlsSegment(absUrl, baseSeq + seqOffset, pendingDuration, pendingTitle, initUrl, key))
                    seqOffset++
                    expectSegment = false
                    pendingTitle = null
                    pendingDuration = targetDuration.toDouble()
                }
            }
        }
        return HlsPlaylist(targetDuration, segments)
    }

    private fun parseKey(tag: String, baseUrl: String): HlsKey? {
        val method = Regex("METHOD=([^,]+)").find(tag)?.groupValues?.get(1)
        if (method == null || method == "NONE") return null
        val url = Regex("URI=\"([^\"]+)\"").find(tag)?.groupValues?.get(1)
        require(method == "AES-128" && url != null) { "Unsupported encryption: $method" }
        val iv = Regex("IV=0[xX]([0-9a-fA-F]{1,32})").find(tag)?.groupValues?.get(1)
            ?.padStart(32, '0')?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray()
        return HlsKey(resolveUrl(url, baseUrl), iv)
    }

    private fun parseExtInfTitle(raw: String): String? {
        val cleaned = raw.trim().trim('"', '\'')
        if (cleaned.isBlank()) return null
        val lower = cleaned.lowercase()
        if (lower == "no desc" || lower == "live" || lower == "null" || lower == "none") return null
        if (cleaned.all { it.isDigit() || it == '.' || it == '-' || it == '_' }) return null
        // Handle key-value style like title="Song",artist="Artist"
        if (cleaned.contains("title=", ignoreCase = true)) {
            val titleMatch = Regex("""(?i)title="([^"]*)"""").find(cleaned)?.groupValues?.get(1)?.trim()
            val artistMatch = Regex("""(?i)artist="([^"]*)"""").find(cleaned)?.groupValues?.get(1)?.trim()
            return when {
                !artistMatch.isNullOrBlank() && !titleMatch.isNullOrBlank() -> "$artistMatch - $titleMatch"
                !titleMatch.isNullOrBlank() -> titleMatch
                else -> null
            }
        }
        return cleaned
    }

    fun extractSegmentMetadata(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        // Check for ID3v2 header at start of segment or embedded inside MPEG-TS
        val id3Offset = findId3Offset(bytes)
        if (id3Offset < 0) return null

        val slice = if (id3Offset == 0) bytes else bytes.copyOfRange(id3Offset, (id3Offset + 2048).coerceAtMost(bytes.size))
        val (_, parsed) = com.armanmaurya.internetradio.core.media.prober.parser.AudioFrameParser.parseId3v2(slice)
        return parsed.title?.takeIf { it.isNotBlank() }
    }

    private fun findId3Offset(bytes: ByteArray): Int {
        val limit = (bytes.size - 10).coerceAtMost(4096)
        for (i in 0..limit) {
            if (bytes[i] == 'I'.code.toByte() &&
                bytes[i + 1] == 'D'.code.toByte() &&
                bytes[i + 2] == '3'.code.toByte() &&
                (bytes[i + 3].toInt() and 0xFF) in 2..4
            ) {
                return i
            }
        }
        return -1
    }

    fun isMasterPlaylist(content: String): Boolean {
        return content.contains("#EXT-X-STREAM-INF")
    }

    fun getHighestQualityVariantUrl(content: String, baseUrl: String): String? {
        val lines = content.lines()
        var bestUrl: String? = null
        var maxBandwidth = -1
        var currentBandwidth = 0

        for (line in lines) {
            val t = line.trim()
            if (t.startsWith("#EXT-X-STREAM-INF")) {
                val bwMatch = Regex("BANDWIDTH=(\\d+)").find(t)
                currentBandwidth = bwMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            } else if (!t.startsWith("#") && t.isNotBlank() && currentBandwidth >= 0) {
                if (currentBandwidth >= maxBandwidth) {
                    maxBandwidth = currentBandwidth
                    bestUrl = resolveUrl(t, baseUrl)
                }
                currentBandwidth = -1 // Reset after consuming the URI
            }
        }
        return bestUrl
    }

    private fun resolveUrl(path: String, base: String): String {
        return try {
            URI(base).resolve(path).toString()
        } catch (e: Exception) {
            if (path.startsWith("http")) path else {
                val baseDir = base.substringBeforeLast("/")
                "$baseDir/$path"
            }
        }
    }
}
