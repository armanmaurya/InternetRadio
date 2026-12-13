@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.annotation.StringRes
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import com.armanmaurya.internetradio.R

enum class WidgetCategory(@StringRes val titleRes: Int) {
    CONTROLS(R.string.player_widget_cat_controls),
    MEDIA(R.string.player_widget_cat_media),
    PANELS(R.string.player_widget_cat_panels)
}

/**
 * Base abstraction for isolated, self-contained player grid widgets.
 * Each widget declares its own grid sizing rules, picker category, and UI renderer
 * while consuming only the raw player data slice it needs from [D].
 */
abstract class PlayerWidget<T : Enum<T>, in D>(
    val type: T,
    @StringRes val titleRes: Int,
    val category: WidgetCategory,
    val minColSpan: Int = 1,
    val minRowSpan: Int = 1,
    val maxColSpan: Int = Int.MAX_VALUE,
    val maxRowSpan: Int = Int.MAX_VALUE,
    val defaultColSpan: Int = 1,
    val defaultRowSpan: Int = 1,
    val allowMultiple: Boolean = false,
    val settings: List<WidgetSetting> = emptyList()
) {
    val meta: WidgetMeta<T> by lazy {
        WidgetMeta(
            type = type,
            titleRes = titleRes,
            minColSpan = minColSpan,
            minRowSpan = minRowSpan,
            maxColSpan = maxColSpan,
            maxRowSpan = maxRowSpan,
            defaultColSpan = defaultColSpan,
            defaultRowSpan = defaultRowSpan,
            allowMultiple = allowMultiple,
            settings = settings
        )
    }

    @Composable
    abstract fun SharedTransitionScope.Content(
        widget: PlacedWidget<T>,
        data: D
    )

    @Composable
    open fun Preview() {}
}
