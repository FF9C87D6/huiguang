package com.huiguang.mindmap.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.components.MindThumbnail
import com.huiguang.mindmap.ui.components.dialogBodyMaxHeight
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.ProgressiveTopVeil
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.glass.glassPageSource
import com.huiguang.mindmap.ui.glass.rememberGlassBackdrop
import com.huiguang.mindmap.ui.home.FolderNameDialog
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.ColorTheme
import com.huiguang.mindmap.ui.theme.DefaultTemplate
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.HomeBackground
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.ui.theme.MaterialParams
import com.huiguang.mindmap.ui.theme.MaterialStyle
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.AvatarSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * U1 (N14 IA 修订版, 2026-12-09 01:31 拍板): responsive settings shell.
 *
 * - Expanded (tablet): a fixed [SettingsSidebar] (300 dp, 7 categories) on the left,
 *   the selected category's content on the right, defaulting to 本地数据.
 * - Compact / Medium: no sidebar —— one scrolling column stacks the 7 categories in
 *   order, headed by「设置」.
 *
 * The section contents live in [SettingsSections.kt]; this file owns the shell, the
 * sidebar, the page-level dialogs, and the shared HyperOS list primitives.
 */
@Composable
fun SettingsScreen(
    backdrop: GlassBackdrop,
    appVersion: String = "",
    /** P1.51 round 2: each row opens the model page filtered to its own role. */
    onOpenModels: (ModelRole) -> Unit = {},
    /**
     * 1.3.18: the page is disposed whenever another route is shown, so a scroll state
     * created here would be recreated at 0 on the way back (settings reset to the top
     * after opening a model page). The shell owns the state and passes it in.
     */
    scroll: ScrollState = rememberScrollState(),
    /** U1: which of the 7 categories is selected (tablet sidebar). Owned by the shell. */
    categoryIndex: Int = 0,
    onCategoryChange: (Int) -> Unit = {},
    /** 1.3.102: 关于 is inline now; the long-press debug entry still needs the shell. */
    onOpenDebug: () -> Unit = {},
    /**
     * Phone drill-in: which category's secondary page is open. 1.3.90: owned by the
     * shell so opening the model page and coming back returns to that secondary page
     * (it used to reset to the list because the page is disposed on a route change).
     */
    phoneCategory: SettingsCategory? = null,
    onPhoneCategoryChange: (SettingsCategory?) -> Unit = {},
) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    val layout = LocalCheLayout.current
    val category = SettingsCategory.of(categoryIndex)
    val longPressMs = AppearancePrefs.longPressMs
    val watermarkPercent = AppearancePrefs.watermarkPercent

    var showLongPress by remember { mutableStateOf(false) }
    var showWatermarkSize by remember { mutableStateOf(false) }
    // 1.3.84: the material tier's six sliders (材质参数) open as a page-level dialog.
    var showMaterialParams by remember { mutableStateOf(false) }
    // U3 (N3): 主题设置（主页背景）— same page-level treatment.
    var showHomeBackground by remember { mutableStateOf(false) }
    // 1.3.133: 自定义主题色（强调色 + 3 个光斑），same page-level treatment.
    var showCustomTheme by remember { mutableStateOf(false) }
    /**
     * 1.3.126: which model role the tablet's right pane is showing. `null` = the
     * category's normal content. Phones keep the full-screen `AppRoute.MODELS`.
     */
    var tabletModelsRole by remember { mutableStateOf<ModelRole?>(null) }
    // 1.3.40: the nickname dialog lives here, next to the other page-level dialogs —
    // inside the scrolling column its scrim only covered a strip of the page.
    var showProfileName by remember { mutableStateOf(false) }
    // 1.3.46 (D4): the picked image waits in the platform cache; these two only hold
    // what the crop screen draws (its size + the decoded preview).
    var cropSource by remember { mutableStateOf<AvatarSource?>(null) }
    var cropBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var avatarBusy by remember { mutableStateOf(false) }
    // 1.3.90: phoneCategory is owned by the shell (see the parameter doc above), so it
    // survives the model/About round-trip and the phone's "back" returns to the same
    // secondary page instead of the settings list.
    // 2026-12-09 回归修复：二级页用**自己的**滚动状态，不要重置列表的 `scroll`
    // （原来进二级页时 `scroll.scrollTo(0)` 把列表记忆的位置也清了，退出来回到最上面）。
    val drillScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        avatarBusy = true
        scope.launch {
            val pair = withContext(Dispatchers.IO) {
                val source = AppPlatform.current.prepareAvatar(uri.toString())
                val bytes = if (source != null) AppPlatform.current.avatarSourceBytes() else null
                source to bytes
            }
            avatarBusy = false
            val (source, bytes) = pair
            val bitmap = bytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
            if (source == null || bitmap == null) {
                withContext(Dispatchers.IO) { AppPlatform.current.cancelAvatar() }
                AppPlatform.current.toast("这张图片打不开，换一张试试")
            } else {
                cropSource = source
                cropBitmap = bitmap
            }
        }
    }

    // U3 (N3): the home-backdrop picker. Decoding / flattening / JPEG compression all
    // happen in the platform; the page only flips the setting once the file is written.
    val homeBgPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                AppPlatform.current.saveHomeBackground(uri.toString())
            }
            if (saved) {
                AppearancePrefs.applyHomeBackground(HomeBackground.IMAGE)
                AppearancePrefs.bumpHomeBackground()
                AppPlatform.current.toast("主页背景已更新")
            } else {
                AppPlatform.current.toast("这张图片打不开，换一张试试")
            }
        }
    }

    val section: @Composable (SettingsCategory) -> Unit = { cat ->
        SettingsCategoryContent(
            category = cat,
            dark = dark,
            tones = tones,
            appVersion = appVersion,
            backdrop = backdrop,
            onOpenDebug = onOpenDebug,
            onEditName = { showProfileName = true },
            onPickAvatar = { avatarPicker.launch("image/*") },
            avatarBusy = avatarBusy,
            onOpenLongPress = { showLongPress = true },
            onOpenWatermark = { showWatermarkSize = true },
            onOpenMaterialParams = { showMaterialParams = true },
            onOpenModels = { role ->
                // 1.3.126: on the tablet the model page is a pane, not a page — the
                // category sidebar must stay visible (user: 「二级页面是全屏的，不是在右半屏」).
                if (layout.isExpanded) tabletModelsRole = role else onOpenModels(role)
            },
            onOpenHomeBackground = { showHomeBackground = true },
            onOpenCustomTheme = { showCustomTheme = true },
        )
    }

    // Phone drill-in: system back pops the secondary category page before leaving settings.
    BackHandler(enabled = phoneCategory != null) { onPhoneCategoryChange(null) }
    // 1.3.126: on the tablet, back closes the embedded model page before leaving settings.
    BackHandler(enabled = layout.isExpanded && tabletModelsRole != null) {
        tabletModelsRole = null
    }

    // U11 (2026-12-09): the tablet two-pane settings page lets the background show
    // through (right pane + around the sidebar card), so it matches home/AI.
    // 1.3.132 (user: veil still invisible): the veil must sample the **page content**
    // (the rows that scroll under the top strip), exactly like the home grid. Sampling
    // the background source only painted a blurred backdrop over the rows, which looked
    // like nothing happened. A page-local source is a sibling of the veil, so Haze can
    // record it (the 1.3.95 crash only affects a surface that samples its *own* source).
    val pageBackdrop = rememberGlassBackdrop()
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().glassPageSource(pageBackdrop)) {
        if (layout.isExpanded) {
            val statusTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                        ),
                    ),
            ) {
                SettingsSidebar(
                    selected = category,
                    onSelect = { cat ->
                        // 1.3.102: 关于 is an inline section now, like the rest.
                        onCategoryChange(cat.ordinal)
                        // Leaving the embedded model page when the category changes.
                        tabletModelsRole = null
                        // A fresh category reads from the top.
                        scope.launch { scroll.scrollTo(0) }
                    },
                    tones = tones,
                    modifier = Modifier
                        .width(layout.sidebarWidth)
                        .padding(
                            start = layout.gutter,
                            // 1.3.130: the header band now sits *below* the veil, so the
                            // blur fades out before any text starts (no hard seam).
                            top = statusTop + Hyper.Size.topBar,
                            bottom = layout.bottomReserved,
                        ),
                )
                Spacer(Modifier.width(Hyper.Space.m))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(end = layout.gutter),
                ) {
                    Spacer(Modifier.height(statusTop + Hyper.Size.topBar))
                    val embeddedRole = tabletModelsRole
                    if (embeddedRole != null) {
                        // 1.3.126: the model page lives in the right pane on the tablet,
                        // so the category sidebar and the two-pane layout survive. Its
                        // own back button returns to the AI section.
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = layout.bottomReserved),
                        ) {
                            ModelManagerScreen(
                                backdrop = backdrop,
                                onBack = { tabletModelsRole = null },
                                role = embeddedRole,
                                embedded = true,
                            )
                        }
                    } else {
                        Text(
                            text = category.title,
                            color = tones.textPrimary,
                            fontSize = Hyper.Type.bigTitle,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = Hyper.Space.xl),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(scroll),
                        ) {
                            // U1: category switches crossfade (120ms), the sidebar pill
                            // and the scroll reset already happened in the tap handler.
                            Crossfade(
                                targetState = category,
                                animationSpec = tween(120),
                                label = "settingsCategory",
                            ) { cat ->
                                section(cat)
                            }
                            Spacer(Modifier.height(SpacerBottom))
                        }
                    }
                }
            }
        } else {
            // Phone / Medium: 本地数据 pinned at top (名片 + 使用数据), then the other
            // six categories as a nav card (same rows as the tablet sidebar). Tapping
            // one drills into it; 关于 opens the About page directly.
            val drilled = phoneCategory
            if (drilled == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // 1.3.131: the veil band must be *inside* the scroll area, so the
                        // rows pass under it and fade — 1.3.130 pushed the whole list down,
                        // which made the scroll container clip content at the band's edge
                        // (the "被切割" the user saw).
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
                        )
                        .verticalScroll(scroll)
                        .padding(horizontal = Hyper.Space.screen),
                ) {
                    Spacer(
                        Modifier.height(
                            WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() +
                                Hyper.Size.topBar,
                        ),
                    )
                    Text(
                        text = "设置",
                        color = tones.textPrimary,
                        fontSize = Hyper.Type.bigTitle,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = Hyper.Space.m, bottom = Hyper.Space.xl),
                    )
                    section(SettingsCategory.LOCAL_DATA)
                    Spacer(Modifier.height(Hyper.Space.xl))
                    PhoneSettingsNav(
                        tones = tones,
                        onSelect = { cat ->
                            onPhoneCategoryChange(cat)
                            scope.launch { drillScroll.scrollTo(0) }
                        },
                    )
                    Spacer(Modifier.height(SpacerBottom))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
                        )
                        .verticalScroll(drillScroll)
                        .padding(horizontal = Hyper.Space.screen),
                ) {
                    Spacer(
                        Modifier.height(
                            WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() +
                                Hyper.Size.topBar,
                        ),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Hyper.Size.topBar),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PhoneBackButton(tones = tones, onClick = { onPhoneCategoryChange(null) })
                        Spacer(Modifier.width(Hyper.Space.s))
                        Text(
                            text = drilled.title,
                            color = tones.textPrimary,
                            fontSize = Hyper.Type.bigTitle,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    section(drilled)
                    Spacer(Modifier.height(SpacerBottom))
                }
            }
        }

        if (showProfileName) {
            FolderNameDialog(
                title = "昵称",
                initial = AppearancePrefs.profileName,
                placeholder = "比如：绘光",
                backdrop = backdrop,
                onConfirm = { value ->
                    AppearancePrefs.applyProfileName(value)
                    showProfileName = false
                },
                onDismiss = { showProfileName = false },
            )
        }
        if (showLongPress) {
            LongPressThresholdDialog(
                initial = longPressMs,
                backdrop = backdrop,
                onDismiss = { showLongPress = false },
            )
        }
        if (showWatermarkSize) {
            WatermarkSizeDialog(
                initial = watermarkPercent,
                backdrop = backdrop,
                onDismiss = { showWatermarkSize = false },
            )
        }
        if (showMaterialParams) {
            MaterialParamsDialog(
                backdrop = backdrop,
                onDismiss = { showMaterialParams = false },
            )
        }
        // U3 (N3): 主题设置 — 默认 / 纯色 / 图片 + 暗化 (home page only).
        if (showHomeBackground) {
            HomeBackgroundDialog(
                backdrop = backdrop,
                tones = tones,
                onPickImage = { homeBgPicker.launch("image/*") },
                onRemoveImage = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            AppPlatform.current.deleteHomeBackground()
                        }
                        AppearancePrefs.bumpHomeBackground()
                        AppearancePrefs.applyHomeBackground(HomeBackground.DEFAULT)
                        AppPlatform.current.toast("已移除背景图片")
                    }
                },
                onDismiss = { showHomeBackground = false },
            )
        }
        // 1.3.133: 自定义主题色 — accent + three blobs, each slot optional.
        if (showCustomTheme) {
            CustomThemeDialog(
                backdrop = backdrop,
                onDismiss = { showCustomTheme = false },
            )
        }
        // 1.3.46 (D4): crop the freshly picked image before it becomes the avatar.
        val pendingSource = cropSource
        val pendingBitmap = cropBitmap
        if (pendingSource != null && pendingBitmap != null) {
            AvatarCropDialog(
                source = pendingSource,
                bitmap = pendingBitmap,
                backdrop = backdrop,
                onCancel = {
                    cropSource = null
                    cropBitmap = null
                    scope.launch {
                        withContext(Dispatchers.IO) { AppPlatform.current.cancelAvatar() }
                    }
                },
                onConfirm = { left, top, size ->
                    cropSource = null
                    cropBitmap = null
                    avatarBusy = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            AppPlatform.current.commitAvatar(left, top, size)
                        }
                        avatarBusy = false
                        if (ok) {
                            AppearancePrefs.bumpAvatar()
                            AppPlatform.current.toast("头像已更新")
                        } else {
                            AppPlatform.current.toast("裁切失败，换一张试试")
                        }
                    }
                },
            )
        }
        }
        // 1.3.132: blur the page content that passes under the top strip, same as home.
        // 1.3.134 (user: 进入这个页面上面有个阴影区域): the dialogs below live **inside**
        // this page's glass source, so the veil's blurred copy contained the dialog —
        // it painted a grey, blurred "second card" (and a hard-ended band) across the
        // top while a dialog was open. The page is under the dialog's 40% scrim at that
        // moment, so the veil has nothing left to show: skip it while one is up.
        val dialogOpen = showProfileName || showLongPress || showWatermarkSize ||
            showMaterialParams || showHomeBackground || showCustomTheme ||
            (cropSource != null && cropBitmap != null)
        val veilTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        if (veilTop > 0.dp && !dialogOpen) {
            ProgressiveTopVeil(
                backdrop = pageBackdrop,
                height = veilTop + Hyper.Size.topBar,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

/**
 * U1 tablet left nav: a fixed 300 dp card with the 7 categories. The selected item
 * is an accent 12% pill with a 3 dp accent bar on its leading edge.
 */
@Composable
private fun SettingsSidebar(
    selected: SettingsCategory,
    onSelect: (SettingsCategory) -> Unit,
    tones: Hyper.Tones,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = "设置",
            color = tones.textPrimary,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(
                start = Hyper.Space.m,
                end = Hyper.Space.m,
                bottom = Hyper.Space.m,
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(Hyper.Space.s)) {
            SettingsCategory.entries.forEach { cat ->
                SettingsNavRow(
                    tones = tones,
                    label = cat.title,
                    selected = cat == selected,
                    onClick = { onSelect(cat) },
                )
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    tones: Hyper.Tones,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bd = LocalPageBackdrop.current
    val shape = RoundedCornerShape(Hyper.Radius.chip)
    val content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Hyper.Size.sidebarRow)
                .padding(horizontal = Hyper.Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Reserve the bar space in every row so labels stay aligned.
            Box(
                modifier = Modifier
                    .width(GlassTokens.Size.outlineBar)
                    .height(GlassTokens.Size.outlineIcon)
                    .clip(RoundedCornerShape(GlassTokens.Size.outlineBar))
                    .background(if (selected) tones.accent else Color.Transparent),
            )
            Spacer(Modifier.width(Hyper.Space.s))
            Text(
                text = label,
                color = if (selected) tones.accent else tones.textPrimary,
                fontSize = Hyper.Type.body,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
    val clickModifier = Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
    // P3: the settings sidebar rows follow the material too (controls, and per the
    // 2026-12-09 decision each one is its own card).
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier
                .fillMaxWidth()
                .height(Hyper.Size.sidebarRow)
                .then(clickModifier),
            corner = Hyper.Radius.chip,
            kind = SurfaceKind.ELEVATED,
            tint = if (selected) tones.accentSubtle else null,
            edgeColor = if (selected) tones.accent else null,
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(Hyper.Size.sidebarRow)
                .clip(shape)
                // 2026-12-09: each category is its own card (首页每项独立一张卡).
                .background(if (selected) tones.accentSubtle else tones.cardSurface)
                .border(Hyper.Stroke.hairline, if (selected) tones.accent else tones.border, shape)
                .then(clickModifier),
        ) { content() }
    }
}

/**
 * 2026-12-09 IA 修订: the phone/Medium category nav — the tablet sidebar minus
 * 本地数据 (which is pinned above). Same card + nav-row look as [SettingsSidebar].
 */
@Composable
private fun PhoneSettingsNav(
    tones: Hyper.Tones,
    onSelect: (SettingsCategory) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Hyper.Space.s),
    ) {
        SettingsCategory.entries
            .filter { it != SettingsCategory.LOCAL_DATA }
            .forEach { cat ->
                SettingsNavRow(
                    tones = tones,
                    label = cat.title,
                    selected = false,
                    onClick = { onSelect(cat) },
                )
            }
    }
}

/** 36dp round back button for the phone drill-in, same as the About / model page. */
@Composable
private fun PhoneBackButton(tones: Hyper.Tones, onClick: () -> Unit) {
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            tint = tones.textPrimary,
            modifier = Modifier.size(Hyper.Size.rowIcon),
        )
    }
    val clickModifier = Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier
                .size(Hyper.Size.barButton)
                .then(clickModifier),
            corner = Hyper.Size.barButton / 2,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .size(Hyper.Size.barButton)
                .clip(CircleShape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, CircleShape)
                .then(clickModifier),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** N15: slider for the long-press threshold (150–800 ms, 50 ms steps). */
