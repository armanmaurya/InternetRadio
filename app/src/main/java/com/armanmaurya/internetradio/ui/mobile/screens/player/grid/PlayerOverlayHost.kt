@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Allows individual grid widgets to host their own local dialog state while rendering
 * fullscreen shared-element overlays at the player's SharedTransitionLayout root.
 */
@Stable
class PlayerOverlayHost {
    private val overlays = mutableStateMapOf<String, @Composable SharedTransitionScope.() -> Unit>()
    private val openFlags = mutableStateMapOf<String, Boolean>()

    val isAnyOpen: Boolean
        get() = openFlags.values.any { it }

    internal fun updateOverlay(
        key: String,
        isOpen: Boolean,
        content: @Composable SharedTransitionScope.() -> Unit
    ) {
        overlays[key] = content
        openFlags[key] = isOpen
    }

    internal fun removeOverlay(key: String) {
        overlays.remove(key)
        openFlags.remove(key)
    }

    @Composable
    internal fun SharedTransitionScope.RenderOverlays() {
        overlays.values.forEach { render ->
            render()
        }
    }
}

@Composable
internal fun rememberPlayerOverlayHost(): PlayerOverlayHost = remember { PlayerOverlayHost() }

@Composable
internal fun PlayerOverlayHost.BindWidgetOverlay(
    key: String,
    isOpen: Boolean,
    content: @Composable SharedTransitionScope.() -> Unit
) {
    val latestContent by rememberUpdatedState(content)
    SideEffect {
        updateOverlay(key = key, isOpen = isOpen) {
            latestContent()
        }
    }
    DisposableEffect(this, key) {
        onDispose { removeOverlay(key) }
    }
}
