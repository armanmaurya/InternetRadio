package com.armanmaurya.internetradio.ui.car

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Opens the system screen where the station banner's "display over other apps" is granted. */
fun openOverlayPermissionSettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    try {
        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri))
    } catch (_: Exception) {
        // Some head units strip that screen: fall back to the app's info page.
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
        } catch (_: Exception) {
        }
    }
}
