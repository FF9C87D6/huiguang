package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AvatarSource
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 1.3.46 (D4): pick the square that becomes the avatar.
 *
 * The frame is a fixed square; the image is scaled to **cover** it and can be panned
 * (drag) and zoomed (pinch, or the − / + chips — a tablet in a stand is not always
 * pinch-friendly). On confirm the frame is mapped back to source pixels and handed to
 * `Platform.commitAvatar(left, top, size)`; the bitmap never leaves `:ui`.
 */
@Composable
internal fun AvatarCropDialog(
    source: AvatarSource,
    bitmap: ImageBitmap,
    backdrop: GlassBackdrop,
    onCancel: () -> Unit,
    onConfirm: (left: Int, top: Int, size: Int) -> Unit,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val frameDp = 232.dp
    val framePx = with(density) { frameDp.toPx() }
    // Cover scale: at zoom = 1 the image exactly covers the square.
    val base = max(framePx / source.width, framePx / source.height)
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    fun clampPan(value: Offset, currentZoom: Float): Offset {
        val displayW = source.width * base * currentZoom
        val displayH = source.height * base * currentZoom
        val maxX = ((displayW - framePx) / 2f).coerceAtLeast(0f)
        val maxY = ((displayH - framePx) / 2f).coerceAtLeast(0f)
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    fun zoomTo(next: Float) {
        zoom = next.coerceIn(1f, 4f)
        pan = clampPan(pan, zoom)
    }

    GlassDialog(onDismiss = onCancel, backdrop = backdrop, maxWidth = 380.dp) {
        Text(
            text = "裁切头像",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "拖动调整位置、双指缩放；方框里的部分会成为头像。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        Box(
            modifier = Modifier
                .size(frameDp)
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(GlassTokens.Radius.card))
                .background(p.selectedPill)
                .pointerInput(source) {
                    detectTransformGestures { _, panChange, zoomChange, _ ->
                        val next = (zoom * zoomChange).coerceIn(1f, 4f)
                        zoom = next
                        pan = clampPan(pan + panChange, next)
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val scale = base * zoom
                val width = source.width * scale
                val height = source.height * scale
                val left = (size.width - width) / 2f + pan.x
                val top = (size.height - height) / 2f + pan.y
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(
                        width.roundToInt().coerceAtLeast(1),
                        height.roundToInt().coerceAtLeast(1),
                    ),
                    filterQuality = FilterQuality.Medium,
                )
            }
            // The frame itself: a hairline that stays readable on any photo.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(GlassTokens.Radius.card)),
            )
        }
        Spacer(Modifier.height(GlassTokens.Space.s))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ZoomChip("−") { zoomTo(zoom - 0.25f) }
            Text(
                text = "${(zoom * 100).roundToInt()}%",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.caption,
                modifier = Modifier.padding(horizontal = GlassTokens.Space.m),
            )
            ZoomChip("+") { zoomTo(zoom + 0.25f) }
        }
        Spacer(Modifier.height(GlassTokens.Space.l))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            DialogChip("取消", p.textSecondary, p.selectedPill, onCancel, Modifier.weight(1f))
            DialogChip("使用", p.accent, p.accent.copy(alpha = 0.12f), {
                val scale = base * zoom
                val left = (framePx - source.width * scale) / 2f + pan.x
                val top = (framePx - source.height * scale) / 2f + pan.y
                val side = framePx / scale
                onConfirm(
                    (-left / scale).roundToInt(),
                    (-top / scale).roundToInt(),
                    side.roundToInt(),
                )
            }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ZoomChip(label: String, onClick: () -> Unit) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(p.selectedPill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.body,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DialogChip(
    label: String,
    color: Color,
    fill: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .background(fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = color,
            fontSize = GlassTokens.Font.body,
            fontWeight = FontWeight.Medium,
        )
    }
}
