@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.armanmaurya.internetradio.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ResizeEdge(
    val left: Boolean = false,
    val right: Boolean = false,
    val top: Boolean = false,
    val bottom: Boolean = false
) {
    LEFT(left = true),
    RIGHT(right = true),
    TOP(top = true),
    BOTTOM(bottom = true),
    TOP_LEFT(left = true, top = true),
    BOTTOM_LEFT(left = true, bottom = true),
    BOTTOM_RIGHT(right = true, bottom = true);

    val isCorner: Boolean get() = (left || right) && (top || bottom)
}

@Composable
fun <T : Enum<T>> PlayerGridContainer(
    layout: PlayerGridLayout<T>,
    spec: GridSpec,
    catalog: Map<T, WidgetMeta<T>>,
    isEditMode: Boolean,
    onEnterEditMode: () -> Unit,
    onExitEditMode: () -> Unit,
    onLayoutChange: (PlayerGridLayout<T>) -> Unit,
    onResetLayout: () -> Unit,
    pagerUserScrollEnabled: Boolean,
    modifier: Modifier = Modifier,
    categories: Map<T, WidgetCategory>? = null,
    layoutController: PlayerLayoutUiController<T>? = null,
    isLayoutLocked: Boolean = false,
    onLayoutLockedChange: (Boolean) -> Unit = {},
    widgetPreview: (@Composable (type: T) -> Unit)? = null,
    widgetContent: @Composable (widget: PlacedWidget<T>) -> Unit
) {
    BackHandler(enabled = isEditMode) {
        onExitEditMode()
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    var pendingTargetPage by remember { mutableStateOf<Int?>(null) }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { layout.pageCount.coerceAtLeast(1) }
    )
    LaunchedEffect(layout.pageCount, pendingTargetPage) {
        val target = pendingTargetPage
        if (target != null && target in 0 until layout.pageCount) {
            pendingTargetPage = null
            scope.launch {
                pagerState.animateScrollToPage(target)
            }
        } else if (pagerState.currentPage >= layout.pageCount) {
            val clamped = (layout.pageCount - 1).coerceAtLeast(0)
            scope.launch {
                pagerState.animateScrollToPage(clamped)
            }
        }
    }

    var selectedWidgetId by remember { mutableStateOf<String?>(null) }
    var draggingWidgetId by remember { mutableStateOf<String?>(null) }
    var dragOriginPage by remember { mutableStateOf<Int?>(null) }
    var dragStartFingerXInPage by remember { mutableStateOf<Float?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var resizingWidgetId by remember { mutableStateOf<String?>(null) }
    var activeResizeEdge by remember { mutableStateOf<ResizeEdge?>(null) }
    var resizeDelta by remember { mutableStateOf(Offset.Zero) }
    var showWidgetPicker by remember { mutableStateOf(false) }
    var showLayoutsSheet by remember { mutableStateOf(false) }
    var settingsWidgetId by remember { mutableStateOf<String?>(null) }

    val pendingDropOffsets = remember { mutableStateMapOf<String, Offset>() }
    var pendingCommittedLayout by remember { mutableStateOf<PlayerGridLayout<T>?>(null) }
    var stabilizedDragResult by remember { mutableStateOf<Pair<PlacedWidget<T>, PlayerGridLayout<T>?>?>(null) }
    var stabilizedResizeResult by remember { mutableStateOf<Pair<PlacedWidget<T>, PlayerGridLayout<T>?>?>(null) }
    var lastHoverCell by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var lastResizeBounds by remember { mutableStateOf<List<Int>?>(null) }

    LaunchedEffect(layout) {
        pendingCommittedLayout = null
    }

    LaunchedEffect(isEditMode, isLayoutLocked) {
        if (!isEditMode || isLayoutLocked) {
            selectedWidgetId = null
            settingsWidgetId = null
            draggingWidgetId = null
            dragOriginPage = null
            dragStartFingerXInPage = null
            dragDelta = Offset.Zero
            resizingWidgetId = null
            activeResizeEdge = null
            resizeDelta = Offset.Zero
            showWidgetPicker = false
            showLayoutsSheet = false
            pendingCommittedLayout = null
            pendingDropOffsets.clear()
            stabilizedDragResult = null
            stabilizedResizeResult = null
            lastHoverCell = null
            lastResizeBounds = null
        }
    }

    val editProgress by animateFloatAsState(
        targetValue = if (isEditMode) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "gridEditZoom"
    )

    val currentLayout by rememberUpdatedState(layout)
    val updatedIsEditMode by rememberUpdatedState(isEditMode)
    val updatedIsLayoutLocked by rememberUpdatedState(isLayoutLocked)

    // Shakes the lock and vibrates briefly when the user tries to move a widget while locked
    val lockShake = remember { Animatable(0f) }
    val signalLayoutLocked: () -> Unit = {
        haptic.performHapticFeedback(
            // The Reject effect only exists on Android 11+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackType.Reject
            else HapticFeedbackType.LongPress
        )
        scope.launch {
            lockShake.snapTo(0f)
            lockShake.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 320
                    -5f at 50
                    5f at 120
                    -3f at 190
                    3f at 250
                }
            )
        }
    }
    val updatedCurrentPage by rememberUpdatedState(pagerState.currentPage)
    val updatedTargetPage by rememberUpdatedState(pagerState.targetPage)
    val activeDragWidget = draggingWidgetId?.let { id -> layout.items.firstOrNull { it.id == id } }
    val activeResizeWidget = resizingWidgetId?.let { id -> layout.items.firstOrNull { it.id == id } }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val horizontalPadDp = 8.dp
        val pagerIndicatorReserveDp = 18.dp
        val gridAreaHeightDp = (maxHeight - pagerIndicatorReserveDp).coerceAtLeast(1.dp)
        val pageWidthPx = with(density) { (maxWidth - horizontalPadDp * 2).toPx() }.coerceAtLeast(1f)
        val pageHeightPx = with(density) { gridAreaHeightDp.toPx() }.coerceAtLeast(1f)
        val cellWidthPx = pageWidthPx / spec.columns
        val cellHeightPx = pageHeightPx / spec.rows

        // Launcher-style invariant workspace scale: shrinks smoothly into center gutter without reflowing cells
        val topChromeDp = 44.dp
        val bottomChromeDp = 68.dp
        val availableEditHeight = (maxHeight - topChromeDp - bottomChromeDp).coerceAtLeast(140.dp)
        val targetEditScale = (availableEditHeight / gridAreaHeightDp).coerceIn(0.68f, 0.86f)
        val targetEditTransYDp = (topChromeDp - bottomChromeDp + pagerIndicatorReserveDp) * 0.5f
        val currentScale = 1f + (targetEditScale - 1f) * editProgress
        val currentTransYPx = with(density) { (targetEditTransYDp * editProgress).toPx() }
        val updatedScale by rememberUpdatedState(currentScale)

        // Immediate hover target while dragging (used for ghost box + dwell-stabilized auto-push)
        val hoverCandidate: PlacedWidget<T>? = remember(
            activeDragWidget,
            dragDelta,
            pagerState.targetPage,
            cellWidthPx,
            cellHeightPx,
            spec
        ) {
            activeDragWidget?.let { orig ->
                val originX = orig.col * cellWidthPx
                val originY = orig.row * cellHeightPx
                val targetCol = ((originX + dragDelta.x) / cellWidthPx)
                    .roundToInt()
                    .coerceIn(0, (spec.columns - orig.colSpan).coerceAtLeast(0))
                val targetRow = ((originY + dragDelta.y) / cellHeightPx)
                    .roundToInt()
                    .coerceIn(0, (spec.rows - orig.rowSpan).coerceAtLeast(0))
                orig.copy(
                    page = pagerState.targetPage,
                    col = targetCol,
                    row = targetRow
                )
            }
        }

        val resizeCandidate: PlacedWidget<T>? = remember(
            activeResizeWidget,
            activeResizeEdge,
            resizeDelta,
            cellWidthPx,
            cellHeightPx,
            spec,
            catalog
        ) {
            val edge = activeResizeEdge
            if (activeResizeWidget != null && edge != null) {
                val meta = catalog[activeResizeWidget.type]
                val minW = (meta?.minColSpan ?: 1).coerceIn(1, spec.columns)
                val maxW = (meta?.maxColSpan ?: spec.columns).coerceIn(minW, spec.columns)
                val minH = (meta?.minRowSpan ?: 1).coerceIn(1, spec.rows)
                val maxH = (meta?.maxRowSpan ?: spec.rows).coerceIn(minH, spec.rows)

                val dCols = (resizeDelta.x / cellWidthPx).roundToInt()
                val dRows = (resizeDelta.y / cellHeightPx).roundToInt()

                var newCol = activeResizeWidget.col
                var newRow = activeResizeWidget.row
                var newW = activeResizeWidget.colSpan
                var newH = activeResizeWidget.rowSpan

                if (edge.right) {
                    newW = (activeResizeWidget.colSpan + dCols).coerceIn(minW, maxW.coerceAtMost(spec.columns - newCol))
                } else if (edge.left) {
                    val rightEdge = activeResizeWidget.col + activeResizeWidget.colSpan
                    newCol = (activeResizeWidget.col + dCols).coerceIn((rightEdge - maxW).coerceAtLeast(0), rightEdge - minW)
                    newW = rightEdge - newCol
                }
                if (edge.bottom) {
                    newH = (activeResizeWidget.rowSpan + dRows).coerceIn(minH, maxH.coerceAtMost(spec.rows - newRow))
                } else if (edge.top) {
                    val bottomEdge = activeResizeWidget.row + activeResizeWidget.rowSpan
                    newRow = (activeResizeWidget.row + dRows).coerceIn((bottomEdge - maxH).coerceAtLeast(0), bottomEdge - minH)
                    newH = bottomEdge - newRow
                }

                activeResizeWidget.copy(
                    col = newCol,
                    row = newRow,
                    colSpan = newW,
                    rowSpan = newH
                )
            } else {
                null
            }
        }

        // Android Launcher reorder dwell: wait ~150ms on occupied cells before pushing neighbors
        // so dragging quickly across widgets stays calm without scattering items on the way.
        LaunchedEffect(
            activeDragWidget?.id,
            hoverCandidate?.page,
            hoverCandidate?.col,
            hoverCandidate?.row,
            layout
        ) {
            val cand = hoverCandidate
            val orig = activeDragWidget
            if (cand == null || orig == null) {
                stabilizedDragResult = null
                lastHoverCell = null
                return@LaunchedEffect
            }
            val hoverKey = Triple(cand.page, cand.col, cand.row)
            if (lastHoverCell != null && lastHoverCell != hoverKey) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastHoverCell = hoverKey

            val pageOthers = layout.items.filter { it.id != cand.id && it.page == cand.page }
            val hasCollision = pageOthers.any { PlayerGridEngine.overlaps(it, cand) }
            if (hasCollision) {
                delay(150L)
            }
            val resolved = PlayerGridEngine.tryPlaceWithAutoPush(
                layout = layout,
                spec = spec,
                candidate = cand,
                catalog = catalog,
                previousAnchor = orig
            )
            val previewBox = resolved?.items?.firstOrNull { it.id == cand.id } ?: cand
            stabilizedDragResult = previewBox to resolved
        }

        LaunchedEffect(
            activeResizeWidget?.id,
            resizeCandidate?.col,
            resizeCandidate?.row,
            resizeCandidate?.colSpan,
            resizeCandidate?.rowSpan,
            layout
        ) {
            val cand = resizeCandidate
            val orig = activeResizeWidget
            if (cand == null || orig == null) {
                stabilizedResizeResult = null
                lastResizeBounds = null
                return@LaunchedEffect
            }
            val boundsKey = listOf(cand.col, cand.row, cand.colSpan, cand.rowSpan)
            if (lastResizeBounds != null && lastResizeBounds != boundsKey) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastResizeBounds = boundsKey

            val pageOthers = layout.items.filter { it.id != cand.id && it.page == cand.page }
            val hasCollision = pageOthers.any { PlayerGridEngine.overlaps(it, cand) }
            if (hasCollision) {
                delay(120L)
            }
            val resolved = PlayerGridEngine.tryPlaceWithAutoPush(
                layout = layout,
                spec = spec,
                candidate = cand,
                catalog = catalog,
                previousAnchor = orig
            )
            val previewBox = resolved?.items?.firstOrNull { it.id == cand.id } ?: cand
            stabilizedResizeResult = previewBox to resolved
        }

        // Edge-dwell page switching while dragging across pages
        val edgeDirection = remember(activeDragWidget, dragDelta, dragStartFingerXInPage, pageWidthPx, cellWidthPx) {
            if (activeDragWidget == null) {
                0
            } else {
                val centerX = (activeDragWidget.col * cellWidthPx) +
                    (activeDragWidget.colSpan * cellWidthPx * 0.5f) +
                    dragDelta.x
                val pointerX = (dragStartFingerXInPage ?: centerX) + dragDelta.x
                val edgeMargin = pageWidthPx * 0.10f
                when {
                    pointerX < edgeMargin || centerX < edgeMargin -> -1
                    pointerX > pageWidthPx - edgeMargin || centerX > pageWidthPx - edgeMargin -> 1
                    else -> 0
                }
            }
        }
        LaunchedEffect(edgeDirection, draggingWidgetId, pagerState.settledPage) {
            val activeId = draggingWidgetId
            if (edgeDirection != 0 && activeId != null) {
                delay(420L)
                val targetPage = pagerState.settledPage + edgeDirection
                if (draggingWidgetId == activeId &&
                    !pagerState.isScrollInProgress &&
                    targetPage in 0 until currentLayout.pageCount
                ) {
                    // Launch in composition scope so currentPage changing at 50% never cancels animateScrollToPage mid-transition.
                    scope.launch {
                        pagerState.animateScrollToPage(targetPage)
                    }
                }
            }
        }
        LaunchedEffect(draggingWidgetId) {
            if (draggingWidgetId == null && pagerState.currentPageOffsetFraction != 0f && !pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(pagerState.targetPage.coerceIn(0, (currentLayout.pageCount - 1).coerceAtLeast(0)))
            }
        }

        val activePreviewResult = stabilizedDragResult ?: stabilizedResizeResult
        val currentResizeResult by rememberUpdatedState(stabilizedResizeResult)
        val displayLayout = activePreviewResult?.second ?: pendingCommittedLayout ?: layout

        // Main Horizontal Pager Grid (constant unscaled layout coords -> GPU scaled during Edit Mode)
        val pageStateHolder = rememberSaveableStateHolder()
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = if (isEditMode) (layout.pageCount - 1).coerceAtLeast(1) else 1,
                userScrollEnabled = pagerUserScrollEnabled && draggingWidgetId == null && resizingWidgetId == null,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(gridAreaHeightDp)
            ) { page ->
                pageStateHolder.SaveableStateProvider(page) {
                val rawPageItems = displayLayout.items.filter { it.page == page }
                // Keep the dragged widget mounted on its origin page (invisible) so its pointerInput stays alive
                // even across edge-dwell page switches, while skipping any duplicate on other pages.
                val pageItems = remember(rawPageItems, draggingWidgetId, dragOriginPage, activeDragWidget, page) {
                    val filtered = if (draggingWidgetId != null && page != dragOriginPage) {
                        rawPageItems.filterNot { it.id == draggingWidgetId }
                    } else {
                        rawPageItems
                    }
                    if (draggingWidgetId != null && page == dragOriginPage && activeDragWidget != null && filtered.none { it.id == activeDragWidget.id }) {
                        filtered + activeDragWidget
                    } else {
                        filtered
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPadDp)
                        .graphicsLayer {
                            scaleX = currentScale
                            scaleY = currentScale
                            translationY = currentTransYPx
                        }
                        .then(
                            if (editProgress > 0.01f) {
                                Modifier
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.28f * editProgress)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f * editProgress),
                                        shape = RoundedCornerShape(22.dp)
                                    )
                            } else {
                                Modifier
                            }
                        )
                        .pointerInput(isEditMode) {
                            detectTapGestures(
                                onLongPress = {
                                    if (!isEditMode) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onEnterEditMode()
                                    }
                                },
                                onTap = {
                                    if (isEditMode) selectedWidgetId = null
                                }
                            )
                        }
                ) {
                    // Subtle grid dots fading cleanly with Edit Mode zoom
                    if (editProgress > 0.01f) {
                        val dotColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f * editProgress)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cw = size.width / spec.columns
                            val ch = size.height / spec.rows
                            val r = 1.75.dp.toPx()
                            for (rowIdx in 0..spec.rows) {
                                for (colIdx in 0..spec.columns) {
                                    drawCircle(
                                        color = dotColor,
                                        radius = r,
                                        center = Offset(colIdx * cw, rowIdx * ch)
                                    )
                                }
                            }
                        }
                    }

                    // Smoothly animated drop / resize footprint indicator
                    val ghostCandidate = hoverCandidate ?: activePreviewResult?.first
                    if (isEditMode && ghostCandidate != null && ghostCandidate.page == page) {
                        val isValid = if (activePreviewResult != null &&
                            activePreviewResult.first.page == ghostCandidate.page &&
                            activePreviewResult.first.col == ghostCandidate.col &&
                            activePreviewResult.first.row == ghostCandidate.row
                        ) {
                            activePreviewResult.second != null
                        } else {
                            true
                        }
                        val animPreviewOffset by animateIntOffsetAsState(
                            targetValue = IntOffset(
                                (ghostCandidate.col * cellWidthPx).roundToInt(),
                                (ghostCandidate.row * cellHeightPx).roundToInt()
                            ),
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "previewCellOffset"
                        )
                        val animPreviewW by animateDpAsState(
                            targetValue = with(density) { (ghostCandidate.colSpan * cellWidthPx).toDp() },
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                            label = "previewCellW"
                        )
                        val animPreviewH by animateDpAsState(
                            targetValue = with(density) { (ghostCandidate.rowSpan * cellHeightPx).toDp() },
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                            label = "previewCellH"
                        )

                        Box(
                            modifier = Modifier
                                .offset { animPreviewOffset }
                                .size(width = animPreviewW, height = animPreviewH)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isValid) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                )
                                .border(
                                    width = 1.75.dp,
                                    color = if (isValid) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.error,
                                    shape = RoundedCornerShape(16.dp)
                                )
                        )
                    }

                    if (pageItems.isEmpty() && draggingWidgetId == null) {
                        Text(
                            text = stringResource(R.string.player_grid_empty_page),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        )
                    }

                    // Spring-animated widgets on this page (active drag visual is drawn in floating overlay)
                    pageItems.forEach { widget ->
                        key(widget.id) {
                            val isDraggingThis = draggingWidgetId == widget.id
                            val isResizingThis = resizingWidgetId == widget.id
                            val isSelected = isEditMode && !isLayoutLocked && selectedWidgetId == widget.id

                            val targetX = widget.col * cellWidthPx
                            val targetY = widget.row * cellHeightPx
                            val targetW = widget.colSpan * cellWidthPx
                            val targetH = widget.rowSpan * cellHeightPx

                            val animOffset = remember {
                                val releaseStart = pendingDropOffsets.remove(widget.id)
                                Animatable(releaseStart ?: Offset(targetX, targetY), Offset.VectorConverter)
                            }
                            val animSize = remember {
                                Animatable(Size(targetW, targetH), Size.VectorConverter)
                            }

                            LaunchedEffect(targetX, targetY, isDraggingThis) {
                                if (!isDraggingThis) {
                                    pendingDropOffsets.remove(widget.id)?.let { releaseStart ->
                                        animOffset.snapTo(releaseStart)
                                    }
                                    val target = Offset(targetX, targetY)
                                    if (animOffset.value != target) {
                                        animOffset.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(
                                                dampingRatio = 0.82f,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                }
                            }
                            LaunchedEffect(targetW, targetH) {
                                val target = Size(targetW, targetH)
                                if (animSize.value != target) {
                                    animSize.animateTo(
                                        targetValue = target,
                                        animationSpec = spring(
                                            dampingRatio = 0.85f,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }

                            val visualW = with(density) { animSize.value.width.toDp() }
                            val visualH = with(density) { animSize.value.height.toDp() }

                            Box(
                                modifier = Modifier
                                    .zIndex(if (isResizingThis) 10f else if (isSelected) 5f else 1f)
                                    .offset {
                                        val drawOffset = pendingDropOffsets[widget.id] ?: animOffset.value
                                        IntOffset(
                                            drawOffset.x.roundToInt(),
                                            drawOffset.y.roundToInt()
                                        )
                                    }
                                    .size(width = visualW, height = visualH)
                                    .alpha(if (isDraggingThis) 0f else 1f)
                                    .padding(3.dp)
                            ) {
                                var widgetCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onGloballyPositioned { widgetCoords = it }
                                        .then(
                                            if (editProgress > 0.01f) {
                                                Modifier
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .border(
                                                        width = if (isSelected) 2.dp else 1.dp,
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f * editProgress)
                                                        },
                                                        shape = RoundedCornerShape(16.dp)
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        // Android Home Screen logic: hold-and-drag lifts & drags any widget
                                        // (from Edit Mode OR directly from Play Mode), while quick swipes pass through to Pager/Controls.
                                        .pointerInput(widget.id, spec, catalog) {
                                            val touchSlop = viewConfiguration.touchSlop
                                            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                            awaitEachGesture {
                                                val down = awaitFirstDown(
                                                    requireUnconsumed = false,
                                                    pass = PointerEventPass.Initial
                                                )
                                                val downUptime = down.uptimeMillis
                                                var lastUptime = downUptime
                                                var pointerId = down.id
                                                var lastPos = down.position
                                                val downPos = down.position
                                                var longPressed = false
                                                var releasedEarly = false
                                                var movedBeforeLongPress = false

                                                while (!releasedEarly && !movedBeforeLongPress && !longPressed) {
                                                    val remaining = longPressTimeout - (lastUptime - downUptime)
                                                    if (remaining <= 0L) {
                                                        longPressed = true
                                                        break
                                                    }
                                                    val event = withTimeoutOrNull(remaining) {
                                                        awaitPointerEvent(PointerEventPass.Initial)
                                                    }
                                                    if (event == null) {
                                                        longPressed = true
                                                        break
                                                    }
                                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                                        ?: event.changes.firstOrNull { it.pressed }
                                                    if (change == null || !change.pressed) {
                                                        releasedEarly = true
                                                    } else {
                                                        pointerId = change.id
                                                        lastPos = change.position
                                                        lastUptime = change.uptimeMillis
                                                        if ((change.position - downPos).getDistance() > touchSlop) {
                                                            movedBeforeLongPress = true
                                                        }
                                                    }
                                                }

                                                if (!longPressed) return@awaitEachGesture

                                                if (updatedIsLayoutLocked) {
                                                    // Locked: holding may open Edit Mode, but never lifts the widget
                                                    var signalled = updatedIsEditMode
                                                    if (signalled) {
                                                        signalLayoutLocked()
                                                    } else {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onEnterEditMode()
                                                    }
                                                    while (true) {
                                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                                        event.changes.forEach { it.consume() }
                                                        val change = event.changes.firstOrNull { it.id == pointerId }
                                                        if (change == null || !change.pressed) break
                                                        if (!signalled && (change.position - lastPos).getDistance() > touchSlop) {
                                                            signalled = true
                                                            signalLayoutLocked()
                                                        }
                                                    }
                                                    return@awaitEachGesture
                                                }

                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                val coordsAtLift = widgetCoords
                                                val startRootPos = if (coordsAtLift != null && coordsAtLift.isAttached) {
                                                    coordsAtLift.localToRoot(lastPos)
                                                } else {
                                                    Offset.Zero
                                                }
                                                if (!updatedIsEditMode) {
                                                    onEnterEditMode()
                                                }
                                                dragOriginPage = updatedCurrentPage
                                                dragStartFingerXInPage = (widget.col * cellWidthPx) + lastPos.x
                                                draggingWidgetId = widget.id
                                                selectedWidgetId = widget.id
                                                dragDelta = Offset.Zero

                                                var totalDragged = 0f
                                                var cancelled = false
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val activeChange = event.changes.firstOrNull { it.id == pointerId }
                                                        ?: event.changes.firstOrNull()
                                                    if (activeChange == null) {
                                                        cancelled = true
                                                        break
                                                    }
                                                    event.changes.forEach { it.consume() }
                                                    if (!activeChange.pressed) {
                                                        break
                                                    }
                                                    val coords = widgetCoords
                                                    if (coords != null && coords.isAttached) {
                                                        val rootNow = coords.localToRoot(activeChange.position)
                                                        dragDelta = (rootNow - startRootPos) / updatedScale.coerceAtLeast(0.1f)
                                                        totalDragged = maxOf(totalDragged, dragDelta.getDistance())
                                                    }
                                                }

                                                // Locked mid-drag (second finger): the lock already reset the drag state
                                                if (updatedIsLayoutLocked) return@awaitEachGesture

                                                val orig = currentLayout.items.firstOrNull { it.id == widget.id }
                                                if (!cancelled && orig != null && totalDragged > touchSlop * 0.5f) {
                                                    val releaseOffset = Offset(
                                                        x = (orig.col * cellWidthPx) + dragDelta.x,
                                                        y = (orig.row * cellHeightPx) + dragDelta.y
                                                    )
                                                    pendingDropOffsets[widget.id] = releaseOffset
                                                    val origX = orig.col * cellWidthPx
                                                    val origY = orig.row * cellHeightPx
                                                    val targetCol = ((origX + dragDelta.x) / cellWidthPx)
                                                        .roundToInt()
                                                        .coerceIn(0, (spec.columns - orig.colSpan).coerceAtLeast(0))
                                                    val targetRow = ((origY + dragDelta.y) / cellHeightPx)
                                                        .roundToInt()
                                                        .coerceIn(0, (spec.rows - orig.rowSpan).coerceAtLeast(0))
                                                    val candidate = orig.copy(
                                                        page = updatedTargetPage.coerceIn(0, (currentLayout.pageCount - 1).coerceAtLeast(0)),
                                                        col = targetCol,
                                                        row = targetRow
                                                    )
                                                    val resolved = PlayerGridEngine.tryPlaceWithAutoPush(
                                                        layout = currentLayout,
                                                        spec = spec,
                                                        candidate = candidate,
                                                        catalog = catalog,
                                                        previousAnchor = orig
                                                    )
                                                    if (resolved != null) {
                                                        pendingCommittedLayout = resolved
                                                        onLayoutChange(resolved)
                                                    }
                                                } else if (orig != null) {
                                                    pendingDropOffsets[widget.id] = Offset(
                                                        x = (orig.col * cellWidthPx) + dragDelta.x,
                                                        y = (orig.row * cellHeightPx) + dragDelta.y
                                                    )
                                                }
                                                draggingWidgetId = null
                                                dragOriginPage = null
                                                dragStartFingerXInPage = null
                                                dragDelta = Offset.Zero
                                                stabilizedDragResult = null
                                                lastHoverCell = null
                                            }
                                        }
                                ) {
                                    widgetContent(widget)

                                    if (isEditMode) {
                                        // In Edit Mode, block widget playback clicks while letting taps select and swipes scroll Pager
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(widget.id) {
                                                    detectTapGestures(
                                                        onTap = {
                                                            if (!updatedIsLayoutLocked) {
                                                                selectedWidgetId = if (selectedWidgetId == widget.id) null else widget.id
                                                            }
                                                        }
                                                    )
                                                }
                                        )
                                    }
                                }

                                // Selected widget controls: Remove badge + 4 root-coordinate resize handles
                                if (isSelected && !isDraggingThis) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-4).dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.errorContainer)
                                            .border(1.dp, MaterialTheme.colorScheme.error, CircleShape)
                                            .clickable {
                                                selectedWidgetId = null
                                                onLayoutChange(PlayerGridEngine.removeWidget(currentLayout, widget.id))
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.player_grid_cd_remove_widget),
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }

                                    val handleColor = MaterialTheme.colorScheme.primary
                                    val handleBorder = MaterialTheme.colorScheme.surface
                                    val edges = listOf(
                                        ResizeEdge.LEFT to Alignment.CenterStart,
                                        ResizeEdge.RIGHT to Alignment.CenterEnd,
                                        ResizeEdge.TOP to Alignment.TopCenter,
                                        ResizeEdge.BOTTOM to Alignment.BottomCenter,
                                        ResizeEdge.TOP_LEFT to Alignment.TopStart,
                                        ResizeEdge.BOTTOM_LEFT to Alignment.BottomStart,
                                        ResizeEdge.BOTTOM_RIGHT to Alignment.BottomEnd
                                    )
                                    edges.forEach { (edge, align) ->
                                        val isHorizontalEdge = edge == ResizeEdge.TOP || edge == ResizeEdge.BOTTOM
                                        var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .align(align)
                                                .then(
                                                    if (edge.isCorner) {
                                                        Modifier.offset(
                                                            x = if (edge.left) (-4).dp else 4.dp,
                                                            y = if (edge.top) (-4).dp else 4.dp
                                                        )
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .size(
                                                    width = when {
                                                        edge.isCorner -> 22.dp
                                                        isHorizontalEdge -> 32.dp
                                                        else -> 18.dp
                                                    },
                                                    height = when {
                                                        edge.isCorner -> 22.dp
                                                        isHorizontalEdge -> 18.dp
                                                        else -> 32.dp
                                                    }
                                                )
                                                .onGloballyPositioned { handleCoords = it }
                                                .pointerInput(widget.id, edge, spec, catalog) {
                                                    var startRoot = Offset.Zero
                                                    detectDragGestures(
                                                        onDragStart = { startOffset ->
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            startRoot = handleCoords?.localToRoot(startOffset) ?: Offset.Zero
                                                            resizingWidgetId = widget.id
                                                            activeResizeEdge = edge
                                                            resizeDelta = Offset.Zero
                                                        },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            val coords = handleCoords
                                                            if (coords != null && coords.isAttached) {
                                                                val rootNow = coords.localToRoot(change.position)
                                                                resizeDelta = (rootNow - startRoot) / updatedScale.coerceAtLeast(0.1f)
                                                            } else {
                                                                resizeDelta += amount
                                                            }
                                                        },
                                                        onDragEnd = {
                                                            val resolved = currentResizeResult?.second ?: resizeCandidate?.let { cand ->
                                                                val orig = currentLayout.items.firstOrNull { it.id == widget.id }
                                                                PlayerGridEngine.tryPlaceWithAutoPush(
                                                                    layout = currentLayout,
                                                                    spec = spec,
                                                                    candidate = cand,
                                                                    catalog = catalog,
                                                                    previousAnchor = orig
                                                                )
                                                            }
                                                            if (resolved != null) {
                                                                pendingCommittedLayout = resolved
                                                                onLayoutChange(resolved)
                                                            }
                                                            resizingWidgetId = null
                                                            activeResizeEdge = null
                                                            resizeDelta = Offset.Zero
                                                            stabilizedResizeResult = null
                                                            lastResizeBounds = null
                                                        },
                                                        onDragCancel = {
                                                            resizingWidgetId = null
                                                            activeResizeEdge = null
                                                            resizeDelta = Offset.Zero
                                                            stabilizedResizeResult = null
                                                            lastResizeBounds = null
                                                        }
                                                    )
                                                }
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(
                                                        width = when {
                                                            edge.isCorner -> 13.dp
                                                            isHorizontalEdge -> 28.dp
                                                            else -> 10.dp
                                                        },
                                                        height = when {
                                                            edge.isCorner -> 13.dp
                                                            isHorizontalEdge -> 10.dp
                                                            else -> 28.dp
                                                        }
                                                    )
                                                    .clip(CircleShape)
                                                    .background(handleColor)
                                                    .border(1.5.dp, handleBorder, CircleShape)
                                            )
                                        }
                                    }

                                    // Drawn after the resize handles so it stays tappable where it meets the top handle
                                    if (catalog[widget.type]?.settings?.isNotEmpty() == true) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = (-24).dp, y = (-4).dp)
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                                .border(1.dp, MaterialTheme.colorScheme.secondary, CircleShape)
                                                .clickable { settingsWidgetId = widget.id }
                                                .testTag("player_grid_widget_settings_${widget.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = stringResource(R.string.player_grid_cd_widget_settings),
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }

        // Single Floating Drag Overlay above HorizontalPager (smooth lift scale, zero cross-page flicker)
        val pickupScale by animateFloatAsState(
            targetValue = if (activeDragWidget != null) 1.06f else 1.0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "dragPickupScale"
        )
        if (isEditMode && activeDragWidget != null) {
            val origW = with(density) { (activeDragWidget.colSpan * cellWidthPx).toDp() }
            val origH = with(density) { (activeDragWidget.rowSpan * cellHeightPx).toDp() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(gridAreaHeightDp)
                    .padding(horizontal = horizontalPadDp)
                    .graphicsLayer {
                        scaleX = currentScale
                        scaleY = currentScale
                        translationY = currentTransYPx
                    }
            ) {
                Box(
                    modifier = Modifier
                        .zIndex(20f)
                        .offset {
                            IntOffset(
                                x = ((activeDragWidget.col * cellWidthPx) + dragDelta.x).roundToInt(),
                                y = ((activeDragWidget.row * cellHeightPx) + dragDelta.y).roundToInt()
                            )
                        }
                        .size(width = origW, height = origH)
                        .padding(3.dp)
                        .graphicsLayer {
                            scaleX = pickupScale
                            scaleY = pickupScale
                            alpha = 0.94f
                        }
                        .shadow(elevation = 12.dp, shape = RoundedCornerShape(16.dp), clip = false)
                ) {
                    widgetContent(activeDragWidget)
                }
            }
        }

        // Edit Mode top bar overlay (no workspace reflow)
        AnimatedVisibility(
            visible = isEditMode,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topChromeDp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.player_grid_customize),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                )
                FilledTonalIconToggleButton(
                    checked = isLayoutLocked,
                    onCheckedChange = onLayoutLockedChange,
                    modifier = Modifier
                        .graphicsLayer { translationX = lockShake.value.dp.toPx() }
                        .size(34.dp)
                        .testTag("player_grid_lock_button")
                ) {
                    Icon(
                        imageVector = if (isLayoutLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = stringResource(R.string.player_grid_cd_lock_layout),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onExitEditMode,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(stringResource(R.string.player_grid_done))
                }
            }
        }

        // Page indicator dots + Edit Mode bottom actions anchored cleanly in reserved bottom gutter
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pagerIndicatorReserveDp)
                    .testTag("player_grid_page_indicator"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(layout.pageCount) { pageIdx ->
                    val isCurrent = pagerState.currentPage == pageIdx
                    val dotWidth by animateDpAsState(
                        targetValue = if (isCurrent) 16.dp else 6.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "pageDotWidth"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = dotWidth, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                            .clickable(enabled = layout.pageCount > 1) {
                                scope.launch { pagerState.animateScrollToPage(pageIdx) }
                            }
                    )
                }
            }

            AnimatedVisibility(
                visible = isEditMode && !isLayoutLocked,
                enter = fadeIn() + expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    expandFrom = Alignment.Top
                ) + slideInVertically { it / 2 },
                exit = fadeOut() + shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    shrinkTowards = Alignment.Top
                ) + slideOutVertically { it / 2 }
            ) {
                val currentPageEmpty = layout.pageCount > 1 && layout.items.none { it.page == pagerState.currentPage }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (layoutController != null) {
                        val activeName = layoutController.savedLayouts
                            .firstOrNull { it.id == layoutController.activeLayoutId }
                            ?.name
                            ?: layoutController.builtinPresets
                                .firstOrNull { it.entityId == layoutController.activeLayoutId }
                                ?.title
                            ?: stringResource(R.string.player_grid_layouts)
                        FilledTonalButton(
                            onClick = { showLayoutsSheet = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(38.dp)
                                .testTag("player_grid_layouts_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = activeName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 104.dp)
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { showWidgetPicker = true },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.player_grid_add_widget))
                    }

                    FilledTonalButton(
                        onClick = {
                            val updated = PlayerGridEngine.addPage(layout)
                            pendingTargetPage = updated.pageCount - 1
                            onLayoutChange(updated)
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.player_grid_add_page))
                    }

                    if (currentPageEmpty) {
                        IconButton(
                            onClick = {
                                onLayoutChange(PlayerGridEngine.removePageIfEmpty(layout, pagerState.currentPage))
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = stringResource(R.string.player_grid_remove_page),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    val settingsWidget = settingsWidgetId?.let { id -> layout.items.firstOrNull { it.id == id } }
    val settingsMeta = settingsWidget?.let { catalog[it.type] }
    if (settingsWidget != null && settingsMeta != null && settingsMeta.settings.isNotEmpty()) {
        WidgetSettingsBottomSheet(
            title = stringResource(settingsMeta.titleRes),
            settings = settingsMeta.settings,
            values = settingsWidget.settings,
            onValuesChange = { updated ->
                onLayoutChange(PlayerGridEngine.updateWidgetSettings(currentLayout, settingsWidget.id, updated))
            },
            onDismiss = { settingsWidgetId = null }
        )
    } else if (settingsWidgetId != null && settingsWidget == null) {
        LaunchedEffect(settingsWidgetId) { settingsWidgetId = null }
    }

    if (showLayoutsSheet && layoutController != null) {
        SavedLayoutsBottomSheet(
            savedLayouts = layoutController.savedLayouts,
            activeLayoutId = layoutController.activeLayoutId,
            onDismiss = { showLayoutsSheet = false },
            onSelectLayout = { id ->
                selectedWidgetId = null
                layoutController.onSelectLayout(id)
            },
            onRenameLayout = layoutController.onRenameLayout,
            onDuplicateLayout = layoutController.onDuplicateLayout,
            onCreateLayout = { name ->
                selectedWidgetId = null
                layoutController.onCreateLayout(name)
            },
            onDeleteLayout = layoutController.onDeleteLayout,
            onExportSavedLayout = layoutController.onExportSavedLayout,
            onExportAllLayouts = layoutController.onExportAllLayouts,
            onImportLayouts = layoutController.onImportLayouts,
            builtinPresets = layoutController.builtinPresets
        )
    }

    if (showWidgetPicker) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showWidgetPicker = false },
            sheetState = sheetState
        ) {
            val allMetas = remember(catalog) { catalog.values.toList() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_grid_add_widget),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(allMetas, key = { it.type.toString() }) { meta ->
                        val alreadyPlaced = !meta.allowMultiple && layout.items.any { it.type == meta.type }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (alreadyPlaced) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .testTag("add_widget_card_${meta.type.name}")
                                .clickable(enabled = !alreadyPlaced) {
                                    val updated = PlayerGridEngine.addWidget(
                                        layout = layout,
                                        spec = spec,
                                        type = meta.type,
                                        meta = meta,
                                        preferredPage = pagerState.currentPage
                                    )
                                    if (updated != null) {
                                        val addedItem = updated.items.lastOrNull()
                                        if (addedItem != null) {
                                            selectedWidgetId = addedItem.id
                                            pendingTargetPage = addedItem.page
                                        }
                                        onLayoutChange(updated)
                                    }
                                    showWidgetPicker = false
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(meta.titleRes),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (alreadyPlaced) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Text(
                                            text = "${meta.defaultColSpan}×${meta.defaultRowSpan}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (alreadyPlaced) {
                                        Text(
                                            text = stringResource(R.string.player_grid_widget_added),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(88.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val (previewW, previewH) = widgetPreviewSize(
                                        colSpan = meta.defaultColSpan,
                                        rowSpan = meta.defaultRowSpan,
                                        maxWidth = maxWidth,
                                        maxHeight = maxHeight
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(width = previewW, height = previewH)
                                            .alpha(if (alreadyPlaced) 0.5f else 1f)
                                            .testTag("add_widget_preview_${meta.type.name}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (widgetPreview != null) {
                                            widgetPreview(meta.type)
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun widgetPreviewSize(
    colSpan: Int,
    rowSpan: Int,
    maxWidth: Dp,
    maxHeight: Dp
): Pair<Dp, Dp> {
    val cols = colSpan.coerceAtLeast(1)
    val rows = rowSpan.coerceAtLeast(1)
    return when {
        cols == 1 && rows == 1 -> {
            minOf(52.dp, maxWidth) to minOf(54.dp, maxHeight)
        }
        rows == 1 -> {
            val width = (44.dp * cols).coerceAtMost(maxWidth)
            width to minOf(42.dp, maxHeight)
        }
        cols == 1 -> {
            val height = (42.dp * rows).coerceAtMost(maxHeight)
            minOf(48.dp, maxWidth) to height
        }
        else -> {
            val aspect = cols.toFloat() / rows.toFloat()
            val maxAspect = maxWidth / maxHeight
            if (aspect >= maxAspect) {
                maxWidth to (maxWidth / aspect).coerceAtMost(maxHeight)
            } else {
                (maxHeight * aspect).coerceAtMost(maxWidth) to maxHeight
            }
        }
    }
}
