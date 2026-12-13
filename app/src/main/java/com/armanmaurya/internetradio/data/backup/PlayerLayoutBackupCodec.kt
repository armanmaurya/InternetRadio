package com.armanmaurya.internetradio.data.backup

import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.RecordingWidgetType
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.util.UUID

const val PLAYER_LAYOUT_BACKUP_FORMAT = "internetradio_player_layouts"
const val PLAYER_LAYOUT_SCHEMA_VERSION = 1

data class SerializedGridSpec(
    val columns: Int,
    val rows: Int
)

data class SerializedPlacedWidget(
    val id: String,
    val type: String,
    val page: Int,
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int,
    val settings: Map<String, String>? = null
)

data class SerializedGridLayout(
    val pageCount: Int = 1,
    val authoredSpec: SerializedGridSpec? = null,
    val items: List<SerializedPlacedWidget> = emptyList()
)

data class BackupPlayerLayout(
    val id: String,
    val name: String,
    val mode: String,
    val orientation: String,
    val schemaVersion: Int = PLAYER_LAYOUT_SCHEMA_VERSION,
    val isActive: Boolean = false,
    val updatedAt: Long = 0L,
    val layout: SerializedGridLayout
)

data class PlayerLayoutBackup(
    val format: String = PLAYER_LAYOUT_BACKUP_FORMAT,
    val schemaVersion: Int = PLAYER_LAYOUT_SCHEMA_VERSION,
    val exportedAt: String = "",
    val layouts: List<BackupPlayerLayout> = emptyList()
)

object PlayerLayoutBackupCodec {

    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    fun <T : Enum<T>> encodeLayout(layout: PlayerGridLayout<T>): String =
        gson.toJson(layout.toSerialized())

    fun decodeStationLayout(json: String): PlayerGridLayout<StationWidgetType>? =
        decodeLayout(json) { name -> StationWidgetType.entries.firstOrNull { it.name == name } }

    fun decodeRecordingLayout(json: String): PlayerGridLayout<RecordingWidgetType>? =
        decodeLayout(json) { name -> RecordingWidgetType.entries.firstOrNull { it.name == name } }

    fun <T : Enum<T>> encodeSingleBackup(
        id: String,
        name: String,
        mode: PlayerLayoutMode,
        orientation: PlayerOrientation,
        layout: PlayerGridLayout<T>,
        exportedAt: String
    ): String {
        val entry = BackupPlayerLayout(
            id = id,
            name = name,
            mode = mode.name,
            orientation = orientation.name,
            schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
            isActive = true,
            updatedAt = System.currentTimeMillis(),
            layout = layout.toSerialized()
        )
        return gson.toJson(
            PlayerLayoutBackup(
                format = PLAYER_LAYOUT_BACKUP_FORMAT,
                schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                exportedAt = exportedAt,
                layouts = listOf(entry)
            )
        )
    }

    fun encodeBackup(entities: List<PlayerLayoutEntity>, exportedAt: String): String {
        val entries = entities.mapNotNull { entity ->
            val serialized = runCatching {
                gson.fromJson(entity.layoutJson, SerializedGridLayout::class.java)
            }.getOrNull() ?: return@mapNotNull null

            BackupPlayerLayout(
                id = entity.id,
                name = entity.name,
                mode = entity.mode,
                orientation = entity.orientation,
                schemaVersion = entity.schemaVersion,
                isActive = entity.isActive,
                updatedAt = entity.updatedAt,
                layout = serialized
            )
        }
        return gson.toJson(
            PlayerLayoutBackup(
                format = PLAYER_LAYOUT_BACKUP_FORMAT,
                schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                exportedAt = exportedAt,
                layouts = entries
            )
        )
    }

    fun decodeBackup(json: String): Result<List<PlayerLayoutEntity>> {
        return runCatching {
            val backup = gson.fromJson(json, PlayerLayoutBackup::class.java)
                ?: throw IllegalArgumentException("Empty layout backup")
            require(backup.format == PLAYER_LAYOUT_BACKUP_FORMAT) {
                "Unsupported layout backup format"
            }
            val parsed = backup.layouts.mapNotNull { item ->
                val mode = PlayerLayoutMode.entries.firstOrNull { it.name == item.mode }
                    ?: return@mapNotNull null
                val orientation = PlayerOrientation.entries.firstOrNull { it.name == item.orientation }
                    ?: return@mapNotNull null
                val cleanName = item.name.trim().ifBlank { "Imported Layout" }
                val cleanId = item.id.trim().ifBlank { UUID.randomUUID().toString() }

                val normalizedJson = when (mode) {
                    PlayerLayoutMode.STATION -> {
                        val decoded = decodeSerialized(item.layout) { name ->
                            StationWidgetType.entries.firstOrNull { it.name == name }
                        }
                        encodeLayout(decoded)
                    }
                    PlayerLayoutMode.RECORDING -> {
                        val decoded = decodeSerialized(item.layout) { name ->
                            RecordingWidgetType.entries.firstOrNull { it.name == name }
                        }
                        encodeLayout(decoded)
                    }
                }

                PlayerLayoutEntity(
                    id = cleanId,
                    name = cleanName,
                    mode = mode.name,
                    orientation = orientation.name,
                    isActive = item.isActive,
                    schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                    layoutJson = normalizedJson,
                    updatedAt = item.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            }
            require(parsed.isNotEmpty()) { "No valid layouts found in backup" }
            parsed
        }
    }

    private fun <T : Enum<T>> PlayerGridLayout<T>.toSerialized(): SerializedGridLayout =
        SerializedGridLayout(
            pageCount = pageCount.coerceAtLeast(1),
            authoredSpec = authoredSpec?.let { SerializedGridSpec(it.columns, it.rows) },
            items = items.map { item ->
                SerializedPlacedWidget(
                    id = item.id,
                    type = item.type.name,
                    page = item.page,
                    col = item.col,
                    row = item.row,
                    colSpan = item.colSpan,
                    rowSpan = item.rowSpan,
                    settings = item.settings.takeIf { it.isNotEmpty() }
                )
            }
        )

    private fun <T : Any> decodeLayout(
        json: String,
        resolveType: (String) -> T?
    ): PlayerGridLayout<T>? {
        val raw = runCatching {
            gson.fromJson(json, SerializedGridLayout::class.java)
        }.getOrNull() ?: return null
        return decodeSerialized(raw, resolveType)
    }

    private fun <T : Any> decodeSerialized(
        raw: SerializedGridLayout,
        resolveType: (String) -> T?
    ): PlayerGridLayout<T> {
        val decodedItems = raw.items.mapNotNull { w ->
            val resolvedType = resolveType(w.type) ?: return@mapNotNull null
            PlacedWidget(
                id = w.id.ifBlank { UUID.randomUUID().toString() },
                type = resolvedType,
                page = w.page.coerceAtLeast(0),
                col = w.col.coerceAtLeast(0),
                row = w.row.coerceAtLeast(0),
                colSpan = w.colSpan.coerceAtLeast(1),
                rowSpan = w.rowSpan.coerceAtLeast(1),
                settings = w.settings.orEmpty()
            )
        }
        val minPagesForItems = (decodedItems.maxOfOrNull { it.page } ?: 0) + 1
        val pageCount = maxOf(raw.pageCount.coerceAtLeast(1), minPagesForItems)
        val spec = raw.authoredSpec?.takeIf { it.columns > 0 && it.rows > 0 }?.let {
            GridSpec(columns = it.columns, rows = it.rows)
        }
        return PlayerGridLayout(
            pageCount = pageCount,
            items = decodedItems,
            authoredSpec = spec
        )
    }
}
