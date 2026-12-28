package com.armanmaurya.internetradio.ui.mobile.screens.player

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Below this the sheet counts as resting, so a rounding error can't keep the player awake. */
private const val ASLEEP_PROGRESS = 0.002f

/** Lets the collapsed player finish sliding in before the expanded one is built. */
internal const val PREPARE_DELAY_MS = 600L

/** From here to the top, the expanded player moves down to make room for the status bar. */
private const val STATUS_BAR_ROOM_FROM = 0.7f

private val AlwaysAwake: State<Boolean> = mutableStateOf(true)

/**
 * False while the expanded player is kept ready behind the collapsed one. Anything in it that
 * animates, polls or listens to the audio must stop then, or it runs unseen and drains the battery.
 */
internal val LocalPlayerAwake = staticCompositionLocalOf { AlwaysAwake }

/** Suspends while the expanded player is asleep. */
internal suspend fun State<Boolean>.awaitAwake() {
    if (!value) snapshotFlow { value }.first { it }
}

/** Collects only while the expanded player is awake, and keeps the last value while it sleeps. */
@Composable
internal fun <T> Flow<T>.collectWhileAwake(initialValue: T): State<T> {
    val state = remember(this) { mutableStateOf(initialValue) }
    val isAwake = LocalPlayerAwake.current.value
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(this, isAwake, lifecycleOwner) {
        if (!isAwake) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            collect { state.value = it }
        }
    }
    return state
}

/** An endless marquee that stops while the expanded player is asleep. */
@Composable
internal fun Modifier.playerMarquee(): Modifier =
    if (LocalPlayerAwake.current.value) basicMarquee(iterations = Int.MAX_VALUE) else this

/**
 * One tall page: the collapsed player on top and the expanded one right below it. The sheet moves
 * the page as a whole. The expanded player leaves room for the status bar, which would be an empty
 * gap between the two, so it is pulled up over that room until the sheet gets near the top.
 *
 * Building the expanded player takes longer than a frame. It is built once the collapsed player
 * has settled and then kept, asleep and undrawn, so that expanding never has to wait for it.
 *
 * @param collapsedHeight how far down the expanded player starts: the sheet's whole peek height,
 * so that none of it shows at rest.
 * @param expandedTopInsets the room the expanded player itself leaves at its top.
 * @param overlays drawn over the expanded player, and kept even while it isn't built.
 */
@Composable
internal fun PlayerSheetPages(
    progress: () -> Float,
    collapsedHeight: Dp,
    collapsed: @Composable () -> Unit,
    expanded: @Composable () -> Unit,
    overlays: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    expandedTopInsets: WindowInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
) {
    val currentProgress by rememberUpdatedState(progress)
    val awake = remember { derivedStateOf { currentProgress() > ASLEEP_PROGRESS } }
    var isPrepared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(PREPARE_DELAY_MS)
        isPrepared = true
    }
    val isExpandedBuilt by remember { derivedStateOf { isPrepared || awake.value } }
    val isCollapsedOnScreen by remember { derivedStateOf { currentProgress() < 1f } }

    Box(modifier = modifier.fillMaxSize()) {
        if (isCollapsedOnScreen) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(collapsedHeight)
                    .wrapContentHeight(Alignment.Top, unbounded = true)
            ) {
                collapsed()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = collapsedHeight)
        ) {
            if (isExpandedBuilt) {
                CompositionLocalProvider(LocalPlayerAwake provides awake) {
                    Box(
                        modifier = Modifier.placedOnlyWhen(
                            isPlaced = { awake.value },
                            translationY = {
                                -expandedTopInsets.getTop(this) * (1f - statusBarRoom(currentProgress()))
                            }
                        )
                    ) {
                        expanded()
                    }
                }
            }
            overlays()
        }
    }
}

/** How much of the room for the status bar is open, from 0 to 1, starting and ending gently. */
internal fun statusBarRoom(progress: Float): Float {
    val t = ((progress - STATUS_BAR_ROOM_FROM) / (1f - STATUS_BAR_ROOM_FROM)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Measures the content either way, but leaves it out of drawing, touch and accessibility unless
 * [isPlaced]. [translationY] only moves the finished layer, so it is cheap to change every frame.
 */
private fun Modifier.placedOnlyWhen(
    isPlaced: () -> Boolean,
    translationY: Density.() -> Float
) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        if (isPlaced()) {
            placeable.placeWithLayer(0, 0) { this.translationY = translationY() }
        }
    }
}

/**
 * Makes the content taller by [extra] and lets that part stick out above the top edge. A bottom
 * sheet stops at the top of its scaffold; this lets it carry the collapsed player off the screen.
 */
internal fun Modifier.extendAboveTop(extra: Dp) = layout { measurable, constraints ->
    val extraPx = extra.roundToPx()
    val height = constraints.maxHeight
    val placeable = measurable.measure(
        constraints.copy(minHeight = height + extraPx, maxHeight = height + extraPx)
    )
    layout(placeable.width, height) { placeable.place(0, -extraPx) }
}
