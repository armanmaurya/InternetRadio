package com.armanmaurya.internetradio.core.media.recorder

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.STREAM_USER_AGENT
import com.armanmaurya.internetradio.core.media.recorder.RecordingException.ErrorCode
import com.armanmaurya.internetradio.core.media.recorder.datasource.OkHttpDataSource
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioTrackOutput
import com.armanmaurya.internetradio.core.media.recorder.muxer.MediaStoreMuxerOutput
import com.armanmaurya.internetradio.core.media.recorder.muxer.MuxerException
import com.armanmaurya.internetradio.core.media.recorder.muxer.MuxerWrapper
import com.armanmaurya.internetradio.core.media.recorder.muxer.SeekableMuxerOutput
import com.armanmaurya.internetradio.core.media.recorder.upstream.DefaultLoadErrorHandlingPolicy
import com.armanmaurya.internetradio.core.media.recorder.upstream.LoadErrorHandlingPolicy
import com.armanmaurya.internetradio.core.media.recorder.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import kotlin.time.TimeSource

/** Goes on after every lost connection, so that all of a station's audio gets into one recording. */
class DefaultStreamRecorder(
    private val okHttpClient: OkHttpClient,
    private val fileSystem: FileSystemFacade,
    private val context: Context,
    /** A lost connection can stay open without a word, but stations hardly ever pause for more than 10 s. */
    private val readTimeoutMs: Long = 30_000L,
    private val deletionCheckMs: Long = 10_000L
) : StreamRecorder {

    override suspend fun record(request: RecordingRequest, listener: StreamRecorder.Listener) = withContext(Dispatchers.IO) {
        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient, STREAM_USER_AGENT, readTimeoutMs)
        val task = Task(
            request.url,
            StreamResolver(dataSourceFactory),
            DefaultRecorderFactory(dataSourceFactory),
            DefaultLoadErrorHandlingPolicy(request.maxRetryDurationMs),
            MediaStoreMuxerOutput.Factory(fileSystem, context, request.title, request.fileNamePrefix, request.timeFormat, deletionCheckMs),
            listener
        )
        // Reading waits for the station, which may have gone silent. Stopping shouldn't have to
        val release = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { dataSourceFactory.release() }
        }
        try {
            task.run()
        } finally {
            withContext(NonCancellable) { task.close() }
            release.cancel()
        }
    }

    /** One recording. */
    @OptIn(UnstableApi::class)
    private class Task(
        private val url: String,
        private val streamResolver: StreamResolver,
        private val recorderFactory: RecorderFactory,
        private val loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
        muxerOutputFactory: SeekableMuxerOutput.Factory,
        private val listener: StreamRecorder.Listener
    ) : AudioTrackOutput.Listener, MuxerWrapper.Listener {
        private val muxer = MuxerWrapper(muxerOutputFactory, listener = this)

        /** One for each kind of stream, as they remember where they were. */
        private val recorders = mutableMapOf<Int, Recorder>()

        private var isReconnecting = false
        private var lastSampleTime = TimeSource.Monotonic.markNow()
        private var errorCount = 0
        private var errorPositionUs = 0L

        private var title: String? = null
        private var isTitleNew = false
        private var samplePositionUs = 0L

        suspend fun run() {
            try {
                while (true) {
                    try {
                        val stream = streamResolver.resolve(url)
                        recorders.getOrPut(stream.contentType) { recorderFactory.createRecorder(stream.contentType) }.record(stream, this)
                        return
                    } catch (e: IOException) {
                        // Stopping ends the connection too
                        currentCoroutineContext().ensureActive()
                        waitForRetry(e)
                    }
                }
            } catch (e: MuxerException) {
                throw RecordingException(
                    when (e.errorCode) {
                        MuxerException.ErrorCode.UNSUPPORTED_FORMAT -> ErrorCode.UNSUPPORTED_STREAM
                        MuxerException.ErrorCode.WRITE_FAILED -> ErrorCode.WRITE_FAILED
                        MuxerException.ErrorCode.FILE_DELETED -> ErrorCode.FILE_DELETED
                    },
                    e
                )
            }
        }

        suspend fun close() = muxer.close()

        private suspend fun waitForRetry(error: IOException) {
            // A station that only sends a little each time isn't really back
            if (muxer.durationUs - errorPositionUs > MIN_STABLE_DURATION_US) errorCount = 0
            errorPositionUs = muxer.durationUs
            val info = LoadErrorInfo(error, ++errorCount, lastSampleTime.elapsedNow().inWholeMilliseconds)
            val delayMs = loadErrorHandlingPolicy.getRetryDelayMsFor(info)
                ?: throw RecordingException(if (error is ParserException) ErrorCode.UNSUPPORTED_STREAM else ErrorCode.CONNECTION_FAILED, error)
            setIsReconnecting(true)
            delay(delayMs)
        }

        private fun setIsReconnecting(isReconnecting: Boolean) {
            if (this.isReconnecting == isReconnecting) return
            this.isReconnecting = isReconnecting
            listener.onIsReconnectingChanged(isReconnecting)
        }

        override suspend fun onSampleData(format: Format, data: ByteArray) {
            samplePositionUs = muxer.positionUs
            muxer.writeSampleData(format, data)
            lastSampleTime = TimeSource.Monotonic.markNow()
            setIsReconnecting(false)
            if (isTitleNew) {
                isTitleNew = false
                title?.let { listener.onTitleChanged(it, samplePositionUs / 1_000) }
            }
            listener.onProgress(muxer.durationUs / 1_000, muxer.size)
        }

        /** It's only told once there is audio that belongs to it, as that can be in a new file. */
        override suspend fun onTitle(title: String) {
            if (title == this.title) return
            this.title = title
            isTitleNew = true
        }

        override fun onOutputChanged(output: SeekableMuxerOutput) {
            samplePositionUs = muxer.positionUs
            isTitleNew = true
            listener.onFileOpened(output.folderName, output.fileName)
        }
    }

    private companion object {
        const val MIN_STABLE_DURATION_US = 10_000_000L
    }
}
