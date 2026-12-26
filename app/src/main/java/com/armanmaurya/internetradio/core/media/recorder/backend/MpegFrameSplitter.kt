package com.armanmaurya.internetradio.core.media.recorder.backend

/** Takes the whole MP3, MP2 or AAC frames out of audio that comes in parts, and leaves out anything else. */
internal class MpegFrameSplitter(private val onFrame: (ByteArray) -> Unit) {
    private var data = ByteArray(0)

    /** What every frame has in common, once a few in a row have shown where they start. */
    private var settings: Int? = null

    fun add(part: ByteArray, length: Int = part.size) {
        data += part.copyOf(length)
        var position = 0
        while (true) {
            val header = MpegFrameHeader.read(data, position)
            if (header == null) {
                if (position + MpegFrameHeader.SIZE > data.size) break
                position++
                settings = null
                continue
            }
            if (header.settings != settings) {
                val next = position + header.size
                if (next + MpegFrameHeader.SIZE > data.size) break
                if (MpegFrameHeader.read(data, next)?.settings != header.settings) {
                    position++
                    continue
                }
                settings = header.settings
            }
            if (position + header.size > data.size) break
            onFrame(data.copyOfRange(position, position + header.size))
            position += header.size
        }
        data = data.copyOfRange(position, data.size)
    }

    /** What comes next doesn't follow on from what came before, so the last frame may never be whole. */
    fun cut() {
        data = ByteArray(0)
        settings = null
    }
}