@Composable
private fun LongPressThresholdDialog(
    initial: Int,
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val min = AppearancePrefs.MIN_LONG_PRESS_MS
    val max = AppearancePrefs.MAX_LONG_PRESS_MS
    var value by remember { mutableStateOf(initial.toFloat()) }
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop, maxWidth = 420.dp) {
        Text(
            text = "长按阈值",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "按住节点多久弹出菜单。调小更灵敏，调大更不容易误触。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        Text(
            text = "${value.toInt()} ms",
            color = p.accent,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = value,
            onValueChange = {
                value = it
                AppearancePrefs.applyLongPressMs(it.toInt())
            },
            valueRange = min.toFloat()..max.toFloat(),
            // 50 ms per stop: (800 - 150) / 50 - 1 = 12 intermediate steps.
            steps = (max - min) / 50 - 1,
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.selectedPill,
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("$min ms", color = p.textTertiary, fontSize = GlassTokens.Font.caption)
            Text("$max ms", color = p.textTertiary, fontSize = GlassTokens.Font.caption)
        }
        Spacer(Modifier.height(GlassTokens.Space.l))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.chip))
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
                fontSize = GlassTokens.Font.body,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 1.3.45: watermark size slider. The value is a percentage of the export's short
 * side, so the same number reads the same on a phone-sized map and on a 3200 px
 * one — and the PDF, which scales the bitmap to A4, keeps the ratio.
 */
