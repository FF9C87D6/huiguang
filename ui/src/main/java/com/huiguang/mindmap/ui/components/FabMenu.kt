package com.huiguang.mindmap.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * Home action button, XMind style: tapping it opens two labelled pills above it and
 * turns the "＋" into a "✕"; tapping the scrim, the button again, or back closes it.
 *
 * It lives in the shell's overlay layer (not in [HomeScreen]) because the glass has
 * to sample the page underneath — a blur effect inside its own sampling source
 * draws nothing and can crash RenderThread.
 */
@Composable
fun HomeFab(
    expanded: Boolean,
    onToggle: () -> Unit,
    /** 1.3.110: uses the「快速新建默认格式」setting and jumps straight into the canvas. */
    onQuickNew: () -> Unit,
    onNewDoc: () -> Unit,
    onImport: () -> Unit,
    backdrop: GlassBackdrop,
    /**
     * 8.19-2: true while the shell drawer is open. The shell does not compose the FAB
     * at all in that state (`MainActivity`): the drawer's scrim is a sibling below
     * it, so z-order alone cannot make "drawer open" and "FAB tappable" coexist, and
     * a pointer-blocker on top of the FAB re-emits the change to the scrim. Not
     * composing it is "FAB not tappable" by construction.
     */
    blocked: Boolean = false,
) {
    val p = LocalChePalette.current
    val layout = LocalCheLayout.current
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = tween(GlassTokens.Motion.fast),
        label = "fabIcon",
    )
    val scrim by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(GlassTokens.Motion.fast),
        label = "fabScrim",
    )

    // Collapsed, the box is transparent and has no pointer input of its own, so the
    // page behind it keeps every tap that is not on the button.
    BackHandler(enabled = expanded) { onToggle() }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = SCRIM_ALPHA * scrim))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggle,
                    ),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = layout.gutter, bottom = layout.gutter),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.m),
        ) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(GlassTokens.Motion.fast)) +
                    slideInVertically(tween(GlassTokens.Motion.fast)) { it / 2 },
                exit = fadeOut(tween(GlassTokens.Motion.press)),
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.m),
                ) {
                    // 1.3.110: top-to-bottom = 导入 / 新建导图 / 快速新建导图, so the
                    // FAB's nearest item (bottom) is the fastest one.
                    FabPill(
                        icon = Icons.Rounded.FileOpen,
                        label = "导入",
                        backdrop = backdrop,
                        onClick = onImport,
                    )
                    FabPill(
                        icon = Icons.Rounded.Add,
                        label = "新建导图",
                        backdrop = backdrop,
                        onClick = onNewDoc,
                    )
                    FabPill(
                        icon = Icons.Rounded.Bolt,
                        label = "快速新建导图",
                        backdrop = backdrop,
                        onClick = onQuickNew,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .shadow(
                        elevation = 20.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.22f),
                        spotColor = Color.Black.copy(alpha = 0.26f),
                    )
                    .size(layout.fabSize),
            ) {
                GlassSurface(
                    backdrop = backdrop,
                    modifier = Modifier.fillMaxSize(),
                    corner = GlassTokens.Radius.capsule,
                    kind = SurfaceKind.ELEVATED,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onToggle,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = if (expanded) "收起" else "新建",
                            tint = p.accent,
                            modifier = Modifier
                                .size(FAB_ICON_SIZE)
                                .graphicsLayer { rotationZ = rotation },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FabPill(
    icon: ImageVector,
    label: String,
    backdrop: GlassBackdrop,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    val layout = LocalCheLayout.current
    val shape = RoundedCornerShape(GlassTokens.Radius.capsule)
    Box(
        modifier = Modifier
            .height(layout.buttonSize)
            .clip(shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        // No fixed width: the surface wraps the row, so the pill is as wide as its
        // label instead of stretching across the screen.
        GlassSurface(
            backdrop = backdrop,
            modifier = Modifier.fillMaxHeight(),
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = GlassTokens.Space.card),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(GlassTokens.Size.iconMd),
                )
                Text(
                    text = label,
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.button,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

private val FAB_ICON_SIZE = 26.dp
private const val SCRIM_ALPHA = 0.28f
