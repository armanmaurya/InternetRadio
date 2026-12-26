package com.armanmaurya.internetradio.core.media.recorder.backend

/** Gives the audio in a file its times: from 0:00 on, with the length where players look for it. */
internal interface AudioClock {
    /** What the file has to start with. */
    val fileStart: ByteArray

    /** How much audio there is so far. */
    val positionMs: Long

    /** [frame] as it goes into the file, or null if it's damaged. */
    fun add(frame: ByteArray): ByteArray?

    /** The length so far and where it goes in the file, or null if the format has no place for it. */
    fun lengthUpdate(): Pair<Long, ByteArray>?
}
