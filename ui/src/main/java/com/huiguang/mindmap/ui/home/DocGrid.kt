package com.huiguang.mindmap.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.components.MindThumbnail
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper

data class DocItem(
    val id: String,
    val title: String,
    val nodeCount: Int,
    val updated: String,
    /** The real tree. The card previews it, and the editor opens this same tree. */
    val tree: MindNode,
    val folderId: String? = null,
    val favorite: Boolean = false,
    val deletedAt: Long? = null,
    /** The document's 结构, so the cover preview matches the canvas. */
    val structure: Structure = Structure.MIND,
)

@Composable
fun DocGrid(
    docs: List<DocItem>,
    /** Also reports the card's window bounds, so the editor can grow out of it. */
    onOpen: (DocItem, Rect) -> Unit,
    /** Long-press card: folder / favorite / trash actions. */
    onLongPress: (DocItem) -> Unit = {},
    modifier: Modifier = Modifier,
    minCellWidth: androidx.compose.ui.unit.Dp = com.huiguang.mindmap.ui.theme.LocalCheLayout.current.gridMin,
    /**
     * Scrollable top gap so the first row starts below the floating top bar while
     * still scrolling up *under* it. Implemented as a full-span item (not
     * `contentPadding`), so it behaves exactly like content. The row below it also
     * gets one [GlassTokens.Size.gridGap], i.e. cards end up `inset + gap` down.
     */
    contentTopInset: androidx.compose.ui.unit.Dp = 0.dp,
    /**
     * 1.3.21: owned by the shell so the library keeps its scroll position when the
     * user switches tabs (the page is disposed).
     */
    state: LazyGridState = rememberLazyGridState(),
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minCellWidth),
        state = state,
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(GlassTokens.Size.gridGap),
        verticalArrangement = Arrangement.spacedBy(GlassTokens.Size.gridGap),
        // No contentPadding at the bottom on purpose: a trailing spacer item lets
        // the last row scroll *under* the floating capsule, which is the only way
        // its frosted blur ever has something to chew on.
    ) {
        // Scrolls away with the content, so cards still pass under the top bar.
        if (contentTopInset > 0.dp) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(contentTopInset))
            }
        }
        items(items = docs, key = { it.id }) { doc ->
            DocCard(doc = doc, onClick = { rect -> onOpen(doc, rect) }, onLongPress = onLongPress)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(Modifier.height(com.huiguang.mindmap.ui.theme.LocalCheLayout.current.gridBottomPadding))
        }
    }
}

@Composable
private fun DocCard(doc: DocItem, onClick: (Rect) -> Unit, onLongPress: (DocItem) -> Unit) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    // 1.3.10: the hero rect is the **whole card** again, because the map has to keep
    // covering the title while it flies (a preview-sized rect uncovered the title for
    // the last stretch — the text area never took part in the animation). The card is
    // still the lower layer: the editor lands one hairline inside this rect, so the
    // card's own border stays visible and no second border has to be drawn.
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    // Press feedback (the last item on the motion list): 0.98 / 100ms linear.
    // Only scale is animated — no size, no colour, so nothing re-lays-out.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(GlassTokens.Motion.press, easing = LinearEasing),
        label = "cardPress",
    )
    // P2 (1.3.88): the card follows the material tier; the thumbnail band keeps its
    // own solid fill, so the preview itself is unchanged (user: 保留缩略图不动).
    val bd = LocalPageBackdrop.current
    val cardModifier = Modifier
        .fillMaxWidth()
        // T8 (1.3.72): the subtitle may wrap to two lines on a narrow (≈152dp) card;
        // min-height keeps the usual 200dp card, and the card only grows for the rare
        // label that actually needs the second line.
        .heightIn(min = GlassTokens.Size.docCardHeight)
        // Measured *before* the press scale: boundsInWindow() includes layer
        // transforms, and a 0.98 press must not shrink the flight target.
        .onGloballyPositioned { cardBounds = it.boundsInWindow() }
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            onClick = { onClick(cardBounds) },
            onLongClick = { onLongPress(doc) },
        )
    val shape = RoundedCornerShape(Hyper.Radius.card)
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = cardModifier,
            corner = Hyper.Radius.card,
            kind = SurfaceKind.ELEVATED,
        ) {
            DocCardBody(doc = doc, tones = tones)
        }
    } else {
        Box(
            modifier = cardModifier
                .clip(shape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, shape),
        ) {
            DocCardBody(doc = doc, tones = tones)
        }
    }
}

@Composable
private fun DocCardBody(doc: DocItem, tones: Hyper.Tones) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Hyper.Size.cardPadding),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(Hyper.Size.docThumb)
                .clip(RoundedCornerShape(Hyper.Radius.thumb))
                .background(tones.background),
        ) {
            MindThumbnail(
                root = doc.tree,
                color = tones.accent,
                modifier = Modifier.fillMaxSize(),
                // A 1-node document should look like one small card, not a block.
                maxScale = 1.2f,
                structure = doc.structure,
                // D6: the card shows the real node images (192 px previews).
                docId = doc.id,
            )
            if (doc.favorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "已收藏",
                    tint = tones.accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Hyper.Space.s)
                        .size(Hyper.Size.chevron),
                )
            }
        }
        Spacer(Modifier.height(Hyper.Space.s))
        Text(
            text = doc.title,
            color = tones.textPrimary,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Hyper.Space.xs),
        )
        Spacer(Modifier.height(Hyper.Space.xs))
        Text(
            text = "${doc.nodeCount} 节点 · ${doc.updated}",
            color = tones.textTertiary,
            fontSize = Hyper.Type.micro,
            // T8 (1.3.72): was one clipped line on narrow cards; allow the
            // counts/date to wrap before falling back to an ellipsis.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Hyper.Space.xs),
        )
    }
}

