package com.huiguang.mindmap.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatIndentDecrease
import androidx.compose.material.icons.rounded.FormatIndentIncrease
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.ui.components.ColorPickerDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform

/**
 * 1.3.41: the floating text toolbar.
 *
 * One bar, parked by the user (left handle, like an IME toolbar) and remembered for
 * every document — `AppearancePrefs.textToolbarX/Y`. It edits the **selected or
 * edited** node's [NodeStyle]:
 *
 *   row 1: [handle] B I U S · A(文字颜色) · 完成
 *   row 2: 左/中/右对齐 · 缩进/提升
 *
 * Everything it toggles already lives on [NodeStyle] and goes through the same
 * `textStyleFor()` the layout measures with, so a style change re-measures the card
 * instead of clipping the text.
 */
@Composable
internal fun TextToolbar(
    style: NodeStyle,
    canIndent: Boolean,
    canPromote: Boolean,
    /** 1.3.48 (D5): false when the node has no text to paint. */
    canHighlight: Boolean,
    backdrop: GlassBackdrop,
    /** Keyboard height, so the default (never dragged) position clears the IME. */
    bottomInset: Dp,
    onStyle: (NodeStyle) -> Unit,
    onHighlight: () -> Unit,
    onIndent: () -> Unit,
    onPromote: () -> Unit,
    onDone: () -> Unit,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    var showColor by remember { mutableStateOf(false) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var saved by remember {
        mutableStateOf(
            if (AppearancePrefs.textToolbarX < 0) {
                null
            } else {
                Offset(
                    with(density) { AppearancePrefs.textToolbarX.dp.toPx() },
                    with(density) { AppearancePrefs.textToolbarY.dp.toPx() },
                )
            },
        )
    }
    // 1.3.42: the bar lives in its own Popup window. Inside the editor's layout tree the
    // overlay host could be measured with a zero/unbounded height, so the bar was drawn
    // near the top and — worse — touches fell through to the canvas (dragging the handle
    // panned the map instead). A popup is positioned and hit-tested in window space.
    //
    // D2 (1.3.47): that window space is `LocalWindowInfo.containerSize`, **in px** —
    // `LocalConfiguration.screenHeightDp` excludes the system bars, so on an
    // edge-to-edge screen it is ~status+nav shorter than the window and the bar landed
    // above the keyboard by exactly that much.
    val container = LocalWindowInfo.current.containerSize
    val maxW = container.width.toFloat()
    val maxH = container.height.toFloat()
    val barW = barSize.width.toFloat()
    val barH = barSize.height.toFloat()
    val inset = with(density) { bottomInset.toPx() }
    // With the keyboard hidden there is still the gesture bar / 3-button nav down there;
    // the IME inset (0 in that case) is not the whole story.
    val navInset = WindowInsets.navigationBars.getBottom(density).toFloat()
    val bottomReserve = maxOf(inset, navInset)

    fun clamp(value: Offset): Offset = Offset(
        value.x.coerceIn(0f, (maxW - barW).coerceAtLeast(0f)),
        value.y.coerceIn(0f, (maxH - barH).coerceAtLeast(0f)),
    )

    // Never dragged: centred, just above the keyboard (or the bottom edge).
    val usableY = (maxH - bottomReserve - barH - with(density) { 16.dp.toPx() }).coerceAtLeast(0f)
    val defaultInWindow = Offset(
        ((maxW - barW) / 2f).coerceAtLeast(0f),
        usableY,
    )
    // A remembered spot is honoured, but never left behind the keyboard: with the IME
    // open the bar must stay visible even if it was parked low earlier.
    val anchored = saved?.let { Offset(it.x, it.y.coerceAtMost(usableY)) } ?: defaultInWindow
    val origin = clamp(anchored)

    // D2 (1.3.47): the three size sources disagree on this device, so log all of them
    // once per size/IME change. This is what the default anchor is tuned from.
    val screen = LocalConfiguration.current
    LaunchedEffect(barSize, inset, container, maxH) {
        if (barSize != IntSize.Zero) {
            AppPlatform.current.log(
                "TOOLBAR",
                "density=${density.density} container=${container.width}x${container.height} " +
                    "screenDp=${screen.screenWidthDp}x${screen.screenHeightDp} " +
                    "px=${maxW.toInt()}x${maxH.toInt()} inset=${inset.toInt()} " +
                    "bar=${barSize.width}x${barSize.height} origin=${origin.x.toInt()},${origin.y.toInt()}",
            )
        }
    }

    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(origin.x.toInt(), origin.y.toInt()),
        properties = PopupProperties(
            focusable = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .onSizeChanged { barSize = it }
                .clip(RoundedCornerShape(GlassTokens.Radius.panel))
                .background(p.cardSurface)
                .border(
                    GlassTokens.StrokeWidth,
                    p.textPrimary.copy(alpha = 0.10f),
                    RoundedCornerShape(GlassTokens.Radius.panel),
                )
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Left handle: drag the whole bar; a vertical grip so it reads as "grab me".
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                        // D2: double-tap the grip = forget the dragged position and go
                        // back to the anchor (just above the keyboard / bottom edge).
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                saved = null
                                AppearancePrefs.applyTextToolbarPosition(-1, -1)
                            })
                        }
                        .pointerInput(Unit) {
                            var start = Offset.Zero
                            detectDragGestures(
                                // Everything in this handler is in **window** px, the
                                // same space the default position and the saved value use.
                                onDragStart = { start = origin },
                                onDrag = { change, amount ->
                                    change.consume()
                                    start = clamp(start + amount)
                                    saved = start
                                },
                                onDragEnd = {
                                    saved?.let {
                                        with(density) {
                                            AppearancePrefs.applyTextToolbarPosition(
                                                it.x.toDp().value.toInt(),
                                                it.y.toDp().value.toInt(),
                                            )
                                        }
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(16.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(p.textTertiary.copy(alpha = 0.55f)),
                    )
                }

                ToolbarTextButton(
                    label = "B",
                    active = style.fontWeight == 2,
                    weight = FontWeight.Bold,
                ) { onStyle(style.copy(fontWeight = if (style.fontWeight == 2) 1 else 2)) }
                ToolbarTextButton(
                    label = "I",
                    active = style.italic,
                    italic = true,
                ) { onStyle(style.copy(italic = !style.italic)) }
                ToolbarTextButton(
                    label = "U",
                    active = style.underline,
                    decoration = TextDecoration.Underline,
                ) { onStyle(style.copy(underline = !style.underline)) }
                ToolbarTextButton(
                    label = "S",
                    active = style.strike,
                    decoration = TextDecoration.LineThrough,
                ) { onStyle(style.copy(strike = !style.strike)) }

                ToolbarDivider(p.textPrimary)

                // D3 (1.3.47): the two cycle buttons from the reference sheet — Aa walks
                // 小/中/大, TT walks 常规/中/粗. Both go through `textStyleFor`, so the
                // card re-measures instead of clipping.
                ToolbarTextButton(
                    label = "Aa",
                    active = style.fontSize != 1,
                    fontSize = 13.sp,
                ) { onStyle(style.copy(fontSize = (style.fontSize + 1) % 3)) }
                ToolbarTextButton(
                    label = "TT",
                    active = style.fontWeight != 1,
                    fontSize = 13.sp,
                ) { onStyle(style.copy(fontWeight = (style.fontWeight + 1) % 3)) }

                ToolbarDivider(p.textPrimary)

                // D5 (1.3.48): paint the selection (or the whole label) with a
                // highlighter; pressing again on a highlighted range removes it.
                ToolbarIconButton(
                    icon = Icons.Rounded.BorderColor,
                    active = false,
                    enabled = canHighlight,
                    description = "高光",
                ) { onHighlight() }

                ToolbarDivider(p.textPrimary)

                // Text colour: the glyph stays readable, the bar under it carries the value.
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { showColor = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "A",
                        color = p.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 5.dp)
                            .width(14.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(style.textArgb?.let { Color(it) } ?: p.accent),
                    )
                }

                ToolbarDivider(p.textPrimary)

                ToolbarIconButton(
                    icon = Icons.Rounded.Check,
                    active = false,
                    description = "完成",
                ) { onDone() }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ToolbarIconButton(
                    icon = Icons.Rounded.FormatAlignLeft,
                    active = style.align == 0,
                    description = "左对齐",
                ) { onStyle(style.copy(align = 0)) }
                ToolbarIconButton(
                    icon = Icons.Rounded.FormatAlignCenter,
                    active = style.align == 1,
                    description = "居中",
                ) { onStyle(style.copy(align = 1)) }
                ToolbarIconButton(
                    icon = Icons.Rounded.FormatAlignRight,
                    active = style.align == 2,
                    description = "右对齐",
                ) { onStyle(style.copy(align = 2)) }

                ToolbarDivider(p.textPrimary)

                // The outline's indent / promote, at the far right as requested.
                ToolbarIconButton(
                    icon = Icons.Rounded.FormatIndentIncrease,
                    active = false,
                    enabled = canIndent,
                    description = "缩进（成为上一兄弟的子节点）",
                ) { onIndent() }
                ToolbarIconButton(
                    icon = Icons.Rounded.FormatIndentDecrease,
                    active = false,
                    enabled = canPromote,
                    description = "提升（成为父节点的兄弟）",
                ) { onPromote() }
            }
        }
    }

    if (showColor) {
        ColorPickerDialog(
            title = "文字颜色",
            initial = style.textArgb?.let { Color(it) } ?: p.textPrimary,
            backdrop = backdrop,
            onConfirm = { color ->
                onStyle(style.copy(textArgb = color.toArgb()))
                showColor = false
            },
            onDismiss = { showColor = false },
            resetLabel = "恢复默认",
            onReset = {
                onStyle(style.copy(textArgb = null))
                showColor = false
            },
        )
    }
}

@Composable
private fun ToolbarTextButton(
    label: String,
    active: Boolean,
    weight: FontWeight = FontWeight.Medium,
    fontSize: TextUnit = 16.sp,
    italic: Boolean = false,
    decoration: TextDecoration? = null,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .background(if (active) p.accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) p.accent else p.textPrimary,
            fontSize = fontSize,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = decoration,
        )
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    active: Boolean,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .background(if (active) p.accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = when {
                !enabled -> p.textTertiary.copy(alpha = 0.35f)
                active -> p.accent
                else -> p.textSecondary
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ToolbarDivider(color: Color) {
    Box(
        modifier = Modifier
            .padding(horizontal = 3.dp)
            .width(GlassTokens.StrokeWidth)
            .height(20.dp)
            .background(color.copy(alpha = 0.12f)),
    )
}