@Composable
private fun WatermarkSizeDialog(
    initial: Int,
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val min = AppearancePrefs.MIN_WATERMARK_PERCENT
    val max = AppearancePrefs.MAX_WATERMARK_PERCENT
    var value by remember { mutableStateOf(initial.toFloat()) }
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop, maxWidth = 420.dp) {
        Text(
            text = "水印字号",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "导出 PNG / PDF 时，全屏斜向水印的字号（占画面短边的百分比）。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        Text(
            text = "短边 ${value.toInt()}%",
            color = p.accent,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = value,
            onValueChange = {
                value = it
                AppearancePrefs.applyWatermarkPercent(it.toInt())
            },
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min) - 1,
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.selectedPill,
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("$min%", color = p.textTertiary, fontSize = GlassTokens.Font.caption)
            Text("$max%", color = p.textTertiary, fontSize = GlassTokens.Font.caption)
        }
        Spacer(Modifier.height(GlassTokens.Space.l))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.chip))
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
                fontSize = GlassTokens.Font.body,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 1.3.84 (材质系统 v2): the six tunable parameters of the currently selected tier.
 * Sliders write through to `AppearancePrefs` immediately (every floating surface
 * redraws live), values are clamped hard inside `MaterialParams`. 「恢复默认」 resets
 * **all three** tiers to their shipped defaults; the dialog title shows which tier
 * is being edited.
 */
