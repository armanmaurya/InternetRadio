package com.armanmaurya.internetradio.core.media.recorder

import android.content.Context
import com.armanmaurya.internetradio.core.media.prober.parser.PlaylistResolver
import com.armanmaurya.internetradio.core.media.recorder.backend.DirectStreamRecorder
import com.armanmaurya.internetradio.core.media.recorder.backend.HlsStreamRecorder
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import com.armanmaurya.internetradio.core.utils.AudioFormatUtils
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

interface StreamRecorder {
    suspend fun record(
        config: RecordingConfig,
        onBytesWritten: (bytes: Long) -> Unit,
        onFileOpened: (stationFolderName: String, fileName: String) -> Unit = { _, _ -> },
        onTrackMetadata: (rawTrack: String, audioOffsetMs: Long) -> Unit = { _, _ -> },
        onAudioProgress: (audioDurationMs: Long) -> Unit = {},
        onReconnectingStateChanged: (Boolean) -> Unit = {}
    )
}

@Singleton
class DefaultStreamRecorder @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val fileSystemFacade: FileSystemFacade,
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : StreamRecorder {

    private val recordingHttpClient = okHttpClient.newBuilder()
        // A dead connection can stay open without a word; quiet stations still send something every 15 s or so
        .readTimeout(30, TimeUnit.SECONDS)
        .cache(null)
        .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
        .build()

    override suspend fun record(
        config: RecordingConfig,
        onBytesWritten: (bytes: Long) -> Unit,
        onFileOpened: (stationFolderName: String, fileName: String) -> Unit,
        onTrackMetadata: (rawTrack: String, audioOffsetMs: Long) -> Unit,
        onAudioProgress: (audioDurationMs: Long) -> Unit,
        onReconnectingStateChanged: (Boolean) -> Unit
    ) {
        val resolvedConfig = if (PlaylistResolver.isPlaylistUrl(config.url)) {
            val resolved = withContext(Dispatchers.IO) {
                PlaylistResolver.resolve(config.url, okHttpClient)
            }
            if (resolved != null && resolved.streamUrl.isNotBlank()) {
                config.copy(url = resolved.streamUrl)
            } else {
                config
            }
        } else {
            config
        }

        val timeFormat = settingsRepository.appPreferencesFlow.first().recordingTimeFormat
        val sink = RecordingSink(fileSystemFacade, resolvedConfig.title, context, timeFormat, resolvedConfig.fileNamePrefix)

        val connection = AtomicReference<Call>()
        val client = recordingHttpClient.newBuilder()
            .addInterceptor { chain ->
                connection.set(chain.call())
                chain.proceed(chain.request())
            }
            .build()
        try {
            coroutineScope {
                // Reading waits for the station, which may have gone silent; stopping shouldn't have to
                val onStop = launch {
                    try { awaitCancellation() } finally { connection.get()?.cancel() }
                }
                if (isHlsUrl(resolvedConfig.url)) {
                    HlsStreamRecorder(client).record(
                        config = resolvedConfig,
                        sink = sink,
                        onBytesWritten = onBytesWritten,
                        onFileOpened = onFileOpened,
                        onTrackMetadata = onTrackMetadata,
                        onAudioProgress = onAudioProgress,
                        onReconnectingStateChanged = onReconnectingStateChanged
                    )
                } else {
                    DirectStreamRecorder(
                        okHttpClient = client,
                        onHlsDetected = { hlsConfig ->
                            HlsStreamRecorder(client).record(
                                config = hlsConfig,
                                sink = sink,
                                onBytesWritten = onBytesWritten,
                                onFileOpened = onFileOpened,
                                onTrackMetadata = onTrackMetadata,
                                onAudioProgress = onAudioProgress,
                                onReconnectingStateChanged = onReconnectingStateChanged
                            )
                        }
                    ).record(
                        config = resolvedConfig,
                        sink = sink,
                        onBytesWritten = onBytesWritten,
                        onFileOpened = onFileOpened,
                        onTrackMetadata = onTrackMetadata,
                        onAudioProgress = onAudioProgress,
                        onReconnectingStateChanged = onReconnectingStateChanged
                    )
                }
                onStop.cancel()
            }
        } finally {
            sink.close()
        }
    }

    companion object {
        fun isHlsUrl(url: String): Boolean = AudioFormatUtils.isHlsUrl(url)
    }
}
