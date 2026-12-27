package com.armanmaurya.internetradio.data.recording

import com.armanmaurya.internetradio.domain.model.RecordingTrack
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingSidecarStoreTest {

    private val appTracks = listOf(
        RecordingTrack(title = "Nightcall", offsetMs = 0L, timestampMs = 1L),
        RecordingTrack(title = "Tech Noir", offsetMs = 215000L, timestampMs = 2L)
    )
    private val folderTracks = listOf(
        RecordingTrack(title = "Nightcall", offsetMs = 0L, timestampMs = 1L),
        RecordingTrack(title = "Tech Noir", offsetMs = 215000L, timestampMs = 2L),
        RecordingTrack(title = "Turbo Killer", offsetMs = 420000L, timestampMs = 3L)
    )

    @Test
    fun mergeSidecars_withoutFolderSidecar_keepsAppSidecar() {
        val app = RecordingSidecarDto("Synthwave FM", "rec.mp3", appTracks, "app note")

        assertEquals(app, RecordingSidecarStore.mergeSidecars(null, 0L, app, 100L))
    }

    @Test
    fun mergeSidecars_newerFolderSidecarWins() {
        val folder = RecordingSidecarDto("Synthwave FM", "rec.mp3", folderTracks, "folder note")
        val app = RecordingSidecarDto("Synthwave FM", "rec.mp3", appTracks, "app note")

        val merged = RecordingSidecarStore.mergeSidecars(folder, 200L, app, 100L)

        assertEquals(folderTracks, merged.tracks)
        assertEquals("folder note", merged.note)
    }

    @Test
    fun mergeSidecars_newerAppSidecarWins() {
        // Access was revoked, the note was edited into app storage, then access was granted again
        val folder = RecordingSidecarDto("Synthwave FM", "rec.mp3", folderTracks, "old note")
        val app = RecordingSidecarDto("Synthwave FM", "rec.mp3", appTracks, "edited note")

        val merged = RecordingSidecarStore.mergeSidecars(folder, 100L, app, 200L)

        assertEquals(appTracks, merged.tracks)
        assertEquals("edited note", merged.note)
    }

    @Test
    fun mergeSidecars_fillsMissingValuesFromOlderCopy() {
        // A note-only sidecar written without access has no tracks; keep the folder's tracks
        val folder = RecordingSidecarDto("Synthwave FM", "rec.mp3", folderTracks, null)
        val app = RecordingSidecarDto("", "", emptyList(), "app note")

        val merged = RecordingSidecarStore.mergeSidecars(folder, 100L, app, 200L)

        assertEquals("Synthwave FM", merged.stationName)
        assertEquals("rec.mp3", merged.fileName)
        assertEquals(folderTracks, merged.tracks)
        assertEquals("app note", merged.note)
    }

    @Test
    fun mergeSidecars_sameTimestamp_prefersFolderSidecar() {
        val folder = RecordingSidecarDto("Synthwave FM", "rec.mp3", folderTracks, "folder note")
        val app = RecordingSidecarDto("Synthwave FM", "rec.mp3", appTracks, "app note")

        val merged = RecordingSidecarStore.mergeSidecars(folder, 100L, app, 100L)

        assertEquals("folder note", merged.note)
    }

    @Test
    fun isRecordingsTreeDocumentId_acceptsOnlyMusicInternetRadio() {
        assertTrue(RecordingFolderAccess.isRecordingsTreeDocumentId("primary:Music/InternetRadio"))
        assertTrue(RecordingFolderAccess.isRecordingsTreeDocumentId("primary:music/internetradio"))

        assertFalse(RecordingFolderAccess.isRecordingsTreeDocumentId("primary:Music"))
        assertFalse(RecordingFolderAccess.isRecordingsTreeDocumentId("primary:Music/InternetRadio/Jazz FM"))
        assertFalse(RecordingFolderAccess.isRecordingsTreeDocumentId("primary:Download/InternetRadio"))
        assertFalse(RecordingFolderAccess.isRecordingsTreeDocumentId("1234-ABCD:Music/InternetRadio"))
    }

    @Test
    fun sidecarDto_roundTripSerialization_preservesTrackTimeline() {
        val gson = Gson()
        val dto = RecordingSidecarDto(
            stationName = "Synthwave FM",
            fileName = "Synthwave FM 2026-10-20.mp3",
            tracks = listOf(
                RecordingTrack(
                    title = "Nightcall",
                    artist = "Kavinsky",
                    rawTitle = "Kavinsky - Nightcall",
                    coverArtUrl = "https://example.com/cover1.jpg",
                    offsetMs = 0L,
                    timestampMs = 1700000000000L
                ),
                RecordingTrack(
                    title = "Tech Noir",
                    artist = "GUNSHIP",
                    rawTitle = "GUNSHIP - Tech Noir",
                    coverArtUrl = "https://example.com/cover2.jpg",
                    offsetMs = 215000L,
                    timestampMs = 1700000215000L
                )
            )
        )

        val json = gson.toJson(dto)
        val restored = gson.fromJson(json, RecordingSidecarDto::class.java)

        assertEquals(dto.stationName, restored.stationName)
        assertEquals(dto.fileName, restored.fileName)
        assertEquals(2, restored.tracks.size)
        assertEquals("Nightcall", restored.tracks[0].title)
        assertEquals("Kavinsky", restored.tracks[0].artist)
        assertEquals(215000L, restored.tracks[1].offsetMs)
        assertEquals(null, restored.note)
    }

    @Test
    fun sidecarDto_roundTripSerialization_preservesNoteWithOrWithoutTracks() {
        val gson = Gson()
        val dto = RecordingSidecarDto(
            stationName = "Jazz FM",
            fileName = "Jazz FM 2026-10-29.mp3",
            tracks = emptyList(),
            note = "Great sax solo around 02:15"
        )

        val json = gson.toJson(dto)
        val restored = gson.fromJson(json, RecordingSidecarDto::class.java)

        assertEquals("Jazz FM", restored.stationName)
        assertEquals("Jazz FM 2026-10-29.mp3", restored.fileName)
        assertEquals(0, restored.tracks.size)
        assertEquals("Great sax solo around 02:15", restored.note)
    }
}