@Composable
private fun MaterialParamsDialog(
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val style = AppearancePrefs.selectedMaterialStyle()
    val params = AppearancePrefs.materialParams(style)
    fun update(transform: MaterialParams.() -> MaterialParams) {
        AppearancePrefs.applyMaterialParams(style, transform(params))
    }
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop, maxWidth = 460.dp) {
        Text(
            text = "材质参数 · ${style.label}",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "改的是当前选中的那一档；极端值会自动夹到硬上限，不会拖垮设备。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        // Only the sliders scroll; the title and the buttons stay pinned so 「完成」
        // is always reachable on a short phone window.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 1.3.112: was a hard 420dp — a third of a tablet but most of a
                // floating window. Follows the window now, title/buttons stay pinned.
                .heightIn(max = dialogBodyMaxHeight(reserve = 180.dp))
                .verticalScroll(rememberScrollState()),
        ) {
            MaterialParamRow("模糊半径", params.blurDp.value, 0f..MaterialParams.MAX_BLUR_DP.value, "dp") {
                update { copy(blurDp = it.dp) }
            }
            MaterialParamRow("膜厚（×）", params.tintAlpha, 0f..MaterialParams.MAX_TINT_ALPHA, "") {
                update { copy(tintAlpha = it) }
            }
            MaterialParamRow("噪声", params.noise, 0f..MaterialParams.MAX_NOISE, "") {
                update { copy(noise = it) }
            }
            MaterialParamRow("提亮·饱和", params.vibrancy, 0.5f..MaterialParams.MAX_VIBRANCY, "") {
                update { copy(vibrancy = it) }
            }
            MaterialParamRow("折射宽度", params.refractionDp.value, 0f..MaterialParams.MAX_REFRACTION_DP.value, "dp") {
                update { copy(refractionDp = it.dp) }
            }
            MaterialParamRow("高光强度", params.highlight, 0f..1f, "") {
                update { copy(highlight = it) }
            }
        }
        Spacer(Modifier.height(GlassTokens.Space.s))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                    .background(p.selectedPill)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { AppearancePrefs.resetMaterialParams() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "恢复默认",
                    color = p.textSecondary,
                    fontSize = GlassTokens.Font.body,
                    fontWeight = FontWeight.Medium,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(GlassTokens.Radius.chip))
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
                    fontSize = GlassTokens.Font.body,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MaterialParamRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    onChange: (Float) -> Unit,
) {
    val p = LocalChePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = GlassTokens.Space.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, color = p.textSecondary, fontSize = GlassTokens.Font.caption)
            Text(
                text = "${compactFloat(value)}$suffix",
                color = p.accent,
                fontSize = GlassTokens.Font.caption,
                fontWeight = FontWeight.Medium,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.selectedPill,
            ),
        )
    }
}

