package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.armanmaurya.internetradio.ui.mobile.screens.player.EqualizerStyle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.UnfoldMore
import com.armanmaurya.internetradio.ui.mobile.screens.player.EqualizerOrientation
import com.armanmaurya.internetradio.R

/**
 * A single user-tunable option of a placed widget. Values are persisted per widget instance in
 * [PlacedWidget.settings] as plain strings so the layout JSON stays schema-free.
 */
sealed class WidgetSetting(
    val key: String,
    @StringRes val titleRes: Int
) {
    class Toggle(
        key: String,
        @StringRes titleRes: Int,
        val default: Boolean
    ) : WidgetSetting(key, titleRes) {
        fun read(settings: Map<String, String>): Boolean =
            settings[key]?.toBooleanStrictOrNull() ?: default

        fun write(settings: Map<String, String>, value: Boolean): Map<String, String> =
            settings + (key to value.toString())
    }

    class Choice<E : Enum<E>>(
        key: String,
        @StringRes titleRes: Int,
        val options: List<E>,
        val default: E,
        val labelRes: (E) -> Int,
        /** When set, options render as icon-only buttons with the label as content description. */
        val icon: ((E) -> ChoiceIcon)? = null
    ) : WidgetSetting(key, titleRes) {
        fun read(settings: Map<String, String>): E =
            settings[key]?.let { name -> options.firstOrNull { it.name == name } } ?: default

        fun write(settings: Map<String, String>, value: E): Map<String, String> =
            settings + (key to value.name)

        val optionCount: Int get() = options.size

        fun selectedIndex(settings: Map<String, String>): Int = options.indexOf(read(settings))

        fun writeIndex(settings: Map<String, String>, index: Int): Map<String, String> =
            write(settings, options[index])

        @StringRes
        fun labelResAt(index: Int): Int = labelRes(options[index])

        fun iconAt(index: Int): ChoiceIcon? = icon?.invoke(options[index])
    }

    /**
     * Whole-number setting picked with a slider. With [autoLabelRes] set, the slider gains one
     * extra stop below [range] that means "automatic" and is stored as an absent value.
     */
    class Count(
        key: String,
        @StringRes titleRes: Int,
        val range: IntRange,
        @StringRes val autoLabelRes: Int? = null,
        val default: Int? = null
    ) : WidgetSetting(key, titleRes) {
        val allowsAuto: Boolean get() = autoLabelRes != null

        fun read(settings: Map<String, String>): Int? =
            settings[key]?.toIntOrNull()?.coerceIn(range) ?: default

        fun write(settings: Map<String, String>, value: Int?): Map<String, String> =
            if (value == null) settings - key else settings + (key to value.coerceIn(range).toString())
    }
}

class ChoiceIcon(val vector: ImageVector, val rotationDegrees: Float = 0f)

fun <T> PlacedWidget<T>.setting(setting: WidgetSetting.Toggle): Boolean = setting.read(settings)

fun <T> PlacedWidget<T>.setting(setting: WidgetSetting.Count): Int? = setting.read(settings)

fun <T, E : Enum<E>> PlacedWidget<T>.setting(setting: WidgetSetting.Choice<E>): E = setting.read(settings)

// ---- Shared option sets used by several widgets ----

enum class WidgetTextAlign(@StringRes val labelRes: Int, val textAlign: TextAlign) {
    START(R.string.player_widget_setting_align_start, TextAlign.Start),
    CENTER(R.string.player_widget_setting_align_center, TextAlign.Center),
    END(R.string.player_widget_setting_align_end, TextAlign.End)
}

enum class WidgetTextSize(@StringRes val labelRes: Int) {
    SMALL(R.string.player_widget_setting_size_small),
    MEDIUM(R.string.player_widget_setting_size_medium),
    LARGE(R.string.player_widget_setting_size_large);

    val lyricsStyle: TextStyle
        @Composable @ReadOnlyComposable
        get() = when (this) {
            SMALL -> MaterialTheme.typography.titleLarge
            MEDIUM -> MaterialTheme.typography.headlineMedium
            LARGE -> MaterialTheme.typography.headlineLarge
        }
}

enum class SkipInterval(val seconds: Int, @StringRes val labelRes: Int) {
    SECONDS_5(5, R.string.player_widget_setting_skip_5),
    SECONDS_10(10, R.string.player_widget_setting_skip_10),
    SECONDS_30(30, R.string.player_widget_setting_skip_30);

    val millis: Long get() = seconds * 1_000L
}

/** Material 3 Expressive icon button shape families: round morphs to square when checked and vice versa. */
enum class PlayButtonShape(@StringRes val labelRes: Int) {
    ROUND(R.string.player_widget_setting_shape_round),
    SQUARE(R.string.player_widget_setting_shape_square)
}

