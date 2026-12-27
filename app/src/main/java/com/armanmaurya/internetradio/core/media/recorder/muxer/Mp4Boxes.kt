package com.armanmaurya.internetradio.core.media.recorder.muxer

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** The boxes that an MP4 file with one audio track is made of (ISO 14496-12 and 14496-14). */
@OptIn(UnstableApi::class)
internal class Mp4Boxes(private val format: Format, private val setup: XheAacSetup) {
    private val fileType = bytes {
        box("ftyp") {
            writeBytes("M4A ")
            writeInt(0)
            writeBytes("M4A mp42isomiso6")
        }
    }

    /** What comes before the audio while there is no table of all frames. */
    val start: ByteArray = fileType + bytes {
        box("free") { writeLong(0) } // Room for hiddenHeader
        movie(frameCount = 0, table = null)
    }

    val placeholderPosition: Long = fileType.size.toLong()

    /** Where the [duration] is in [start]. Only the box about the parts' defaults comes after it. */
    val durationPosition: Long = start.size.toLong() - DEFAULTS_SIZE - Long.SIZE_BYTES

    fun duration(frameCount: Int): ByteArray = bytes { writeLong(frameCount.toLong() * setup.samplesPerFrame) }

    /** Makes everything from the placeholder on, [size] bytes, one box with audio. */
    fun hiddenHeader(size: Long): ByteArray = bytes {
        writeInt(1) // The size is after the name, as it can be too large for here
        writeBytes("mdat")
        writeLong(size)
    }

    /** What comes before the [frames] of one part, which come after [framesBefore] others. */
    fun partHeader(number: Int, framesBefore: Int, frames: List<ByteArray>): ByteArray {
        val size = PART_HEADER_SIZE + frames.size * PART_FRAME_SIZE
        return bytes {
            box("moof") {
                box("mfhd", version = 0) { writeInt(number) }
                box("traf") {
                    box("tfhd", version = 0, flags = POSITIONS_FROM_PART) { writeInt(TRACK_ID) }
                    box("tfdt", version = 1) { writeLong(framesBefore.toLong() * setup.samplesPerFrame) }
                    box("trun", version = 0, flags = HAS_POSITION or HAS_SIZES or HAS_FRAME_FLAGS) {
                        writeInt(frames.size)
                        writeInt(size + BOX_HEADER_SIZE)
                        for (frame in frames) {
                            writeInt(frame.size)
                            writeInt(if (setup.isKeyFrame(frame)) KEY_FRAME else OTHER_FRAME)
                        }
                    }
                }
            }
            writeInt(BOX_HEADER_SIZE + frames.sumOf { it.size })
            writeBytes("mdat")
        }
    }

    /** The table of all frames, and what the audio is. */
    fun movie(table: Mp4SampleTable): ByteArray = bytes { movie(table.frameCount, table) }

    private fun DataOutputStream.movie(frameCount: Int, table: Mp4SampleTable?) {
        val duration = frameCount.toLong() * setup.samplesPerFrame
        box("moov") {
            box("mvhd", version = 1) {
                writeDates()
                writeInt(format.sampleRate)
                writeLong(duration)
                writeInt(0x00010000) // Normal speed
                writeShort(0x0100) // Full volume
                write(ByteArray(10))
                writeMatrix()
                write(ByteArray(24))
                writeInt(TRACK_ID + 1)
            }
            box("trak") { track(duration, table) }
            if (table == null) {
                box("mvex") {
                    box("mehd", version = 1) { writeLong(0) }
                    box("trex", version = 0) {
                        writeInt(TRACK_ID)
                        writeInt(1)
                        writeInt(setup.samplesPerFrame)
                        writeLong(0) // Sizes and flags are in the parts
                    }
                }
            }
        }
    }

