package com.armanmaurya.internetradio.core.media.recorder.muxer

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** Where all the frames of an MP4 file are. Kept the way the file has it, as there are millions of them in a day. */
internal class Mp4SampleTable(private val setup: XheAacSetup) {
    private val sizes = ByteArrayOutputStream()
    private val keyFrames = ByteArrayOutputStream()
    private val positions = ByteArrayOutputStream()

    /** How many frames there are at each of the [positions], for as long as that stays the same. */
    private val framesPerPosition = ByteArrayOutputStream()
    private var positionCount = 0
    private var keyFrameCount = 0
    private var framesPerPositionCount = 0
    private var lastFramesPerPosition = 0

    var frameCount = 0
        private set

    /** [frames] are one after another from [position] on. */
    fun add(frames: List<ByteArray>, position: Long) {
        DataOutputStream(positions).writeLong(position)
        positionCount++
        if (frames.size != lastFramesPerPosition) {
            lastFramesPerPosition = frames.size
            framesPerPositionCount++
            DataOutputStream(framesPerPosition).run {
                writeInt(positionCount)
                writeInt(frames.size)
                writeInt(1)
            }
        }
        for (frame in frames) {
            frameCount++
            DataOutputStream(sizes).writeInt(frame.size)
            if (setup.isKeyFrame(frame)) {
                keyFrameCount++
                DataOutputStream(keyFrames).writeInt(frameCount)
            }
        }
    }

    fun writeTo(output: DataOutputStream) = with(Mp4Boxes) {
        output.box("stts", version = 0) {
            writeInt(1)
            writeInt(frameCount)
            writeInt(setup.samplesPerFrame)
        }
        output.box("stss", version = 0) {
            writeInt(keyFrameCount)
            keyFrames.writeTo(this)
        }
        output.box("stsc", version = 0) {
            writeInt(framesPerPositionCount)
            framesPerPosition.writeTo(this)
        }
        output.box("stsz", version = 0) {
            writeInt(0) // They have different sizes
            writeInt(frameCount)
            sizes.writeTo(this)
        }
        output.box("co64", version = 0) {
            writeInt(positionCount)
            positions.writeTo(this)
        }
    }
}
