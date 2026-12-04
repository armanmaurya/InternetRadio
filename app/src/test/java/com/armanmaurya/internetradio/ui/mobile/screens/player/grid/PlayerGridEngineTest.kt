package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGridEngineTest {

    private fun <T> assertValidNonOverlapping(layout: PlayerGridLayout<T>, spec: GridSpec) {
        for (item in layout.items) {
            assertTrue("Item $item out of page bounds", item.page in 0 until layout.pageCount)
            assertTrue("Item $item out of grid bounds $spec", PlayerGridEngine.fitsBounds(item, spec))
        }
        for (i in layout.items.indices) {
            for (j in i + 1 until layout.items.size) {
                assertFalse(
                    "Overlap between ${layout.items[i]} and ${layout.items[j]}",
                    PlayerGridEngine.overlaps(layout.items[i], layout.items[j])
                )
            }
        }
    }

    private val sampleSpecs = listOf(
        GridSpec(4, 4),
        GridSpec(5, 8),
        GridSpec(6, 6),
        GridSpec(6, 12),
        GridSpec(6, 14),
        GridSpec(7, 15),
        GridSpec(8, 5),
        GridSpec(10, 14),
        GridSpec(12, 6),
        GridSpec(13, 16),
        GridSpec(16, 9),
        GridSpec(22, 12)
    )

    @Test
    fun `default station and recording layouts fit bounds with zero overlaps across fluid specs`() {
        for (spec in sampleSpecs) {
            val stationLayout = PlayerGridDefaults.defaultStationLayout(spec)
            assertValidNonOverlapping(stationLayout, spec)
            for (item in stationLayout.items) {
                val meta = PlayerGridDefaults.stationCatalog.getValue(item.type)
                assertTrue("Station item $item violates colSpan $meta on $spec", item.colSpan in meta.minColSpan.coerceAtMost(spec.columns)..meta.maxColSpan)
                assertTrue("Station item $item violates rowSpan $meta on $spec", item.rowSpan in meta.minRowSpan.coerceAtMost(spec.rows)..meta.maxRowSpan)
            }

            val recordingLayout = PlayerGridDefaults.defaultRecordingLayout(spec)
            assertValidNonOverlapping(recordingLayout, spec)
            for (item in recordingLayout.items) {
                val meta = PlayerGridDefaults.recordingCatalog.getValue(item.type)
                assertTrue("Recording item $item violates colSpan $meta on $spec", item.colSpan in meta.minColSpan.coerceAtMost(spec.columns)..meta.maxColSpan)
                assertTrue("Recording item $item violates rowSpan $meta on $spec", item.rowSpan in meta.minRowSpan.coerceAtMost(spec.rows)..meta.maxRowSpan)
            }
        }
    }

    @Test
    fun `gridSpecFor computes fluid columns and rows proportionally to screen dp`() {
        val tinyPhone = PlayerGridDefaults.gridSpecFor(320.dp, 520.dp)
        val standardPhone = PlayerGridDefaults.gridSpecFor(400.dp, 900.dp)
        val bigPhone = PlayerGridDefaults.gridSpecFor(430.dp, 932.dp)
        val phoneLandscape = PlayerGridDefaults.gridSpecFor(740.dp, 340.dp)
        val tabletPortrait = PlayerGridDefaults.gridSpecFor(768.dp, 1024.dp)
        val tabletLandscape = PlayerGridDefaults.gridSpecFor(1280.dp, 800.dp)

        assertTrue(tinyPhone.columns < standardPhone.columns || tinyPhone.rows < standardPhone.rows)
        assertEquals(GridSpec(6, 14), standardPhone)
        assertTrue(bigPhone.columns > standardPhone.columns)
        assertTrue(phoneLandscape.columns >= 12 && phoneLandscape.rows <= 6)
        assertTrue(tabletPortrait.columns >= 12 && tabletPortrait.rows >= 15)
        assertTrue(tabletLandscape.columns >= 20 && tabletLandscape.rows >= 11)
    }

    @Test
    fun `adaptToSpec reflows custom layouts safely across smaller and larger grids`() {
        val phoneSpec = GridSpec(6, 14)
        val original = PlayerGridDefaults.defaultStationLayout(phoneSpec)

        val splitSpec = GridSpec(6, 6)
        val shrunk = PlayerGridEngine.adaptToSpec(original, splitSpec, PlayerGridDefaults.stationCatalog)
        assertValidNonOverlapping(shrunk, splitSpec)
        assertEquals(original.items.size, shrunk.items.size)
        assertTrue("Shrunk split-screen layout should paginate overflow instead of squashing", shrunk.pageCount >= 2)

        val tabletSpec = GridSpec(12, 16)
        val expanded = PlayerGridEngine.adaptToSpec(original, tabletSpec, PlayerGridDefaults.stationCatalog)
        assertValidNonOverlapping(expanded, tabletSpec)
        assertEquals(original.items.size, expanded.items.size)
    }

    @Test
    fun `moving a widget onto occupied cell auto-pushes colliding widget into free cell`() {
        val spec = GridSpec(columns = 6, rows = 4)
        val a = PlacedWidget("a", StationWidgetType.COLLAPSE, page = 0, col = 0, row = 0, colSpan = 1, rowSpan = 1)
        val b = PlacedWidget("b", StationWidgetType.CAST, page = 0, col = 1, row = 0, colSpan = 1, rowSpan = 1)
        val layout = PlayerGridLayout(pageCount = 1, items = listOf(a, b))

        val movedA = a.copy(col = 1, row = 0)
        val result = PlayerGridEngine.tryPlaceWithAutoPush(layout, spec, movedA, PlayerGridDefaults.stationCatalog)

        assertNotNull(result)
        assertValidNonOverlapping(result!!, spec)
        val newA = result.items.first { it.id == "a" }
        val newB = result.items.first { it.id == "b" }
        assertEquals(1, newA.col)
        assertEquals(0, newA.row)
        assertFalse(newB.col == 1 && newB.row == 0)
    }

    @Test
    fun `resizing widget clamps to metadata min and max and auto-pushes neighbors`() {
        val spec = GridSpec(columns = 6, rows = 4)
        val play = PlacedWidget("play", StationWidgetType.PLAY_PAUSE, page = 0, col = 0, row = 0, colSpan = 2, rowSpan = 1)
        val next = PlacedWidget("next", StationWidgetType.NEXT, page = 0, col = 2, row = 0, colSpan = 1, rowSpan = 1)
        val layout = PlayerGridLayout(pageCount = 1, items = listOf(play, next))

        val resizedPlay = play.copy(colSpan = 3)
        val result = PlayerGridEngine.tryPlaceWithAutoPush(layout, spec, resizedPlay, PlayerGridDefaults.stationCatalog)

        assertNotNull(result)
        assertValidNonOverlapping(result!!, spec)
        assertEquals(3, result.items.first { it.id == "play" }.colSpan)
        val movedNext = result.items.first { it.id == "next" }
        assertTrue(movedNext.col >= 3 || movedNext.row > 0)
    }

    @Test
    fun `returns null when page has no room to auto-push`() {
        val spec = GridSpec(columns = 2, rows = 1)
        val a = PlacedWidget("a", StationWidgetType.COLLAPSE, page = 0, col = 0, row = 0, colSpan = 1, rowSpan = 1)
        val b = PlacedWidget("b", StationWidgetType.CAST, page = 0, col = 1, row = 0, colSpan = 1, rowSpan = 1)
        val layout = PlayerGridLayout(pageCount = 1, items = listOf(a, b))

        val oversized = a.copy(colSpan = 2)
        val result = PlayerGridEngine.tryPlaceWithAutoPush(layout, spec, oversized, PlayerGridDefaults.stationCatalog)
        assertNull(result)
    }

    @Test
    fun `removeWidget and addWidget plus empty page management update layout cleanly`() {
        val spec = PlayerGridDefaults.compactSpec()
        var layout = PlayerGridDefaults.defaultStationLayout(isWidescreen = false)

        // Remove Cast widget
        layout = PlayerGridEngine.removeWidget(layout, "st_cast")
        assertFalse(layout.items.any { it.type == StationWidgetType.CAST })

        val initialPages = layout.pageCount

        // Add empty page and remove it when empty
        layout = PlayerGridEngine.addPage(layout)
        val addedPageIndex = layout.pageCount - 1
        assertEquals(initialPages + 1, layout.pageCount)

        // Re-add Cast onto newly added page
        val meta = PlayerGridDefaults.stationCatalog.getValue(StationWidgetType.CAST)
        val withCast = PlayerGridEngine.addWidget(layout, spec, StationWidgetType.CAST, meta, preferredPage = addedPageIndex)
        assertNotNull(withCast)
        val addedCast = withCast!!.items.first { it.type == StationWidgetType.CAST }
        assertEquals(addedPageIndex, addedCast.page)
        assertValidNonOverlapping(withCast, spec)

        // Removing non-empty page is a no-op; removing after deleting widget shrinks pageCount
        assertEquals(initialPages + 1, PlayerGridEngine.removePageIfEmpty(withCast, addedPageIndex).pageCount)
        val emptied = PlayerGridEngine.removeWidget(withCast, addedCast.id)
        val shrunk = PlayerGridEngine.removePageIfEmpty(emptied, addedPageIndex)
        assertEquals(initialPages, shrunk.pageCount)
    }

    @Test
    fun `dragging widget onto compatible neighbor performs clean 2-way swap`() {
        val spec = GridSpec(columns = 6, rows = 6)
        val fav = PlacedWidget("fav", StationWidgetType.FAVORITE, page = 0, col = 0, row = 2, colSpan = 1, rowSpan = 1)
        val cast = PlacedWidget("cast", StationWidgetType.CAST, page = 0, col = 3, row = 2, colSpan = 1, rowSpan = 1)
        val blockerAbove = PlacedWidget("title", StationWidgetType.TITLE, page = 0, col = 0, row = 0, colSpan = 6, rowSpan = 1)
        val layout = PlayerGridLayout(pageCount = 1, items = listOf(fav, cast, blockerAbove))

        val result = PlayerGridEngine.tryPlaceWithAutoPush(
            layout = layout,
            spec = spec,
            candidate = fav.copy(col = 3, row = 2),
            catalog = PlayerGridDefaults.stationCatalog,
            previousAnchor = fav
        )

        assertNotNull(result)
        assertValidNonOverlapping(result!!, spec)
        val newFav = result.items.first { it.id == "fav" }
        val newCast = result.items.first { it.id == "cast" }
        assertEquals(3, newFav.col)
        assertEquals(2, newFav.row)
        assertEquals(0, newCast.col)
        assertEquals(2, newCast.row)
    }

    @Test
    fun `directional push nudges neighbor locally instead of scattering across rows`() {
        val spec = GridSpec(columns = 6, rows = 6)
        val wave = PlacedWidget("wave", StationWidgetType.WAVEFORM, page = 0, col = 0, row = 1, colSpan = 5, rowSpan = 1)
        val track = PlacedWidget("track", StationWidgetType.TRACK_PILL, page = 0, col = 0, row = 3, colSpan = 6, rowSpan = 1)
        val vol = PlacedWidget("vol", StationWidgetType.VOLUME, page = 0, col = 0, row = 4, colSpan = 1, rowSpan = 1)
        val layout = PlayerGridLayout(pageCount = 1, items = listOf(wave, track, vol))

        // Drag waveform down onto track row (row 3): waveform doesn't leave col 5 wide enough for track,
        // so track (6x1) should nudge smoothly into row 2 or row 4 instead of teleporting to row 0.
        val result = PlayerGridEngine.tryPlaceWithAutoPush(
            layout = layout,
            spec = spec,
            candidate = wave.copy(col = 0, row = 3),
            catalog = PlayerGridDefaults.stationCatalog,
            previousAnchor = wave
        )

        assertNotNull(result)
        assertValidNonOverlapping(result!!, spec)
        val movedTrack = result.items.first { it.id == "track" }
        assertTrue("Expected track pushed cleanly near row 2 or 4, got row ${movedTrack.row}", movedTrack.row in listOf(2, 4, 5))
    }

    @Test
    fun `mode switcher widget is included in catalogs and default layouts`() {
        assertTrue(PlayerGridDefaults.stationCatalog.containsKey(StationWidgetType.MODE_SWITCHER))
        assertTrue(PlayerGridDefaults.recordingCatalog.containsKey(RecordingWidgetType.MODE_SWITCHER))
        for (spec in sampleSpecs) {
            assertTrue(
                PlayerGridDefaults.defaultStationLayout(spec).items.any { it.type == StationWidgetType.MODE_SWITCHER }
            )
            assertTrue(
                PlayerGridDefaults.defaultRecordingLayout(spec).items.any { it.type == RecordingWidgetType.MODE_SWITCHER }
            )
        }
    }

    @Test
    fun `default station and recording layouts are multi-page and include core content widgets`() {
        val essentialStation = setOf(
            StationWidgetType.COLLAPSE,
            StationWidgetType.ARTWORK,
            StationWidgetType.TITLE,
            StationWidgetType.TRACK_PILL,
            StationWidgetType.WAVEFORM,
            StationWidgetType.VOLUME,
            StationWidgetType.PLAY_PAUSE,
            StationWidgetType.LYRICS,
            StationWidgetType.TRACK_HISTORY,
            StationWidgetType.SAVED_TRACKS,
            StationWidgetType.INFO,
            StationWidgetType.MODE_SWITCHER
        )
        val essentialRecording = setOf(
            RecordingWidgetType.COLLAPSE,
            RecordingWidgetType.ARTWORK,
            RecordingWidgetType.TITLE,
            RecordingWidgetType.TRACK_PILL,
            RecordingWidgetType.SEEK_BAR,
            RecordingWidgetType.WAVEFORM,
            RecordingWidgetType.VOLUME,
            RecordingWidgetType.PLAY_PAUSE,
            RecordingWidgetType.LYRICS,
            RecordingWidgetType.TRACK_HISTORY,
            RecordingWidgetType.INFO,
            RecordingWidgetType.MODE_SWITCHER
        )
        for (spec in sampleSpecs) {
            val stLayout = PlayerGridDefaults.defaultStationLayout(spec)
            assertTrue("Expected multi-page station layout on $spec", stLayout.pageCount >= 2)
            assertTrue(
                "Missing essential station widgets on $spec: ${essentialStation - stLayout.items.map { it.type }.toSet()}",
                stLayout.items.map { it.type }.toSet().containsAll(essentialStation)
            )

            val recLayout = PlayerGridDefaults.defaultRecordingLayout(spec)
            assertTrue("Expected multi-page recording layout on $spec", recLayout.pageCount >= 2)
            assertTrue(
                "Missing essential recording widgets on $spec: ${essentialRecording - recLayout.items.map { it.type }.toSet()}",
                recLayout.items.map { it.type }.toSet().containsAll(essentialRecording)
            )
        }
    }

    @Test
    fun `minimal station and recording presets fit non-overlapping essential widgets across all specs`() {
        val essentialStation = setOf(
            StationWidgetType.COLLAPSE,
            StationWidgetType.ARTWORK,
            StationWidgetType.TITLE,
            StationWidgetType.TRACK_PILL,
            StationWidgetType.PLAY_PAUSE,
            StationWidgetType.VOLUME
        )
        val essentialRecording = setOf(
            RecordingWidgetType.COLLAPSE,
            RecordingWidgetType.ARTWORK,
            RecordingWidgetType.TITLE,
            RecordingWidgetType.TRACK_PILL,
            RecordingWidgetType.SEEK_BAR,
            RecordingWidgetType.PLAY_PAUSE,
            RecordingWidgetType.VOLUME
        )
        for (spec in sampleSpecs) {
            val stMinimal = PlayerGridPresets.minimalStationLayout(spec)
            assertValidNonOverlapping(stMinimal, spec)
            val stTypes = stMinimal.items.map { it.type }.toSet()
            assertTrue("Missing minimal station widgets on $spec", stTypes.containsAll(essentialStation))
            assertTrue("Minimal station should exclude lyrics/waveform on $spec", StationWidgetType.LYRICS !in stTypes && StationWidgetType.WAVEFORM !in stTypes)

            val recMinimal = PlayerGridPresets.minimalRecordingLayout(spec)
            assertValidNonOverlapping(recMinimal, spec)
            val recTypes = recMinimal.items.map { it.type }.toSet()
            assertTrue("Missing minimal recording widgets on $spec", recTypes.containsAll(essentialRecording))
            assertTrue("Minimal recording should exclude lyrics/waveform on $spec", RecordingWidgetType.LYRICS !in recTypes && RecordingWidgetType.WAVEFORM !in recTypes)
        }
    }
}
