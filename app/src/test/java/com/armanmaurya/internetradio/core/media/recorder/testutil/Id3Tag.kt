package com.armanmaurya.internetradio.core.media.recorder.testutil

import java.nio.ByteBuffer

/** An ID3 tag with text [frames], such as `"TIT2" to "Song"`. */
internal fun id3Tag(vararg frames: Pair<String, String>): ByteArray {
    val body = frames.map { (id, text) ->
        val value = byteArrayOf(3) + text.toByteArray() // 3 stands for UTF-8
        id.toByteArray() + ByteBuffer.allocate(4).putInt(value.size).array() + ByteArray(2) + value
    }.fold(ByteArray(0), ByteArray::plus)
    // Sizes are written with 7 bits per byte
    val size = ByteArray(4) { (body.size shr (7 * (3 - it)) and 0x7F).toByte() }
    return "ID3".toByteArray() + byteArrayOf(4, 0, 0) + size + body
}
