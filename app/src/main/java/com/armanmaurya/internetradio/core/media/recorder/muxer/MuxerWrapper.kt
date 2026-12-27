package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi

/**
 * Saves a recording, choosing the kind of file that fits the audio.
 *
 * A station can change to audio that can't go on in the same file. Then there is a new one, or an
 * earlier one that it fits, so that a station that switches back and forth leaves only a few files.
 */
@OptIn(UnstableApi::class)
internal class MuxerWrapper(
    private val outputFactory: SeekableMuxerOutput.Factory,
    private val muxerFactories: List<Muxer.Factory> = listOf(Mp3Muxer, AacMuxer, FlacMuxer, OggMuxer, Mp4Muxer),
    private val listener: Listener
) {
    fun interface Listener {
        /** The audio goes into [output] from now on. */
        fun onOutputChanged(output: SeekableMuxerOutput)
    }

    private class OpenFile(val muxer: Muxer, val output: SeekableMuxerOutput)

    /** The last one is in use. */
    private val files = ArrayDeque<OpenFile>()
    private var closedFilesUs = 0L
    private var closedFilesSize = 0L
    private var currentFormat: Format? = null

    /** How much audio there is in all files together. */
    val durationUs: Long get() = closedFilesUs + files.sumOf { it.muxer.durationUs }

    /** How large all files are together. */
    val size: Long get() = closedFilesSize + files.sumOf { it.output.size }

    /** Where in the current file the next audio goes. */
    val positionUs: Long get() = files.lastOrNull()?.muxer?.durationUs ?: 0L

    /** Adds [data], which is one frame of audio in [format]. */
    suspend fun writeSampleData(format: Format, data: ByteArray) {
        if (format !== currentFormat) {
            selectFile(format)
            currentFormat = format
        }
        files.last().muxer.writeSampleData(format, data)
    }

    suspend fun close() {
        while (files.isNotEmpty()) close(files.removeFirst())
    }

    private suspend fun selectFile(format: Format) {
        val file = files.find { it.muxer.canContinueWith(format) } ?: open(format)
        if (file === files.lastOrNull()) return
        files.remove(file)
        files.addLast(file)
        listener.onOutputChanged(file.output)
    }

    private suspend fun open(format: Format): OpenFile {
        for (factory in muxerFactories) {
            val extension = factory.getFileExtension(format) ?: continue
            if (files.size == MAX_OPEN_FILES) close(files.removeFirst())
            val output = outputFactory.create(extension)
            try {
                return OpenFile(factory.create(format, output), output)
            } catch (e: MuxerException) {
                output.discard()
                throw e
            }
        }
        throw MuxerException(MuxerException.ErrorCode.UNSUPPORTED_FORMAT)
    }

    private suspend fun close(file: OpenFile) {
        closedFilesUs += file.muxer.durationUs
        closedFilesSize += file.output.size
        try {
            file.muxer.close()
        } catch (_: MuxerException) {
            // What was saved before is still good
        }
        if (file.muxer.durationUs > 0) file.output.finish() else file.output.discard()
    }

    private companion object {
        const val MAX_OPEN_FILES = 4
    }
}
