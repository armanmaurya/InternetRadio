package com.armanmaurya.internetradio.core.media.recorder

/** Why a recording ended although nobody stopped it. What there was before is saved. */
class RecordingException(val errorCode: ErrorCode, cause: Throwable) : Exception(errorCode.name, cause) {
    enum class ErrorCode {
        /** The station couldn't be reached for longer than the user wants to wait. */
        CONNECTION_FAILED,

        /** What the station sends can't be recorded. */
        UNSUPPORTED_STREAM,

        /** The file can't be written, such as when the storage is full. */
        WRITE_FAILED,

        /** Someone deleted the file while it was being written. */
        FILE_DELETED
    }
}
