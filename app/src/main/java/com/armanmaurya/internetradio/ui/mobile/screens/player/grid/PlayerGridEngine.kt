package com.armanmaurya.internetradio.ui.mobile.screens.player.grid

import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure grid placement and auto-push collision engine for launcher-style player layouts.
 */
object PlayerGridEngine {

    fun <T> overlaps(a: PlacedWidget<T>, b: PlacedWidget<T>): Boolean {
        if (a.page != b.page) return false
        return a.col < b.col + b.colSpan &&
            a.col + a.colSpan > b.col &&
            a.row < b.row + b.rowSpan &&
            a.row + a.rowSpan > b.row
    }

    fun <T> fitsBounds(widget: PlacedWidget<T>, spec: GridSpec): Boolean {
        return widget.col >= 0 &&
            widget.row >= 0 &&
            widget.colSpan >= 1 &&
            widget.rowSpan >= 1 &&
            widget.col + widget.colSpan <= spec.columns &&
            widget.row + widget.rowSpan <= spec.rows
    }

    fun <T> clampToBounds(
        widget: PlacedWidget<T>,
        spec: GridSpec,
        meta: WidgetMeta<T>? = null
    ): PlacedWidget<T> {
        val minW = (meta?.minColSpan ?: 1).coerceIn(1, spec.columns)
        val maxW = (meta?.maxColSpan ?: spec.columns).coerceIn(minW, spec.columns)
        val minH = (meta?.minRowSpan ?: 1).coerceIn(1, spec.rows)
        val maxH = (meta?.maxRowSpan ?: spec.rows).coerceIn(minH, spec.rows)

        val clampedW = widget.colSpan.coerceIn(minW, maxW)
        val clampedH = widget.rowSpan.coerceIn(minH, maxH)
        val clampedCol = widget.col.coerceIn(0, (spec.columns - clampedW).coerceAtLeast(0))
        val clampedRow = widget.row.coerceIn(0, (spec.rows - clampedH).coerceAtLeast(0))

        return widget.copy(
            col = clampedCol,
            row = clampedRow,
            colSpan = clampedW,
            rowSpan = clampedH
        )
    }

    /**
     * Attempts to place/move/resize [candidate] on its target page using launcher-style
     * 2-way swap (when dragging onto a single neighbor), local directional chain push, and
     * nearest-slot fallback. Returns null if no valid non-overlapping layout fits.
     */
    fun <T> tryPlaceWithAutoPush(
        layout: PlayerGridLayout<T>,
        spec: GridSpec,
        candidate: PlacedWidget<T>,
        catalog: Map<T, WidgetMeta<T>>,
        previousAnchor: PlacedWidget<T>? = null
    ): PlayerGridLayout<T>? {
        val targetPage = candidate.page.coerceIn(0, (layout.pageCount - 1).coerceAtLeast(0))
        val clamped = clampToBounds(candidate.copy(page = targetPage), spec, catalog[candidate.type])
        if (!fitsBounds(clamped, spec)) return null

        val otherPagesItems = layout.items.filter { it.id != clamped.id && it.page != targetPage }
        val samePageOthers = layout.items.filter { it.id != clamped.id && it.page == targetPage }

        val resolvedPage = resolveAutoPush(
            anchor = clamped,
            others = samePageOthers,
            spec = spec,
            previousAnchor = previousAnchor?.takeIf { it.page == targetPage }
        ) ?: return null

        return layout.copy(items = otherPagesItems + resolvedPage)
    }