enum class PlayButtonStyle(@StringRes val labelRes: Int) {
    FILLED(R.string.player_widget_setting_style_filled),
    TONAL(R.string.player_widget_setting_style_tonal)
}

enum class SkipButtonStyle(@StringRes val labelRes: Int) {
    FILLED(R.string.player_widget_setting_style_filled),
    TONAL(R.string.player_widget_setting_style_tonal),
    STANDARD(R.string.player_widget_setting_style_standard)
}

enum class SeekBarStyle(@StringRes val labelRes: Int) {
    WAVE(R.string.player_widget_setting_style_wave),
    FLAT(R.string.player_widget_setting_style_flat)
}

enum class SeekBarTime(@StringRes val labelRes: Int) {
    TOTAL(R.string.player_widget_setting_time_total),
    REMAINING(R.string.player_widget_setting_time_remaining)
}

/** Artwork corner radius mapped onto the theme's expressive shape scale. */
enum class ArtworkCorner(@StringRes val labelRes: Int) {
    SMALL(R.string.player_widget_setting_size_small),
    MEDIUM(R.string.player_widget_setting_size_medium),
    LARGE(R.string.player_widget_setting_size_large);

    val shape: Shape
        @Composable @ReadOnlyComposable
        get() = when (this) {
            SMALL -> MaterialTheme.shapes.medium
            MEDIUM -> MaterialTheme.shapes.large
            LARGE -> MaterialTheme.shapes.extraLarge
        }
}

enum class LineThickness(val barWidth: Dp, val spacing: Dp, @StringRes val labelRes: Int) {
    THIN(2.dp, 2.dp, R.string.player_widget_setting_thickness_thin),
    NORMAL(3.dp, 3.dp, R.string.player_widget_setting_thickness_normal),
    THICK(5.dp, 4.dp, R.string.player_widget_setting_thickness_thick)
}

enum class TitleTextSize(@StringRes val labelRes: Int) {
    SMALL(R.string.player_widget_setting_size_small),
    MEDIUM(R.string.player_widget_setting_size_medium),
    LARGE(R.string.player_widget_setting_size_large)
}

object CommonWidgetSettings {
    val showBackground = WidgetSetting.Toggle(
        key = "background",
        titleRes = R.string.player_widget_setting_background,
        default = true
    )

    val textAlign = WidgetSetting.Choice(
        key = "align",
        titleRes = R.string.player_widget_setting_alignment,
        options = WidgetTextAlign.entries,
        default = WidgetTextAlign.START,
        labelRes = { it.labelRes }
    )

    val marquee = WidgetSetting.Toggle(
        key = "marquee",
        titleRes = R.string.player_widget_setting_marquee,
        default = true
    )

    val lyricsTextSize = WidgetSetting.Choice(
        key = "text_size",
        titleRes = R.string.player_widget_setting_text_size,
        options = WidgetTextSize.entries,
        default = WidgetTextSize.MEDIUM,
        labelRes = { it.labelRes }
    )

    val skipInterval = WidgetSetting.Choice(
        key = "skip_interval",
        titleRes = R.string.player_widget_setting_skip_interval,
        options = SkipInterval.entries,
        default = SkipInterval.SECONDS_5,
        labelRes = { it.labelRes }
    )

    val artworkShowsTrackCover = WidgetSetting.Toggle(
        key = "track_cover",
        titleRes = R.string.player_widget_setting_track_cover,
        default = false
    )

    val clockSeconds = WidgetSetting.Toggle(
        key = "seconds",
        titleRes = R.string.player_widget_setting_clock_seconds,
        default = false
    )

    val clockSecondHand = WidgetSetting.Toggle(
        key = "second_hand",
        titleRes = R.string.player_widget_setting_clock_second_hand,
        default = true
    )

    val clockDate = WidgetSetting.Toggle(
        key = "date",
        titleRes = R.string.player_widget_setting_clock_date,
        default = false
    )

    val vinylTonearm = WidgetSetting.Toggle(
        key = "tonearm",
        titleRes = R.string.player_widget_setting_tonearm,
        default = true
    )

    val playButtonShape = WidgetSetting.Choice(
        key = "shape",
        titleRes = R.string.player_widget_setting_shape,
        options = PlayButtonShape.entries,
        default = PlayButtonShape.ROUND,
        labelRes = { it.labelRes }
    )

    val playButtonStyle = WidgetSetting.Choice(
        key = "style",
        titleRes = R.string.player_widget_setting_style,
        options = PlayButtonStyle.entries,
        default = PlayButtonStyle.FILLED,
        labelRes = { it.labelRes }
    )

    val skipButtonStyle = WidgetSetting.Choice(
        key = "style",
        titleRes = R.string.player_widget_setting_style,
        options = SkipButtonStyle.entries,
        default = SkipButtonStyle.FILLED,
        labelRes = { it.labelRes }
    )

