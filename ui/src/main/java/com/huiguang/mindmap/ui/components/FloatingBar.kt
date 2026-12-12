package com.huiguang.mindmap.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.MaterialQuality
import com.huiguang.mindmap.ui.glass.liquidGlassShape
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.nav.AppRoute
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.MaterialStyle
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette

private data class BarItem(val route: AppRoute, val icon: ImageVector, val label: String)

private val items = listOf(
    BarItem(AppRoute.HOME, Icons.Rounded.Home, "首页"),
    BarItem(AppRoute.AI, Icons.Rounded.AutoAwesome, "AI 辅助"),
    // 1.3.81: free chat got its own destination; the AI page's third tab is the
    // single-shot 文本整理 tool, not a conversation.
    BarItem(AppRoute.CHAT, Icons.Rounded.Chat, "对话"),
    BarItem(AppRoute.SETTINGS, Icons.Rounded.Settings, "设置"),
)

/** 1.3.115: how much the current-tab indicator grows while the finger is down. */
private const val PRESS_SCALE = 1.3f

/**
 * iOS-style bottom row: navigation capsule on the left, floating action button on
 * the right (see [HomeFab]), both floating on the same baseline. Nothing is centred.
 *
 * The FAB moved out of this file: it expands into a menu and needs a full-screen
 * layer for its scrim, which this height-limited row cannot provide.
 */
