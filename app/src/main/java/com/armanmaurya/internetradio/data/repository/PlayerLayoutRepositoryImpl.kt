package com.armanmaurya.internetradio.data.repository

import com.armanmaurya.internetradio.data.backup.PLAYER_LAYOUT_SCHEMA_VERSION
import com.armanmaurya.internetradio.data.backup.PlayerLayoutBackupCodec
import com.armanmaurya.internetradio.data.local.dao.PlayerLayoutDao
import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import com.armanmaurya.internetradio.domain.repository.PlayerLayoutRepository
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlayerLayoutRepositoryImpl @Inject constructor(
    private val dao: PlayerLayoutDao
) : PlayerLayoutRepository {

    override fun observeStationLayouts(): Flow<List<SavedPlayerLayout<StationWidgetType>>> =
        dao.observeAll().map { entities ->
            entities.mapNotNull { entity ->
                if (entity.mode != PlayerLayoutMode.STATION.name) return@mapNotNull null
                val orientation = PlayerOrientation.entries.firstOrNull { it.name == entity.orientation }
                    ?: return@mapNotNull null
                val layout = PlayerLayoutBackupCodec.decodeStationLayout(entity.layoutJson)
                    ?: return@mapNotNull null
                SavedPlayerLayout(
                    id = entity.id,
                    name = entity.name,
                    mode = PlayerLayoutMode.STATION,
                    orientation = orientation,
                    isActive = entity.isActive,
                    layout = layout,
                    updatedAt = entity.updatedAt
                )
            }
        }

    override fun observeRecordingLayouts(): Flow<List<SavedPlayerLayout<RecordingWidgetType>>> =
        dao.observeAll().map { entities ->
            entities.mapNotNull { entity ->
                if (entity.mode != PlayerLayoutMode.RECORDING.name) return@mapNotNull null
                val orientation = PlayerOrientation.entries.firstOrNull { it.name == entity.orientation }
                    ?: return@mapNotNull null
                val layout = PlayerLayoutBackupCodec.decodeRecordingLayout(entity.layoutJson)
                    ?: return@mapNotNull null
                SavedPlayerLayout(
                    id = entity.id,
                    name = entity.name,
                    mode = PlayerLayoutMode.RECORDING,
                    orientation = orientation,
                    isActive = entity.isActive,
                    layout = layout,
                    updatedAt = entity.updatedAt
                )
            }
        }

    override suspend fun saveStationLayout(
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<StationWidgetType>,
        authoredSpec: GridSpec,
        defaultName: String
    ): String = saveOrUpdateActive(
        mode = PlayerLayoutMode.STATION,
        orientation = orientation,
        layoutJson = PlayerLayoutBackupCodec.encodeLayout(layout.copy(authoredSpec = authoredSpec)),
        defaultName = defaultName
    )

    override suspend fun saveRecordingLayout(
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<RecordingWidgetType>,
        authoredSpec: GridSpec,
        defaultName: String
    ): String = saveOrUpdateActive(
        mode = PlayerLayoutMode.RECORDING,
        orientation = orientation,
        layoutJson = PlayerLayoutBackupCodec.encodeLayout(layout.copy(authoredSpec = authoredSpec)),
        defaultName = defaultName
    )

    override suspend fun createStationLayout(
        orientation: PlayerOrientation,
        name: String,
        layout: PlayerGridLayout<StationWidgetType>,
        authoredSpec: GridSpec,
        activate: Boolean,
        id: String?
    ): String = insertNewLayout(
        mode = PlayerLayoutMode.STATION,
        orientation = orientation,
        name = name,
        layoutJson = PlayerLayoutBackupCodec.encodeLayout(layout.copy(authoredSpec = authoredSpec)),
        activate = activate,
        id = id
    )

    override suspend fun createRecordingLayout(
        orientation: PlayerOrientation,
        name: String,
        layout: PlayerGridLayout<RecordingWidgetType>,
        authoredSpec: GridSpec,
        activate: Boolean,
        id: String?
    ): String = insertNewLayout(
        mode = PlayerLayoutMode.RECORDING,
        orientation = orientation,
        name = name,
        layoutJson = PlayerLayoutBackupCodec.encodeLayout(layout.copy(authoredSpec = authoredSpec)),
        activate = activate,
        id = id
    )

    override suspend fun selectLayout(
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        layoutId: String?
    ) {
        dao.selectActive(
            mode = mode.name,
            orientation = orientation.name,
            layoutId = layoutId,
            updatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun renameLayout(layoutId: String, newName: String) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        dao.rename(layoutId, cleanName, System.currentTimeMillis())
    }

    override suspend fun duplicateLayout(layoutId: String, copyName: String): String? {
        val original = dao.getById(layoutId) ?: return null
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val cleanName = copyName.trim().ifBlank { "${original.name} (Copy)" }
        dao.clearActive(original.mode, original.orientation)
        dao.upsert(
            original.copy(
                id = newId,
                name = cleanName,
                isActive = true,
                updatedAt = now
            )
        )
        return newId
    }

    override suspend fun deleteLayout(layoutId: String) {
        dao.deleteById(layoutId)
    }

    override suspend fun exportLayoutsJson(layoutIds: Set<String>?): String {
        val all = dao.getAll()
        val target = if (layoutIds == null) all else all.filter { it.id in layoutIds }
        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        return PlayerLayoutBackupCodec.encodeBackup(target, exportedAt)
    }

    override suspend fun <T : Enum<T>> exportTransientLayoutJson(
        name: String,
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<T>
    ): String {
        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        return PlayerLayoutBackupCodec.encodeSingleBackup(
            id = UUID.randomUUID().toString(),
            name = name,
            mode = mode,
            orientation = orientation,
            layout = layout,
            exportedAt = exportedAt
        )
    }

    override suspend fun importLayoutsJson(json: String): Result<PlayerLayoutImportResult> {
        val decoded = PlayerLayoutBackupCodec.decodeBackup(json)
        val incoming = decoded.getOrElse { return Result.failure(it) }

        val existing = dao.getAll().associateBy { it.id }
        var importedCount = 0
        var replacedCount = 0
        val toSave = mutableListOf<PlayerLayoutEntity>()
        val singleLayoutImport = incoming.size == 1

        for (item in incoming) {
            val existingRow = existing[item.id]
            val shouldActivate = item.isActive || singleLayoutImport || (existingRow?.isActive == true)

            if (existingRow != null) {
                replacedCount++
            } else {
                importedCount++
            }

            if (shouldActivate) {
                dao.clearActive(item.mode, item.orientation)
            }
            toSave += item.copy(
                isActive = shouldActivate,
                updatedAt = System.currentTimeMillis()
            )
        }

        dao.upsertAll(toSave)
        return Result.success(PlayerLayoutImportResult(importedCount = importedCount, replacedCount = replacedCount))
    }

    private suspend fun saveOrUpdateActive(
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        layoutJson: String,
        defaultName: String
    ): String {
        val now = System.currentTimeMillis()
        val active = dao.getActive(mode.name, orientation.name)
        return if (active != null) {
            dao.upsert(
                active.copy(
                    schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                    layoutJson = layoutJson,
                    updatedAt = now
                )
            )
            active.id
        } else {
            val newId = UUID.randomUUID().toString()
            dao.upsert(
                PlayerLayoutEntity(
                    id = newId,
                    name = defaultName.trim().ifBlank { "Custom" },
                    mode = mode.name,
                    orientation = orientation.name,
                    isActive = true,
                    schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                    layoutJson = layoutJson,
                    updatedAt = now
                )
            )
            newId
        }
    }

    private suspend fun insertNewLayout(
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        name: String,
        layoutJson: String,
        activate: Boolean,
        id: String? = null
    ): String {
        val now = System.currentTimeMillis()
        val newId = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val cleanName = name.trim().ifBlank { "Custom" }
        if (activate) {
            dao.clearActive(mode.name, orientation.name)
        }
        dao.upsert(
            PlayerLayoutEntity(
                id = newId,
                name = cleanName,
                mode = mode.name,
                orientation = orientation.name,
                isActive = activate,
                schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                layoutJson = layoutJson,
                updatedAt = now
            )
        )
        return newId
    }
}
