package com.huiguang.mindmap.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.data.StoredFolder
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.LocalCheLayout

private data class NavEntry(val key: String, val icon: ImageVector, val label: String)

private val primaryEntries = listOf(
    NavEntry(FILTER_ALL, Icons.Rounded.Folder, "全部文件"),
    NavEntry(FILTER_RECENT, Icons.Rounded.Schedule, "最近打开"),
    NavEntry(FILTER_FAVORITES, Icons.Rounded.Star, "收藏夹"),
    NavEntry(FILTER_TRASH, Icons.Rounded.Delete, "回收站"),
)

/**
 * HyperOS sidebar: real filters and real folders, all driven by [Library]. The
 * selected item is a [Hyper.Tones.accentSubtle] pill; folders are long-pressable
 * for rename/delete.
 *
 * 1.1.9: 「新建文件夹」moved back to a **full-width row pinned under the folder
 * list**, and the folder list is `weight(1f) + verticalScroll`. The 1.1.5 title-row
 * "+" was a 30dp box wedged between a weighted label and the scroll container — its
 * hit area never received the tap. A 44dp-high row with its own clickable always
 * gets it, and the pinned row cannot be scrolled away either (the old bottom row
 * could: after ~8 folders the list pushed it off screen).
 */
@Composable
fun LibrarySidebar(
    collapsed: Boolean,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    folders: List<StoredFolder>,
    onCreateFolder: () -> Unit,
    onFolderLongPress: (StoredFolder) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The card's own "≡ 绘光" row. The docked card sets this false because the
     * window-level top bar already owns that header (1.1.9: one 绘光, flush left);
     * the Compact drawer keeps it, since the top bar sits under the scrim there.
     */
    showHeader: Boolean = true,
    onToggle: () -> Unit = {},
    expandedWidth: Dp = LocalCheLayout.current.sidebarWidth,
    /**
     * 1.3.35: the shell owns this, so switching tabs (the page is disposed) does not
     * reset the folder list to the top.
     */
    scrollState: ScrollState = rememberScrollState(),
) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    val width by animateFloatAsState(
        targetValue = if (collapsed) GlassTokens.Size.sidebarCollapsed.value else expandedWidth.value,
        animationSpec = tween(260),
        label = "sidebarWidth",
    )
    val shape = RoundedCornerShape(Hyper.Radius.panel)
    val bd = LocalPageBackdrop.current
    val panelModifier = modifier
        .width(width.dp)
        // `width` alone leaves the rest of the parent row visible; fill so the
        // panel edge is the sidebar edge (the drawer wraps it in a Box).
        .fillMaxHeight()
    // P2: the sidebar is one big card. With a page backdrop it follows the material
    // tier; the Compact drawer (overlay, no provider) keeps the flat card.
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = panelModifier,
            corner = Hyper.Radius.panel,
            kind = SurfaceKind.ELEVATED,
        ) {
            LibrarySidebarBody(
                tones = tones,
                collapsed = collapsed,
                showHeader = showHeader,
                selectedKey = selectedKey,
                onSelectKey = onSelectKey,
                folders = folders,
                onCreateFolder = onCreateFolder,
                onFolderLongPress = onFolderLongPress,
                onToggle = onToggle,
                scrollState = scrollState,
            )
        }
    } else {
        Column(
            modifier = panelModifier
                .clip(shape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, shape),
        ) {
            LibrarySidebarBody(
                tones = tones,
                collapsed = collapsed,
                showHeader = showHeader,
                selectedKey = selectedKey,
                onSelectKey = onSelectKey,
                folders = folders,
                onCreateFolder = onCreateFolder,
                onFolderLongPress = onFolderLongPress,
                onToggle = onToggle,
                scrollState = scrollState,
            )
        }
    }
}