@Composable
fun BottomBar(
    current: AppRoute,
    onSelect: (AppRoute) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
) {
    val layout = LocalCheLayout.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(layout.navHeight),
    ) {
        NavigationCapsule(
            current = current,
            onSelect = onSelect,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
private fun NavigationCapsule(
    current: AppRoute,
    onSelect: (AppRoute) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
) {
    val p = LocalChePalette.current
    val layout = LocalCheLayout.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(GlassTokens.Radius.capsule)

    // Selection indicator: a flat, wide ellipse (not a circle). The height is ~0.85×
    // the button (a bit flatter than before, which read too round) and the width is
    // capped just under the item pitch so it stays a pill rather than a blob.
    val indicatorH = layout.buttonSize * 0.85f

    var innerWidthPx by remember { mutableStateOf(0f) }
    /** Finger x (inner px) while long-press-dragging; null when idle. */
    var scrubX by remember { mutableStateOf<Float?>(null) }
    val activeIndex = items.indexOfFirst { it.route == current }.coerceAtLeast(0)
    val itemWidthPx = with(density) { layout.buttonSize.toPx() }
    val indicatorWidthPx = remember(innerWidthPx, itemWidthPx) {
        if (innerWidthPx <= 0f) {
            0f
        } else {
            val gap = (innerWidthPx - items.size * itemWidthPx) / (items.size + 1)
            val pitch = itemWidthPx + gap
            minOf(itemWidthPx * 1.72f, pitch * 0.95f)
        }
    }
    val indicatorW = with(density) { indicatorWidthPx.toDp() }

    /** Centre x of item [index] under `Arrangement.SpaceEvenly` geometry. */
    fun centreOf(index: Float): Float {
        val gap = (innerWidthPx - items.size * itemWidthPx) / (items.size + 1)
        return gap + index * (itemWidthPx + gap) + itemWidthPx / 2f
    }

    /** Item closest to [x]; this is what the pill settles on when the finger lifts. */
    fun nearestIndex(x: Float): Int =
        items.indices.minByOrNull { kotlin.math.abs(x - centreOf(it.toFloat())) } ?: activeIndex

    val indicatorHalfPx = indicatorWidthPx / 2f
    // While dragging the pill's position IS the finger position (clamped inside the
    // capsule), so the movement is continuous instead of hopping between items.
    val pillTargetX = when {
        innerWidthPx <= 0f -> 0f
        scrubX != null -> scrubX!!.coerceIn(
            indicatorHalfPx,
            (innerWidthPx - indicatorHalfPx).coerceAtLeast(indicatorHalfPx),
        )
        else -> centreOf(activeIndex.toFloat())
    }
    // The pill is driven by an Animatable, not animateFloatAsState:
    //  - while scrubbing we `snapTo` every target change, so the pill IS the finger
    //    (no interpolation, no tween that could lag a frame);
    //  - the position is read inside graphicsLayer, so a drag only re-draws this one
    //    layer instead of recomposing the capsule (the page behind stays untouched).
    val pill = remember { Animatable(pillTargetX) }
    val scrubbing = scrubX != null
    // 1.3.115 (revised): long-press feedback = the current indicator **enlarges**
    // while the finger is down — a uniform scale so it stays an ellipse, with no
    // drag deformation. On release it springs back to its resting size. `pressed` is
    // driven by a second pointerInput below that only watches down/up (it consumes
    // nothing, so the drag gesture above keeps moving the pill).
    var pressed by remember { mutableStateOf(false) }
    val press = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        if (pressed) {
            press.animateTo(PRESS_SCALE, tween(140))
        } else {
            press.animateTo(
                1f,
                spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
            )
        }
    }
    LaunchedEffect(pillTargetX, scrubbing) {
        if (scrubbing) {
            pill.snapTo(pillTargetX)
        } else {
            pill.animateTo(
                pillTargetX,
                spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }
    /** Which icon is lit: the one under the finger, or the selected one when idle. */
    val litIndex = scrubX?.let { nearestIndex(it) } ?: activeIndex

    // 1.3.114: the capsule background is a **sibling** of the content now, not its
    // parent. The liquid pill draws a Backdrop render effect; keeping it outside the
    // glass surface's subtree avoids nesting one sampled layer inside another (the
    // RenderNode stack-overflow class we hit at 1.3.95/1.3.97).
    Box(
        modifier = modifier
            .shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.20f),
                spotColor = Color.Black.copy(alpha = 0.24f),
            )
            .height(layout.navHeight)
            .width(layout.sidebarWidth),
    ) {
    GlassSurface(
        backdrop = backdrop,
        modifier = Modifier.fillMaxSize(),
        corner = GlassTokens.Radius.capsule,
        kind = SurfaceKind.ELEVATED,
    ) {}
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp)
            .onSizeChanged { innerWidthPx = it.width.toFloat() }
            // Press and slide: the drag starts at the touch slop (~8dp), not after
            // a 500ms long-press hold. The hold was what made it feel laggy — the
            // finger moved while the pill waited for the timer.
            .pointerInput(innerWidthPx) {
                detectDragGestures(
                    onDragStart = { offset -> scrubX = offset.x },
                    onDrag = { change, _ ->
                        change.consume()
                        scrubX = change.position.x
                    },
                    onDragEnd = {
                        val x = scrubX
                        scrubX = null
                        if (x != null) onSelect(items[nearestIndex(x)].route)
                    },
                    onDragCancel = { scrubX = null },
                )
            }
            // 1.3.115: press-down/up only, so the indicator enlarges on hold and
            // shrinks on release. It does not consume events, so the drag above and
            // the item taps below keep working untouched.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    pressed = false
                }
            },
    ) {
        if (innerWidthPx > 0f) {
            val pillShape = RoundedCornerShape(indicatorH / 2f)
            // 1.3.114: Coolapk-style liquid pill. It samples the page behind the bar
            // (the same shell backdrop the capsule uses) and bends it through a lens,
            // so the rim magnifies what slides under it. Falls back to the flat pill
            // whenever the tier/system says "no sampling": master switch off, the
            // auto-downgrade reached L2 (GLASS -> HAZE), or the 普通 tier with no
            // refraction set.
            val style = AppearancePrefs.selectedMaterialStyle()
            val material = AppearancePrefs.materialParams(style)
            val liquid = AppearancePrefs.advancedMaterial &&
                MaterialQuality.level < 2 &&
                style == MaterialStyle.GLASS &&
                material.refractionDp > 0.dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(indicatorW, indicatorH)
                    .graphicsLayer {
                        translationX = pill.value - indicatorHalfPx
                        // 1.3.115: uniform scale read here (draw-only) — the pill
                        // grows as an ellipse, never deforms.
                        val s = press.value
                        scaleX = s
                        scaleY = s
                    }
                    .then(
                        if (liquid) {
                            Modifier.liquidGlassShape(
                                backdrop = backdrop,
                                shape = pillShape,
                                // 1.3.115: the pill follows the tier's params, but two
                                // of them have to be relaxed or the lens has nothing to
                                // bend: a full 32dp blur turns the backdrop into flat
                                // colour, and a thick film buries the bend under tint.
                                blurDp = minOf(material.blurDp * 0.45f, 16.dp),
                                refractionDp = material.refractionDp,
                                // The pill is all rim, so the displacement is pushed
                                // past the big-surface default — this is what makes the
                                // edge visibly "bend" rather than just blur.
                                refractionAmountScale = 1.25f,
                                // Saturation follows the tier's 提亮·饱和: it is what
                                // makes the colour fringe at the rim visible at all.
                                vibrancy = material.vibrancy,
                                highlight = maxOf(material.highlight, 0.6f),
                                tint = p.blurTint.copy(
                                    alpha = (p.blurTint.alpha * material.tintAlpha * 0.25f)
                                        .coerceIn(0f, 0.30f),
                                ),
                            )
                        } else {
                            Modifier
                                .clip(pillShape)
                                .background(p.selectedPill)
                        },
                    )
                    .border(
                        width = GlassTokens.StrokeWidth,
                        color = p.textPrimary.copy(alpha = if (liquid) 0.10f else 0.06f),
                        shape = pillShape,
                    ),
            )
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val active = index == litIndex
                Box(
                    modifier = Modifier
                        .size(layout.buttonSize)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(item.route) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = if (active) p.accent else p.textSecondary,
                        modifier = Modifier.size(layout.iconSize),
                    )
                }
            }
        }
    }
    }
}

