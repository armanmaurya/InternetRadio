package com.armanmaurya.internetradio.data.repository

import com.armanmaurya.internetradio.data.backup.PLAYER_LAYOUT_BACKUP_FORMAT
import com.armanmaurya.internetradio.data.backup.PlayerLayoutBackupCodec
import com.armanmaurya.internetradio.data.local.dao.PlayerLayoutDao
import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.PlayerLayouts
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakePlayerLayoutDao : PlayerLayoutDao {
    private val rows = MutableStateFlow<List<PlayerLayoutEntity>>(emptyList())

    override fun observeAll(): Flow<List<PlayerLayoutEntity>> =
        rows.map { list -> list.sortedWith(compareByDescending<PlayerLayoutEntity> { it.updatedAt }.thenBy { it.name }) }

    override suspend fun getAll(): List<PlayerLayoutEntity> = rows.value

    override suspend fun getById(id: String): PlayerLayoutEntity? =
        rows.value.firstOrNull { it.id == id }

    override suspend fun getActive(mode: String): PlayerLayoutEntity? =
        rows.value.firstOrNull { it.mode == mode && it.isActive }

    override suspend fun upsert(entity: PlayerLayoutEntity) {
        rows.value = rows.value.filterNot { it.id == entity.id } + entity
    }

    override suspend fun upsertAll(entities: List<PlayerLayoutEntity>) {
        val incomingIds = entities.map { it.id }.toSet()
        rows.value = rows.value.filterNot { it.id in incomingIds } + entities
    }

    override suspend fun clearActive(mode: String) {
        rows.value = rows.value.map {
            if (it.mode == mode) it.copy(isActive = false) else it
        }
    }

    override suspend fun markActive(id: String, updatedAt: Long) {
        rows.value = rows.value.map {
            if (it.id == id) it.copy(isActive = true, updatedAt = updatedAt) else it
        }
    }

    override suspend fun rename(id: String, name: String, updatedAt: Long) {
        rows.value = rows.value.map {
            if (it.id == id) it.copy(name = name, updatedAt = updatedAt) else it
        }
    }

    override suspend fun deleteById(id: String) {
        rows.value = rows.value.filterNot { it.id == id }
    }
}

class PlayerLayoutPersistenceTest {

    @Test
    fun `widget settings survive encode and decode`() {
        val layout = PlayerGridLayout(
            pageCount = 1,
            items = listOf(
                PlacedWidget(
                    id = "viz",
                    type = StationWidgetType.BAR_VISUALIZER,
                    page = 0, col = 0, row = 0, colSpan = 4, rowSpan = 1,
                    settings = mapOf("background" to "false")
                ),
                PlacedWidget("play", StationWidgetType.PLAY_PAUSE, 0, 0, 1, 2, 1)
            )
        )

        val decoded = PlayerLayoutBackupCodec.decodeStationLayout(PlayerLayoutBackupCodec.encodeLayout(layout))

        assertNotNull(decoded)
        assertEquals(layout.items[0].settings, decoded!!.items.first { it.id == "viz" }.settings)
        assertTrue(decoded.items.first { it.id == "play" }.settings.isEmpty())
    }

    private val portraitSpec = GridSpec(6, 14)
    private val landscapeSpec = GridSpec(14, 6)
    private val stations = PlayerGridPresets.station
    private val minimalId = PlayerGridPresets.entityId(PlayerLayoutMode.STATION, PlayerGridPresets.MINIMAL_PRESET_ID)

    /** A layout no built-in has, told apart by [row]. */
    private fun edit(spec: GridSpec, row: Int = 0) = PlayerGridLayout(
        pageCount = 1,
        items = listOf(PlacedWidget("p", StationWidgetType.PLAY_PAUSE, 0, 0, row, 2, 1)),
        authoredSpec = spec
    )

    private suspend fun PlayerLayoutRepositoryImpl.stationLayouts() = observeStationLayouts().first()

    private suspend fun PlayerLayoutRepositoryImpl.editPortrait(row: Int = 0) =
        saveEdit(stations, PlayerOrientation.PORTRAIT, edit(portraitSpec, row), portraitSpec)

    @Test
    fun `editing a built-in makes a custom layout with a full copy for the other orientation`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        repo.selectLayout(PlayerLayoutMode.STATION, minimalId)
        assertTrue(repo.stationLayouts().saved.isEmpty())
        assertEquals(minimalId, repo.stationLayouts().selectedId)

        val id = repo.editPortrait()

        val layouts = repo.stationLayouts()
        val custom = layouts.saved.single()
        assertEquals(id, layouts.selectedId)
        assertEquals("Custom", custom.name)
        assertEquals(edit(portraitSpec), custom.portrait)
        val rotated = PlayerGridDefaults.rotatedSpec(portraitSpec)
        assertEquals(PlayerGridPresets.minimalStationLayout(rotated), custom.landscape)
        // Shown on a slightly different landscape grid, the copy still looks like Minimal
        assertEquals(
            PlayerGridPresets.minimalStationLayout(GridSpec(13, 5)),
            stations.resolve(layouts, PlayerOrientation.LANDSCAPE, GridSpec(13, 5))
        )

