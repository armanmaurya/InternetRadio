package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.armanmaurya.internetradio.core.media.recorder.testutil.FakeMuxerOutput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MuxerWrapperTest {

    private val factory = FakeMuxerOutput.Factory()
    private val opened = mutableListOf<String>()
    private val muxer = MuxerWrapper(factory) { opened += it.fileName }

    private fun format(mimeType: String) = Format.Builder().setSampleMimeType(mimeType).build()
    private val mp3 = format(MimeTypes.AUDIO_MPEG)
    private val aac = format(MimeTypes.AUDIO_AAC)
    private val mp3Frame = ByteArray(417).also { byteArrayOf(-1, -5, 0x90.toByte()).copyInto(it) }
    private val aacFrame = ByteArray(300).also { byteArrayOf(-1, 0xF1.toByte(), 0x50, 0x80.toByte(), 0x25, -1, 0xFC.toByte()).copyInto(it) }

    @Test
    fun `there is no file until there is audio`() = runBlocking {
        muxer.close()
        assertEquals(0, factory.outputs.size)
        assertEquals(0L, muxer.durationUs)
    }

    @Test
    fun `audio of one kind goes into one file`() = runBlocking {
        repeat(100) { muxer.writeSampleData(mp3, mp3Frame) }
        muxer.writeSampleData(format(MimeTypes.AUDIO_MPEG), mp3Frame)
        assertEquals(listOf("file0.mp3"), opened)
        assertEquals(muxer.durationUs, muxer.positionUs)
        muxer.close()
        assertTrue(factory.outputs.single().isFinished)
    }

    @Test
    fun `another kind goes on in a new file, and the time goes on too`() = runBlocking {
        repeat(100) { muxer.writeSampleData(mp3, mp3Frame) }
        val before = muxer.durationUs
        muxer.writeSampleData(aac, aacFrame)
        assertEquals(listOf("file0.mp3", "file1.aac"), opened)
        assertEquals(1024 * 1_000_000.0 / 44_100, muxer.positionUs.toDouble(), 1.0)
        assertEquals(before + muxer.positionUs, muxer.durationUs)
        assertEquals(factory.outputs.sumOf { it.size }, muxer.size)
    }

    @Test
    fun `a station that flips between two kinds leaves two files, not dozens`() = runBlocking {
        repeat(40) { muxer.writeSampleData(if (it % 2 == 0) mp3 else aac, if (it % 2 == 0) mp3Frame else aacFrame) }
        muxer.close()
        assertEquals(2, factory.outputs.size)
        assertEquals(20 * 300, factory.outputs[1].bytes.size)
        assertEquals(40, opened.size)
        assertTrue(factory.outputs.all { it.isFinished })
    }

    @Test
    fun `files that were left long ago are closed`() = runBlocking {
        val factories = List(6) { kind ->
            object : Muxer.Factory {
                override fun getFileExtension(format: Format) = "$kind".takeIf { it == format.id }
                override fun create(format: Format, output: SeekableMuxerOutput) = object : Muxer {
                    override val durationUs = 1L
                    override fun canContinueWith(format: Format) = format.id == "$kind"
                    override fun writeSampleData(format: Format, data: ByteArray) = output.write(data)
                    override fun close() = Unit
                }
            }
        }
        val muxer = MuxerWrapper(factory, factories) {}
        repeat(6) { muxer.writeSampleData(Format.Builder().setId("$it").build(), byteArrayOf(1)) }
        assertEquals(listOf(true, true, false, false, false, false), factory.outputs.map { it.isFinished })
        assertEquals(6L, muxer.durationUs)
        assertEquals(6L, muxer.size)
        muxer.close()
        assertTrue(factory.outputs.all { it.isFinished })
    }

    @Test
    fun `audio no file can hold is turned down`() {
        val error = assertThrows(MuxerException::class.java) { runBlocking { muxer.writeSampleData(format(MimeTypes.AUDIO_AC3), ByteArray(9)) } }
        assertEquals(MuxerException.ErrorCode.UNSUPPORTED_FORMAT, error.errorCode)
        assertEquals(0, factory.outputs.size)
    }

    @Test
    fun `nothing is left behind when not even the first audio could be saved`() {
        factory.capacity = 100
        assertThrows(MuxerException::class.java) { runBlocking { muxer.writeSampleData(mp3, mp3Frame) } }
        runBlocking { muxer.close() }
        assertTrue(factory.outputs.single().isDiscarded)
    }

    @Test
    fun `what was saved stays when the storage gets full`() {
        factory.capacity = 5_000
        assertThrows(MuxerException::class.java) { runBlocking { repeat(100) { muxer.writeSampleData(mp3, mp3Frame) } } }
        runBlocking { muxer.close() }
        assertTrue(factory.outputs.single().isFinished)
        assertTrue(factory.outputs.single().bytes.size > 4_000)
    }
}