    private fun <T> resolveAutoPush(
        anchor: PlacedWidget<T>,
        others: List<PlacedWidget<T>>,
        spec: GridSpec,
        previousAnchor: PlacedWidget<T>?
    ): List<PlacedWidget<T>>? {
        val nonOverlapping = mutableListOf<PlacedWidget<T>>()
        val toPush = mutableListOf<PlacedWidget<T>>()
        for (item in others) {
            if (overlaps(item, anchor)) {
                toPush.add(item)
            } else {
                nonOverlapping.add(item)
            }
        }
        if (toPush.isEmpty()) return listOf(anchor) + others

        val dragDx = if (previousAnchor != null) anchor.col - previousAnchor.col else 0
        val dragDy = if (previousAnchor != null) anchor.row - previousAnchor.row else 0

        // Tier 0: Direct 2-way swap when dragging onto a single neighbor that fits inside the vacated footprint
        if (previousAnchor != null && toPush.size == 1 && (dragDx != 0 || dragDy != 0)) {
            val target = toPush.first()
            if (target.colSpan <= previousAnchor.colSpan && target.rowSpan <= previousAnchor.rowSpan) {
                val swapSlots = listOf(
                    previousAnchor.col to previousAnchor.row,
                    (previousAnchor.col + previousAnchor.colSpan - target.colSpan) to previousAnchor.row,
                    previousAnchor.col to (previousAnchor.row + previousAnchor.rowSpan - target.rowSpan),
                    (previousAnchor.col + previousAnchor.colSpan - target.colSpan) to
                        (previousAnchor.row + previousAnchor.rowSpan - target.rowSpan)
                ).distinct()
                for ((swapCol, swapRow) in swapSlots) {
                    val swapped = target.copy(col = swapCol, row = swapRow)
                    if (fitsBounds(swapped, spec) &&
                        !overlaps(swapped, anchor) &&
                        nonOverlapping.none { overlaps(it, swapped) }
                    ) {
                        return listOf(anchor, swapped) + nonOverlapping
                    }
                }
            }
        }

        // Tier 1: Local directional chain push (nudges neighbors cleanly aside instead of jumping across page)
        resolveDirectionalChainPush(
            blockers = listOf(anchor),
            locked = listOf(anchor),
            freePool = others,
            dragDx = dragDx,
            dragDy = dragDy,
            spec = spec,
            depth = 0
        )?.let { return it }

        // Tier 2: Nearest Euclidean free slot for overlapping items only
        val sortedPush = toPush.sortedWith(compareBy<PlacedWidget<T>> { it.row }.thenBy { it.col })
        val placed = mutableListOf(anchor).apply { addAll(nonOverlapping) }
        val remaining = mutableListOf<PlacedWidget<T>>()
        for (widget in sortedPush) {
            val slot = findNearestFreeSlot(widget, placed, spec, previousAnchor)
            if (slot != null) {
                placed.add(slot)
            } else {
                remaining.add(widget)
            }
        }
        if (remaining.isEmpty()) return placed

        // Tier 3: Last-resort cascading placement keeping anchor fixed
        val fullPlaced = mutableListOf(anchor)
        val allOthers = others.sortedWith(
            compareBy<PlacedWidget<T>> { !overlaps(it, anchor) }
                .thenBy { it.row }
                .thenBy { it.col }
        )
        for (widget in allOthers) {
            val slot = findNearestFreeSlot(widget, fullPlaced, spec, previousAnchor) ?: return null
            fullPlaced.add(slot)
        }
        return fullPlaced
    }

    private fun <T> resolveDirectionalChainPush(
        blockers: List<PlacedWidget<T>>,
        locked: List<PlacedWidget<T>>,
        freePool: List<PlacedWidget<T>>,
        dragDx: Int,
        dragDy: Int,
        spec: GridSpec,
        depth: Int
    ): List<PlacedWidget<T>>? {
        val nextVictim = freePool.firstOrNull { item -> blockers.any { overlaps(it, item) } }
            ?: return locked + freePool
        if (depth >= 6) return null

        val overlappingBlockers = blockers.filter { overlaps(it, nextVictim) }
        val remainingPool = freePool.filterNot { it.id == nextVictim.id }

        val candidateCoords = mutableListOf<Pair<Int, Int>>()
        for (blocker in overlappingBlockers) {
            candidateCoords += listOf(
                (blocker.col - nextVictim.colSpan) to nextVictim.row,
                (blocker.col + blocker.colSpan) to nextVictim.row,
                nextVictim.col to (blocker.row - nextVictim.rowSpan),
                nextVictim.col to (blocker.row + blocker.rowSpan)
            )
        }

        val anchorOrigin = locked.first()
        val orderedCandidates = candidateCoords
            .distinct()
            .map { (c, r) -> nextVictim.copy(col = c, row = r) }
            .filter { cand -> fitsBounds(cand, spec) && locked.none { overlaps(it, cand) } }
            .sortedWith(
                compareBy<PlacedWidget<T>> { cand ->
                    // Prefer minimal secondary collisions first
                    remainingPool.count { overlaps(it, cand) }
                }.thenBy { cand ->
                    // Score by displacement squared, mildly favoring moving opposite to the drag direction
                    val dc = cand.col - nextVictim.col
                    val dr = cand.row - nextVictim.row
                    val distSq = dc * dc + dr * dr
                    val opposesDragX = if (dragDx != 0 && dc * dragDx < 0) -2 else 0
                    val opposesDragY = if (dragDy != 0 && dr * dragDy < 0) -2 else 0
                    val movesAwayFromAnchor = if (dc * (cand.col - anchorOrigin.col) >= 0) 0 else 1
                    distSq + opposesDragX + opposesDragY + movesAwayFromAnchor
                }
            )

        for (cand in orderedCandidates) {
            val result = resolveDirectionalChainPush(
                blockers = blockers + cand,
                locked = locked + cand,
                freePool = remainingPool,
                dragDx = dragDx,
                dragDy = dragDy,
                spec = spec,
                depth = depth + 1
            )
            if (result != null) return result
        }
        return null
    }

