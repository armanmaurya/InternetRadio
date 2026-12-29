package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import com.armanmaurya.internetradio.domain.model.PlayerLayoutMode
import com.armanmaurya.internetradio.domain.model.PlayerLayouts

/** Default and the built-in presets of one player. They are built for the screen and never saved. */
class BuiltinLayouts<T : Enum<T>>(
    val mode: PlayerLayoutMode,
    val presets: List<BuiltinLayoutPreset<T>>,
    private val catalog: Map<T, WidgetMeta<T>>,
    private val buildDefault: (GridSpec) -> PlayerGridLayout<T>
) {
    private val builders: List<(GridSpec) -> PlayerGridLayout<T>> =
        listOf(buildDefault) + presets.map { it.build }

    fun entityId(preset: BuiltinLayoutPreset<T>): String = PlayerGridPresets.entityId(mode, preset.id)

    /** Builds the preset with this [entityId], or Default for null and unknown ids. */
    fun build(entityId: String?, spec: GridSpec): PlayerGridLayout<T> {
        val preset = presets.firstOrNull { entityId(it) == entityId }
        return (preset?.build ?: buildDefault)(spec)
    }

    /** The arrangement to show for the selected layout on a grid of [spec]. */
    fun resolve(
        layouts: PlayerLayouts<T>,
        orientation: PlayerOrientation,
        spec: GridSpec
    ): PlayerGridLayout<T> {
        val saved = layouts.saved.firstOrNull { it.id == layouts.selectedId }
            ?: return build(layouts.selectedId, spec)
        return fit(saved.layoutFor(orientation), spec)
    }

    /**
     * Fits a saved arrangement to [spec]. One that is still the exact copy of a built-in is built
     * again, as that suits a new size better than scaling; any other is scaled.
     */
    fun fit(layout: PlayerGridLayout<T>, spec: GridSpec): PlayerGridLayout<T> {
        val authored = layout.authoredSpec
        if (authored != null && authored != spec) {
            builders.firstOrNull { it(authored).sameArrangement(layout) }?.let { return it(spec) }
        }
        return PlayerGridEngine.adaptToSpec(layout, spec, catalog)
    }
}

/** Whether both have the same pages and widgets in the same places, whatever their order. */
fun <T> PlayerGridLayout<T>.sameArrangement(other: PlayerGridLayout<T>): Boolean =
    pageCount == other.pageCount && items.size == other.items.size && items.toSet() == other.items.toSet()
