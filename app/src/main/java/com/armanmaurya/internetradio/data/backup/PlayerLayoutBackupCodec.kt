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
    /** Shared by the two halves of one layout. Files from v0.10.0 don't have it. */
    val layoutId: String? = null,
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

/** What a file holds: whole layouts, and single-orientation ones if it is from v0.10.0. */
data class DecodedPlayerLayouts(
    val layouts: List<PlayerLayoutEntity>,
    val orientationLayouts: List<OrientationLayout>
)

object PlayerLayoutBackupCodec {

    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    fun <T : Enum<T>> encodeLayout(layout: PlayerGridLayout<T>): String =
        gson.toJson(layout.toSerialized())

    fun decodeStationLayout(json: String): PlayerGridLayout<StationWidgetType>? =
        decodeLayout(json) { name -> StationWidgetType.entries.firstOrNull { it.name == name } }

    fun decodeRecordingLayout(json: String): PlayerGridLayout<RecordingWidgetType>? =
        decodeLayout(json) { name -> RecordingWidgetType.entries.firstOrNull { it.name == name } }

    /**
     * Writes each layout as two entries, one per orientation, which v0.10.0 can read as well.
     * Each entry has its widgets and its canvas size.
     */
    fun encodeBackup(entities: List<PlayerLayoutEntity>, exportedAt: String): String {
        val entries = entities.flatMap { entity ->
            PlayerOrientation.entries.mapNotNull { orientation ->
                val serialized = runCatching {
                    gson.fromJson(entity.jsonFor(orientation), SerializedGridLayout::class.java)
                }.getOrNull() ?: return@mapNotNull null

                BackupPlayerLayout(
                    id = "${entity.id}:${orientation.name}",
                    name = entity.name,
                    mode = entity.mode,
                    orientation = orientation.name,
                    layoutId = entity.id,
                    schemaVersion = entity.schemaVersion,
                    isActive = entity.isActive,
                    updatedAt = entity.updatedAt,
                    layout = serialized
                )
            }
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

    fun decodeBackup(json: String): Result<DecodedPlayerLayouts> {
        return runCatching {
            val backup = gson.fromJson(json, PlayerLayoutBackup::class.java)
                ?: throw IllegalArgumentException("Empty layout backup")
            require(backup.format == PLAYER_LAYOUT_BACKUP_FORMAT) {
                "Unsupported layout backup format"
            }
            val halves = backup.layouts.mapNotNull { item ->
                val mode = PlayerLayoutMode.entries.firstOrNull { it.name == item.mode }
                    ?: return@mapNotNull null
                val orientation = PlayerOrientation.entries.firstOrNull { it.name == item.orientation }
                    ?: return@mapNotNull null

                val normalizedJson = when (mode) {
                    PlayerLayoutMode.STATION -> encodeLayout(
                        decodeSerialized(item.layout) { name ->
                            StationWidgetType.entries.firstOrNull { it.name == name }
                        }
                    )
                    PlayerLayoutMode.RECORDING -> encodeLayout(
                        decodeSerialized(item.layout) { name ->
                            RecordingWidgetType.entries.firstOrNull { it.name == name }
                        }
                    )
                }

                item.layoutId?.trim()?.ifBlank { null } to OrientationLayout(
                    id = item.id.trim().ifBlank { UUID.randomUUID().toString() },
                    name = item.name.trim().ifBlank { "Imported Layout" },
                    mode = mode.name,
                    orientation = orientation.name,
                    isActive = item.isActive,
                    layoutJson = normalizedJson,
                    updatedAt = item.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            }
            require(halves.isNotEmpty()) { "No valid layouts found in backup" }

            val layouts = mutableListOf<PlayerLayoutEntity>()
            val single = mutableListOf<OrientationLayout>()
            halves.groupBy { (layoutId, half) -> layoutId to half.mode }.forEach { (key, group) ->
                val layoutId = key.first
                val parts = group.map { it.second }
                val portrait = parts.firstOrNull { it.orientation == PlayerOrientation.PORTRAIT.name }
                val landscape = parts.firstOrNull { it.orientation == PlayerOrientation.LANDSCAPE.name }
                if (layoutId == null || portrait == null || landscape == null) {
                    single += parts
                } else {
                    layouts += PlayerLayoutEntity(
                        id = layoutId,
                        name = portrait.name,
                        mode = portrait.mode,
                        isActive = portrait.isActive || landscape.isActive,
                        schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                        portraitJson = portrait.layoutJson,
                        landscapeJson = landscape.layoutJson,
                        updatedAt = maxOf(portrait.updatedAt, landscape.updatedAt)
                    )
                }
            }
            DecodedPlayerLayouts(layouts, single)
        }
    }

    private fun PlayerLayoutEntity.jsonFor(orientation: PlayerOrientation): String = when (orientation) {
        PlayerOrientation.PORTRAIT -> portraitJson
        PlayerOrientation.LANDSCAPE -> landscapeJson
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
