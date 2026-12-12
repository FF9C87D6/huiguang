package com.huiguang.mindmap.ui.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.ChePalette
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * The 导图 / 大纲 segmented capsule in the editor header (P5-1). Split out of
 * `EditorScreen.kt` in 1.3.12 — it depends on nothing from the screen except the
 * three values it is given, which is exactly the kind of piece that belongs in its
 * own file (the screen was ~3000 lines).
 */
@Composable
internal fun EditorModeToggle(
    outline: Boolean,
    backdrop: GlassBackdrop,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalChePalette.current
    val slide by animateFloatAsState(
        targetValue = if (outline) 1f else 0f,
        animationSpec = tween(GlassTokens.Motion.fast),
        label = "editorMode",
    )
    val cell = GlassTokens.Size.editorToggleCell
    val shape = RoundedCornerShape(GlassTokens.Radius.capsule)
    // P5 (1.3.92): follows the global material tier (the canvas is the source).
    GlassSurface(
        backdrop = backdrop,
        engine = null,
        kind = SurfaceKind.ELEVATED,
        modifier = modifier
            .height(GlassTokens.Size.editorToggleHeight)
            .width(cell * 2f + GlassTokens.Space.xs * 2f),
        corner = GlassTokens.Radius.capsule,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(GlassTokens.Space.xs),
        ) {
            Box(
                modifier = Modifier
                    .height(GlassTokens.Size.editorToggleHeight - GlassTokens.Space.s)
                    .width(cell)
                    .offset(x = cell * slide)
                    .clip(shape)
                    .background(p.selectedPill),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                ModeCell(
                    label = "导图",
                    active = !outline,
                    p = p,
                    onClick = { onSelect(false) },
                )
                ModeCell(
                    label = "大纲",
                    active = outline,
                    p = p,
                    onClick = { onSelect(true) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.ModeCell(
    label: String,
    active: Boolean,
    p: ChePalette,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) p.textPrimary else p.textSecondary,
            fontSize = GlassTokens.Font.caption,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        )
    }
}
