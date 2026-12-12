package com.huiguang.mindmap.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeImage
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassEngine
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.util.DocSource
import com.huiguang.mindmap.ui.theme.ChePalette
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * Selection ring, hover halo, the three node action buttons, the resize handle and
 * the drop-settling ghost (P1.13 / P1.14 / 8.19-3).
 *
 * Split out of `EditorScreen.kt` in 1.3.12: all of these are pure decoration that
 * only read the values they are handed, so the move is mechanical.
 */
@Composable
internal fun HoverTargetRing(box: NodeBox, isRoot: Boolean) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val inset = GlassTokens.Size.nodeHoverInset
    val stroke = GlassTokens.Size.selectionRingWidth
    val corner = (if (isRoot) GlassTokens.Radius.card else GlassTokens.Radius.node) + inset
    val left = with(density) { box.left.toDp() } - inset
    val top = with(density) { box.top.toDp() } - inset
    val width = with(density) { box.width.toDp() } + inset * 2
    val height = with(density) { box.height.toDp() } + inset * 2
    Box(
        modifier = Modifier
            .offset(x = left, y = top)
            .size(width = width, height = height)
            .background(p.accent.copy(alpha = 0.12f), RoundedCornerShape(corner))
            .border(stroke, p.accent, RoundedCornerShape(corner)),
    )
}

/**
 * Stage 04, round 1: selection ring + the three floating "+" buttons.
 * Drawn **after every card** (see the two-pass loop) so a neighbour can never
 * cover them, and the ring carries the same 1.02 scale as the card — otherwise
 * the card grows into the ring's 3dp gap and the ring looks glued to the edge.
 * Nothing inside [NodeCard]/`GlassSurface` is touched.
 */
@Composable
internal fun SelectionDecorations(
    box: NodeBox,
    isRoot: Boolean,
    backdrop: GlassBackdrop,
    /** 0 = just selected (ring at 0.96, buttons tucked in), 1 = settled. */
    grow: () -> Float,
    onAddChild: () -> Unit,
    onAddSiblingAbove: () -> Unit,
    onAddSiblingBelow: () -> Unit,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val inset = GlassTokens.Size.selectionRingInset
    val stroke = GlassTokens.Size.selectionRingWidth
    val action = GlassTokens.Size.nodeActionButton
    val gap = GlassTokens.Size.nodeActionGap
    val corner = if (isRoot) GlassTokens.Radius.card else GlassTokens.Radius.node

    fun px(v: Float) = with(density) { v.toDp() }

    Box(
        modifier = Modifier
            .offset(x = px(box.left) - inset, y = px(box.top) - inset)
            .size(px(box.width) + inset * 2, px(box.height) + inset * 2)
            // Same factor as the card, read in the layer: the ring grows out of
            // the card and fades in, and the 3dp gap is constant at every frame.
            .graphicsLayer {
                val g = grow()
                scaleX = SELECTED_FROM + (SELECTED_SCALE - SELECTED_FROM) * g
                scaleY = scaleX
                alpha = g
            }
            .border(stroke, p.accent, RoundedCornerShape(corner + inset)),
    )

    // Each button pops out of the ring edge: 6dp towards the card at first, then
    // out to its resting spot, so the three read as coming from the node.
    val travel = GlassTokens.Motion.nodeButtonTravel
    // The child button belongs on the side the node grows towards: right branch ->
    // right edge, left branch -> left edge. Putting it on the right of a left-side
    // node meant it sat on top of the connector back to the parent.
    val growsRight = box.direction >= 0
    NodeActionButton(
        nodeId = box.id,
        label = "加子节点",
        onClick = onAddChild,
        backdrop = backdrop,
        offsetX = if (growsRight) px(box.right) + gap else px(box.left) - gap - action,
        offsetY = px(box.centerY) - action / 2,
        travelX = if (growsRight) -travel else travel,
        travelY = 0.dp,
        staggerMs = 0,
    )
    // Root has no siblings, so only the "add child" button makes sense there.
    if (!isRoot) {
        NodeActionButton(
            nodeId = box.id,
            label = "上方同级",
            onClick = onAddSiblingAbove,
            backdrop = backdrop,
            offsetX = px(box.centerX) - action / 2,
            offsetY = px(box.top) - gap - action,
            travelX = 0.dp,
            travelY = travel,
            staggerMs = 40,
        )
        NodeActionButton(
            nodeId = box.id,
            label = "下方同级",
            onClick = onAddSiblingBelow,
            backdrop = backdrop,
            offsetX = px(box.centerX) - action / 2,
            offsetY = px(box.bottom) + gap,
            travelX = 0.dp,
            travelY = -travel,
            staggerMs = 80,
        )
    }
}

/**
 * 8.19-3: corner handle of the selected node. It is purely visual — the drag itself
 * is detected by the canvas-level gesture ([resizeHandleHot]), the same split the
 * node drag uses, because per-node gesture coroutines lose their `onDragEnd` when
 * the node re-lays out mid-gesture.
 *
 * Double tap = back to the measured content size (`0 / 0` = auto), so a wrong
 * resize never needs the style card.
 */
