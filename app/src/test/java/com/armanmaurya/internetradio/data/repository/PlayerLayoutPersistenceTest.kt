package com.armanmaurya.internetradio.data.repository

import com.armanmaurya.internetradio.data.backup.PLAYER_LAYOUT_BACKUP_FORMAT
import com.armanmaurya.internetradio.data.backup.PlayerLayoutBackupCodec
import com.armanmaurya.internetradio.data.local.dao.PlayerLayoutDao
import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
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

    override suspend fun getActive(mode: String, orientation: String): PlayerLayoutEntity? =
        rows.value.firstOrNull { it.mode == mode && it.orientation == orientation && it.isActive }

    override suspend fun upsert(entity: PlayerLayoutEntity) {
        rows.value = rows.value.filterNot { it.id == entity.id } + entity
    }

    override suspend fun upsertAll(entities: List<PlayerLayoutEntity>) {
        val incomingIds = entities.map { it.id }.toSet()
        rows.value = rows.value.filterNot { it.id in incomingIds } + entities
    }

    override suspend fun clearActive(mode: String, orientation: String) {
        rows.value = rows.value.map {
            if (it.mode == mode && it.orientation == orientation) it.copy(isActive = false) else it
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

    @Test
    fun `persists multiple layouts, switches active, duplicates, renames, and resets to default`() = runTest {
        val dao = FakePlayerLayoutDao()
        val repo = PlayerLayoutRepositoryImpl(dao)
        val spec = GridSpec(6, 14)
        val baseLayout = PlayerGridDefaults.defaultStationLayout(spec)

        val firstId = repo.createStationLayout(
            orientation = PlayerOrientation.PORTRAIT,
            name = "Lyrics Focus",
            layout = baseLayout,
            authoredSpec = spec,
            activate = true
        )
        val secondId = repo.createStationLayout(
            orientation = PlayerOrientation.PORTRAIT,
            name = "Minimal",
            layout = PlayerGridLayout(
                pageCount = 1,
                items = listOf(
                    PlacedWidget("p", StationWidgetType.PLAY_PAUSE, 0, 2, 10, 2, 1)
                ),
                authoredSpec = spec
            ),
            authoredSpec = spec,
            activate = true
        )

        var layouts = repo.observeStationLayouts().first()
        assertEquals(2, layouts.size)
        assertEquals(secondId, layouts.first { it.isActive }.id)

        repo.selectLayout(PlayerLayoutMode.STATION, PlayerOrientation.PORTRAIT, firstId)
        layouts = repo.observeStationLayouts().first()
        assertEquals(firstId, layouts.first { it.isActive }.id)

        repo.renameLayout(firstId, "Studio View")
        val dupId = repo.duplicateLayout(firstId, "Studio Copy")
        assertNotNull(dupId)
        layouts = repo.observeStationLayouts().first()
        assertEquals(3, layouts.size)
        assertTrue(layouts.any { it.id == firstId && it.name == "Studio View" })
        assertTrue(layouts.any { it.id == dupId && it.name == "Studio Copy" && it.isActive })

        // Reset to built-in default keeps saved presets intact with none active
        repo.selectLayout(PlayerLayoutMode.STATION, PlayerOrientation.PORTRAIT, null)
        layouts = repo.observeStationLayouts().first()
        assertEquals(3, layouts.size)
        assertTrue(layouts.none { it.isActive })

        repo.deleteLayout(secondId)
        assertEquals(2, repo.observeStationLayouts().first().size)
    }

    @Test
    fun `separate backup export and import round-trips station and recording layouts safely`() = runTest {
        val sourceDao = FakePlayerLayoutDao()
        val sourceRepo = PlayerLayoutRepositoryImpl(sourceDao)
        val spec = GridSpec(6, 14)

        val stationId = sourceRepo.createStationLayout(
            orientation = PlayerOrientation.PORTRAIT,
            name = "Radio Custom",
            layout = PlayerGridDefaults.defaultStationLayout(spec),
            authoredSpec = spec,
            activate = true
        )
        val recId = sourceRepo.createRecordingLayout(
            orientation = PlayerOrientation.LANDSCAPE,
            name = "Rec Wide",
            layout = PlayerGridDefaults.defaultRecordingLayout(GridSpec(12, 6)),
            authoredSpec = GridSpec(12, 6),
            activate = true
        )

        val fullBackupJson = sourceRepo.exportLayoutsJson(null)
        assertTrue(fullBackupJson.contains(PLAYER_LAYOUT_BACKUP_FORMAT))

        val targetDao = FakePlayerLayoutDao()
        val targetRepo = PlayerLayoutRepositoryImpl(targetDao)
        val importResult = targetRepo.importLayoutsJson(fullBackupJson)
        assertTrue(importResult.isSuccess)
        assertEquals(2, importResult.getOrNull()?.importedCount)

        val importedStation = targetRepo.observeStationLayouts().first()
        val importedRecording = targetRepo.observeRecordingLayouts().first()
        assertEquals(1, importedStation.size)
        assertEquals(stationId, importedStation.first().id)
        assertTrue(importedStation.first().isActive)
        assertEquals(1, importedRecording.size)
        assertEquals(recId, importedRecording.first().id)
        assertEquals(RecordingWidgetType.PLAY_PAUSE, importedRecording.first().layout.items.first { it.id == "rec_play" }.type)

        // Re-importing same backup replaces existing IDs without duplicating rows
        val reimportResult = targetRepo.importLayoutsJson(fullBackupJson)
        assertEquals(0, reimportResult.getOrNull()?.importedCount)
        assertEquals(2, reimportResult.getOrNull()?.replacedCount)
        assertEquals(1, targetRepo.observeStationLayouts().first().size)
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
        val entity = decoded.getOrThrow().single()
        val layout = PlayerLayoutBackupCodec.decodeStationLayout(entity.layoutJson)
        assertNotNull(layout)
        assertEquals(1, layout!!.items.size)
        assertEquals(StationWidgetType.PLAY_PAUSE, layout.items.single().type)
        assertNull(layout.items.firstOrNull { it.id == "future" })
        assertFalse(entity.name.isBlank())
    }

    @Test
    fun `deterministic minimal preset id updates cleanly without duplicating rows`() = runTest {
        val dao = FakePlayerLayoutDao()
        val repo = PlayerLayoutRepositoryImpl(dao)
        val spec = GridSpec(6, 14)
        val presetId = com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets.entityId(
            mode = PlayerLayoutMode.STATION,
            orientation = PlayerOrientation.PORTRAIT,
            presetId = com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets.MINIMAL_PRESET_ID
        )
        val minimal = com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets.minimalStationLayout(spec)

        repo.createStationLayout(
            orientation = PlayerOrientation.PORTRAIT,
            name = "Minimal",
            layout = minimal,
            authoredSpec = spec,
            activate = true,
            id = presetId
        )
        repo.createStationLayout(
            orientation = PlayerOrientation.PORTRAIT,
            name = "Minimal",
            layout = minimal,
            authoredSpec = spec,
            activate = true,
            id = presetId
        )

        val stored = repo.observeStationLayouts().first()
        assertEquals(1, stored.size)
        assertEquals(presetId, stored.single().id)
        assertTrue(stored.single().isActive)
    }
}