    val seekBarStyle = WidgetSetting.Choice(
        key = "style",
        titleRes = R.string.player_widget_setting_style,
        options = SeekBarStyle.entries,
        default = SeekBarStyle.WAVE,
        labelRes = { it.labelRes }
    )

    val seekBarTime = WidgetSetting.Choice(
        key = "time",
        titleRes = R.string.player_widget_setting_time,
        options = SeekBarTime.entries,
        default = SeekBarTime.TOTAL,
        labelRes = { it.labelRes }
    )

    val artworkCorner = WidgetSetting.Choice(
        key = "corner",
        titleRes = R.string.player_widget_setting_corner,
        options = ArtworkCorner.entries,
        default = ArtworkCorner.MEDIUM,
        labelRes = { it.labelRes }
    )

    val equalizerStyle = WidgetSetting.Choice(
        key = "style",
        titleRes = R.string.player_widget_setting_style,
        options = EqualizerStyle.entries,
        default = EqualizerStyle.BARS,
        labelRes = {
            when (it) {
                EqualizerStyle.BARS -> R.string.player_widget_setting_style_bars
                EqualizerStyle.DOTS -> R.string.player_widget_setting_style_dots
            }
        }
    )

    val equalizerOrientation = WidgetSetting.Choice(
        key = "orientation",
        titleRes = R.string.player_widget_setting_orientation,
        options = EqualizerOrientation.entries,
        default = EqualizerOrientation.BOTTOM,
        labelRes = {
            when (it) {
                EqualizerOrientation.BOTTOM -> R.string.player_widget_setting_orientation_bottom
                EqualizerOrientation.TOP -> R.string.player_widget_setting_orientation_top
                EqualizerOrientation.LEFT -> R.string.player_widget_setting_orientation_left
                EqualizerOrientation.RIGHT -> R.string.player_widget_setting_orientation_right
                EqualizerOrientation.VERTICAL -> R.string.player_widget_setting_orientation_vertical
                EqualizerOrientation.HORIZONTAL -> R.string.player_widget_setting_orientation_horizontal
            }
        },
        // Arrows show the direction bars grow in
        icon = {
            when (it) {
                EqualizerOrientation.BOTTOM -> ChoiceIcon(Icons.Default.ArrowUpward)
                EqualizerOrientation.TOP -> ChoiceIcon(Icons.Default.ArrowDownward)
                EqualizerOrientation.LEFT -> ChoiceIcon(Icons.AutoMirrored.Filled.ArrowForward)
                EqualizerOrientation.RIGHT -> ChoiceIcon(Icons.AutoMirrored.Filled.ArrowBack)
                EqualizerOrientation.VERTICAL -> ChoiceIcon(Icons.Default.UnfoldMore)
                EqualizerOrientation.HORIZONTAL -> ChoiceIcon(Icons.Default.UnfoldMore, rotationDegrees = 90f)
            }
        }
    )

    val equalizerMirrored = WidgetSetting.Toggle(
        key = "mirrored",
        titleRes = R.string.player_widget_setting_mirrored,
        default = false
    )

    val barCount = WidgetSetting.Count(
        key = "bar_count",
        titleRes = R.string.player_widget_setting_bar_count,
        range = 4..48,
        autoLabelRes = R.string.player_widget_setting_count_auto
    )

    val lineThickness = WidgetSetting.Choice(
        key = "thickness",
        titleRes = R.string.player_widget_setting_thickness,
        options = LineThickness.entries,
        default = LineThickness.NORMAL,
        labelRes = { it.labelRes }
    )

    val titleTextSize = WidgetSetting.Choice(
        key = "text_size",
        titleRes = R.string.player_widget_setting_text_size,
        options = TitleTextSize.entries,
        default = TitleTextSize.MEDIUM,
        labelRes = { it.labelRes }
    )

    val lyricsAlign = WidgetSetting.Choice(
        key = "align",
        titleRes = R.string.player_widget_setting_alignment,
        options = listOf(WidgetTextAlign.START, WidgetTextAlign.CENTER),
        default = WidgetTextAlign.START,
        labelRes = { it.labelRes }
    )
}

/** Title text style; MEDIUM reproduces the original look (bigger when the widget is two rows tall). */
@Composable
@ReadOnlyComposable
fun titleTextStyle(size: TitleTextSize, rowSpan: Int): TextStyle {
    val tall = rowSpan >= 2
    val typography = MaterialTheme.typography
    return when (size) {
        TitleTextSize.SMALL -> if (tall) typography.titleMedium else typography.titleSmall
        TitleTextSize.MEDIUM -> if (tall) typography.titleLarge else typography.titleMedium
        TitleTextSize.LARGE -> if (tall) typography.headlineSmall else typography.titleLarge
    }
}
