package com.armanmaurya.internetradio.core.media.recorder.backend

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.flac.FlacExtractor
import com.armanmaurya.internetradio.core.media.recorder.RecorderException
import java.io.InputStream
import java.io.OutputStream

/** Saves a plain FLAC stream frame by frame, so it stays one good file when the connection drops. */
@OptIn(UnstableApi::class)
internal class FlacStreamCopier(
    private val output: OutputStream,
    private val overwrite: (position: Long, bytes: ByteArray) -> Unit
) : StreamCopier {
    private var clock: FlacClock? = null

    override val positionMs: Long get() = clock?.positionMs ?: 0L

    override fun copy(input: InputStream, isActive: () -> Boolean, onWritten: (bytes: Int) -> Unit) {
        val audio = AudioOutput(
            onFormat = { format -> format.initializationData.firstOrNull()?.let { start(it, onWritten) } },
            onFrame = { frame ->
                val clock = clock
                clock?.add(frame)?.let {
                    output.write(it)
                    val (position, length) = clock.lengthUpdate()
                    overwrite(position, length)
                    onWritten(it.size)
                }
            }
        )
        val extractor = FlacExtractor()
        extractor.init(audio)
        val extractorInput = DefaultExtractorInput(input::read, 0, C.LENGTH_UNSET.toLong())
        val seek = PositionHolder()
        while (isActive()) {
            if (extractor.read(extractorInput, seek) != Extractor.RESULT_CONTINUE) return
        }
    }

    private fun start(header: ByteArray, onWritten: (Int) -> Unit) {
        val current = clock
        if (current == null) {
            clock = FlacClock.create(header)?.also {
                output.write(it.fileStart)
                onWritten(it.fileStart.size)
            }
        } else if (!current.canContinueWith(header)) {
            throw RecorderException.AudioChangedException("new FLAC settings")
        }
    }
}
