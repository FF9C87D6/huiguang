package com.huiguang.mindmap.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalCheLayout

/**
 * Shell-level library drawer (8.19-2).
 *
 * Why it is not in `HomeScreen` any more: the FAB menu and its scrim also live in
 * the shell's overlay layer, so as long as the drawer was nested in the home
 * content both could be open at once — the FAB's dark scrim stacked on top of the
 * drawer's and the grid looked black. One `overlay` state in the shell now owns
 * *which* layer is open.
 *
 * The scrim only exists while the drawer is visible (`progress > 0`) and only then
 * consumes pointer events, so with the drawer closed the FAB and the grid are
 * untouched. Everything is driven by one [Animatable], so the panel slide and the
 * scrim fade share a single motion and closing is not cut short.
 *
 * It must be drawn **after** [HomeFab] in the same Box, so the scrim covers the FAB
 * while the drawer is open (the acceptance criterion "FAB not tappable").
 */
@Composable
fun ShellSidebarDrawer(
    open: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val layout = LocalCheLayout.current
    val density = LocalDensity.current
    val progress = remember { Animatable(0f) }
    // The home shell keeps side/bottom insets itself; the panel must also clear the
    // status bar, so it re-adds the top inset and the horizontal/bottom ones.
    val statusTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val panelWidthPx = with(density) { layout.drawerWidth.toPx() }
    val gutterPx = with(density) { layout.gutter.toPx() }

    LaunchedEffect(open) {
        progress.animateTo(
            targetValue = if (open) 1f else 0f,
            animationSpec = spring(
                dampingRatio = if (open) 0.82f else 0.9f,
                stiffness = if (open) 460f else 560f,
            ),
        )
    }

    if (progress.value > 0.001f) {
        val p = progress.value
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                    ),
                ),
        ) {
            // Scrim: 35% black, taps close. Drawn first, under the panel.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f * p))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = layout.gutter,
                        // 1.3.38: start below the page's top bar (≡ 绘光 + search), the
                        // same slot the tablet's docked card uses. The drawer used to
                        // sit on top of that bar and cover its buttons/text.
                        top = statusTop + GlassTokens.Hyper.Size.topBar + GlassTokens.Space.m,
                        // Sits exactly above the floating nav capsule, like the old
                        // docked sidebar did.
                        bottom = layout.bottomReserved,
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .width(layout.drawerWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = -(1f - p) * (panelWidthPx + gutterPx)
                        },
                ) {
                    content()
                }
            }
        }
    }
}
