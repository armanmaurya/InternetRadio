package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi

/** Puts audio into one file. The audio stays exactly as the station sent it; only what is around it is new. */
@OptIn(UnstableApi::class)
internal interface Muxer {
    /** How much audio has been written. */
    val durationUs: Long

    /** Whether audio in [format] can go on in this file. */
    fun canContinueWith(format: Format): Boolean

    /** Adds [data], which is one frame of audio in [format]. */
    fun writeSampleData(format: Format, data: ByteArray)

    /** Writes what is left to write. The file itself is closed by whoever opened it. */
    fun close()

    interface Factory {
        /** What the names of its files end with, or null if they can't hold audio in [format]. */
        fun getFileExtension(format: Format): String?

        fun create(format: Format, output: SeekableMuxerOutput): Muxer
    }
}
