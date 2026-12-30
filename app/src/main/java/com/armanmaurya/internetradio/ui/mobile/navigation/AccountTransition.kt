package com.armanmaurya.internetradio.ui.mobile.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** What the account card in Settings and the Account screen put on the parts that move between them. */
class AccountTransitionModifiers(
    val container: Modifier = Modifier,
    val icon: Modifier = Modifier,
    /** For what is above the card in Settings. */
    val above: Modifier = Modifier,
    /** For what is below the card in Settings. */
    val below: Modifier = Modifier
)

/**
 * The account card in Settings grows into the Account screen and pushes the rest of Settings away,
 * while the profile icon moves along. Compose's shared bounds and element with their defaults, and
 * the motion of Material 3 Expressive for full screen changes.
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
internal object AccountTransition {
    private val CARD_CORNER = 24.dp
    private val motion = MotionScheme.expressive()

    /**
     * [pushOnEnter] is true only when returning to Settings from Account;
     * [pushOnExit] is true only when leaving Settings for Account.
     */
    @Composable
    fun forSettings(
        shared: SharedTransitionScope,
        visibility: AnimatedVisibilityScope,
        pushOnEnter: Boolean,
        pushOnExit: Boolean
    ): AccountTransitionModifiers {
        val height = LocalWindowInfo.current.containerSize.height
        // Saved, as the way back needs it before Settings has been laid out again.
        var belowTop by rememberSaveable { mutableIntStateOf(0) }
        val slide = motion.slowSpatialSpec<IntOffset>()
        return AccountTransitionModifiers(
            container = container(shared, visibility, cornerWhenShown = CARD_CORNER, cornerWhenHidden = 0.dp),
            icon = icon(shared, visibility),
            above = with(visibility) {
                Modifier.animateEnterExit(
                    enter = if (pushOnEnter) slideInVertically(slide) { -it } else EnterTransition.None,
                    exit = if (pushOnExit) slideOutVertically(slide) { -it } else ExitTransition.None
                )
            },
            // As far as the bottom edge of the card moves, so they stay together.
            below = with(visibility) {
                Modifier
                    .onPlaced { belowTop = it.positionInRoot().y.roundToInt() }
                    .animateEnterExit(
                        enter = if (pushOnEnter) slideInVertically(slide) { height - belowTop } else EnterTransition.None,
                        exit = if (pushOnExit) slideOutVertically(slide) { height - belowTop } else ExitTransition.None
                    )
            }
        )
    }

    @Composable
    fun forAccount(shared: SharedTransitionScope, visibility: AnimatedVisibilityScope) = AccountTransitionModifiers(
        container = container(shared, visibility, cornerWhenShown = 0.dp, cornerWhenHidden = CARD_CORNER),
        icon = icon(shared, visibility)
    )

    @Composable
    private fun icon(shared: SharedTransitionScope, visibility: AnimatedVisibilityScope): Modifier = with(shared) {
        Modifier.sharedElement(
            sharedContentState = rememberSharedContentState("account_icon"),
            animatedVisibilityScope = visibility,
            boundsTransform = { _, _ -> motion.slowSpatialSpec() },
            zIndexInOverlay = 1f
        )
    }

    @Composable
    private fun container(
        shared: SharedTransitionScope,
        visibility: AnimatedVisibilityScope,
        cornerWhenShown: Dp,
        cornerWhenHidden: Dp
    ): Modifier = with(shared) {
        val corner = visibility.transition.animateDp(
            transitionSpec = { motion.slowEffectsSpec() },
            label = "account_corner"
        ) { state -> if (state == EnterExitState.Visible) cornerWhenShown else cornerWhenHidden }
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState("account_container"),
            animatedVisibilityScope = visibility,
            boundsTransform = { _, _ -> motion.slowSpatialSpec() },
            clipInOverlayDuringTransition = remember(corner) { CornerClip(corner) }
        )
    }

    /** Reads the corner size while drawing, so nothing is recomposed on every frame. */
    private class CornerClip(private val corner: State<Dp>) : SharedTransitionScope.OverlayClip {
        private val path = Path()

        override fun getClipPath(
            sharedContentState: SharedTransitionScope.SharedContentState,
            bounds: Rect,
            layoutDirection: LayoutDirection,
            density: Density
        ): Path {
            path.rewind()
            path.addRoundRect(RoundRect(bounds, CornerRadius(with(density) { corner.value.toPx() })))
            return path
        }
    }
}
