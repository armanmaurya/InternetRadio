package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi

/**
 * Writes MP4 files, for audio that plain files can't hold because its frames don't say what they
 * are: xHE-AAC.
 *
 * A normal MP4 file has a table of all its frames, which can only be written at the end, and is
 * useless without it. So the file grows in parts that are complete by themselves. Players can read
 * those too, but not jump in them, so closing the file adds the table after all, and puts one box
 * around everything before it, in which players don't look. OBS records like this too.
 */
@OptIn(UnstableApi::class)
internal class Mp4Muxer private constructor(
    private val format: Format,
    private val setup: XheAacSetup,
    private val output: SeekableMuxerOutput
) : Muxer {
    private val boxes = Mp4Boxes(format, setup)
    private val table = Mp4SampleTable(setup)

    /** The frames that aren't in the file yet. */
    private val part = ArrayList<ByteArray>()
    private var partCount = 0
    private var frameCount = 0L

    init {
        output.write(boxes.start)
    }

    override val durationUs: Long get() = frameCount * setup.samplesPerFrame * C.MICROS_PER_SECOND / format.sampleRate

    override fun canContinueWith(format: Format) = getFileExtension(format) != null &&
        format.sampleRate == this.format.sampleRate &&
        format.initializationData.first().contentEquals(this.format.initializationData.first())

    override fun writeSampleData(format: Format, data: ByteArray) {
        if (data.isEmpty()) return
        part += data
        frameCount++
        if (part.size * setup.samplesPerFrame >= format.sampleRate * SECONDS_PER_PART) writePart()
    }

    override fun close() {
        writePart()
        val end = output.size
        output.write(boxes.movie(table))
        output.overwrite(boxes.placeholderPosition, boxes.hiddenHeader(end - boxes.placeholderPosition))
    }

    private fun writePart() {
        if (part.isEmpty()) return
        // If the storage is full, closing the file mustn't write them again
        val frames = part.toList()
        part.clear()
        output.write(boxes.partHeader(++partCount, table.frameCount, frames))
        val position = output.size
        frames.forEach(output::write)
        table.add(frames, position)
        output.overwrite(boxes.durationPosition, boxes.duration(table.frameCount))
    }

    companion object Factory : Muxer.Factory {
        private const val SECONDS_PER_PART = 1

        override fun getFileExtension(format: Format): String? =
            "m4a".takeIf { format.sampleRate > 0 && XheAacSetup.create(format) != null }

        override fun create(format: Format, output: SeekableMuxerOutput): Muxer =
            Mp4Muxer(format, checkNotNull(XheAacSetup.create(format)), output)
    }
}
