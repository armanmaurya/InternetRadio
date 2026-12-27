package com.armanmaurya.internetradio.core.media.recorder.muxer

/** The file a muxer writes, in which it can also change what is there already, such as a length in the header. */
internal interface SeekableMuxerOutput {
    val folderName: String
    val fileName: String

    /** How much has been written, which is where the next [write] goes. */
    val size: Long

    /** Throws a [MuxerException] if the file can't be written any more. */
    fun write(data: ByteArray)

    /** Replaces what was written at [position]. */
    fun overwrite(position: Long, data: ByteArray)

    /** Closes the finished file. */
    suspend fun finish()

    /** Removes the file, for when nothing useful got into it. */
    suspend fun discard()

    fun interface Factory {
        /** Creates a file whose name ends with [fileExtension]. */
        suspend fun create(fileExtension: String): SeekableMuxerOutput
    }
}
