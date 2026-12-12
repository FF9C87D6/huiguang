package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.components.ColorPickerDialog
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.components.dialogBodyMaxHeight
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.ColorTheme
import com.huiguang.mindmap.ui.theme.CustomThemeColors
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.LocalCheDark
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.ColorMath

/**
 * 1.3.133 主题色自定义 (user 2026-12-11 22:30): four independent colour slots —
 * the accent plus the three mesh blobs. Every slot is optional: `留空` falls back to
 * the accent, so one pick gives a monochrome glow and four picks a multi-colour one.
 *
 * Tapping a row opens the shared [ColorPickerDialog]; confirming writes the slot and
 * switches the app to [ColorTheme.CUSTOM] so the page behind the dialog repaints at
 * once (live preview, same as 主题设置). The dialog itself holds no colour state —
 * `AppearancePrefs` is the single source of truth, which is also why the swatches
 * below always agree with the running theme.
 */
@Composable
internal fun CustomThemeDialog(
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val dark = LocalCheDark.current
    // Which slot the nested colour picker is editing (null = the picker is closed).
    var editing by remember { mutableStateOf<Int?>(null) }
    // Read the slots here so the swatches / the footer follow every write.
    val slots = AppearancePrefs.customThemeSlots

    Box(modifier = Modifier.fillMaxSize()) {
        GlassDialog(onDismiss = onDismiss, backdrop = backdrop, maxWidth = 460.dp) {
            Text(
                text = "自定义主题色",
                color = p.textPrimary,
                fontSize = Hyper.Type.bigTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "强调色决定按钮、开关和选中；三个光斑铺在背景上，材质会采样它们。" +
                    "点一行换色，留空 = 用强调色（只填一个就是单色光晕）。",
                color = p.textTertiary,
                fontSize = Hyper.Type.caption,
            )
            Spacer(Modifier.height(Hyper.Space.m))
            // Four 56 dp rows fit a phone with the title, hint and footer; the cap is
            // only here so a floating/split window cannot clip the footer (1.3.112 rule).
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = dialogBodyMaxHeight(reserve = 250.dp))
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Hyper.Space.s),
            ) {
                SLOT_LABELS.forEachIndexed { index, label ->
                    SlotRow(
                        label = label,
                        argb = slots.getOrElse(index) { 0 },
                        onPick = { editing = index },
                        onClear = { AppearancePrefs.applyCustomThemeSlot(index, null) },
                    )
                }
            }
            Spacer(Modifier.height(Hyper.Space.m))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (AppearancePrefs.customThemeHasAny()) {
                    DialogButton(
                        label = "全部清空",
                        ink = p.textSecondary,
                        fill = p.selectedPill,
                        onClick = { AppearancePrefs.clearCustomTheme() },
                    )
                    Spacer(Modifier.width(Hyper.Space.s))
                }
                Spacer(Modifier.weight(1f))
                DialogButton(
                    label = "完成",
                    ink = p.accent,
                    fill = p.accent.copy(alpha = 0.12f),
                    onClick = onDismiss,
                )
            }
        }

        // Nested picker: declared after the card so it draws (and takes back presses)
        // above it. `ColorPickerDialog` is a full-window overlay of its own.
        val slot = editing
        if (slot != null) {
            val initial = CustomThemeColors.swatch(slot) ?: ColorTheme.CUSTOM.accent(dark)
            ColorPickerDialog(
                title = SLOT_LABELS.getOrElse(slot) { "主题色" },
                initial = initial,
                backdrop = backdrop,
                onConfirm = { color ->
                    AppearancePrefs.applyCustomThemeSlot(slot, color.toArgb() and 0xFFFFFF)
                    AppearancePrefs.setColorTheme(ColorTheme.CUSTOM)
                    editing = null
                },
                onDismiss = { editing = null },
                resetLabel = "清空此槽",
                onReset = {
                    AppearancePrefs.applyCustomThemeSlot(slot, null)
                    editing = null
                },
            )
        }
    }
}

/** The four slot names, in storage order (see `AppearancePrefs.customThemeSlots`). */
private val SLOT_LABELS = listOf("强调色", "背景光斑 1", "背景光斑 2", "背景光斑 3")

/**
 * One slot: swatch + name + state. The whole row opens the picker; the trailing ×
 * clears it (only shown when the slot holds a colour, so 留空 has no hidden action).
 */
@Composable
private fun SlotRow(
    label: String,
    argb: Int,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    val p = LocalChePalette.current
    val set = argb != 0
    // Slots are stored as 0xRRGGBB; `Color(int)` would read that as ARGB (alpha 0) and
    // every swatch would be invisible — the 1.3.123 lesson, paid for again here.
    val fill = if (set) Color(0xFF000000.toInt() or (argb and 0xFFFFFF)) else Color.Transparent
    val shape = RoundedCornerShape(Hyper.Radius.chip)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.selectedPill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onPick,
            )
            .padding(start = Hyper.Space.m, end = Hyper.Space.xs, top = Hyper.Space.s, bottom = Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(fill)
                .border(
                    width = if (set) Hyper.Size.themeDotStroke else 1.5.dp,
                    color = if (set) p.textPrimary.copy(alpha = 0.12f) else p.textTertiary,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!set) {
                Text(text = "+", color = p.textTertiary, fontSize = Hyper.Type.title)
            }
        }
        Spacer(Modifier.width(Hyper.Space.m))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, color = p.textPrimary, fontSize = Hyper.Type.body)
            Text(
                text = if (set) "#" + ColorMath.toHex(argb and 0xFFFFFF) else "留空（用强调色）",
                color = p.textTertiary,
                fontSize = Hyper.Type.caption,
            )
        }
        if (set) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClear,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清空这一项",
                    tint = p.textTertiary,
                    modifier = Modifier.size(Hyper.Size.chevron),
                )
            }
        } else {
            Spacer(Modifier.width(Hyper.Space.s))
        }
    }
}

@Composable
private fun DialogButton(
    label: String,
    ink: Color,
    fill: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(Hyper.Radius.chip))
            .background(fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Hyper.Space.xl),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = ink, fontSize = Hyper.Type.body, fontWeight = FontWeight.Medium)
    }
}
