package com.armanmaurya.internetradio.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.asSharedFlow
import android.media.MediaMetadataRetriever
import java.io.File
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import com.armanmaurya.internetradio.data.recording.RecordingArtworkStore
import com.armanmaurya.internetradio.data.recording.RecordingDurationCache
import com.armanmaurya.internetradio.data.recording.RecordingFolderAccess
import com.armanmaurya.internetradio.data.recording.RecordingSidecarStore
import com.armanmaurya.internetradio.domain.controller.RecordingController
import com.armanmaurya.internetradio.domain.model.RecordingFile
import com.armanmaurya.internetradio.domain.model.RecordingFilePath
import com.armanmaurya.internetradio.domain.model.RecordingFolder
import com.armanmaurya.internetradio.domain.model.RecordingSession
import com.armanmaurya.internetradio.domain.repository.RecordingRepository

@Singleton
class RecordingRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileSystemFacade: com.armanmaurya.internetradio.core.system.FileSystemFacade,
    private val sidecarStore: RecordingSidecarStore,
    private val folderAccess: RecordingFolderAccess,
    private val artworkStore: RecordingArtworkStore,
    private val durationCache: RecordingDurationCache,
    // A provider, because the controller needs this repository too
    private val recordingController: Provider<RecordingController>
) : RecordingRepository {

    private val recordingsRoot: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "InternetRadio")

    private val supportedExtensions = listOf(".mp3", ".aac", ".m4a", ".ogg", ".flac", ".wav", ".opus", ".ts")

    private fun isRecordingFileName(name: String): Boolean =
        !name.startsWith(".") && supportedExtensions.any { ext -> name.endsWith(ext, ignoreCase = true) }

    private fun sanitizeFolderName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()

    private fun activeSession(stationFolderName: String, fileName: String): RecordingSession? {
        val path = RecordingFilePath(stationFolderName, fileName)
        return recordingController.get().activeSessions.value.values.firstOrNull { it.file == path }
    }

    private fun isRecordingInto(stationFolderName: String): Boolean =
        recordingController.get().activeSessions.value.values.any { it.file?.stationFolder == stationFolderName }

    /** The one still recording first, then the newest. */
    private fun List<RecordingFile>.inListOrder(): List<RecordingFile> =
        sortedWith(compareByDescending<RecordingFile> { it.isRecording }.thenByDescending { it.lastModified })

    // Keyed by station folder + file name so the cache survives switching between file and SAF URIs
    private fun durationCacheKey(stationFolderName: String, fileName: String): String =
        "$stationFolderName/$fileName"

    private fun getAudioDurationMs(
        cacheKey: String,
        lastModified: Long,
        sizeBytes: Long,
        setDataSource: (MediaMetadataRetriever) -> Unit
    ): Long {
        durationCache.get(cacheKey, lastModified, sizeBytes)?.let { return it }

        var durationMs = 0L
        val retriever = MediaMetadataRetriever()
        try {
            setDataSource(retriever)
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationMs = durationStr?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            // Fallback gracefully to 0L for unreadable or partially recorded files
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Ignore release errors
            }
        }

        durationCache.put(cacheKey, lastModified, sizeBytes, durationMs)
        return durationMs
    }

    override suspend fun getRecordingFolders(): List<RecordingFolder> = withContext(Dispatchers.IO) {
        val treeUri = folderAccess.grantedTreeUri()
        treeUri?.let { migrateAppFiles(it) }
        val stationListings = if (treeUri != null) {
            folderAccess.listStationFolders(treeUri).map { it.name to listStationFromTree(treeUri, it, it.name) }
        } else {
            recordingsRoot.listFiles { file -> file.isDirectory }
                ?.map { it.name to listStationFromFiles(it.name, it.name) }
                .orEmpty()
        }

        durationCache.retainOnly(
            stationListings.flatMapTo(mutableSetOf()) { (stationName, listing) ->
                listing.recordings.map { durationCacheKey(stationName, it.fileName) }
            }
        )
        durationCache.saveIfChanged()

        stationListings
            .mapNotNull { (stationName, listing) ->
                if (listing.recordings.isEmpty()) {
                    null
                } else {
                    RecordingFolder(
                        stationName = stationName,
                        recordings = listing.recordings,
                        artworkUri = listing.artworkUri
                    )
                }
            }
            .sortedBy { it.stationName }
    }

    override suspend fun getRecordingsForStation(stationName: String): List<RecordingFile> = withContext(Dispatchers.IO) {
        val treeUri = folderAccess.grantedTreeUri()
        treeUri?.let { migrateAppFiles(it) }
        listStation(sanitizeFolderName(stationName), stationName, treeUri).recordings
    }

    private suspend fun migrateAppFiles(treeUri: Uri) {
        sidecarStore.migrateAppSidecars(treeUri)
        artworkStore.migrateAppArtwork(treeUri)
    }

    private data class StationListing(val recordings: List<RecordingFile>, val artworkUri: Uri?)

    private fun listStation(stationFolderName: String, stationName: String, treeUri: Uri?): StationListing {
        if (treeUri == null) return listStationFromFiles(stationFolderName, stationName)
        val stationFolder = folderAccess.findStationFolder(treeUri, stationFolderName)
            ?: return StationListing(emptyList(), null)
        return listStationFromTree(treeUri, stationFolder, stationName)
    }

    private fun listStationFromFiles(stationFolderName: String, stationName: String): StationListing =
        StationListing(
            recordings = listRecordingsFromFiles(stationFolderName, stationName).inListOrder(),
            artworkUri = artworkStore.appArtworkUri(stationFolderName)
        )

    private fun listStationFromTree(
        treeUri: Uri,
        stationFolder: RecordingFolderAccess.DocumentEntry,
        stationName: String
    ): StationListing {
        val stationFolderName = stationFolder.name
        val children = folderAccess.listChildren(treeUri, stationFolder.documentId).filter { !it.isDirectory }
        val childrenByName = children.associateBy { it.name }

        val recordings = children.filter { isRecordingFileName(it.name) }.map { entry ->
            val sidecar = childrenByName[sidecarStore.sidecarFileName(entry.name)]
                ?.let { sidecarStore.readSidecar(it.uri) }
            val session = activeSession(stationFolderName, entry.name)
            RecordingFile(
                fileName = entry.name,
                file = File(File(recordingsRoot, stationFolderName), entry.name),
                uri = entry.uri,
                lastModified = entry.lastModified,
                sizeBytes = entry.sizeBytes,
                // Its length keeps growing; the session has it
                durationMs = if (session != null) 0L else getAudioDurationMs(
                    durationCacheKey(stationFolderName, entry.name),
                    entry.lastModified,
                    entry.sizeBytes
                ) { it.setDataSource(context, entry.uri) },
                stationName = stationName,
                tracks = sidecar?.tracks.orEmpty(),
                note = sidecar?.note,
                activeSession = session
            )
        }
        return StationListing(
            recordings = recordings.inListOrder(),
            artworkUri = childrenByName[RecordingArtworkStore.ARTWORK_FILE_NAME]?.uri
        )
    }

    private fun listRecordingsFromFiles(stationFolderName: String, stationName: String): List<RecordingFile> {
        val stationDir = File(recordingsRoot, stationFolderName)
        if (!stationDir.isDirectory) return emptyList()
        val files = stationDir.listFiles { file -> file.isFile && isRecordingFileName(file.name) } ?: emptyArray()

        return files.map {
            val sidecar = sidecarStore.readSidecar(stationFolderName, it.name)
            val session = activeSession(stationFolderName, it.name)
            RecordingFile(
                fileName = it.name,
                file = it,
                uri = Uri.fromFile(it),
                lastModified = it.lastModified(),
                sizeBytes = it.length(),
                // Its length keeps growing; the session has it
                durationMs = if (session != null) 0L else getAudioDurationMs(
                    durationCacheKey(stationFolderName, it.name),
                    it.lastModified(),
                    it.length()
                ) { retriever -> retriever.setDataSource(it.absolutePath) },
                stationName = stationName,
                tracks = sidecar?.tracks.orEmpty(),
                note = sidecar?.note,
                activeSession = session
            )
        }
    }

    private val _recordingsChangedEvent = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val recordingsChangedEvent: kotlinx.coroutines.flow.SharedFlow<Unit> = _recordingsChangedEvent.asSharedFlow()

    override fun notifyRecordingsChanged() {
        _recordingsChangedEvent.tryEmit(Unit)
    }

    override suspend fun deleteRecording(recording: RecordingFile): Boolean = withContext(Dispatchers.IO) {
        val deleted = deleteRecordingWithSidecar(recording)
        if (deleted) {
            notifyRecordingsChanged()
        }
        deleted
    }

    override suspend fun deleteRecordings(recordings: List<RecordingFile>): Boolean = withContext(Dispatchers.IO) {
        var allDeleted = true
        recordings.forEach { recording ->
            if (!deleteRecordingWithSidecar(recording)) {
                allDeleted = false
            }
        }
        notifyRecordingsChanged()
        allDeleted
    }

    private suspend fun deleteRecordingWithSidecar(recording: RecordingFile): Boolean {
        val stationFolderName = sanitizeFolderName(recording.stationName)
        if (activeSession(stationFolderName, recording.fileName) != null) return false
        val deleted = fileSystemFacade.deleteAudioRecording(recording.uri)
        if (!deleted) return false

        sidecarStore.deleteSidecar(stationFolderName, recording.fileName)
        durationCache.remove(durationCacheKey(stationFolderName, recording.fileName))
        deleteStationFolderIfEmpty(stationFolderName)
        return true
    }

    private fun deleteStationFolderIfEmpty(stationFolderName: String) {
        val treeUri = folderAccess.grantedTreeUri()
        if (treeUri != null) {
            val stationFolder = folderAccess.findStationFolder(treeUri, stationFolderName) ?: return
            // The station logo alone does not keep the folder around
            val children = folderAccess.listChildren(treeUri, stationFolder.documentId)
            if (children.all { RecordingArtworkStore.isArtworkFileName(it.name) }) {
                folderAccess.delete(stationFolder.uri)
                artworkStore.deleteAppArtwork(stationFolderName)
            }
            return
        }

        val stationDir = File(recordingsRoot, stationFolderName)
        if (!stationDir.isDirectory) {
            artworkStore.deleteAppArtwork(stationFolderName)
        } else if (stationDir.listFiles()?.isEmpty() == true) {
            stationDir.delete()
            artworkStore.deleteAppArtwork(stationFolderName)
        }
    }

    override suspend fun deleteRecordingFolders(stationNames: List<String>): Boolean = withContext(Dispatchers.IO) {
        var allDeleted = true
        val treeUri = folderAccess.grantedTreeUri()
        stationNames.forEach { stationName ->
            val safeStationName = sanitizeFolderName(stationName)
            val deleted = if (isRecordingInto(safeStationName)) {
                false
            } else if (treeUri != null) {
                // Deleting the folder document removes the recordings and sidecars inside it
                folderAccess.findStationFolder(treeUri, safeStationName)?.let { folderAccess.delete(it.uri) } ?: false
            } else {
                sidecarStore.deleteStationSidecars(safeStationName)
                artworkStore.deleteAppArtwork(safeStationName)
                fileSystemFacade.deleteAudioRecordingFolder(safeStationName)
            }
            if (deleted) {
                durationCache.removeStation(safeStationName)
            } else {
                allDeleted = false
            }
        }
        notifyRecordingsChanged()
        allDeleted
    }

    override suspend fun updateRecordingNote(recording: RecordingFile, note: String?) = withContext(Dispatchers.IO) {
        sidecarStore.saveNote(sanitizeFolderName(recording.stationName), recording.fileName, note)
        notifyRecordingsChanged()
    }
}