private fun compactFloat(v: Float): String {
    val whole = v.toLong().toFloat()
    return if (v == whole) whole.toLong().toString() else v.toString()
}

/** Bottom breathing room above the floating nav bar. */
private val SpacerBottom = 120.dp

/** One grouped card: caption above, rows inside, hairline border, no shadow. */
@Composable
internal fun Group(
    title: String,
    tones: Hyper.Tones,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 2026-12-09: each setting is its own card now; the group is just a caption +
    // a spaced column of cards (no shared outer card, no hairline dividers).
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = tones.textSecondary,
            fontSize = Hyper.Type.caption,
            modifier = Modifier.padding(start = Hyper.Space.l, bottom = Hyper.Space.m),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Hyper.Space.m),
            content = content,
        )
    }
}

/**
 * HyperOS list row: icon, title (+ optional subtitle), optional trailing value,
 * chevron when tapping does something.
 */
@Composable
internal fun SettingRow(
    tones: Hyper.Tones,
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /**
     * N19: on Compact windows the four-way "默认结构" control cannot fit beside the
     * text, and the weight(1f) column was squeezed to one character per line. With
     * this flag the trailing control drops to its own line, indented under the title.
     */
    stackTrailing: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val bd = LocalPageBackdrop.current
    val rowShape = RoundedCornerShape(Hyper.Radius.chip)
    // 1.3.30: a subtitle that wraps to two lines was being clipped by the fixed row
    // height (360dp phones). Keep it as a minimum, let long rows grow.
    val sizeModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = Hyper.Size.row)
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    val rowContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        if (stackTrailing) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Hyper.Space.l, end = Hyper.Space.l, top = Hyper.Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingRowLabel(tones, icon, title, subtitle, value)
                    SettingRowChevron(tones, onClick)
                }
                if (trailing != null) {
                    Box(
                        modifier = Modifier.padding(
                            start = Hyper.Space.l + Hyper.Size.rowIcon + Hyper.Space.m,
                            top = Hyper.Space.xs,
                            bottom = Hyper.Space.s,
                        ),
                    ) {
                        trailing()
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Hyper.Space.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingRowLabel(tones, icon, title, subtitle, value)
                if (trailing != null) trailing()
                SettingRowChevron(tones, onClick)
            }
        }
    }

    // P2: with a page backdrop every row is a real material card; without one (drawer
    // overlays / previews) it stays the flat card, so nothing depends on a source.
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = sizeModifier.then(clickModifier),
            corner = Hyper.Radius.chip,
            kind = SurfaceKind.ELEVATED,
            content = rowContent,
        )
    } else {
        Box(
            modifier = sizeModifier
                .clip(rowShape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, rowShape)
                .then(clickModifier),
            content = rowContent,
        )
    }
}

