package com.armanmaurya.internetradio.ui.mobile.screens.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.BottomSheetScaffoldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class PlayerSheetPagesTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `expanded player is built at rest but stays hidden until the sheet moves`() {
        var progress by mutableFloatStateOf(0f)
        var builds = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PlayerSheetPages(
                progress = { progress },
                collapsedHeight = 72.dp,
                collapsed = { Box(Modifier.fillMaxWidth().height(72.dp).testTag("collapsed")) },
                expanded = {
                    remember { builds++ }
                    Box(Modifier.fillMaxSize().testTag("expanded"))
                },
                overlays = {}
            )
        }

        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("expanded").assertDoesNotExist()

        compose.mainClock.advanceTimeBy(PREPARE_DELAY_MS + 100L)
        assertEquals(1, builds)
        compose.onNodeWithTag("expanded").assertIsNotDisplayed()

        progress = 0.05f
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("expanded").assertIsDisplayed().assertTopPositionInRootIsEqualTo(72.dp)
        compose.onNodeWithTag("collapsed").assertIsDisplayed()

        progress = 0f
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("expanded").assertIsNotDisplayed()
        assertEquals("collapsing must not throw the expanded player away", 1, builds)
    }

    @Test
    fun `room for the status bar only opens near the top`() {
        var progress by mutableFloatStateOf(0.1f)
        val statusBar = 50.dp
        compose.setContent {
            PlayerSheetPages(
                progress = { progress },
                collapsedHeight = 72.dp,
                collapsed = {},
                expanded = {
                    Box(Modifier.fillMaxSize().padding(top = statusBar)) {
                        Box(Modifier.fillMaxSize().testTag("widgets"))
                    }
                },
                overlays = {},
                expandedTopInsets = WindowInsets(top = statusBar)
            )
        }

        // Right below the collapsed player for most of the drag
        for (value in listOf(0.1f, 0.5f, 0.7f)) {
            compose.runOnUiThread { progress = value }
            compose.waitForIdle()
            compose.onNodeWithTag("widgets").assertTopPositionInRootIsEqualTo(72.dp)
        }
        compose.runOnUiThread { progress = 0.85f }
        compose.waitForIdle()
        compose.onNodeWithTag("widgets").assertTopPositionInRootIsEqualTo(97.dp)
        compose.runOnUiThread { progress = 1f }
        compose.waitForIdle()
        compose.onNodeWithTag("widgets").assertTopPositionInRootIsEqualTo(122.dp)
    }

    @Test
    fun `loops and audio stop while the expanded player is asleep`() {
        var progress by mutableFloatStateOf(1f)
        var ticks = 0
        val audio = MutableStateFlow(0)
        lateinit var heard: State<Int>
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PlayerSheetPages(
                progress = { progress },
                collapsedHeight = 72.dp,
                collapsed = {},
                expanded = {
                    val awake = LocalPlayerAwake.current
                    LaunchedEffect(Unit) {
                        while (true) {
                            awake.awaitAwake()
                            ticks++
                            delay(33)
                        }
                    }
                    heard = audio.collectWhileAwake(initialValue = 0)
                },
                overlays = {}
            )
        }
        compose.mainClock.advanceTimeBy(500)
        assertTrue(ticks > 5)
        assertEquals(1, audio.subscriptionCount.value)

        compose.runOnUiThread { progress = 0f }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(200)
        val ticksAsleep = ticks
        audio.value = 7
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(ticksAsleep, ticks)
        assertEquals("nobody may listen to the audio", 0, audio.subscriptionCount.value)
        assertEquals(0, heard.value)

        compose.runOnUiThread { progress = 0.1f }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        assertTrue("loop must resume: $ticks ticks, $ticksAsleep asleep, heard ${heard.value}", ticks > ticksAsleep)
        assertEquals(7, heard.value)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `sheet carries the collapsed player past the top of the screen`() {
        lateinit var scaffoldState: BottomSheetScaffoldState
        lateinit var scope: CoroutineScope
        lateinit var progress: State<Float>
        val collapsedHeight = 72.dp
        compose.setContent {
            MaterialTheme {
                scope = rememberCoroutineScope()
                scaffoldState = rememberBottomSheetScaffoldState(
                    rememberStandardBottomSheetState(SheetValue.PartiallyExpanded, skipHiddenState = false)
                )
                var screenHeightPx by remember { mutableIntStateOf(0) }
                progress = rememberPlayerSheetProgress(
                    scaffoldState = scaffoldState,
                    bottomInset = 0.dp,
                    heightAboveScreen = collapsedHeight,
                    screenHeightPx = { screenHeightPx }
                )
                Box(Modifier.requiredSize(400.dp, 800.dp)) {
                    BottomSheetScaffold(
                        modifier = Modifier
                            .onSizeChanged { screenHeightPx = it.height }
                            .extendAboveTop(collapsedHeight),
                        scaffoldState = scaffoldState,
                        sheetPeekHeight = collapsedHeight,
                        sheetDragHandle = null,
                        sheetContent = {
                            PlayerSheetPages(
                                progress = { progress.value },
                                collapsedHeight = collapsedHeight,
                                collapsed = { Box(Modifier.fillMaxWidth().height(72.dp).testTag("collapsed")) },
                                expanded = { Box(Modifier.fillMaxSize().testTag("expanded")) },
                                overlays = {}
                            )
                        }
                    ) {
                        Box(Modifier.fillMaxSize().padding(top = collapsedHeight)) {
                            Box(Modifier.fillMaxSize().testTag("app"))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val top = compose.onNodeWithTag("app").fetchSemanticsNode().boundsInRoot.top

        fun topOf(tag: String) = with(compose.density) {
            (compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y - top).toDp().value
        }
        assertEquals(0f, progress.value, 0f)
        assertEquals(728f, topOf("collapsed"), 0.5f)

        scope.launch { scaffoldState.bottomSheetState.expand() }
        compose.waitForIdle()
        assertEquals(1f, progress.value, 0f)
        assertEquals("expanded player fills the screen exactly", 0f, topOf("expanded"), 0.5f)
        compose.onNodeWithTag("collapsed").assertDoesNotExist()

        scope.launch { scaffoldState.bottomSheetState.partialExpand() }
        compose.waitForIdle()
        assertEquals(0f, progress.value, 0f)
        assertEquals(728f, topOf("collapsed"), 0.5f)
        compose.onNodeWithTag("expanded").assertIsNotDisplayed()
    }
}
