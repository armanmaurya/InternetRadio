package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.annotation.StringRes
import com.armanmaurya.internetradio.R

enum class SpeakerCabinet(@StringRes val labelRes: Int) {
    WOOD(R.string.player_widget_setting_material_wood),
    DARK(R.string.player_widget_setting_material_dark),
    THEME(R.string.player_widget_setting_material_theme)
}

enum class CassetteShell(@StringRes val labelRes: Int) {
    CLEAR(R.string.player_widget_setting_material_clear),
    SMOKE(R.string.player_widget_setting_material_smoke),
    THEME(R.string.player_widget_setting_material_theme)
}

enum class PetFur(@StringRes val labelRes: Int) {
    ORANGE(R.string.player_widget_setting_fur_orange),
    GRAY(R.string.player_widget_setting_fur_gray),
    BLACK(R.string.player_widget_setting_fur_black)
}

object PlayfulWidgetSettings {
    val speakerCabinet = WidgetSetting.Choice(
        key = "cabinet",
        titleRes = R.string.player_widget_setting_cabinet,
        options = SpeakerCabinet.entries,
        default = SpeakerCabinet.WOOD,
        labelRes = { it.labelRes }
    )

    val speakerGrille = WidgetSetting.Toggle(
        key = "grille",
        titleRes = R.string.player_widget_setting_grille,
        default = false
    )

    val cassetteShell = WidgetSetting.Choice(
        key = "shell",
        titleRes = R.string.player_widget_setting_shell,
        options = CassetteShell.entries,
        default = CassetteShell.CLEAR,
        labelRes = { it.labelRes }
    )

    val petFur = WidgetSetting.Choice(
        key = "fur",
        titleRes = R.string.player_widget_setting_fur,
        options = PetFur.entries,
        default = PetFur.ORANGE,
        labelRes = { it.labelRes }
    )
}