/** Icon + title/subtitle (+ value); weight(1f) keeps it the flexible column. */
@Composable
private fun RowScope.SettingRowLabel(
    tones: Hyper.Tones,
    icon: ImageVector,
    title: String,
    subtitle: String?,
    value: String?,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tones.textSecondary,
        modifier = Modifier.size(Hyper.Size.rowIcon),
    )
    Spacer(Modifier.width(Hyper.Space.m))
    Column(modifier = Modifier.weight(1f)) {
        Text(text = title, color = tones.textPrimary, fontSize = Hyper.Type.body)
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = tones.textTertiary,
                fontSize = Hyper.Type.caption,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
    if (value != null) {
        Text(text = value, color = tones.textTertiary, fontSize = Hyper.Type.caption)
    }
}

@Composable
private fun SettingRowChevron(tones: Hyper.Tones, onClick: (() -> Unit)?) {
    if (onClick != null) {
        Spacer(Modifier.width(Hyper.Space.xs))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = tones.textTertiary,
            modifier = Modifier.size(Hyper.Size.chevron),
        )
    }
}

@Composable
internal fun RowDivider(tones: Hyper.Tones) {
    // 2026-12-09: rows are separate cards now; the Group's spaced column replaces the
    // hairline, so this stays as a no-op to keep existing call sites unchanged.
}

