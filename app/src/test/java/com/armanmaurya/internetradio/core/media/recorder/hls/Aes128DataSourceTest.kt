package com.armanmaurya.internetradio.core.media.recorder.hls

import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.datasource.readToEnd
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class Aes128DataSourceTest {

    private val key = ByteArray(16) { it.toByte() }
    private val iv = ByteArray(16) { (it * 3).toByte() }
    private val audio = ByteArray(50_000) { (it * 7).toByte() }

    private fun encrypted(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    @Test
    fun `it gives the audio as it was before it was encrypted`() {
        for (size in listOf(0, 1, 15, 16, 17, 8_192, 50_000)) {
            val upstream = FakeDataSource(encrypted(audio.copyOf(size)))
            val source = Aes128DataSource(upstream, key, iv)
            source.open(DataSpec("http://radio.test/a.ts"))
            assertEquals("http://radio.test/a.ts", upstream.dataSpec!!.url)
            assertArrayEquals("$size bytes", audio.copyOf(size), source.readToEnd())
            source.close()
            assertTrue(upstream.isClosed)
        }
    }

    @Test
    fun `what can't be decrypted is an error, and not audio`() {
        val data = encrypted(audio)
        for ((wrongKey, stream) in listOf(ByteArray(16) to data, key to data.copyOf(1_000), ByteArray(3) to data)) {
            assertThrows(IOException::class.java) {
                Aes128DataSource(FakeDataSource(stream), wrongKey, iv).also { it.open(DataSpec("http://radio.test/a.ts")) }.readToEnd()
            }
        }
    }
}
