package com.armanmaurya.internetradio.core.media.recorder.muxer

/** The audio can't be saved. Unlike for a lost connection, trying again wouldn't help. */
internal class MuxerException(val errorCode: ErrorCode, cause: Throwable? = null) : Exception(errorCode.name, cause) {
    enum class ErrorCode {
        /** There is no file format for this audio. */
        UNSUPPORTED_FORMAT,

        /** Such as when the storage is full. */
        WRITE_FAILED,

        /** Someone deleted the file while it was being written. */
        FILE_DELETED
    }
}