/**
 * 2026-12-09: a bare card for non-row content inside a [Group] (profile header, usage
 * stats, heatmap). Matches [SettingRow]'s card so a group reads as one rhythm.
 */
@Composable
internal fun SettingsCard(
    tones: Hyper.Tones,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bd = LocalPageBackdrop.current
    val shape = RoundedCornerShape(Hyper.Radius.chip)
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier.fillMaxWidth(),
            corner = Hyper.Radius.chip,
            kind = SurfaceKind.ELEVATED,
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, shape),
            content = content,
        )
    }
}

/** Shape unchanged on request; only the colours now come from the Hyper tones. */
@Composable
internal fun SwitchCapsule(
    checked: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    track: androidx.compose.ui.graphics.Color,
    thumbOff: androidx.compose.ui.graphics.Color,
    thumbOn: androidx.compose.ui.graphics.Color,
    onToggle: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (checked) accent else track)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            ),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 3.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) thumbOn else thumbOff),
        )
    }
}

@Composable
internal fun SegmentedControl(
    labels: List<String>,
    selected: Int,
    tones: Hyper.Tones,
    onSelect: (Int) -> Unit,
) {
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(Hyper.Radius.chip - 3.dp))
                        .background(if (active) tones.cardSurface else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(index) }
                        .padding(horizontal = Hyper.Space.m),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (active) tones.accent else tones.textSecondary,
                        fontSize = Hyper.Type.micro,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    )
                }
            }
        }
    }
    // P3: the segmented track follows the material tier (it is a control, not content).
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier.height(34.dp),
            corner = Hyper.Radius.chip,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(Hyper.Radius.chip))
                .background(tones.background),
        ) { content() }
    }
}

/**
 * P5-3 外观 · 主题色：one dot per [ColorTheme]. The ring is the selection
 * affordance; the dot itself shows the accent the app will actually use in the
 * current light/dark mode.
 *
 * 1.3.133: the last dot is 自定义 — it shows the resolved custom accent once any slot
 * is set, and a hollow "+" while the slots are blank (the resolved fallback would
 * otherwise look exactly like 绘光蓝). Tapping it opens the editor; picking a colour
 * there selects `CUSTOM`, so the screen behind the dialog repaints immediately.
 */
