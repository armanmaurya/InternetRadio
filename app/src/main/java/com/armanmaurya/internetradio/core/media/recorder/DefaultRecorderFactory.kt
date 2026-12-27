package com.armanmaurya.internetradio.core.media.recorder

import androidx.media3.common.C
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.extractor.AudioExtractorsFactory
import com.armanmaurya.internetradio.core.media.recorder.hls.HlsRecorder
import com.armanmaurya.internetradio.core.media.recorder.hls.HlsSegmentExtractor
import com.armanmaurya.internetradio.core.media.recorder.hls.HlsSegmentLoader
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.DefaultHlsPlaylistTracker

internal class DefaultRecorderFactory(private val dataSourceFactory: DataSource.Factory) : RecorderFactory {
    private val extractorsFactory = AudioExtractorsFactory()

    override fun createRecorder(@C.ContentType contentType: Int): Recorder = when (contentType) {
        C.CONTENT_TYPE_HLS -> HlsRecorder(
            DefaultHlsPlaylistTracker(dataSourceFactory),
            HlsSegmentLoader(dataSourceFactory),
            HlsSegmentExtractor(extractorsFactory)
        )
        else -> ProgressiveRecorder(extractorsFactory)
    }
}
