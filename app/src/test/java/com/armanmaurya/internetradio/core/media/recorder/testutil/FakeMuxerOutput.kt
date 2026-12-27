package com.armanmaurya.internetradio.core.media.recorder.testutil

import com.armanmaurya.internetradio.core.media.recorder.muxer.MuxerException
import com.armanmaurya.internetradio.core.media.recorder.muxer.SeekableMuxerOutput

/** A file in memory. */
internal class FakeMuxerOutput(val extension: String, override val fileName: String = "file.$extension") : SeekableMuxerOutput {
    var bytes = ByteArray(0)
        private set
    var isFinished = false
        private set
    var isDiscarded = false
        private set
    /** Like a storage that gets full. */
    var capacity = Long.MAX_VALUE

    override val folderName = "folder"
    override val size: Long get() = bytes.size.toLong()

    override fun write(data: ByteArray) {
        check(!isFinished && !isDiscarded)
        if (size + data.size > capacity) throw MuxerException(MuxerException.ErrorCode.WRITE_FAILED)
        bytes += data
    }

    override fun overwrite(position: Long, data: ByteArray) {
        check(!isFinished && !isDiscarded)
        require(position + data.size <= size)
        data.copyInto(bytes, position.toInt())
    }

    override suspend fun finish() { isFinished = true }
    override suspend fun discard() { isDiscarded = true }

    /** Keeps all the files it created. */
    class Factory : SeekableMuxerOutput.Factory {
        val outputs = mutableListOf<FakeMuxerOutput>()
        var capacity = Long.MAX_VALUE

        override suspend fun create(fileExtension: String): SeekableMuxerOutput =
            FakeMuxerOutput(fileExtension, "file${outputs.size}.$fileExtension").also {
                it.capacity = capacity
                outputs += it
            }
    }
}
