package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.HomeBackground
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * U3 (N3): 主题设置 — 默认 / 纯色 / 图片 + 暗化.
 *
 * The dialog writes straight through [AppearancePrefs], so every tap repaints the home
 * page behind the scrim (the layer reads the same state). Picking the image is the
 * page's job: `SettingsScreen` owns the activity-result launcher, because the picker
 * must survive this dialog.
 */
@Composable
internal fun HomeBackgroundDialog(
    backdrop: GlassBackdrop,
    tones: com.huiguang.mindmap.ui.theme.GlassTokens.Hyper.Tones,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val kind = AppearancePrefs.homeBackgroundKind()
    val dim = AppearancePrefs.homeBackgroundDim
    val blur = AppearancePrefs.homeBackgroundBlur
    val selectedColor = AppearancePrefs.homeBackgroundColor

    GlassDialog(onDismiss = onDismiss, backdrop = backdrop, maxWidth = 420.dp) {
        Text(
            text = "主页背景",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "所有页面生效（编辑器画布用自己的纸）；图片会压成不透明 JPEG（长边 ≤2048），" +
                "页面上的悬浮件会采样它。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        SegmentedControl(
            labels = HomeBackground.entries.map { it.label },
            selected = kind.index,
            tones = tones,
        ) { index ->
            AppearancePrefs.applyHomeBackground(HomeBackground.of(index))
        }
        when (kind) {
            HomeBackground.COLOR -> {
                Spacer(Modifier.height(GlassTokens.Space.l))
                ColorRow(selected = selectedColor, onSelect = AppearancePrefs::applyHomeBackgroundColor)
            }

            HomeBackground.IMAGE -> {
                Spacer(Modifier.height(GlassTokens.Space.l))
                Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
                    SmallButton("选择图片", p.accent, p.accent.copy(alpha = 0.12f), onPickImage)
                    SmallButton("移除", p.textSecondary, p.selectedPill, onRemoveImage)
                }
            }

            HomeBackground.DEFAULT -> Unit
        }
        // 1.3.127: wallpaper blur only makes sense for an image (a flat colour has no
        // detail to soften), so the slider appears in 图片 mode only.
        if (kind == HomeBackground.IMAGE) {
            Spacer(Modifier.height(GlassTokens.Space.l))
            Text(
                text = "模糊 $blur dp",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.body,
            )
            Slider(
                value = blur.toFloat(),
                onValueChange = { AppearancePrefs.applyHomeBackgroundBlur(it.toInt()) },
                valueRange = 0f..AppearancePrefs.MAX_HOME_BG_BLUR.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = p.accent,
                    activeTrackColor = p.accent,
                    inactiveTrackColor = p.selectedPill,
                ),
            )
            Text(
                text = "把壁纸揉开，卡片和文字更清楚；0 = 原图",
                color = p.textTertiary,
                fontSize = GlassTokens.Font.caption,
            )
        }
        if (kind != HomeBackground.DEFAULT) {
            Spacer(Modifier.height(GlassTokens.Space.l))
            Text(
                text = "暗化 $dim%",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.body,
            )
            Slider(
                value = dim.toFloat(),
                onValueChange = { AppearancePrefs.applyHomeBackgroundDim(it.toInt()) },
                valueRange = 0f..AppearancePrefs.MAX_HOME_BG_DIM.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = p.accent,
                    activeTrackColor = p.accent,
                    inactiveTrackColor = p.selectedPill,
                ),
            )
            Text(
                text = "压暗背景，让文字和卡片更清楚",
                color = p.textTertiary,
                fontSize = GlassTokens.Font.caption,
            )
        }
        Spacer(Modifier.height(GlassTokens.Space.l))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassTokens.Size.dialogActionHeight)
                .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
                .background(p.accent.copy(alpha = 0.12f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "完成",
                color = p.accent,
                fontSize = GlassTokens.Font.button,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** U3: the six quick colours. */
@Composable
private fun ColorRow(selected: Int, onSelect: (Int) -> Unit) {
    val p = LocalChePalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.m),
    ) {
        AppearancePrefs.HOME_BG_COLORS.forEach { argb ->
            val active = argb == selected
            // The palette is stored as 0xRRGGBB; `Color(int)` would read it as ARGB and
            // make every swatch fully transparent (seen on device, 1.3.122).
            val fill = Color(0xFF000000.toInt() or (argb and 0xFFFFFF))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) p.accent else p.textPrimary.copy(alpha = 0.12f),
                        shape = CircleShape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(argb) },
            )
        }
    }
}

@Composable
private fun SmallButton(label: String, ink: Color, fill: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(GlassTokens.Size.dialogActionHeight)
            .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
            .background(fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.l),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = ink, fontSize = GlassTokens.Font.button)
    }
}
