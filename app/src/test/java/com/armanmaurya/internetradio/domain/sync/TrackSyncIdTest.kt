package com.armanmaurya.internetradio.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackSyncIdTest {
    private val station = "960761d5-0601-11e8-ae97-52543be04c81"

    @Test
    fun `it is a standard version 5 UUID`() {
        // From Python: uuid.uuid5(station, "...")
        assertEquals("5808633e-1f34-5653-937b-5375d0f14dee", TrackSyncId.of(station, "daft punk - one more time", ""))
        assertEquals("ab565151-74ca-5434-bcee-f1e3a98e44bc", TrackSyncId.of(station, "björk - jóga", ""))
    }

    @Test
    fun `capitals and spaces around the title don't matter, as when the app looks for a saved song`() {
        assertEquals(TrackSyncId.of(station, "daft punk - one more time", ""), TrackSyncId.of(station, " Daft Punk - One More Time ", ""))
    }

    @Test
    fun `the corrected title only counts when the station's own title is unknown`() {
        assertEquals(TrackSyncId.of(station, "RAW", "One"), TrackSyncId.of(station, "RAW", "Two"))
        assertEquals(TrackSyncId.of(station, "One", ""), TrackSyncId.of(station, " ", "One"))
    }

    @Test
    fun `the same title on another station is another song`() {
        val other = "00000000-0000-4000-8000-000000000001"
        assertNotEquals(TrackSyncId.of(station, "News", ""), TrackSyncId.of(other, "News", ""))
    }

    @Test
    fun `songs of a station whose ID can't sync, and songs without a title, get none`() {
        assertNull(TrackSyncId.of("custom-123", "Song", "Song"))
        assertNull(TrackSyncId.of(station, " ", ""))
    }
}
