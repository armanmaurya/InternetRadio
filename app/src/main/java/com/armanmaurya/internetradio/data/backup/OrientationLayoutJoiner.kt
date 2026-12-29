package com.armanmaurya.internetradio.data.backup

import com.armanmaurya.internetradio.data.local.entity.PlayerLayoutEntity
import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.PlayerLayoutNames
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.BuiltinLayouts
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerOrientation
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.sameArrangement
import java.util.UUID

/** A layout as v0.10.0 saved and exported it: for a single orientation. */
data class OrientationLayout(
    val id: String,
    val name: String,
    val mode: String,
    val orientation: String,
    val isActive: Boolean,
    val layoutJson: String,
    val updatedAt: Long
)

/**
 * Turns single-orientation layouts into ones that hold both. The two selected ones become one
 * layout, so the player keeps its look; every other one becomes a layout of its own. A missing
 * half is a copy of Default, or of Minimal for an edited Minimal.
 */
object OrientationLayoutJoiner {

    /** [takenNames] holds the names already in use, by mode. */
    fun join(
        old: List<OrientationLayout>,
        takenNames: Map<String, List<String>> = emptyMap()
    ): List<PlayerLayoutEntity> =
        joinMode(old, PlayerGridPresets.station, takenNames, PlayerLayoutBackupCodec::decodeStationLayout) +
            joinMode(old, PlayerGridPresets.recording, takenNames, PlayerLayoutBackupCodec::decodeRecordingLayout)

    /** [presetId] is the built-in it came from; [untouched] means it is still exactly that. */
    private class Half<T>(
        val source: OrientationLayout,
        val orientation: PlayerOrientation,
        val layout: PlayerGridLayout<T>,
        val presetId: String?,
        val untouched: Boolean
    )

    private fun <T : Enum<T>> joinMode(
        old: List<OrientationLayout>,
        builtins: BuiltinLayouts<T>,
        takenNames: Map<String, List<String>>,
        decode: (String) -> PlayerGridLayout<T>?
    ): List<PlayerLayoutEntity> {
        val mode = builtins.mode
        val halves = old.filter { it.mode == mode.name }.mapNotNull { source ->
            val orientation = PlayerOrientation.entries.firstOrNull { it.name == source.orientation }
                ?: return@mapNotNull null
            val decoded = decode(source.layoutJson) ?: return@mapNotNull null
            val layout = decoded.copy(authoredSpec = decoded.authoredSpec ?: fallbackSpec(orientation))
            val presetId = if (PlayerGridPresets.isPresetId(source.id)) {
                PlayerGridPresets.entityId(mode, source.id.substringAfterLast(':'))
            } else {
                null
            }
            Half(
                source = source,
                orientation = orientation,
                layout = layout,
                presetId = presetId,
                untouched = presetId != null &&
                    builtins.build(presetId, layout.authoredSpec!!).sameArrangement(layout)
            )
        }

        val names = takenNames[mode.name].orEmpty().toMutableList()
        val result = mutableListOf<PlayerLayoutEntity>()

        fun add(portrait: Half<T>?, landscape: Half<T>?, active: Boolean) {
            val present = listOfNotNull(portrait, landscape)
            // Minimal's name and id are reserved, so an edited one gets new ones.
            val main = present.firstOrNull { it.presetId == null } ?: present.first()
            fun missingHalf(): PlayerGridLayout<T> {
                val other = present.single()
                return builtins.build(other.presetId, PlayerGridDefaults.rotatedSpec(other.layout.authoredSpec!!))
            }
            val name = PlayerLayoutNames.unique(
                if (main.presetId == null) main.source.name else PlayerLayoutNames.CUSTOM,
                names
            )
            names += name
            result += PlayerLayoutEntity(
                id = main.source.id.takeIf { main.presetId == null } ?: UUID.randomUUID().toString(),
                name = name,
                mode = mode.name,
                isActive = active,
                schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
                portraitJson = PlayerLayoutBackupCodec.encodeLayout(portrait?.layout ?: missingHalf()),
                landscapeJson = PlayerLayoutBackupCodec.encodeLayout(landscape?.layout ?: missingHalf()),
                updatedAt = present.maxOf { it.source.updatedAt }
            )
        }

        val portrait = halves.firstOrNull { it.source.isActive && it.orientation == PlayerOrientation.PORTRAIT }
        val landscape = halves.firstOrNull { it.source.isActive && it.orientation == PlayerOrientation.LANDSCAPE }
        val selected = listOfNotNull(portrait, landscape)
        when {
            selected.isEmpty() -> Unit
            selected.all { it.untouched } -> result += selectedPreset(mode, selected.first().presetId!!)
            else -> add(portrait, landscape, active = true)
        }
        halves.filter { it !in selected && !it.untouched }.forEach { half ->
            when (half.orientation) {
                PlayerOrientation.PORTRAIT -> add(half, null, active = false)
                PlayerOrientation.LANDSCAPE -> add(null, half, active = false)
            }
        }
        return result
    }

    /** The row that marks a built-in preset as the selected layout. */
    fun selectedPreset(mode: PlayerLayoutMode, presetId: String) = PlayerLayoutEntity(
        id = presetId,
        name = "",
        mode = mode.name,
        isActive = true,
        schemaVersion = PLAYER_LAYOUT_SCHEMA_VERSION,
        portraitJson = "",
        landscapeJson = "",
        updatedAt = System.currentTimeMillis()
    )

    private fun fallbackSpec(orientation: PlayerOrientation) =
        PlayerGridDefaults.specFor(isWidescreen = orientation == PlayerOrientation.LANDSCAPE)
}