    private fun <T> findNearestFreeSlot(
        widget: PlacedWidget<T>,
        occupied: List<PlacedWidget<T>>,
        spec: GridSpec,
        preferredOrigin: PlacedWidget<T>? = null
    ): PlacedWidget<T>? {
        var best: PlacedWidget<T>? = null
        var bestScore = Int.MAX_VALUE
        for (r in 0..(spec.rows - widget.rowSpan)) {
            for (c in 0..(spec.columns - widget.colSpan)) {
                val probe = widget.copy(col = c, row = r)
                if (occupied.none { overlaps(it, probe) }) {
                    val dc = c - widget.col
                    val dr = r - widget.row
                    var score = (dc * dc + dr * dr) * 4
                    if (preferredOrigin != null) {
                        val toOriginDc = abs(c - preferredOrigin.col)
                        val toOriginDr = abs(r - preferredOrigin.row)
                        score += toOriginDc + toOriginDr
                    }
                    if (score < bestScore) {
                        bestScore = score
                        best = probe
                    }
                }
            }
        }
        return best
    }

    fun <T> findFirstFreeSlot(
        layout: PlayerGridLayout<T>,
        spec: GridSpec,
        page: Int,
        colSpan: Int,
        rowSpan: Int
    ): Pair<Int, Int>? {
        val pageItems = layout.items.filter { it.page == page }
        if (colSpan > spec.columns || rowSpan > spec.rows) return null
        for (r in 0..(spec.rows - rowSpan)) {
            for (c in 0..(spec.columns - colSpan)) {
                val fits = pageItems.none { other ->
                    c < other.col + other.colSpan &&
                        c + colSpan > other.col &&
                        r < other.row + other.rowSpan &&
                        r + rowSpan > other.row
                }
                if (fits) return c to r
            }
        }
        return null
    }

    fun <T> addWidget(
        layout: PlayerGridLayout<T>,
        spec: GridSpec,
        type: T,
        meta: WidgetMeta<T>,
        preferredPage: Int
    ): PlayerGridLayout<T>? {
        if (!meta.allowMultiple && layout.items.any { it.type == type }) return null
        val colSpan = meta.defaultColSpan.coerceIn(meta.minColSpan, spec.columns)
        val rowSpan = meta.defaultRowSpan.coerceIn(meta.minRowSpan, spec.rows)

        val slotOnPreferred = findFirstFreeSlot(layout, spec, preferredPage, colSpan, rowSpan)
        if (slotOnPreferred != null) {
            val item = PlacedWidget(
                id = UUID.randomUUID().toString(),
                type = type,
                page = preferredPage,
                col = slotOnPreferred.first,
                row = slotOnPreferred.second,
                colSpan = colSpan,
                rowSpan = rowSpan
            )
            return layout.copy(items = layout.items + item)
        }

        // Fallback: try other existing pages
        for (p in 0 until layout.pageCount) {
            if (p == preferredPage) continue
            val slot = findFirstFreeSlot(layout, spec, p, colSpan, rowSpan)
            if (slot != null) {
                val item = PlacedWidget(
                    id = UUID.randomUUID().toString(),
                    type = type,
                    page = p,
                    col = slot.first,
                    row = slot.second,
                    colSpan = colSpan,
                    rowSpan = rowSpan
                )
                return layout.copy(items = layout.items + item)
            }
        }

        // Last resort: add a new page and place there
        val newPageIndex = layout.pageCount
        val item = PlacedWidget(
            id = UUID.randomUUID().toString(),
            type = type,
            page = newPageIndex,
            col = 0,
            row = 0,
            colSpan = colSpan,
            rowSpan = rowSpan
        )
        return layout.copy(
            pageCount = layout.pageCount + 1,
            items = layout.items + item
        )
    }

    fun <T> removeWidget(layout: PlayerGridLayout<T>, widgetId: String): PlayerGridLayout<T> {
        return layout.copy(items = layout.items.filterNot { it.id == widgetId })
    }

    fun <T> updateWidgetSettings(
        layout: PlayerGridLayout<T>,
        widgetId: String,
        settings: Map<String, String>
    ): PlayerGridLayout<T> {
        return layout.copy(items = layout.items.map { if (it.id == widgetId) it.copy(settings = settings) else it })
    }

