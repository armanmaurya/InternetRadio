package com.armanmaurya.internetradio.core.media.recorder.muxer

import android.content.Context
import android.system.Os
import com.armanmaurya.internetradio.core.system.AudioRecordingFile
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import com.armanmaurya.internetradio.core.utils.FormatUtils
import com.armanmaurya.internetradio.core.utils.FormatUtils.is24Hour
import com.armanmaurya.internetradio.domain.model.RecordingTimeFormat
import com.armanmaurya.internetradio.domain.model.Schedule
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels

/** A recording in the phone's shared storage. Other apps see it right away, so a crash can't hide it. */
internal class MediaStoreMuxerOutput private constructor(
    private val fileSystem: FileSystemFacade,
    private val file: AudioRecordingFile,
    override val folderName: String,
    private val deletionCheckMs: Long
) : SeekableMuxerOutput {
    private val descriptor = file.descriptor.fileDescriptor
    private val channel = FileOutputStream(descriptor).channel
    private val stream = BufferedOutputStream(Channels.newOutputStream(channel))
    private var checkedAt = System.nanoTime()

    /** Some storage doesn't count names, and says 0 for every file. */
    private val countsNames = nameCount() > 0

    override val fileName: String get() = file.name
    override var size = 0L
        private set

    override fun write(data: ByteArray) {
        checkNotDeleted()
        try {
            stream.write(data)
        } catch (e: IOException) {
            throw MuxerException(MuxerException.ErrorCode.WRITE_FAILED, e)
        }
        size += data.size
    }

    override fun overwrite(position: Long, data: ByteArray) {
        try {
            stream.flush() // It may not be in the file yet
            channel.write(ByteBuffer.wrap(data), position)
        } catch (_: Exception) {
            // The audio is safe either way; adding to the file reports any real problem
        }
    }

    override suspend fun finish() {
        close()
        try { fileSystem.finishAudioRecordingFile(file.uri) } catch (_: Exception) {}
    }

    override suspend fun discard() {
        close()
        try { fileSystem.deleteAudioRecording(file.uri) } catch (_: Exception) {}
    }

    private fun close() {
        try { stream.close() } catch (_: Exception) {}
        try { file.descriptor.close() } catch (_: Exception) {}
    }

    /** Android lets an app go on writing to a file that was deleted, so that has to be looked for. */
    private fun checkNotDeleted() {
        if (System.nanoTime() - checkedAt < deletionCheckMs * 1_000_000) return
        checkedAt = System.nanoTime()
        if ((countsNames && nameCount() == 0L) || !fileSystem.audioRecordingExists(file.uri)) {
            throw MuxerException(MuxerException.ErrorCode.FILE_DELETED)
        }
    }

    /** How many names the open file has on the storage: 0 once it is deleted, or -1 if unknown. */
    private fun nameCount(): Long = try {
        Os.fstat(descriptor).st_nlink
    } catch (_: Exception) {
        -1L
    }

    /** Creates the files of one recording, named after the station and the time. */
    class Factory(
        private val fileSystem: FileSystemFacade,
        private val context: Context,
        title: String,
        fileNamePrefix: String,
        private val timeFormat: RecordingTimeFormat,
        private val deletionCheckMs: Long = 10_000L
    ) : SeekableMuxerOutput.Factory {
        private val stationName = title.withoutForbiddenCharacters()

        // Schedules saved before the input limit can have longer names
        private val prefix = fileNamePrefix.withoutForbiddenCharacters()
            .take(Schedule.MAX_NAME_LENGTH)
            .dropLastWhile { it.isHighSurrogate() }
            .trim()

        override suspend fun create(fileExtension: String): SeekableMuxerOutput {
            val time = FormatUtils.getRecordingTimestamp(context, is24Hour = timeFormat.is24Hour(context))
            val name = listOf(prefix, stationName, time).filter { it.isNotEmpty() }.joinToString(" ")
            val mimeType = when (fileExtension) {
                "aac" -> "audio/aac"
                "flac" -> "audio/flac"
                "ogg" -> "audio/ogg"
                "m4a" -> "audio/mp4"
                else -> "audio/mpeg"
            }
            val file = try {
                fileSystem.createAudioRecordingFile("InternetRadio/$stationName", "$name.$fileExtension", mimeType)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                throw MuxerException(MuxerException.ErrorCode.WRITE_FAILED, e)
            }
            if (file == null) throw MuxerException(MuxerException.ErrorCode.WRITE_FAILED)
            return MediaStoreMuxerOutput(fileSystem, file, stationName, deletionCheckMs)
        }

        private fun String.withoutForbiddenCharacters() = replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    }
}
