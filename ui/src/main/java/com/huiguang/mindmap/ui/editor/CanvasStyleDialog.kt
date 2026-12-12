package com.huiguang.mindmap.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.components.ColorPickerDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.CanvasPattern
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 画布 dialog: the paper of **this** document (pattern + base colour).
 *
 * Opened from the editor's "..." menu so the canvas can be changed without selecting
 * a node first. Everything here is per-document (`StoredDoc.canvasPattern/canvasPaper`),
 * unlike the global 外观 settings.
 */
@Composable
fun CanvasStyleDialog(
    pattern: Int,
    paper: Int?,
    backdrop: GlassBackdrop,
    onPattern: (Int) -> Unit,
    onPaper: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    var showPicker by remember { mutableStateOf(false) }
    BackHandler { onDismiss() }
    val shape = RoundedCornerShape(GlassTokens.Radius.panel)
    val isCustom = paper != null && paper != WHITE && paper != BLACK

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
            val cardWidth = minOf(maxWidth - GlassTokens.Space.xl * 2, 500.dp)
            // 1.3.99: sampling the canvas from a dialog crashes the hwui render tree on
            // large maps (SIGSEGV stack overflow). FADE keeps the tier's tint without
            // sampling — verified stable.
            GlassSurface(
                backdrop = LocalPageBackdrop.current ?: backdrop,
                engine = com.huiguang.mindmap.ui.glass.GlassEngine.FADE,
                modifier = Modifier
                    .width(cardWidth)
                    .shadow(26.dp, shape, clip = false),
                corner = GlassTokens.Radius.panel,
                kind = SurfaceKind.ELEVATED,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape),
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = GlassTokens.Space.l,
                            end = GlassTokens.Space.m,
                            // 1.3.112: 20dp top made a heading look like a page title;
                            // 12/4 keeps the same hierarchy in a shorter card.
                            top = GlassTokens.Space.m,
                            bottom = GlassTokens.Space.xs,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "画布",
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
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = p.textSecondary,
                            modifier = Modifier.size(GlassTokens.Size.iconSm),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = GlassTokens.Space.l)
                        .padding(bottom = GlassTokens.Space.m),
                ) {
                    Text(
                        text = "画纸",
                        color = p.textSecondary,
                        fontSize = GlassTokens.Font.caption,
                    )
                    Spacer(Modifier.height(GlassTokens.Space.s))
                    Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
                        CanvasPattern.entries.forEach { item ->
                            val active = item.index == pattern
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                                    .background(if (active) p.accent.copy(alpha = 0.14f) else p.selectedPill)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { onPattern(item.index) }
                                    .padding(horizontal = GlassTokens.Space.m),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = item.label,
                                    color = if (active) p.accent else p.textSecondary,
                                    fontSize = GlassTokens.Font.caption,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(GlassTokens.Space.m))
                    Text(
                        text = "底色",
                        color = p.textSecondary,
                        fontSize = GlassTokens.Font.caption,
                    )
                    Spacer(Modifier.height(GlassTokens.Space.s))
                    Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
                        PaperDot(
                            color = null,
                            label = "A",
                            selected = paper == null,
                            onClick = { onPaper(null) },
                        )
                        PaperDot(
                            color = Color.White,
                            label = null,
                            selected = paper == WHITE,
                            onClick = { onPaper(WHITE) },
                        )
                        PaperDot(
                            color = Color.Black,
                            label = null,
                            selected = paper == BLACK,
                            onClick = { onPaper(BLACK) },
                        )
                        if (isCustom) {
                            PaperDot(
                                color = Color(paper!!),
                                label = null,
                                selected = true,
                                onClick = { showPicker = true },
                            )
                        }
                        PaperDot(
                            color = null,
                            label = "+",
                            selected = false,
                            onClick = { showPicker = true },
                        )
                    }

                    Spacer(Modifier.height(GlassTokens.Space.m))
                    Text(
                        text = "只影响这张导图；导出时底色固定纯白（除非选了自定义色）。",
                        color = p.textTertiary,
                        fontSize = GlassTokens.Font.caption,
                    )
                }
            }
            }
        }

        if (showPicker) {
            ColorPickerDialog(
                title = "画布底色",
                initial = Color(
                    when {
                        paper == null -> WHITE
                        else -> paper
                    },
                ),
                backdrop = backdrop,
                onConfirm = { picked ->
                    onPaper(picked.toArgb())
                    showPicker = false
                },
                onDismiss = { showPicker = false },
                resetLabel = "自动",
                onReset = {
                    onPaper(null)
                    showPicker = false
                },
            )
        }
    }
}

private const val WHITE = 0xFFFFFFFF.toInt()
private const val BLACK = 0xFF000000.toInt()

@Composable
private fun PaperDot(
    color: Color?,
    label: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    val size = GlassTokens.Size.swatchSize
    Box(
        modifier = Modifier
            .size(size + 6.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, p.accent, CircleShape) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size - 4.dp)
                .clip(CircleShape)
                .background(color ?: p.cardSurface)
                .border(
                    GlassTokens.StrokeWidth,
                    p.textPrimary.copy(alpha = 0.18f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) {
                Text(
                    text = label,
                    color = p.textSecondary,
                    fontSize = GlassTokens.Font.caption,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
