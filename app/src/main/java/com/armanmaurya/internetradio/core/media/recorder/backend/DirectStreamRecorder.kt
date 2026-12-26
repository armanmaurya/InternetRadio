package com.armanmaurya.internetradio.core.media.recorder.backend

import com.armanmaurya.internetradio.core.media.prober.parser.AudioFrameParser
import com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver
import com.armanmaurya.internetradio.core.media.recorder.RecordingConfig
import com.armanmaurya.internetradio.core.media.recorder.RecordingSink
import com.armanmaurya.internetradio.core.media.recorder.RecorderException
import com.armanmaurya.internetradio.core.utils.AudioFormat
import com.armanmaurya.internetradio.core.utils.AudioFormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.InputStream
import java.io.PushbackInputStream

class DirectStreamRecorder(
    private val okHttpClient: OkHttpClient,
    private val onHlsDetected: (suspend (RecordingConfig) -> Unit)? = null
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
        val requestBuilder = Request.Builder()
            .url(config.url)
            .header("Icy-MetaData", "1")
            .header("Connection", "close")

        if (!config.userAgent.isNullOrBlank()) {
            requestBuilder.header("User-Agent", config.userAgent)
        }

        val request = requestBuilder.build()
        val initialResponse = try {
            okHttpClient.newCall(request).execute()
        } catch (e: Exception) {
            throw RecorderException.StreamConnectionException(config.url, e)
        }

        if (!initialResponse.isSuccessful) {
            initialResponse.close()
            throw RecorderException.StreamConnectionException(
                config.url,
                java.io.IOException("HTTP error ${initialResponse.code}: ${initialResponse.message}")
            )
        }

        val contentType = initialResponse.header("Content-Type", "") ?: ""
        if (initialResponse.isWebPage) {
            initialResponse.close()
            throw RecorderException.UnsupportedFormatException(contentType)
        }
        if (PlaylistResolver.isPlaylistContentType(contentType)) {
            val bodyStr = try {
                initialResponse.body.string()
            } catch (_: Exception) {
                null
            } finally {
                initialResponse.close()
            }
            if (!bodyStr.isNullOrBlank()) {
                val resolved = PlaylistResolver.parsePlaylistContent(bodyStr, config.url, okHttpClient)
                if (resolved != null && resolved.streamUrl.isNotBlank() && resolved.streamUrl != config.url) {
                    val updatedConfig = config.copy(url = resolved.streamUrl)
                    if (AudioFormatUtils.isHlsUrl(resolved.streamUrl) && onHlsDetected != null) {
                        onHlsDetected(updatedConfig)
                    } else {
                        record(
                            config = updatedConfig,
                            sink = sink,
                            onBytesWritten = onBytesWritten,
                            onFileOpened = onFileOpened,
                            onTrackMetadata = onTrackMetadata,
                            onAudioProgress = onAudioProgress,
                            onReconnectingStateChanged = onReconnectingStateChanged
                        )
                    }
                    return
                }
            }
            if (AudioFormatUtils.isHlsContentType(contentType) && onHlsDetected != null) {
                onHlsDetected(config)
                return
            }
            throw RecorderException.StreamConnectionException(
                config.url,
                java.io.IOException("Failed to resolve playlist stream")
            )
        }

        if (AudioFormatUtils.isHlsContentType(contentType) && onHlsDetected != null) {
            initialResponse.close()
            onHlsDetected(config)
            return
        }

        val initialIcyBr = initialResponse.header("icy-br")?.toIntOrNull()
        var bitrateKbps = initialIcyBr ?: config.bitrateKbps?.takeIf { it > 0 } ?: 128

        var totalWritten = 0L
        var copier: StreamCopier? = null
        fun positionMs() = copier?.positionMs ?: (totalWritten * 8L / bitrateKbps)

        /** The audio in [response], without the titles and the wrapping some stations add. */
        fun audioIn(response: Response): PushbackInputStream {
            val body = response.body.byteStream()
            val metaInt = response.header("icy-metaint")?.toIntOrNull() ?: 0
            val audio = if (metaInt > 0) {
                IcyDemuxInputStream(body, metaInt, onTrackMetadata = { title -> onTrackMetadata(title, positionMs()) })
            } else {
                body
            }
            return UnwrappedAudioStream.unwrap(PushbackInputStream(audio, PEEK_SIZE))
        }

        val bodyStream = audioIn(initialResponse)
        val magic = bodyStream.peek(4)

        if (magic.decodeToString() == "#EXT" && onHlsDetected != null) {
            initialResponse.close()
            onHlsDetected(config)
            return
        }

        if (initialIcyBr == null && config.bitrateKbps == null) {
            val probeResult = AudioFrameParser.parse(magic)
            if (probeResult.bitrate > 0) {
                bitrateKbps = probeResult.bitrate
            }
        }

        // Live streams often start in the middle of a frame. Then the server can tell, or else the next frame
        val format = AudioFormatUtils.audioFormatFromMagicBytes(magic).takeIf { it != AudioFormat.UNKNOWN }
            ?: AudioFormatUtils.audioFormatFromContentType(contentType).takeIf { it != AudioFormat.UNKNOWN }
            ?: when (AudioFrameParser.parse(bodyStream.peek(PEEK_SIZE)).codec) {
                "MP3", "MP2" -> AudioFormat.MP3
                "AAC", "AAC+" -> AudioFormat.AAC
                else -> AudioFormat.UNKNOWN
            }
        val outputStream = sink.open(format.extension) ?: run {
            initialResponse.close()
            throw RecorderException.SinkWriteException("Failed to open output sink for extension: ${format.extension}")
        }
        sink.fileName?.let { onFileOpened(sink.safeStationName, it) }

        val currentCopier = when (format) {
            AudioFormat.OGG -> OggStreamCopier(outputStream) { title -> onTrackMetadata(title, positionMs()) }
            AudioFormat.FLAC -> FlacStreamCopier(outputStream, sink::overwrite)
            else -> MpegStreamCopier(outputStream, sink::overwrite)
        }.also { copier = it }
        var isReconnecting = false

        var currentStream: InputStream? = bodyStream
        var currentResponse: Response = initialResponse

        try {
            while (currentCoroutineContext().isActive) {
                try {
                    val stream = currentStream ?: audioIn(currentResponse)
                    val context = currentCoroutineContext()
                    currentCopier.copy(stream, isActive = { context.isActive }) { written ->
                        totalWritten += written
                        onAudioProgress(positionMs())
                        onBytesWritten(written.toLong())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RecorderException) {
                    throw e // It can't be saved; reconnecting wouldn't help
                } catch (_: Exception) {
                    // Stream read failed (e.g. network lost or timeout), proceed to reconnect
                }

                if (!currentCoroutineContext().isActive) break

                try { currentResponse.close() } catch (_: Exception) {}

                if (!isReconnecting) {
                    isReconnecting = true
                    onReconnectingStateChanged(true)
                }

                currentResponse = attemptReconnect(request, config) ?: break
                currentStream = null
                currentResponse.header("icy-br")?.toIntOrNull()?.takeIf { it > 0 }?.let { bitrateKbps = it }

                if (isReconnecting) {
                    isReconnecting = false
                    onReconnectingStateChanged(false)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RecorderException) {
            throw e
        } catch (e: Exception) {
            if (currentCoroutineContext().isActive) {
                throw RecorderException.StreamReadException("Stream recording error", e)
            }
        } finally {
            if (isReconnecting) {
                onReconnectingStateChanged(false)
            }
            try { currentResponse.close() } catch (_: Exception) {}
            if (totalWritten > 0) {
                sink.finishFile()
            } else {
                sink.discardFile()
            }
        }
    }

    private suspend fun attemptReconnect(
        request: Request,
        config: RecordingConfig
    ): Response? {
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

            try {
                val resp = okHttpClient.newCall(request).execute()
                if (resp.isSuccessful && !resp.isWebPage) {
                    return resp
                }
                resp.close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Connection failed, retry with backoff
            }

            currentDelay = (currentDelay * 2).coerceAtMost(config.maxRetryDelayMs)
        }
        return null
    }

    private companion object {
        /** Enough for a whole frame of any format, and the start of the one after. */
        const val PEEK_SIZE = 4096
    }
}

/** A web page where audio should be, such as an error page or the sign-in page of a Wi-Fi network. */
internal val Response.isWebPage: Boolean
    get() = body.contentType()?.subtype?.contains("html") == true

/** The next [size] bytes, or fewer at the end of the stream. They stay there to be read. */
internal fun PushbackInputStream.peek(size: Int): ByteArray {
    val bytes = ByteArray(size)
    var count = 0
    while (count < size) {
        val read = read(bytes, count, size - count)
        if (read == -1) break
        count += read
    }
    unread(bytes, 0, count)
    return bytes.copyOf(count)
}
