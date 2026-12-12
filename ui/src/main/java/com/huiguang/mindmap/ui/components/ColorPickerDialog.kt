package com.huiguang.mindmap.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.ColorMath
import kotlin.math.roundToInt

/**
 * Floating colour picker (same card language as the style sheet).
 *
 * Three channel models share one source of truth (`rgb`): RGB 0–255, HSV H 0–360 /
 * S,V 0–100, CMYK 0–100, plus a HEX field and the palette's quick swatches.
 */
@Composable
fun ColorPickerDialog(
    title: String,
    initial: Color,
    backdrop: GlassBackdrop,
    onConfirm: (Color) -> Unit,
    onDismiss: () -> Unit,
    resetLabel: String? = null,
    onReset: (() -> Unit)? = null,
) {
    val p = LocalChePalette.current
    var rgb by remember { mutableIntStateOf(initial.toArgb() and 0xFFFFFF) }
    var mode by remember { mutableIntStateOf(0) }
    var hex by remember { mutableStateOf(ColorMath.toHex(initial.toArgb() and 0xFFFFFF)) }
    // N5: hue is its own state so the colour map's base colour does not drift while
    // dragging inside the field (rgb → hue is ambiguous for greys).
    var hue by remember { mutableFloatStateOf(ColorMath.toHsv(rgb)[0]) }
    // 1.3.101: which editable preset (if any) is being replaced.
    var editingPreset by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(rgb) {
        val s = ColorMath.toHex(rgb)
        if (!hex.equals(s, ignoreCase = true)) hex = s
        val h = ColorMath.toHsv(rgb)[0]
        if (kotlin.math.abs(h - hue) > 0.5f) hue = h
    }
    BackHandler { onDismiss() }
    val current = Color(0xFF000000.toInt() or rgb)
    val shape = RoundedCornerShape(GlassTokens.Radius.panel)

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.38f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val cardWidth = minOf(maxWidth - GlassTokens.Space.xl * 2, 560.dp)
            // 1.3.112: cap the card at 82% of the window (was `maxHeight - 96dp`,
            // which is ~88% and read as a full page in a floating window). The body
            // inside already scrolls, so nothing becomes unreachable.
            val cardHeight = minOf(maxHeight - GlassTokens.Space.xl * 3, maxHeight * 0.82f)
            Column(
                modifier = Modifier
                    .width(cardWidth)
                    .heightIn(max = cardHeight)
                    .shadow(26.dp, shape, clip = false)
                    .clip(shape)
                    .background(p.cardSurface)
                    .border(GlassTokens.StrokeWidth, p.glassBorder, shape),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = GlassTokens.Space.l,
                            end = GlassTokens.Space.m,
                            top = GlassTokens.Space.l,
                            bottom = GlassTokens.Space.s,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        color = p.textPrimary,
                        fontSize = GlassTokens.Font.pageTitle,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.selectedPill)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            "关闭",
                            tint = p.textSecondary,
                            modifier = Modifier.size(GlassTokens.Size.iconSm),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 1.3.41: without the weight this column took its full content
                        // height, pushed the 取消/使用 footer past the card's clipped
                        // bottom, and the card could not be scrolled — the buttons were
                        // simply unreachable on a phone.
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = GlassTokens.Space.l)
                        .padding(bottom = GlassTokens.Space.s),
                ) {
                    // Preview: the colour itself, with the hex printed on it.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                            .clip(RoundedCornerShape(GlassTokens.Radius.card))
                            .background(current)
                            .border(
                                GlassTokens.StrokeWidth,
                                p.textPrimary.copy(alpha = 0.15f),
                                RoundedCornerShape(GlassTokens.Radius.card),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "#" + ColorMath.toHex(rgb),
                            color = if (current.luminance() > 0.55f) Color.Black else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(GlassTokens.Space.m))

                    // N5 (1.3.29): the colour map. Existing controls below are untouched.
                    ColorMap(
                        hue = hue,
                        saturation = ColorMath.toHsv(rgb)[1],
                        value = ColorMath.toHsv(rgb)[2],
                        onChange = { h, s, v ->
                            if (h != hue) hue = h
                            rgb = ColorMath.fromHsv(h, s, v)
                        },
                    )
                    Spacer(Modifier.height(GlassTokens.Space.m))

                    // RGB / HSV / CMYK switch.
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                            .background(p.selectedPill)
                            .padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf("RGB", "HSV", "CMYK").forEachIndexed { index, label ->
                            val active = index == mode
                            Box(
                                modifier = Modifier
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(GlassTokens.Radius.chip - 3.dp))
                                    .background(if (active) p.cardSurface else Color.Transparent)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { mode = index }
                                    .padding(horizontal = GlassTokens.Space.m),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) p.accent else p.textSecondary,
                                    fontSize = GlassTokens.Font.caption,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(GlassTokens.Space.s))

                    when (mode) {
                        1 -> {
                            val hsv = ColorMath.toHsv(rgb)
                            SliderRow("H", hsv[0], 0f..359.9f, "${hsv[0].roundToInt()}") {
                                rgb = ColorMath.fromHsv(it, hsv[1], hsv[2])
                            }
                            SliderRow("S", hsv[1], 0f..1f, "${(hsv[1] * 100).roundToInt()}") {
                                rgb = ColorMath.fromHsv(hsv[0], it, hsv[2])
                            }
                            SliderRow("V", hsv[2], 0f..1f, "${(hsv[2] * 100).roundToInt()}") {
                                rgb = ColorMath.fromHsv(hsv[0], hsv[1], it)
                            }
                        }
                        2 -> {
                            val cmyk = ColorMath.toCmyk(rgb)
                            SliderRow("C", cmyk[0], 0f..1f, "${(cmyk[0] * 100).roundToInt()}") {
                                rgb = ColorMath.fromCmyk(it, cmyk[1], cmyk[2], cmyk[3])
                            }
                            SliderRow("M", cmyk[1], 0f..1f, "${(cmyk[1] * 100).roundToInt()}") {
                                rgb = ColorMath.fromCmyk(cmyk[0], it, cmyk[2], cmyk[3])
                            }
                            SliderRow("Y", cmyk[2], 0f..1f, "${(cmyk[2] * 100).roundToInt()}") {
                                rgb = ColorMath.fromCmyk(cmyk[0], cmyk[1], it, cmyk[3])
                            }
                            SliderRow("K", cmyk[3], 0f..1f, "${(cmyk[3] * 100).roundToInt()}") {
                                rgb = ColorMath.fromCmyk(cmyk[0], cmyk[1], cmyk[2], it)
                            }
                        }
                        else -> {
                            val r = (rgb shr 16) and 0xFF
                            val g = (rgb shr 8) and 0xFF
                            val b = rgb and 0xFF
                            SliderRow("R", r.toFloat(), 0f..255f, "$r") {
                                rgb = (rgb and 0x00FFFF) or ((it.roundToInt() and 0xFF) shl 16)
                            }
                            SliderRow("G", g.toFloat(), 0f..255f, "$g") {
                                rgb = (rgb and 0xFF00FF) or ((it.roundToInt() and 0xFF) shl 8)
                            }
                            SliderRow("B", b.toFloat(), 0f..255f, "$b") {
                                rgb = (rgb and 0xFFFF00) or (it.roundToInt() and 0xFF)
                            }
                        }
                    }

                    Spacer(Modifier.height(GlassTokens.Space.s))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        Text(
                            text = "HEX",
                            color = p.textSecondary,
                            fontSize = GlassTokens.Font.caption,
                            modifier = Modifier.width(40.dp),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                                .background(p.selectedPill)
                                .padding(horizontal = GlassTokens.Space.m),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = hex,
                                onValueChange = { raw ->
                                    val clean = raw.uppercase().take(7)
                                    hex = clean
                                    ColorMath.parseHex(clean)?.let { rgb = it }
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = p.textPrimary,
                                    fontSize = GlassTokens.Font.caption,
                                ),
                                cursorBrush = SolidColor(p.accent),
                                decorationBox = { inner ->
                                    if (hex.isEmpty()) {
                                        Text(
                                            text = "RRGGBB",
                                            color = p.textTertiary,
                                            fontSize = GlassTokens.Font.caption,
                                        )
                                    }
                                    inner()
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(GlassTokens.Space.s))
                    // N4 (1.3.29): 10 swatches (8 + white + black) are 372dp wide; on a
                    // 360dp phone the card only has ~256dp, so the old plain Row clipped
                    // the last three or four. FlowRow wraps them to a second line instead
                    // of hiding them; the swatch set itself is unchanged.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                        verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                    ) {
                        (GlassTokens.nodeSwatches + listOf(Color.White, Color.Black)).forEach { c ->
                            val active = (c.toArgb() and 0xFFFFFF) == rgb
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .then(
                                        if (active) Modifier.border(2.dp, p.accent, CircleShape)
                                        else Modifier.border(
                                            GlassTokens.StrokeWidth,
                                            p.glassBorder,
                                            CircleShape,
                                        ),
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { rgb = c.toArgb() and 0xFFFFFF },
                            )
                        }
                    }

                    Spacer(Modifier.height(GlassTokens.Space.m))
                    // 1.3.101: editable quick presets. First tap applies the colour;
                    // tapping the already-active preset again enters "replace" mode, and
                    // the footer's 替换预设 then stores the current colour into it.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "预设",
                            color = p.textSecondary,
                            fontSize = GlassTokens.Font.caption,
                            modifier = Modifier.width(40.dp),
                        )
                        AppearancePrefs.customColorPresets.forEachIndexed { index, presetArgb ->
                            val preset = Color(0xFF000000.toInt() or (presetArgb and 0xFFFFFF))
                            val active = (presetArgb and 0xFFFFFF) == rgb
                            val editing = editingPreset == index
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(preset)
                                    .then(
                                        if (editing || active) {
                                            Modifier.border(2.dp, p.accent, CircleShape)
                                        } else {
                                            Modifier.border(GlassTokens.StrokeWidth, p.glassBorder, CircleShape)
                                        },
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        if (editing) {
                                            editingPreset = null
                                        } else if (active) {
                                            editingPreset = index
                                        } else {
                                            rgb = presetArgb and 0xFFFFFF
                                            editingPreset = null
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (editing) {
                                    Text(
                                        text = "改",
                                        color = if (preset.luminance() > 0.55f) Color.Black else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (editingPreset != null) "选好颜色点「替换预设」" else "再点一次可替换",
                            color = p.textTertiary,
                            fontSize = GlassTokens.Font.micro,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = GlassTokens.Space.l,
                            end = GlassTokens.Space.l,
                            bottom = GlassTokens.Space.l,
                            top = GlassTokens.Space.s,
                        ),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (resetLabel != null && onReset != null) {
                        DialogTextAction(resetLabel, p.textSecondary, onReset)
                        Spacer(Modifier.width(GlassTokens.Space.s))
                    }
                    DialogTextAction("取消", p.textSecondary, onDismiss)
                    Spacer(Modifier.width(GlassTokens.Space.s))
                    DialogTextAction(
                        if (editingPreset != null) "替换预设" else "使用",
                        p.accent,
                    ) {
                        editingPreset?.let { AppearancePrefs.applyCustomPreset(it, rgb) }
                        onConfirm(Color(0xFF000000.toInt() or rgb))
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onValueChange: (Float) -> Unit,
) {
    val p = LocalChePalette.current
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = p.textSecondary,
            fontSize = GlassTokens.Font.caption,
            modifier = Modifier.width(24.dp),
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.selectedPill,
            ),
        )
        Text(
            text = display,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.caption,
            textAlign = TextAlign.End,
            modifier = Modifier.width(48.dp),
        )
    }
}

@Composable
private fun DialogTextAction(label: String, color: Color, onClick: () -> Unit) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = color, fontSize = GlassTokens.Font.caption, fontWeight = FontWeight.Medium)
    }
}