@Composable
internal fun ColorThemePicker(
    selected: Int,
    dark: Boolean,
    tones: Hyper.Tones,
    onSelect: (Int) -> Unit,
    onOpenCustom: () -> Unit = {},
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorTheme.entries.forEach { theme ->
            val active = theme.index == selected
            val custom = theme == ColorTheme.CUSTOM
            val blank = custom && !AppearancePrefs.customThemeHasAny()
            val dot = theme.accent(dark)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(Hyper.Radius.chip))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        onSelect(theme.index)
                        if (custom) onOpenCustom()
                    }
                    .padding(horizontal = Hyper.Space.xs, vertical = Hyper.Space.xs),
            ) {
                Box(
                    modifier = Modifier
                        .size(Hyper.Size.themeDotRing)
                        .then(
                            if (active) {
                                Modifier.border(Hyper.Size.themeDotStroke, dot, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(Hyper.Size.themeDot)
                            .clip(CircleShape)
                            .then(
                                if (blank) {
                                    Modifier.border(Hyper.Size.themeDotStroke, tones.textTertiary, CircleShape)
                                } else {
                                    Modifier.background(dot)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (blank) {
                            Text(
                                text = "+",
                                color = tones.textTertiary,
                                fontSize = Hyper.Type.micro,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                Text(
                    text = theme.label,
                    color = if (active) tones.textPrimary else tones.textTertiary,
                    fontSize = Hyper.Type.micro,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

/**
 * P5-3 新建 · 默认模板: three cards with a real, `MindLayout`-drawn miniature of
 * the tree each template creates. No bitmaps, and the preview cannot lie about
 * the structure because it renders `DefaultTemplate.build`.
 */
@Composable
internal fun TemplatePicker(
    selected: Int,
    structure: com.huiguang.mindmap.domain.Structure,
    tones: Hyper.Tones,
    onSelect: (Int) -> Unit,
) {
    // 2026-12-09: full-width card — the template cards used to be inset 16 dp and
    // looked narrower than the SettingRow cards above/below.
    SettingsCard(tones = tones) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Hyper.Space.l),
            horizontalArrangement = Arrangement.spacedBy(Hyper.Space.m),
        ) {
            DefaultTemplate.entries.forEach { template ->
                val active = template.index == selected
                val shape = RoundedCornerShape(Hyper.Radius.chip)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (active) tones.accentSubtle else tones.background)
                        .border(
                            width = Hyper.Stroke.hairline,
                            color = if (active) tones.accent else tones.border,
                            shape = shape,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(template.index) }
                        .padding(Hyper.Space.s),
                ) {
                    if (template == DefaultTemplate.BLANK) {
                        BlankTemplatePreview(
                            color = if (active) tones.accent else tones.textTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(Hyper.Size.templatePreview),
                        )
                    } else {
                        MindThumbnail(
                            root = remember(template, structure) { template.build("新导图") },
                            color = if (active) tones.accent else tones.textTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(Hyper.Size.templatePreview),
                            // Preview in the 结构 a new document will actually use.
                            structure = structure,
                        )
                    }
                    Spacer(Modifier.height(Hyper.Space.xs))
                    Text(
                        text = template.label,
                        color = if (active) tones.accent else tones.textSecondary,
                        fontSize = Hyper.Type.micro,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/**
 * The 空白 template really is one node, and a real one-node `MindLayout` blown up
 * to fill the card reads as a colour swatch. So the blank preview is an empty
 * canvas instead: a dashed frame and a plus, which is what the user is choosing.
 */
@Composable
private fun BlankTemplatePreview(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.padding(Hyper.Space.l)) {
        val stroke = 1.5.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
        drawRoundRect(
            color = color.copy(alpha = 0.38f),
            cornerRadius = CornerRadius(8.dp.toPx()),
            style = Stroke(width = stroke, pathEffect = dash),
        )
        val arm = 7.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawLine(
            color = color.copy(alpha = 0.85f),
            start = Offset(cx - arm, cy),
            end = Offset(cx + arm, cy),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = 0.85f),
            start = Offset(cx, cy - arm),
            end = Offset(cx, cy + arm),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
