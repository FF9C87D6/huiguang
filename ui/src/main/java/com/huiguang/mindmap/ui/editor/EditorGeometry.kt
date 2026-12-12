package com.huiguang.mindmap.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A drag in progress: which node, where the finger grabbed it (world px), and the
 * delta accumulated since. The tree is only edited on release.
 */
internal data class DragState(
    val id: String,
    val grabWorld: Offset,
    val delta: Offset,
)

/**
 * 8.19-3: the size a resize drag has reached so far, in world px. Purely a preview —
 * the tree only gets the final `widthDp` / `heightDp` on release.
 *
 * `dx` / `dy` are the accumulated drag since the start, not per-frame deltas: every
 * frame recomputes the size from `startW` / `startH`, so a resize never drifts
 * (clamping at a limit does not accumulate a hidden offset).
 */
internal data class ResizeWork(
    val id: String,
    val wPx: Float,
    val hPx: Float,
    val startW: Float = wPx,
    val startH: Float = hPx,
    val dx: Float = 0f,
    val dy: Float = 0f,
)

/** Where a drag points right now: a possible new parent, or a refused one. */
internal data class HoverResult(val targetId: String?, val invalid: Boolean)

/**
 * A released card settling into its new slot: from the release point to the box the
 * relayout already gave it.
 */
internal data class ReturnState(
    val id: String,
    val from: Offset,
    val to: Offset,
)


/**
 * Visible area in **world** (pre-scale) coordinates, plus [CULL_MARGIN_PX], snapped
 * outward to [CULL_GRID_PX] so panning only invalidates it every few hundred px.
 */
internal fun cullWorldRect(scale: Float, offset: Offset, width: Int, height: Int): Rect {
    val margin = CULL_MARGIN_PX
    val left = (-offset.x - margin) / scale
    val top = (-offset.y - margin) / scale
    val right = (width - offset.x + margin) / scale
    val bottom = (height - offset.y + margin) / scale
    val g = CULL_GRID_PX
    return Rect(
        left = floor(left / g) * g,
        top = floor(top / g) * g,
        right = ceil(right / g) * g,
        bottom = ceil(bottom / g) * g,
    )
}

internal fun NodeBox.overlapsWorld(r: Rect): Boolean =
    right >= r.left && left <= r.right && bottom >= r.top && top <= r.bottom

/** World-px margin around the viewport that stays composed (covers a fast flick). */
internal const val CULL_MARGIN_PX = 256f

/** Quantisation of the cull rect, in world px: bigger = fewer recompositions. */
internal const val CULL_GRID_PX = 256f

internal fun DrawScope.drawConnector(
    parent: NodeBox,
    child: NodeBox,
    color: Color,
    style: ConnectorStyle,
    structure: Structure = Structure.MIND,
) {
    val strokeWidth = 3f
    when (structure) {
        // Indented tree: a trunk runs down from the parent's bottom-left, with a
        // short horizontal stub into every child.
        Structure.TREE -> {
            val trunk = parent.left + 14.dp.toPx()
            val path = Path().apply {
                moveTo(trunk, parent.bottom)
                lineTo(trunk, child.centerY)
                lineTo(child.left, child.centerY)
            }
            drawPath(path, color = color, style = Stroke(width = strokeWidth))
            return
        }
        // Org chart: drop, run along the bus at mid-height, drop into the child.
        Structure.ORG -> {
            val midY = (parent.bottom + child.top) / 2f
            val path = Path().apply {
                moveTo(parent.centerX, parent.bottom)
                lineTo(parent.centerX, midY)
                lineTo(child.centerX, midY)
                lineTo(child.centerX, child.top)
            }
            drawPath(path, color = color, style = Stroke(width = strokeWidth))
            return
        }
        // Timeline: the spine is one straight run; branches hang vertically off it.
        Structure.TIMELINE -> {
            if (kotlin.math.abs(child.centerY - parent.centerY) < 1f) {
                drawLine(
                    color = color,
                    start = Offset(parent.right, parent.centerY),
                    end = Offset(child.left, child.centerY),
                    strokeWidth = strokeWidth,
                )
            } else {
                val midY = (parent.bottom + child.top) / 2f
                val path = Path().apply {
                    moveTo(parent.centerX, parent.bottom)
                    lineTo(parent.centerX, midY)
                    lineTo(child.centerX, midY)
                    lineTo(child.centerX, child.top)
                }
                drawPath(path, color = color, style = Stroke(width = strokeWidth))
            }
            return
        }
        Structure.MIND -> Unit
    }

    val startX = if (child.centerX > parent.centerX) parent.right else parent.left
    val endX = if (child.centerX > parent.centerX) child.left else child.right
    val start = Offset(startX, parent.centerY)
    val end = Offset(endX, child.centerY)
    val path = Path().apply {
        when (style) {
            // Default: the soft S-curve the canvas has always used.
            ConnectorStyle.CURVE -> {
                val dx = (end.x - start.x) * 0.5f
                moveTo(start.x, start.y)
                cubicTo(start.x + dx, start.y, end.x - dx, end.y, end.x, end.y)
            }
            // Right-angle: horizontal to the middle, vertical, then horizontal again.
            ConnectorStyle.ELBOW -> {
                val midX = (start.x + end.x) * 0.5f
                moveTo(start.x, start.y)
                lineTo(midX, start.y)
                lineTo(midX, end.y)
                lineTo(end.x, end.y)
            }
            ConnectorStyle.STRAIGHT -> {
                moveTo(start.x, start.y)
                lineTo(end.x, end.y)
            }
        }
    }
    drawPath(path, color = color, style = Stroke(width = 3f))
}

internal fun flatten(node: MindNode, out: MutableMap<String, MindNode> = HashMap()): Map<String, MindNode> {
    out[node.id] = node
    node.children.forEach { flatten(it, out) }
    return out
}