    fun <T> addPage(layout: PlayerGridLayout<T>): PlayerGridLayout<T> {
        return layout.copy(pageCount = layout.pageCount + 1)
    }

    fun <T> removePageIfEmpty(layout: PlayerGridLayout<T>, page: Int): PlayerGridLayout<T> {
        if (layout.pageCount <= 1 || page !in 0 until layout.pageCount) return layout
        if (layout.items.any { it.page == page }) return layout
        val shifted = layout.items.map { item ->
            if (item.page > page) item.copy(page = item.page - 1) else item
        }
        return layout.copy(pageCount = layout.pageCount - 1, items = shifted)
    }

    /**
     * Places [widget] at its requested coordinates if valid and collision-free on [spec],
     * otherwise falls back to the nearest free slot on the requested page or spills onto later pages.
     */
    fun <T> placeOrPaginate(
        layout: PlayerGridLayout<T>,
        spec: GridSpec,
        widget: PlacedWidget<T>,
        meta: WidgetMeta<T>? = null
    ): PlayerGridLayout<T> {
        val clamped = clampToBounds(widget, spec, meta)
        val targetPage = clamped.page.coerceAtLeast(0)
        val ensuredPages = maxOf(layout.pageCount, targetPage + 1)
        val samePageItems = layout.items.filter { it.page == targetPage }

        if (fitsBounds(clamped, spec) && samePageItems.none { overlaps(it, clamped) }) {
            return layout.copy(pageCount = ensuredPages, items = layout.items + clamped.copy(page = targetPage))
        }

        val nearestOnTarget = findNearestFreeSlot(clamped, samePageItems, spec)
        if (nearestOnTarget != null) {
            return layout.copy(pageCount = ensuredPages, items = layout.items + nearestOnTarget.copy(page = targetPage))
        }

        for (p in 0 until ensuredPages) {
            if (p == targetPage) continue
            val slot = findFirstFreeSlot(layout, spec, p, clamped.colSpan, clamped.rowSpan)
            if (slot != null) {
                return layout.copy(
                    pageCount = ensuredPages,
                    items = layout.items + clamped.copy(page = p, col = slot.first, row = slot.second)
                )
            }
        }

        val newPage = ensuredPages
        return layout.copy(
            pageCount = newPage + 1,
            items = layout.items + clamped.copy(page = newPage, col = 0, row = 0)
        )
    }

    /**
     * Adapts an existing [layout] (authored for [PlayerGridLayout.authoredSpec] or its items)
     * onto [targetSpec] without overlapping or exceeding bounds, spilling overflow onto extra pages.
     */
    fun <T> adaptToSpec(
        layout: PlayerGridLayout<T>,
        targetSpec: GridSpec,
        catalog: Map<T, WidgetMeta<T>>
    ): PlayerGridLayout<T> {
        val fromSpec = layout.authoredSpec
        val alreadyFits = (fromSpec == null || fromSpec == targetSpec) &&
            layout.items.indices.all { i ->
                val item = layout.items[i]
                fitsBounds(item, targetSpec) &&
                    (i + 1 until layout.items.size).none { j -> overlaps(item, layout.items[j]) }
            }
        if (alreadyFits) return layout

        val sorted = layout.items.sortedWith(
            compareBy<PlacedWidget<T>> { it.page }.thenBy { it.row }.thenBy { it.col }
        )
        var result = PlayerGridLayout<T>(pageCount = layout.pageCount.coerceAtLeast(1), items = emptyList(), authoredSpec = targetSpec)

        for (item in sorted) {
            val scaled = if (fromSpec != null && fromSpec.columns > 0 && fromSpec.rows > 0) {
                val desiredW = if (item.col == 0 && item.colSpan >= fromSpec.columns) {
                    targetSpec.columns
                } else {
                    ((item.colSpan.toFloat() / fromSpec.columns) * targetSpec.columns).roundToInt().coerceAtLeast(1)
                }
                val desiredH = if (item.row == 0 && item.rowSpan >= fromSpec.rows) {
                    targetSpec.rows
                } else {
                    ((item.rowSpan.toFloat() / fromSpec.rows) * targetSpec.rows).roundToInt().coerceAtLeast(1)
                }
                val desiredCol = ((item.col.toFloat() / fromSpec.columns) * targetSpec.columns).roundToInt()
                val desiredRow = ((item.row.toFloat() / fromSpec.rows) * targetSpec.rows).roundToInt()
                item.copy(col = desiredCol, row = desiredRow, colSpan = desiredW, rowSpan = desiredH)
            } else {
                item
            }
            result = placeOrPaginate(result, targetSpec, scaled, catalog[item.type])
        }
        return result.copy(authoredSpec = targetSpec)
    }
}