        // Minimal itself is as it was
        repo.selectLayout(PlayerLayoutMode.STATION, minimalId)
        assertEquals(
            PlayerGridPresets.minimalStationLayout(portraitSpec),
            stations.resolve(repo.stationLayouts(), PlayerOrientation.PORTRAIT, portraitSpec)
        )
    }

    @Test
    fun `an edit that changes nothing makes no layout`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        val same = PlayerGridDefaults.defaultStationLayout(portraitSpec)
        assertNull(repo.saveEdit(stations, PlayerOrientation.PORTRAIT, same, portraitSpec))
        assertTrue(repo.stationLayouts().saved.isEmpty())
    }

    @Test
    fun `later edits change only their orientation of the same layout`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        val id = repo.editPortrait(row = 0)
        assertEquals(id, repo.editPortrait(row = 3))
        val landscape = edit(landscapeSpec, row = 2)
        assertEquals(id, repo.saveEdit(stations, PlayerOrientation.LANDSCAPE, landscape, landscapeSpec))

        val custom = repo.stationLayouts().saved.single()
        assertEquals(edit(portraitSpec, row = 3), custom.portrait)
        assertEquals(landscape, custom.landscape)
    }

    @Test
    fun `names are unique within a player`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        val first = repo.editPortrait()!!
        repo.selectLayout(PlayerLayoutMode.STATION, null)
        val second = repo.editPortrait()!!
        assertEquals(setOf("Custom", "Custom 2"), repo.stationLayouts().saved.map { it.name }.toSet())

        assertFalse(repo.renameLayout(second, " custom "))
        assertFalse(repo.renameLayout(second, "minimal"))
        assertFalse(repo.renameLayout(second, "Default"))
        assertTrue(repo.renameLayout(second, "CUSTOM 2"))
        assertTrue(repo.renameLayout(second, "Studio"))

        val copy = repo.duplicateLayout(first, "Studio")
        val layouts = repo.stationLayouts()
        assertEquals("Studio 2", layouts.saved.first { it.id == copy }.name)
        assertEquals(copy, layouts.selectedId)

        // The recording player has its own names
        val spec = portraitSpec
        repo.saveEdit(
            PlayerGridPresets.recording,
            PlayerOrientation.PORTRAIT,
            PlayerGridLayout(1, listOf(PlacedWidget("p", RecordingWidgetType.PLAY_PAUSE, 0, 0, 0, 2, 1)), spec),
            spec
        )
        assertEquals("Custom", repo.observeRecordingLayouts().first().saved.single().name)
    }

    @Test
    fun `a blank layout has one empty page in each orientation and can be filled`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        val id = repo.createBlankLayout(
            PlayerLayoutMode.STATION, "Studio", PlayerOrientation.LANDSCAPE, landscapeSpec
        )
        val layouts = repo.stationLayouts()
        assertEquals(id, layouts.selectedId)
        val blank = layouts.saved.single()
        assertEquals("Studio", blank.name)
        assertEquals(PlayerGridLayout<StationWidgetType>(1, emptyList(), landscapeSpec), blank.landscape)
        assertEquals(
            PlayerGridLayout<StationWidgetType>(1, emptyList(), PlayerGridDefaults.rotatedSpec(landscapeSpec)),
            blank.portrait
        )
        assertTrue(stations.resolve(layouts, PlayerOrientation.PORTRAIT, portraitSpec).items.isEmpty())

        assertEquals(id, repo.editPortrait())
        val filled = repo.stationLayouts().saved.single()
        assertEquals(edit(portraitSpec), filled.portrait)
        assertTrue(filled.landscape.items.isEmpty())
    }

    @Test
    fun `duplicating a built-in copies both orientations under a free name`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        suspend fun copy(presetId: String?, name: String) = repo.duplicateBuiltin(
            stations, presetId, name, PlayerOrientation.PORTRAIT, portraitSpec
        )
        val rotated = PlayerGridDefaults.rotatedSpec(portraitSpec)
        copy(null, "Default (Copy)")
        val second = copy(null, "Default (Copy)")
        val minimal = copy(minimalId, "Minimal (Copy)")

        val layouts = repo.stationLayouts()
        assertEquals(minimal, layouts.selectedId)
        assertEquals("Default (Copy) 2", layouts.saved.first { it.id == second }.name)
        assertEquals(
            PlayerGridDefaults.defaultStationLayout(rotated),
            layouts.saved.first { it.id == second }.landscape
        )
        val copied = layouts.saved.first { it.id == minimal }
        assertEquals(PlayerGridPresets.minimalStationLayout(portraitSpec), copied.portrait)
        assertEquals(PlayerGridPresets.minimalStationLayout(rotated), copied.landscape)
    }

    @Test
    fun `deleting the selected layout goes back to Default`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        repo.deleteLayout(repo.editPortrait()!!)
        assertEquals(PlayerLayouts<StationWidgetType>(), repo.stationLayouts())
    }

    @Test
    fun `export and import carry both orientations with their canvas sizes`() = runTest {
        val source = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        val id = source.editPortrait()!!
        source.saveEdit(stations, PlayerOrientation.LANDSCAPE, edit(landscapeSpec), landscapeSpec)
        val json = source.exportLayoutsJson(setOf(id))
        assertTrue(json.contains(PLAYER_LAYOUT_BACKUP_FORMAT))

        val target = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        target.editPortrait(row = 5)
        assertEquals(PlayerLayoutImportResult(1, 0), target.importLayoutsJson(json).getOrThrow())
        val imported = target.stationLayouts()
        val layout = imported.saved.first { it.id == id }
        assertEquals("Custom 2", layout.name)
        assertEquals(edit(portraitSpec), layout.portrait)
        assertEquals(edit(landscapeSpec), layout.landscape)
        assertEquals(id, imported.selectedId)

        // Again: replaces it, without another row
        assertEquals(PlayerLayoutImportResult(0, 1), target.importLayoutsJson(json).getOrThrow())
        assertEquals(2, target.stationLayouts().saved.size)
    }

    private fun oldEntry(id: String, name: String, orientation: String, active: Boolean, spec: GridSpec) = """
        { "id": "$id", "name": "$name", "mode": "STATION", "orientation": "$orientation", "schemaVersion": 1,
          "isActive": $active, "updatedAt": 5, "layout": ${PlayerLayoutBackupCodec.encodeLayout(edit(spec))} }
    """

    private fun oldFile(vararg entries: String) =
        """{ "format": "$PLAYER_LAYOUT_BACKUP_FORMAT", "schemaVersion": 1, "layouts": [${entries.joinToString()}] }"""

    @Test
    fun `files from v0_10_0 are added as new layouts and join the selected ones`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        val file = oldFile(
            oldEntry("a", "Tall", "PORTRAIT", true, portraitSpec),
            oldEntry("b", "Wide", "LANDSCAPE", true, landscapeSpec),
            oldEntry("c", "Tall", "PORTRAIT", false, portraitSpec)
        )
        assertEquals(PlayerLayoutImportResult(2, 0), repo.importLayoutsJson(file).getOrThrow())
        val layouts = repo.stationLayouts()
        assertEquals(setOf("Tall", "Tall 2"), layouts.saved.map { it.name }.toSet())
        val joined = layouts.saved.first { it.id == layouts.selectedId }
        assertEquals("Tall", joined.name)
        assertEquals(edit(portraitSpec), joined.portrait)
        assertEquals(edit(landscapeSpec), joined.landscape)

        repo.importLayoutsJson(file).getOrThrow()
        assertEquals(4, repo.stationLayouts().saved.size)
    }

    @Test
    fun `an edited Minimal from v0_10_0 comes in as a custom layout`() = runTest {
        val repo = PlayerLayoutRepositoryImpl(FakePlayerLayoutDao())
        repo.importLayoutsJson(
            oldFile(oldEntry("preset:STATION:PORTRAIT:minimal", "Minimal", "PORTRAIT", false, portraitSpec))
        ).getOrThrow()
        val custom = repo.stationLayouts().saved.single()
        assertEquals("Custom", custom.name)
        assertEquals(custom.id, repo.stationLayouts().selectedId)
        assertEquals(
            PlayerGridPresets.minimalStationLayout(PlayerGridDefaults.rotatedSpec(portraitSpec)),
            custom.landscape
        )
    }

    @Test
    fun `backup codec drops unknown widget types and rejects invalid format`() {
        val invalidResult = PlayerLayoutBackupCodec.decodeBackup("""{"format":"other","layouts":[]}""")
        assertTrue(invalidResult.isFailure)

        val forwardCompatJson = """
            {
              "format": "$PLAYER_LAYOUT_BACKUP_FORMAT",
              "schemaVersion": 99,
              "exportedAt": "2026-12-04T00:00:00Z",
              "layouts": [
                {
                  "id": "preset-1",
                  "name": "Future Preset",
                  "mode": "STATION",
                  "orientation": "PORTRAIT",
                  "isActive": true,
                  "layout": {
                    "pageCount": 1,
                    "authoredSpec": { "columns": 6, "rows": 14 },
                    "items": [
                      { "id": "ok", "type": "PLAY_PAUSE", "page": 0, "col": 2, "row": 12, "colSpan": 2, "rowSpan": 1 },
                      { "id": "future", "type": "FUTURE_WIDGET_XYZ", "page": 0, "col": 0, "row": 0, "colSpan": 2, "rowSpan": 1 }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val decoded = PlayerLayoutBackupCodec.decodeBackup(forwardCompatJson)
        assertTrue(decoded.isSuccess)
        val entity = decoded.getOrThrow().orientationLayouts.single()
        val layout = PlayerLayoutBackupCodec.decodeStationLayout(entity.layoutJson)
        assertNotNull(layout)
        assertEquals(1, layout!!.items.size)
        assertEquals(StationWidgetType.PLAY_PAUSE, layout.items.single().type)
        assertNull(layout.items.firstOrNull { it.id == "future" })
        assertFalse(entity.name.isBlank())
    }
}