    private fun DataOutputStream.track(duration: Long, table: Mp4SampleTable?) {
        box("tkhd", version = 1, flags = TRACK_IN_USE) {
            writeDates()
            writeInt(TRACK_ID)
            writeInt(0)
            writeLong(duration)
            write(ByteArray(12))
            writeShort(0x0100) // Full volume
            writeShort(0)
            writeMatrix()
            writeLong(0) // Width and height
        }
        box("mdia") {
            box("mdhd", version = 1) {
                writeDates()
                writeInt(format.sampleRate)
                writeLong(duration)
                writeShort(UNKNOWN_LANGUAGE)
                writeShort(0)
            }
            box("hdlr", version = 0) {
                writeInt(0)
                writeBytes("soun")
                write(ByteArray(13)) // The last one ends an empty name
            }
            box("minf") {
                box("smhd", version = 0) { writeInt(0) }
                box("dinf") {
                    box("dref", version = 0) {
                        writeInt(1)
                        box("url ", version = 0, flags = IN_THIS_FILE) {}
                    }
                }
                box("stbl") {
                    box("stsd", version = 0) {
                        writeInt(1)
                        box("mp4a") { audioFormat() }
                    }
                    (table ?: Mp4SampleTable(setup)).writeTo(this)
                }
            }
        }
    }

    private fun DataOutputStream.audioFormat() {
        write(ByteArray(6))
        writeShort(1) // The first and only place in dref
        writeLong(0)
        writeShort(format.channelCount)
        writeShort(16)
        writeInt(0)
        // Only fits up to 65535, but the setup has it too
        writeShort(if (format.sampleRate <= 0xFFFF) format.sampleRate else 0)
        writeShort(0)
        box("esds", version = 0) {
            descriptor(ELEMENTARY_STREAM) {
                writeShort(0)
                writeByte(0)
                descriptor(DECODER_CONFIG) {
                    writeByte(MPEG4_AUDIO)
                    writeByte(AUDIO_STREAM)
                    write(ByteArray(3))
                    writeInt(maxOf(format.peakBitrate, 0))
                    writeInt(maxOf(format.averageBitrate, 0))
                    descriptor(DECODER_SETUP) { write(format.initializationData.first()) }
                }
                descriptor(SYNC_CONFIG) { writeByte(2) } // The usual one for MP4
            }
        }
    }

    private fun DataOutputStream.writeDates() {
        writeLong(0)
        writeLong(0)
    }

    /** No turning or moving of the picture, which there isn't. */
    private fun DataOutputStream.writeMatrix() {
        intArrayOf(0x00010000, 0, 0, 0, 0x00010000, 0, 0, 0, 0x40000000).forEach(::writeInt)
    }

    companion object {
        private const val TRACK_ID = 1
        private const val TRACK_IN_USE = 7
        private const val IN_THIS_FILE = 1
        private const val UNKNOWN_LANGUAGE = 0x55C4

        private const val BOX_HEADER_SIZE = 8
        private const val DEFAULTS_SIZE = 32
        private const val PART_HEADER_SIZE = 88
        private const val PART_FRAME_SIZE = 8

        private const val POSITIONS_FROM_PART = 0x020000
        private const val HAS_POSITION = 0x1
        private const val HAS_SIZES = 0x200
        private const val HAS_FRAME_FLAGS = 0x400
        private const val KEY_FRAME = 0x02000000
        private const val OTHER_FRAME = 0x01010000

        private const val ELEMENTARY_STREAM = 3
        private const val DECODER_CONFIG = 4
        private const val DECODER_SETUP = 5
        private const val SYNC_CONFIG = 6
        private const val MPEG4_AUDIO = 0x40
        private const val AUDIO_STREAM = 0x15

        fun DataOutputStream.box(name: String, content: DataOutputStream.() -> Unit) {
            val bytes = bytes(content)
            writeInt(BOX_HEADER_SIZE + bytes.size)
            writeBytes(name)
            write(bytes)
        }

        fun DataOutputStream.box(name: String, version: Int, flags: Int = 0, content: DataOutputStream.() -> Unit) = box(name) {
            writeInt((version shl 24) or flags)
            content()
        }

        private fun DataOutputStream.descriptor(type: Int, content: DataOutputStream.() -> Unit) {
            val bytes = bytes(content)
            writeByte(type)
            // Seven bits in each byte, of which all but the last start with a 1
            for (shift in listOf(21, 14, 7)) writeByte((bytes.size shr shift) or 0x80)
            writeByte(bytes.size and 0x7F)
            write(bytes)
        }

        private fun bytes(content: DataOutputStream.() -> Unit): ByteArray =
            ByteArrayOutputStream().also { DataOutputStream(it).content() }.toByteArray()
    }
}