@Composable
private fun LibrarySidebarBody(
    tones: Hyper.Tones,
    collapsed: Boolean,
    showHeader: Boolean,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    folders: List<StoredFolder>,
    onCreateFolder: () -> Unit,
    onFolderLongPress: (StoredFolder) -> Unit,
    onToggle: () -> Unit,
    scrollState: ScrollState,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Hyper.Space.m),
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(Hyper.Size.barButton)
                        .clip(CircleShape)
                        .background(tones.background)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onToggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "收起侧栏",
                        tint = tones.textPrimary,
                        modifier = Modifier.size(Hyper.Size.rowIcon),
                    )
                }
                if (!collapsed) {
                    Spacer(Modifier.width(Hyper.Space.s))
                    Text(
                        text = "绘光",
                        color = tones.textPrimary,
                        fontSize = Hyper.Type.title,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState),
        ) {
            if (collapsed) {
                Spacer(Modifier.height(Hyper.Space.m))
            } else {
                SectionLabel("我的资料库", tones)
            }
            primaryEntries.forEach { entry ->
                NavRow(
                    tones = tones,
                    icon = entry.icon,
                    label = entry.label,
                    selected = entry.key == selectedKey,
                    collapsed = collapsed,
                    onClick = { onSelectKey(entry.key) },
                )
            }

            if (!collapsed) {
                SectionLabel("文件夹", tones)
                if (folders.isEmpty()) {
                    Text(
                        text = "还没有文件夹",
                        color = tones.textTertiary,
                        fontSize = Hyper.Type.micro,
                        modifier = Modifier.padding(
                            start = Hyper.Space.s + GlassTokens.Size.iconSm,
                            top = Hyper.Space.xs,
                            bottom = Hyper.Space.xs,
                        ),
                    )
                }
                folders.forEach { folder ->
                    FolderRow(
                        tones = tones,
                        folder = folder,
                        selected = selectedKey == folderKey(folder.id),
                        onClick = { onSelectKey(folderKey(folder.id)) },
                        onLongPress = { onFolderLongPress(folder) },
                    )
                }
                // Keep the last folder clear of the pinned row.
                Spacer(Modifier.height(Hyper.Space.s))
            }
        }

        // Pinned, full-width: the one tap target that must never move or be
        // clipped by the scroll container.
        if (!collapsed) {
            NewFolderRow(tones = tones, onClick = onCreateFolder)
        }
    }
}

/** 44dp row: icon + label, the same rhythm as a nav row, accent-tinted. */
@Composable
private fun NewFolderRow(tones: Hyper.Tones, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Hyper.Size.sidebarRow)
            .clip(RoundedCornerShape(Hyper.Radius.chip))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = tones.accent,
            modifier = Modifier.size(GlassTokens.Size.iconSm),
        )
        Spacer(Modifier.width(Hyper.Space.m))
        Text(
            text = "新建文件夹",
            color = tones.accent,
            fontSize = Hyper.Type.body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Section caption: 12sp, tertiary, the same rhythm as the settings groups. */
@Composable
private fun SectionLabel(text: String, tones: Hyper.Tones, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = tones.textTertiary,
        fontSize = Hyper.Type.micro,
        letterSpacing = 0.4.sp,
        modifier = modifier.padding(
            start = Hyper.Space.s,
            top = Hyper.Space.l,
            bottom = Hyper.Space.xs,
        ),
    )
}

@Composable
private fun NavRow(
    tones: Hyper.Tones,
    icon: ImageVector,
    label: String,
    selected: Boolean,
    collapsed: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Hyper.Size.sidebarRow)
            .clip(RoundedCornerShape(Hyper.Radius.chip))
            .background(if (selected) tones.accentSubtle else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = if (collapsed) 0.dp else Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) tones.accent else tones.textSecondary,
            modifier = Modifier.size(GlassTokens.Size.iconSm),
        )
        if (!collapsed) {
            Spacer(Modifier.width(Hyper.Space.m))
            Text(
                text = label,
                color = if (selected) tones.accent else tones.textPrimary,
                fontSize = Hyper.Type.body,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = tones.accent,
                    modifier = Modifier.size(Hyper.Size.chevron),
                )
            }
        }
    }
}

@Composable
private fun FolderRow(
    tones: Hyper.Tones,
    folder: StoredFolder,
    selected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 1.3.121: folder rows use the same geometry as the 全部文件 / 最近打开
            // rows above them — same height, icon weight, gap and type. They used to be
            // a size smaller (40dp / caption / tertiary), which read as a second,
            // lesser list (user screenshot, 2026-12-11 21:59).
            .height(Hyper.Size.sidebarRow)
            .clip(RoundedCornerShape(Hyper.Radius.chip))
            .background(if (selected) tones.accentSubtle else Color.Transparent)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(horizontal = Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = if (selected) tones.accent else tones.textSecondary,
            modifier = Modifier.size(GlassTokens.Size.iconSm),
        )
        Spacer(Modifier.width(Hyper.Space.m))
        Text(
            text = folder.name,
            color = if (selected) tones.accent else tones.textPrimary,
            fontSize = Hyper.Type.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = tones.accent,
                modifier = Modifier.size(Hyper.Size.chevron),
            )
        }
    }
}
