package com.armanmaurya.internetradio.core.media.recorder

import androidx.media3.common.C

internal fun interface RecorderFactory {
    /** Creates a recorder for one kind of stream. */
    fun createRecorder(@C.ContentType contentType: Int): Recorder
}
