package com.huiguang.mindmap.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.MindTree
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform

/**
 * The mind-map node layer (viewport-culled). Extracted from `EditorScreen` (T6);
 * the pan / zoom / drag gestures stay in the caller, which hands the live
 * [scaleState] / [offsetState] so this layer's `graphicsLayer` and cull rect read
 * them without recomposing on every frame.
 */
@Composable
internal fun EditorCanvasLayer(
    scaleState: MutableState<Float>,
    offsetState: MutableState<Offset>,
    viewport: IntSize,
    boxes: Map<String, NodeBox>,
    nodeById: Map<String, MindNode>,
    parentById: Map<String, String>,
    tree: MindNode,
    backdrop: GlassBackdrop,
    connectorStyle: ConnectorStyle,
    currentStructure: Structure,
    fontScale: Float,
    docId: String,
    selectedId: String?,
    editingId: String?,
    editFromOutline: Boolean,
    editValue: TextFieldValue,
    editingCell: CellCoord?,
    cellValue: TextFieldValue,
    drag: DragState?,
    resizeWork: ResizeWork?,
    returning: ReturnState?,
    hoverId: String?,
    hoverReady: Boolean,
    pressingId: String?,
    longPressArm: String?,
    styleNodeId: String?,
    styleDraft: NodeStyle?,
    handleRadiusPx: Float,
    editFocus: FocusRequester,
    pressT: Animatable<Float, AnimationVector1D>,
    pressFlash: Animatable<Float, AnimationVector1D>,
    selectionGrow: Animatable<Float, AnimationVector1D>,
    returnSettle: Animatable<Float, AnimationVector1D>,
    nodeGesture: (NodeBox) -> Modifier,
    siblingsAlongX: Boolean,
    siblingsFor: (String) -> List<NodeBox>,
    insertIndexFor: (DragState, List<NodeBox>) -> Int,
    dropLineAt: (List<NodeBox>, Int) -> Float,
    onToggleCollapse: (String) -> Unit,
    onEditValueChange: (TextFieldValue) -> Unit,
    onEditFocusChange: (Boolean) -> Unit,
    onCellValueChange: (TextFieldValue) -> Unit,
    onCellTap: (String, Int, Int) -> Unit,
    onCellLongPress: (String, Int, Int) -> Unit,
    onCellFocusChange: (Boolean) -> Unit,
    onAddChild: (String) -> Unit,
    onAddSiblingAbove: (String) -> Unit,
    onAddSiblingBelow: (String) -> Unit,
    onResetSize: (String) -> Unit,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
                translationX = offsetState.value.x
                translationY = offsetState.value.y
                transformOrigin = TransformOrigin(0f, 0f)
            },
    ) {
        // 1.3.11 (P9-3): viewport culling. A 1024-node map used to keep **every**
        // card composed, and at fit zoom most of them are off-screen — that is
        // the whole cost of panning. Only boxes overlapping the visible world
        // rect (plus a margin) are composed now.
        //
        // The rect is snapped outward to a coarse grid, so a pan does not
        // invalidate it every frame (the canvas still moves through
        // `graphicsLayer`, which never recomposes). Nodes that are mid-edit,
        // selected, dragged, settling or about to receive a drop are always
        // kept, so no interaction can hit a missing card.
        val visibleBoxes by remember(boxes, viewport) {
            derivedStateOf {
                if (viewport.width == 0 || viewport.height == 0) {
                    boxes.values.toList()
                } else {
                    val world = cullWorldRect(
                        scaleState.value,
                        offsetState.value,
                        viewport.width,
                        viewport.height,
                    )
                    boxes.values.filter { box ->
                        box.overlapsWorld(world) ||
                            box.id == selectedId ||
                            box.id == editingId ||
                            box.id == drag?.id ||
                            box.id == returning?.id ||
                            (hoverReady && box.id == hoverId)
                    }
                }
            }
        }
        LaunchedEffect(boxes.size, visibleBoxes.size) {
            AppPlatform.current.log(
                "CULL",
                "total=${boxes.size} visible=${visibleBoxes.size} scale=${scaleState.value}",
            )
        }

        // Connectors first, so nodes draw on top.
        Canvas(modifier = Modifier.fillMaxSize()) {
            visibleBoxes.forEach { box ->
                val parentId = parentById[box.id] ?: return@forEach
                val parentBox = boxes[parentId] ?: return@forEach
                drawConnector(
                    parentBox,
                    box,
                    p.accent.copy(alpha = 0.45f),
                    connectorStyle,
                    currentStructure,
                )
            }
        }

        // Pass 1: every card except the one being dragged / settling.
        visibleBoxes.forEach { box ->
            // Dragged / settling cards are drawn separately, above everything.
            if (box.id == drag?.id || box.id == returning?.id) return@forEach
            val editing = box.id == editingId
            val node = nodeById[box.id]
            val style = if (box.id == styleNodeId && styleDraft != null) {
                styleDraft!!
            } else {
                node?.style ?: NodeStyle()
            }
            // `key`: the visible set changes while panning, and position-based
            // identity would let one card inherit another's edit state.
            key(box.id) {
                NodeCard(
                    box = box,
                    text = node?.text.orEmpty(),
                    spans = node?.spans.orEmpty(),
                    // D6: decoded off the main thread and LRU-cached; null paints
                    // the reserved grey placeholder until it resolves.
                    image = node?.image,
                    imageBitmap = rememberNodeImage(docId, node?.image),
                    isRoot = box.id == tree.id,
                    backdrop = backdrop,
                    selected = box.id == selectedId && drag == null,
                    // Deferred read: the animate state is consumed in the layer,
                    // so a growing ring never recomposes the whole canvas.
                    scale = {
                        when {
                            // N13: the held card grows slowly; the scale is read
                            // in the layer, so the animation never recomposes.
                            box.id == pressingId ->
                                1f + (PRESS_SCALE - 1f) * pressT.value
                            hoverReady && box.id == hoverId -> HOVER_SCALE
                            box.id == selectedId && drag == null ->
                                SELECTED_SCALE - (SELECTED_SCALE - SELECTED_FROM) *
                                    (1f - selectionGrow.value)
                            else -> 1f
                        }
                    },
                    alpha = if (drag != null) 0.85f else 1f,
                    // N13: press build-up / armed flash / drop-target accent.
                    highlight = {
                        when {
                            box.id == longPressArm ->
                                maxOf(PRESS_GLOW, pressFlash.value)
                            box.id == pressingId -> PRESS_GLOW * pressT.value
                            hoverReady && box.id == hoverId -> HOVER_GLOW
                            else -> 0f
                        }
                    },
                    gesture = if (editing) Modifier else nodeGesture(box),
                    style = style,
                    fontScale = fontScale,
                    collapsedCount = if (node?.collapsed == true) {
                        MindTree.descendantCount(node)
                    } else {
                        0
                    },
                    onBadgeClick = { onToggleCollapse(box.id) },
                    editing = editing && !editFromOutline,
                    value = editValue,
                    onValueChange = onEditValueChange,
                    focusRequester = if (editing) editFocus else null,
                    onFocusChange = onEditFocusChange,
                    table = node?.table,
                    editingCell = if (editingCell?.nodeId == box.id) editingCell else null,
                    cellValue = cellValue,
                    onCellValueChange = onCellValueChange,
                    onCellTap = { row, col -> onCellTap(box.id, row, col) },
                    onCellLongPress = { row, col -> onCellLongPress(box.id, row, col) },
                    cellFocusRequester = if (editingCell?.nodeId == box.id) editFocus else null,
                    onCellFocusChange = onCellFocusChange,
                    // 8.19-3: the card follows the finger while the handle is
                    // dragged, before the tree (and therefore `boxes`) changes.
                    sizeOverride = resizeWork
                        ?.takeIf { it.id == box.id }
                        ?.let { Offset(it.wPx, it.hPx) },
                )
            } // key(box.id)
        }

        // Where the dragged node would land: a 2dp line in the gap, hidden
        // while an armed drop target takes precedence.
        drag?.let { ds ->
            val sibs = siblingsFor(ds.id)
            if (sibs.isNotEmpty() && !hoverReady) {
                val index = insertIndexFor(ds, sibs)
                val x0 = sibs.minOf { it.left }
                val x1 = sibs.maxOf { it.right }
                val y0 = sibs.minOf { it.top }
                val y1 = sibs.maxOf { it.bottom }
                val at = dropLineAt(sibs, index)
                val lineModifier = if (siblingsAlongX) {
                    // Siblings run left→right: the line is vertical.
                    Modifier
                        .offset(
                            x = with(density) { at.toDp() } - 1.dp,
                            y = with(density) { y0.toDp() },
                        )
                        .size(width = 2.dp, height = with(density) { (y1 - y0).toDp() })
                } else {
                    Modifier
                        .offset(
                            x = with(density) { x0.toDp() },
                            y = with(density) { at.toDp() } - 1.dp,
                        )
                        .size(width = with(density) { (x1 - x0).toDp() }, height = 2.dp)
                }
                Box(
                    modifier = lineModifier.background(p.accent, RoundedCornerShape(1.dp)),
                )
            }
        }

        // Armed drop target: ring + slight lift, so "becomes a child of this"
        // reads differently from "inserted between siblings".
        if (hoverReady) {
            hoverId?.let { id -> boxes[id] }?.let { b ->
                HoverTargetRing(box = b, isRoot = b.id == tree.id)
            }
        }

        // The dragged card floats above everything else.
        drag?.let { ds ->
            boxes[ds.id]?.let { b ->
                NodeCard(
                    box = b,
                    text = nodeById[b.id]?.text.orEmpty(),
                    spans = nodeById[b.id]?.spans.orEmpty(),
                    image = nodeById[b.id]?.image,
                    imageBitmap = rememberNodeImage(docId, nodeById[b.id]?.image),
                    isRoot = b.id == tree.id,
                    backdrop = backdrop,
                    style = nodeById[b.id]?.style ?: NodeStyle(),
                    fontScale = fontScale,
                    scale = { 1.04f },
                    offset = Offset(b.left + ds.delta.x, b.top + ds.delta.y),
                    // N13: both cards light up once the drop target arms.
                    highlight = { if (hoverReady) HOVER_GLOW else 0f },
                )
            }
        }

        // Released card: flies from the release point into the slot the
        // relayout already gave it, then hands over to the real card.
        returning?.let { r ->
            boxes[r.id]?.let { b ->
                SettlingGhost(
                    box = b,
                    text = nodeById[b.id]?.text.orEmpty(),
                    image = nodeById[b.id]?.image,
                    imageBitmap = rememberNodeImage(docId, nodeById[b.id]?.image),
                    isRoot = b.id == tree.id,
                    style = nodeById[b.id]?.style ?: NodeStyle(),
                    backdrop = backdrop,
                    fontScale = fontScale,
                    from = r.from,
                    to = r.to,
                    progress = { returnSettle.value },
                )
            }
        }

        if (drag == null) {
            selectedId?.let { id -> boxes[id] }?.let { box ->
                SelectionDecorations(
                    box = box,
                    isRoot = box.id == tree.id,
                    backdrop = backdrop,
                    grow = { selectionGrow.value },
                    onAddChild = { onAddChild(box.id) },
                    onAddSiblingAbove = { onAddSiblingAbove(box.id) },
                    onAddSiblingBelow = { onAddSiblingBelow(box.id) },
                )
                // 8.19-3: corner handle shows only while the node is selected
                // and not being edited; its position tracks the live drag.
                // The "+N" badge moved to the top-right, so the handle no longer
                // competes with it (collapsed nodes can be resized too).
                if (editingId != box.id) {
                    val liveW = resizeWork?.takeIf { it.id == box.id }?.wPx ?: box.width
                    val liveH = resizeWork?.takeIf { it.id == box.id }?.hPx ?: box.height
                    ResizeHandle(
                        center = Offset(box.left + liveW, box.top + liveH),
                        radiusPx = handleRadiusPx,
                        onReset = { onResetSize(box.id) },
                    )
                }
            }
        }
    }
}
