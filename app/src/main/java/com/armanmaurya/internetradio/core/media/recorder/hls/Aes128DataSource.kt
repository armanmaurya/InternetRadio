package com.armanmaurya.internetradio.core.media.recorder.hls

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Decrypts pieces that the station encrypted with [key], which it gives to anyone who listens. */
@OptIn(UnstableApi::class)
internal class Aes128DataSource(
    private val upstream: DataSource,
    private val key: ByteArray,
    private val iv: ByteArray
) : DataSource by upstream {
    private lateinit var cipher: Cipher
    private val input = ByteArray(INPUT_SIZE)

    /** Decrypted already, but not read yet. */
    private var output = ByteArray(0)
    private var position = 0
    private var isAtEnd = false

    override fun open(dataSpec: DataSpec) {
        cipher = decrypting {
            Cipher.getInstance("AES/CBC/PKCS5Padding").also {
                it.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            }
        }
        upstream.open(dataSpec)
    }

    override fun peek(length: Int): ByteArray = throw UnsupportedOperationException()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        while (position == output.size) {
            if (isAtEnd) return C.RESULT_END_OF_INPUT
            val count = upstream.read(input, 0, input.size)
            isAtEnd = count == C.RESULT_END_OF_INPUT
            // Null when there isn't a whole block yet
            output = decrypting { if (isAtEnd) cipher.doFinal() else cipher.update(input, 0, count) } ?: ByteArray(0)
            position = 0
        }
        val count = minOf(length, output.size - position)
        output.copyInto(buffer, offset, position, position + count)
        position += count
        return count
    }

    private fun <T> decrypting(block: () -> T): T = try {
        block()
    } catch (e: GeneralSecurityException) {
        throw IOException("The audio can't be decrypted", e)
    }

    private companion object {
        const val INPUT_SIZE = 8 * 1024
    }
}