@Composable
internal fun ResizeHandle(
    /** Bottom-right corner of the card, world px. */
    center: Offset,
    radiusPx: Float,
    onReset: () -> Unit,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val size = with(density) { (radiusPx * 2f).toDp() }
    val left = with(density) { (center.x - radiusPx).toDp() }
    val top = with(density) { (center.y - radiusPx).toDp() }
    Box(
        modifier = Modifier
            .offset(x = left, y = top)
            .size(size)
            .clip(CircleShape)
            .background(p.cardSurface)
            .border(GlassTokens.StrokeWidth * 1.5f, p.accent, CircleShape)
            // Visual only; the tap target for double-tap reset.
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onReset() })
            },
        contentAlignment = Alignment.Center,
    ) {
        // Two short diagonal strokes: the universal "drag to resize" grip.
        Canvas(modifier = Modifier.size(size * 0.45f)) {
            val stroke = size.toPx() * 0.09f
            drawLine(
                color = p.accent,
                start = Offset(0f, this.size.height),
                end = Offset(this.size.width, 0f),
                strokeWidth = stroke,
            )
            drawLine(
                color = p.accent,
                start = Offset(this.size.width * 0.55f, this.size.height),
                end = Offset(this.size.width, this.size.height * 0.55f),
                strokeWidth = stroke,
            )
        }
    }
}

/** Where a selected card starts growing from (ring and card share it). */
internal const val SELECTED_FROM = 0.96f

/** Selection scale, shared by the card and its ring so the gap stays put. */
internal const val SELECTED_SCALE = 1.02f

/** How long the finger must rest on a node before it arms as the new parent. */
internal const val HOVER_DWELL_MS = 300L

/** Drop target lifts a touch more than a selected card, so the two rings differ. */
internal const val HOVER_SCALE = 1.03f

/** N13: how much a pressed card grows by the time the long-press arms. */
internal const val PRESS_SCALE = 1.10f

/** N13: accent ring alpha while a press is building up. */
internal const val PRESS_GLOW = 0.55f

/** N13: accent ring alpha on both cards while a drop target is armed. */
internal const val HOVER_GLOW = 0.90f

/** Deleting more than this many descendants asks first; smaller ones rely on undo. */
internal const val DELETE_CONFIRM_OVER = 3

/** Second tap within this window opens inline editing (system default is ~300ms). */
internal const val DOUBLE_TAP_MS = 280L

/** 28dp glass circle. Pops out of the ring edge [staggerMs] after selection. */
@Composable
internal fun NodeActionButton(
    /** Restarts the pop when the selection moves to another node. */
    nodeId: String,
    label: String,
    onClick: () -> Unit,
    backdrop: GlassBackdrop,
    offsetX: Dp,
    offsetY: Dp,
    travelX: Dp,
    travelY: Dp,
    staggerMs: Int,
) {
    val p = LocalChePalette.current
    val pop = remember(nodeId) { Animatable(0f) }
    LaunchedEffect(nodeId) {
        if (staggerMs > 0) kotlinx.coroutines.delay(staggerMs.toLong())
        pop.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = GlassTokens.Motion.micro,
                easing = LinearOutSlowInEasing,
            ),
        )
    }
    if (pop.value <= 0.001f) return

    val size = GlassTokens.Size.nodeActionButton
    Box(
        modifier = Modifier
            .offset(x = offsetX, y = offsetY)
            .size(size)
            .graphicsLayer {
                val t = pop.value
                this.alpha = t
                // Starts 6dp tucked towards the card and slides out while fading.
                translationX = travelX.toPx() * (1f - t)
                translationY = travelY.toPx() * (1f - t)
                val s = 0.85f + 0.15f * t
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            backdrop = backdrop,
            // Must be FADE: this sits inside the canvas that the veil samples, and a
            // real hazeEffect there crashes RenderThread (SIGSEGV) on device.
            engine = GlassEngine.FADE,
            modifier = Modifier.fillMaxSize(),
            corner = size / 2,
            kind = SurfaceKind.ELEVATED,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = label,
                tint = p.textPrimary,
                modifier = Modifier.size(GlassTokens.Size.nodeActionIcon),
            )
        }
    }
}

/** Live drag: where the finger grabbed the node (world px) and how far it moved since. */

@Composable
internal fun SettlingGhost(
    box: NodeBox,
    text: String,
    isRoot: Boolean,
    style: NodeStyle,
    backdrop: GlassBackdrop,
    fontScale: Float,
    from: Offset,
    to: Offset,
    progress: () -> Float,
    /** D6: same image/bitmap the real card shows, so the hand-over is invisible. */
    image: NodeImage? = null,
    imageBitmap: ImageBitmap? = null,
) {
    val t = progress()
    NodeCard(
        box = box,
        text = text,
        image = image,
        imageBitmap = imageBitmap,
        isRoot = isRoot,
        backdrop = backdrop,
        style = style,
        fontScale = fontScale,
        // Lands exactly on the selected card's scale, so the hand-over is invisible.
        scale = { 1.04f + (SELECTED_SCALE - 1.04f) * t },
        offset = Offset(
            x = from.x + (to.x - from.x) * t,
            y = from.y + (to.y - from.y) * t,
        ),
    )
}

/**
 * Visible area in **world** (pre-scale) coordinates, plus [CULL_MARGIN_PX], snapped
 * outward to [CULL_GRID_PX] so panning only invalidates it every few hundred px.
 */
