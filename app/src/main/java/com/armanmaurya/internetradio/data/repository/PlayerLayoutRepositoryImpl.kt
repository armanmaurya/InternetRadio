package com.armanmaurya.internetradio.data.repository

import com.armanmaurya.internetradio.data.backup.OrientationLayoutJoiner
import com.armanmaurya.internetradio.data.backup.PLAYER_LAYOUT_SCHEMA_VERSION
import com.armanmaurya.internetradio.data.backup.PlayerLayoutBackupCodec
import com.armanmaurya.internetradio.data.local.dao.PlayerLayoutDao
import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import com.armanmaurya.internetradio.domain.model.PlayerLayoutImportResult
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.PlayerLayoutNames
import com.armanmaurya.internetradio.domain.model.PlayerLayouts
import com.armanmaurya.internetradio.domain.model.SavedPlayerLayout
import com.armanmaurya.internetradio.domain.repository.PlayerLayoutRepository
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BuiltinLayouts
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.sameArrangement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** Changes read the table before writing: quick edits must not make two layouts or share a name. */
    private val writes = Mutex()

    override fun observeStationLayouts(): Flow<PlayerLayouts<StationWidgetType>> =
        observe(PlayerLayoutMode.STATION, PlayerLayoutBackupCodec::decodeStationLayout)

    override fun observeRecordingLayouts(): Flow<PlayerLayouts<RecordingWidgetType>> =
        observe(PlayerLayoutMode.RECORDING, PlayerLayoutBackupCodec::decodeRecordingLayout)

    private fun <T> observe(
        mode: PlayerLayoutMode,
        decode: (String) -> PlayerGridLayout<T>?
    ): Flow<PlayerLayouts<T>> = dao.observeAll().map { all ->
        val rows = all.filter { it.mode == mode.name }
        PlayerLayouts(
            saved = rows.filter { it.isCustom }.mapNotNull { row ->
                SavedPlayerLayout(
                    id = row.id,
                    name = row.name,
                    mode = mode,
                    portrait = decode(row.portraitJson) ?: return@mapNotNull null,
                    landscape = decode(row.landscapeJson) ?: return@mapNotNull null,
                    updatedAt = row.updatedAt
                )
            },
            selectedId = rows.firstOrNull { it.isActive }?.id
        )
    }

    override suspend fun <T : Enum<T>> saveEdit(
        builtins: BuiltinLayouts<T>,
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<T>,
        spec: GridSpec
    ): String? = writes.withLock {
        val mode = builtins.mode
        val now = System.currentTimeMillis()
        val edited = PlayerLayoutBackupCodec.encodeLayout(layout.copy(authoredSpec = spec))
        val active = dao.getActive(mode.name)

        if (active != null && active.isCustom) {
            dao.upsert(
                when (orientation) {
                    PlayerOrientation.PORTRAIT -> active.copy(portraitJson = edited, updatedAt = now)
                    PlayerOrientation.LANDSCAPE -> active.copy(landscapeJson = edited, updatedAt = now)
                }
            )
            return@withLock active.id
        }

        if (layout.sameArrangement(builtins.build(active?.id, spec))) return@withLock null

        insertAndSelect(
            mode = mode,
            name = PlayerLayoutNames.CUSTOM,
            orientation = orientation,
            current = layout.copy(authoredSpec = spec),
            other = builtins.build(active?.id, PlayerGridDefaults.rotatedSpec(spec))
        )
    }

    override suspend fun createBlankLayout(
        mode: PlayerLayoutMode,
        name: String,
        orientation: PlayerOrientation,
        spec: GridSpec
    ): String = writes.withLock {
        fun blank(spec: GridSpec) =
            PlayerGridLayout<StationWidgetType>(pageCount = 1, items = emptyList(), authoredSpec = spec)
        insertAndSelect(mode, name, orientation, blank(spec), blank(PlayerGridDefaults.rotatedSpec(spec)))
    }

    override suspend fun <T : Enum<T>> duplicateBuiltin(
        builtins: BuiltinLayouts<T>,
        presetId: String?,
        copyName: String,
        orientation: PlayerOrientation,
        spec: GridSpec
    ): String = writes.withLock {
        insertAndSelect(
            mode = builtins.mode,
            name = copyName,
            orientation = orientation,
            current = builtins.build(presetId, spec),
            other = builtins.build(presetId, PlayerGridDefaults.rotatedSpec(spec))
        )
    }

    /** Adds a custom layout under a free name; [current] is for [orientation]. Call with [writes] held. */
    private suspend fun <T : Enum<T>> insertAndSelect(
        mode: PlayerLayoutMode,
        name: String,
        orientation: PlayerOrientation,
        current: PlayerGridLayout<T>,
        other: PlayerGridLayout<T>
    ): String {
        val isPortrait = orientation == PlayerOrientation.PORTRAIT
        val created = PlayerLayoutEntity(
            id = UUID.randomUUID().toString(),
            name = PlayerLayoutNames.unique(name, customNames(mode.name)),
            mode = mode.name,
            isActive = true,
            schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
            portraitJson = PlayerLayoutBackupCodec.encodeLayout(if (isPortrait) current else other),
            landscapeJson = PlayerLayoutBackupCodec.encodeLayout(if (isPortrait) other else current),
            updatedAt = System.currentTimeMillis()
        )
        dao.saveAndSelect(listOf(created))
        return created.id
    }

    override suspend fun selectLayout(mode: PlayerLayoutMode, layoutId: String?) = writes.withLock {
        if (layoutId != null && PlayerGridPresets.isPresetId(layoutId)) {
            dao.saveAndSelect(listOf(OrientationLayoutJoiner.selectedPreset(mode, layoutId)))
        } else {
            dao.selectActive(mode.name, layoutId, System.currentTimeMillis())
        }
    }

    override suspend fun renameLayout(layoutId: String, newName: String): Boolean = writes.withLock {
        val row = dao.getById(layoutId) ?: return@withLock false
        val cleanName = newName.trim()
        if (cleanName.isEmpty() || PlayerLayoutNames.isTaken(cleanName, customNames(row.mode, except = layoutId))) {
            return@withLock false
        }
        dao.rename(layoutId, cleanName, System.currentTimeMillis())
        true
    }

    override suspend fun duplicateLayout(layoutId: String, copyName: String): String? = writes.withLock {
        val original = dao.getById(layoutId) ?: return@withLock null
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = PlayerLayoutNames.unique(
                copyName.ifBlank { "${original.name} (Copy)" },
                customNames(original.mode)
            ),
            isActive = true,
            updatedAt = System.currentTimeMillis()
        )
        dao.saveAndSelect(listOf(copy))
        copy.id
    }

    override suspend fun deleteLayout(layoutId: String) = writes.withLock {
        dao.deleteById(layoutId)
    }

    override suspend fun exportLayoutsJson(layoutIds: Set<String>?): String {
        val target = dao.getAll().filter { it.isCustom && (layoutIds == null || it.id in layoutIds) }
        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        return PlayerLayoutBackupCodec.encodeBackup(target, exportedAt)
    }

    override suspend fun importLayoutsJson(json: String): Result<PlayerLayoutImportResult> = writes.withLock {
        val decoded = PlayerLayoutBackupCodec.decodeBackup(json)
            .getOrElse { return@withLock Result.failure(it) }

        val existing = dao.getAll().filter { it.isCustom }
        val names = existing.groupBy({ it.mode }, { it.name }).mapValues { it.value.toMutableList() }.toMutableMap()
        var replacedCount = 0

        val whole = decoded.layouts.map { item ->
            val current = existing.firstOrNull { it.id == item.id && it.mode == item.mode }
            val idIsFree = existing.none { it.id == item.id } && !PlayerGridPresets.isPresetId(item.id)
            val modeNames = names.getOrPut(item.mode) { mutableListOf() }
            if (current != null) {
                replacedCount++
                modeNames.remove(current.name)
            }
            val name = PlayerLayoutNames.unique(item.name, modeNames)
            modeNames += name
            item.copy(
                id = if (current != null || idIsFree) item.id else UUID.randomUUID().toString(),
                name = name,
                isActive = item.isActive || current?.isActive == true
            )
        }
        // A file from v0.10.0 only knows one orientation, so its layouts never replace any
        val joined = OrientationLayoutJoiner.join(decoded.orientationLayouts, names).map { item ->
            if (item.isCustom) item.copy(id = UUID.randomUUID().toString()) else item
        }

        val all = whole + joined
        val customCount = all.count { it.isCustom }
        val onlyOne = all.singleOrNull { it.isCustom }
        val selectedInFile = decoded.layouts.zip(whole).filter { (source, _) -> source.isActive }.map { it.second }
        // One per player: a layout imported on its own, then the file's choice, then the current one
        val selected = all.groupBy { it.mode }.mapValues { (mode, items) ->
            onlyOne?.takeIf { it.mode == mode }
                ?: selectedInFile.firstOrNull { it.mode == mode }
                ?: items.firstOrNull { it.isActive }
        }
        val now = System.currentTimeMillis()
        val toSave = all.map { it.copy(isActive = it === selected[it.mode], updatedAt = now) }
        dao.saveAndSelect(toSave)
        Result.success(
            PlayerLayoutImportResult(importedCount = customCount - replacedCount, replacedCount = replacedCount)
        )
    }

    private suspend fun customNames(mode: String, except: String? = null): List<String> =
        dao.getAll().filter { it.mode == mode && it.isCustom && it.id != except }.map { it.name }

    private val PlayerLayoutEntity.isCustom: Boolean
        get() = !PlayerGridPresets.isPresetId(id)
}
