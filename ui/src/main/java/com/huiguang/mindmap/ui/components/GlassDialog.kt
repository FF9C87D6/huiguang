package com.huiguang.mindmap.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassEngine
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 1.3.112: how tall the **scrolling body** of a dialog may be.
 *
 * Every tall dialog used to hard-code its own cap (`420.dp`, `maxHeight - 96.dp`, …),
 * which read fine on a phone and made the card cover the whole window in a floating
 * or split window. The window height now comes from [LocalConfiguration] (Compose
 * reports the *window*, not the screen), so the body always leaves [reserve] for the
 * card's own chrome (title / buttons / padding) and the card stays under
 * [GlassDialog]'s 88% ceiling.
 *
 * Use it for any dialog whose content can grow: a list of rows, sliders, swatches.
 */
@Composable
fun dialogBodyMaxHeight(reserve: Dp = 150.dp): Dp {
    val window = LocalConfiguration.current.screenHeightDp.dp
    return (window * DIALOG_MAX_SHARE - reserve).coerceAtLeast(120.dp)
}

/**
 * 1.3.112: the card never covers more than this share of the window. 88% leaves a
 * visible strip of the page on every side, which is what makes it read as a floating
 * card instead of a full-screen page (the 1.3.111 import sheet hit 86% in a small
 * window and looked like a page swap).
 */
private const val DIALOG_MAX_SHARE = 0.88f

/**
 * HyperOS dialog shell: 40% scrim + a **solid** card, big radius, hairline border,
 * one soft shadow. No glass, no blur — the old `GlassSurface` card was the last
 * piece of the iOS-style material left in the app (T5).
 *
 * [backdrop] / [engine] stay in the signature because every call site passes them,
 * but they are ignored: a solid card has nothing to sample. That also removes the
 * old trap where a dialog inside the veil-sampled canvas subtree crashed if a
 * caller picked [GlassEngine.HAZE].
 */
@Composable
fun GlassDialog(
    onDismiss: () -> Unit,
    backdrop: GlassBackdrop,
    engine: GlassEngine = GlassEngine.FADE,
    maxWidth: Dp = GlassTokens.Size.dialogMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalChePalette.current
    var shown by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(GlassTokens.Motion.dialog),
        label = "dialog",
    )
    LaunchedEffect(Unit) { shown = true }

    val shape = RoundedCornerShape(GlassTokens.Radius.dialog)
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    // P3 (1.3.89): dialogs follow the material tier when the 「弹窗与浮窗也使用材质」
    // switch is on (default). Compose Popup menus are separate windows and can never
    // sample this one, so those stay flat by construction.
    val bd = LocalPageBackdrop.current
    val baseModifier = Modifier
        .padding(horizontal = 24.dp)
        .widthIn(max = maxWidth)
        .fillMaxWidth()
        // 1.3.112: a ceiling for *every* dialog, so none of them can turn into a
        // full-page sheet in a small window. Tall bodies scroll inside themselves.
        .heightIn(max = windowHeight * DIALOG_MAX_SHARE)
        .graphicsLayer {
            val s = 0.92f + 0.08f * progress
            scaleX = s
            scaleY = s
            alpha = progress
        }
        // A floating window still needs to read as "above" the page; HyperOS
        // keeps that to one soft shadow instead of a blur.
        .shadow(26.dp, shape, clip = false)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.40f * progress))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() },
    ) {
        // Keep the floating nav capsule clear: a tall dialog used to slide under it
        // (2026-12-11 phone bug). The scrim still covers the full screen above.
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 1.3.112: same air above the card as below it.
                .padding(top = 12.dp)
                .padding(bottom = LocalCheLayout.current.bottomReserved),
            contentAlignment = Alignment.Center,
        ) {
            if (AppearancePrefs.dialogMaterial && AppearancePrefs.advancedMaterial && bd != null) {
                GlassSurface(
                    backdrop = bd,
                    modifier = baseModifier,
                    corner = GlassTokens.Radius.dialog,
                    kind = SurfaceKind.ELEVATED,
                    // Membrane floor: a dialog's body text must stay readable over the blur.
                    tint = p.barTint,
                    edgeColor = p.textPrimary.copy(alpha = 0.12f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(GlassTokens.Space.dialog),
                        verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                        content = content,
                    )
                }
            } else {
                Column(
                    modifier = baseModifier
                        .clip(shape)
                        .background(p.cardSurface)
                        .border(GlassTokens.StrokeWidth, p.textPrimary.copy(alpha = 0.12f), shape)
                        .padding(GlassTokens.Space.dialog),
                    verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                    content = content,
                )
            }
        }
    }
}
