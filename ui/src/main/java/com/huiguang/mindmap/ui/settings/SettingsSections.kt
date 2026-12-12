package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.huiguang.mindmap.ai.ModelCatalog
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.data.Library
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.editor.MindMapExport
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.BackgroundStrength
import com.huiguang.mindmap.ui.theme.CanvasPattern
import com.huiguang.mindmap.ui.theme.ColorTheme
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import com.huiguang.mindmap.ui.theme.DefaultTemplate
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.ui.theme.MaterialStyle
import com.huiguang.mindmap.ui.theme.NodeFontSize
import com.huiguang.mindmap.ui.theme.ThemeMode
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.DocSource
import com.huiguang.mindmap.util.DocSourceCodec
import com.huiguang.mindmap.util.ExportNames
import com.huiguang.mindmap.util.ExportResult
import com.huiguang.mindmap.util.OutlineWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * U1 (N14 IA 修订版): the settings page's left-hand categories. The tablet
 * (Expanded) shows these in a fixed 300 dp sidebar; phones and Medium keep a single
 * scrolling column that stacks them in this order.
 *
 * Index 0 must stay 本地数据 —— the 2026-12-09 01:31 decision makes it the tablet's
 * default category.
 */
enum class SettingsCategory(val title: String) {
    LOCAL_DATA("本地数据"),
    APPEARANCE("主题外观"),
    CANVAS("画布"),
    NEW_DOC("快速新建默认格式"),
    AI("AI 辅助（实验性）"),
    DATA("数据"),
    ABOUT("关于");

    companion object {
        fun of(index: Int): SettingsCategory = entries.getOrElse(index) { LOCAL_DATA }
    }
}

/**
 * The contents of one settings category. Lives in its own file so `SettingsScreen.kt`
 * stays a responsive shell (T6); the shell owns the dialogs and passes in the
 * callbacks each section needs.
 */
@Composable
internal fun SettingsCategoryContent(
    category: SettingsCategory,
    dark: Boolean,
    tones: Hyper.Tones,
    appVersion: String,
    backdrop: GlassBackdrop,
    onOpenDebug: () -> Unit,
    onEditName: () -> Unit,
    onPickAvatar: () -> Unit,
    avatarBusy: Boolean,
    onOpenLongPress: () -> Unit,
    onOpenWatermark: () -> Unit,
    onOpenMaterialParams: () -> Unit,
    onOpenModels: (ModelRole) -> Unit,
    /** U3: opens 主题设置（默认 / 纯色 / 图片 + 暗化）. */
    onOpenHomeBackground: () -> Unit = {},
    /** 1.3.133: opens 自定义主题色 (accent + three blobs, every slot optional). */
    onOpenCustomTheme: () -> Unit = {},
) {
    // A section can emit several Groups. In the tablet two-pane layout the section is
    // placed in Crossfade's Box, where multiple top-level children would stack on top of
    // each other (the 本地使用数据 card covered the profile card). One Column makes the
    // section lay out vertically in every parent (this was the 2026-12-09 12:50 overlap).
    Column(modifier = Modifier.fillMaxWidth()) {
        when (category) {
            SettingsCategory.LOCAL_DATA -> LocalDataSection(
                tones = tones,
                onEditName = onEditName,
                onPickAvatar = onPickAvatar,
                avatarBusy = avatarBusy,
            )

            SettingsCategory.APPEARANCE -> AppearanceSection(
                tones = tones,
                dark = dark,
                onOpenMaterialParams = onOpenMaterialParams,
                onOpenHomeBackground = onOpenHomeBackground,
                onOpenCustomTheme = onOpenCustomTheme,
            )
            SettingsCategory.CANVAS -> CanvasSection(
                tones = tones,
                onOpenLongPress = onOpenLongPress,
                onOpenWatermark = onOpenWatermark,
            )

            SettingsCategory.NEW_DOC -> NewDocSection(tones = tones)
            SettingsCategory.AI -> AiSection(tones = tones, onOpenModels = onOpenModels)
            SettingsCategory.DATA -> DataSection(tones = tones)
            // 1.3.102: 关于 renders inline (right pane on tablet / drill-in on phone)
            // instead of pushing a standalone page over the whole settings screen.
            SettingsCategory.ABOUT -> AboutBody(
                tones = tones,
                appVersion = appVersion,
                backdrop = backdrop,
                onOpenDebug = onOpenDebug,
            )
        }
    }
}

@Composable
private fun LocalDataSection(
    tones: Hyper.Tones,
    onEditName: () -> Unit,
    onPickAvatar: () -> Unit,
    avatarBusy: Boolean,
) {
    // 2026-12-09 12:50 user request: 使用数据 is now an inline card under 个人名片, not a
    // separate page.
    ProfileSection(
        tones = tones,
        onEditName = onEditName,
        onPickAvatar = onPickAvatar,
        busy = avatarBusy,
    )
    Spacer(Modifier.height(Hyper.Space.xl))
    UsageStatsCard(tones = tones)
}

@Composable
private fun AppearanceSection(
    tones: Hyper.Tones,
    dark: Boolean,
    onOpenMaterialParams: () -> Unit,
    onOpenHomeBackground: () -> Unit,
    onOpenCustomTheme: () -> Unit,
) {
    val advancedMaterial = AppearancePrefs.advancedMaterial
    val materialStyle = AppearancePrefs.materialStyle
    val dialogMaterial = AppearancePrefs.dialogMaterial
    val themeIndex = AppearancePrefs.themeMode
    val colorIndex = AppearancePrefs.colorTheme
    val backgroundIndex = AppearancePrefs.backgroundStrength
    val highRefresh = AppearancePrefs.highRefreshRate
    val themeLabels = listOf("深色", "浅色", "跟随系统")
    val layout = LocalCheLayout.current

    Group(title = "主题外观", tones = tones) {
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.BlurOn,
            title = "高级材质",
            subtitle = "关闭后全应用停止实时模糊，布局不变",
            trailing = {
                SwitchCapsule(
                    checked = advancedMaterial,
                    accent = tones.accent,
                    track = tones.accentSubtle,
                    thumbOff = tones.textTertiary,
                    thumbOn = tones.cardSurface,
                    onToggle = { AppearancePrefs.applyAdvancedMaterial(!advancedMaterial) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.AutoAwesome,
            title = "材质风格",
            subtitle = "普通 = 柔光 · 磨砂 = 更厚膜 + 噪声 · 玻璃 = 液态",
            // 3 个短标签在平板上放得下；Compact（手机）落到副标题下一行，沿用 N19 的口径。
            stackTrailing = layout.isCompact,
            trailing = {
                SegmentedControl(
                    labels = MaterialStyle.entries.map { it.label },
                    selected = materialStyle,
                    tones = tones,
                    onSelect = { AppearancePrefs.applyMaterialStyle(MaterialStyle.of(it)) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Tune,
            title = "材质参数",
            subtitle = "模糊 / 膜厚 / 噪声 / 亮饱和 / 折射 / 高光；只影响重绘，不改布局",
            value = "调整",
            onClick = onOpenMaterialParams,
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Layers,
            title = "弹窗与浮窗也使用材质",
            subtitle = "关闭后弹窗 / 面板用实色；下拉菜单等 Popup 采不到背景，固定普通",
            trailing = {
                SwitchCapsule(
                    checked = dialogMaterial,
                    accent = tones.accent,
                    track = tones.accentSubtle,
                    thumbOff = tones.textTertiary,
                    thumbOn = tones.cardSurface,
                    onToggle = { AppearancePrefs.applyDialogMaterial(!dialogMaterial) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Speed,
            title = "高刷新率",
            subtitle = "动画尽量跑满屏幕刷新率（更耗电）；系统刷新率设置仍然优先",
            trailing = {
                SwitchCapsule(
                    checked = highRefresh,
                    accent = tones.accent,
                    track = tones.accentSubtle,
                    thumbOff = tones.textTertiary,
                    thumbOn = tones.cardSurface,
                    onToggle = { AppearancePrefs.applyHighRefreshRate(!highRefresh) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.DarkMode,
            title = "主题",
            trailing = {
                SegmentedControl(
                    labels = themeLabels,
                    selected = themeIndex,
                    tones = tones,
                    onSelect = { AppearancePrefs.setThemeMode(ThemeMode.of(it)) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Image,
            title = "主题设置",
            subtitle = "默认 / 纯色 / 图片背景 + 暗化，所有页面都生效",
            value = AppearancePrefs.homeBackgroundKind().label,
            onClick = onOpenHomeBackground,
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Gradient,
            title = "背景强度",
            subtitle = "只调背景光斑，不改布局",
            trailing = {
                SegmentedControl(
                    labels = listOf("低", "中", "高"),
                    selected = backgroundIndex,
                    tones = tones,
                    onSelect = { AppearancePrefs.setBackgroundStrength(BackgroundStrength.of(it)) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Palette,
            title = "主题色",
            subtitle = "强调色 + 背景光斑；「自定义」可只填一个",
            // 1.3.133: four labelled dots need their own line on a 360 dp phone.
            stackTrailing = layout.isCompact,
            trailing = {
                ColorThemePicker(
                    selected = colorIndex,
                    dark = dark,
                    tones = tones,
                    onSelect = { AppearancePrefs.setColorTheme(ColorTheme.of(it)) },
                    onOpenCustom = onOpenCustomTheme,
                )
            },
        )
    }
}

@Composable
private fun CanvasSection(
    tones: Hyper.Tones,
    onOpenLongPress: () -> Unit,
    onOpenWatermark: () -> Unit,
) {
    val fontIndex = AppearancePrefs.nodeFontSize
    val dualPane = AppearancePrefs.dualPaneEnabled
    val longPressMs = AppearancePrefs.longPressMs
    val watermarkPercent = AppearancePrefs.watermarkPercent

    Group(title = "画布", tones = tones) {
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Splitscreen,
            title = "大屏双栏",
            subtitle = "宽屏时画布与大纲并排；关闭则用胶囊切换",
            trailing = {
                SwitchCapsule(
                    checked = dualPane,
                    accent = tones.accent,
                    track = tones.accentSubtle,
                    thumbOff = tones.textTertiary,
                    thumbOn = tones.cardSurface,
                    onToggle = { AppearancePrefs.applyDualPane(!dualPane) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.FormatSize,
            title = "节点默认字号",
            trailing = {
                SegmentedControl(
                    labels = listOf("小", "中", "大"),
                    selected = fontIndex,
                    tones = tones,
                    onSelect = { AppearancePrefs.setNodeFontSize(NodeFontSize.of(it)) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.TouchApp,
            title = "节点长按阈值",
            subtitle = "按住节点多久弹出菜单；调小更灵敏，调大更不容易误触",
            value = "$longPressMs ms",
            onClick = onOpenLongPress,
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.AutoMirrored.Rounded.BrandingWatermark,
            title = "水印设置",
            subtitle = "导出 PNG / PDF 时全屏水印的大小；4%–16%，默认 8%",
            value = "$watermarkPercent%",
            onClick = onOpenWatermark,
        )
    }
}

@Composable
private fun NewDocSection(tones: Hyper.Tones) {
    val connectorIndex = AppearancePrefs.connectorStyle
    val templateIndex = AppearancePrefs.defaultTemplate
    val structureIndex = AppearancePrefs.defaultStructure
    val layout = LocalCheLayout.current

    Group(title = "快速新建默认格式", tones = tones) {
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.AccountTree,
            title = "默认结构",
            subtitle = "新建导图用哪种排法；打开后可在这张图的样式卡里单独改",
            stackTrailing = layout.isCompact,
            trailing = {
                SegmentedControl(
                    labels = listOf("导图", "树形", "组织", "时间轴"),
                    selected = structureIndex,
                    tones = tones,
                    onSelect = { AppearancePrefs.setDefaultStructure(Structure.entries[it]) },
                )
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Dashboard,
            title = "默认模板",
            subtitle = "新建导图时的初始内容",
        )
        RowDivider(tones)
        TemplatePicker(
            selected = templateIndex,
            structure = Structure.entries.getOrElse(structureIndex) { Structure.MIND },
            tones = tones,
            onSelect = { AppearancePrefs.setDefaultTemplate(DefaultTemplate.of(it)) },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Timeline,
            title = "默认连线样式",
            subtitle = "只对思维导图生效；树形/组织/时间轴用固定肘形",
            trailing = {
                SegmentedControl(
                    labels = listOf("曲线", "折线", "直线"),
                    selected = connectorIndex,
                    tones = tones,
                    onSelect = { AppearancePrefs.setConnectorStyle(ConnectorStyle.of(it)) },
                )
            },
        )
    }
}

@Composable
private fun AiSection(tones: Hyper.Tones, onOpenModels: (ModelRole) -> Unit) {
    val grouped = ModelCatalog.builtIn.groupBy { it.role }
    val roles = ModelRole.entries.filter { grouped[it].orEmpty().isNotEmpty() }
    Group(title = "AI 辅助（实验性）", tones = tones) {
        roles.forEachIndexed { index, role ->
            if (index > 0) RowDivider(tones)
            val items = grouped[role].orEmpty()
            val ready = items.count { AppPlatform.current.modelReady(it) }
            SettingRow(
                tones = tones,
                icon = Icons.Rounded.SmartToy,
                title = roleTitle(role),
                subtitle = "${items.size} 个 · ${ready} 个已就绪 · 下载/导入",
                value = "管理",
                onClick = { onOpenModels(role) },
            )
        }
    }
}

private fun roleTitle(role: ModelRole): String = when (role) {
    ModelRole.OCR -> "OCR 模型"
    ModelRole.VLM -> "视觉多模态模型"
    ModelRole.LLM -> "文本模型"
}

@Composable
private fun DataSection(tones: Hyper.Tones) {
    val palette = LocalChePalette.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val exportFontScale = NodeFontSize.of(AppearancePrefs.nodeFontSize).scale
    val exportConnector = ConnectorStyle.of(AppearancePrefs.connectorStyle)
    val scope = rememberCoroutineScope()
    // D12: the three 导出全部 rows used to block the UI thread for one render + one
    // MediaStore write per document (24 docs ≈ a visible freeze). They now run in a
    // coroutine; [batchLabel] / [batchDone] drive the row's progress value.
    var batchLabel by remember { mutableStateOf<String?>(null) }
    var batchDone by remember { mutableStateOf(0) }
    var batchTotal by remember { mutableStateOf(0) }
    val batchValue = batchLabel?.let { "$batchDone/$batchTotal" } ?: "导出"

    Group(title = "数据", tones = tones) {
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.DeleteOutline,
            title = "回收站",
            value = "空",
            onClick = { AppPlatform.current.toast("回收站是空的") },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.Folder,
            title = "导出全部（Markdown）",
            subtitle = "每份文档一个 Markdown，存到 全部导出/md/",
            value = if (batchLabel == "md") batchValue else "导出",
            onClick = {
                if (batchLabel == null) {
                    val docs = Library.docs.filter { it.deletedAt == null }
                    if (docs.isEmpty()) {
                        AppPlatform.current.toast("还没有导图")
                    } else {
                        batchLabel = "md"
                        batchDone = 0
                        batchTotal = docs.size
                        scope.launch {
                            var ok = 0
                            var fail = 0
                            withContext(Dispatchers.IO) {
                                docs.forEachIndexed { index, doc ->
                                    val text = OutlineWriter.markdown(doc.title, doc.tree)
                                    val name = ExportNames.fileName(doc.title, "md")
                                    val result = AppPlatform.current.exportTextInFolder(
                                        "全部导出/md", name, "text/markdown", text,
                                    )
                                    if (result.isSuccess) ok++ else fail++
                                    batchDone = index + 1
                                }
                            }
                            batchLabel = null
                            toastExportSummary(ok, fail, "md")
                        }
                    }
                }
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.PictureAsPdf,
            title = "导出全部（PDF）",
            subtitle = "每份文档一个 PDF，存到 全部导出/pdf/",
            value = if (batchLabel == "pdf") batchValue else "导出",
            onClick = {
                if (batchLabel == null) {
                    val docs = Library.docs.filter { it.deletedAt == null }
                    if (docs.isEmpty()) {
                        AppPlatform.current.toast("还没有导图")
                    } else {
                        batchLabel = "pdf"
                        batchDone = 0
                        batchTotal = docs.size
                        scope.launch {
                            val avatar = if (AppearancePrefs.exportWatermark) {
                                withContext(Dispatchers.IO) {
                                    AppPlatform.current.loadAvatar()
                                        ?.let { bytes ->
                                            runCatching { bytes.decodeToImageBitmap() }.getOrNull()
                                        }
                                }
                            } else {
                                null
                            }
                            // D12: one date for the whole batch, so every sheet agrees.
                            val date = ExportNames.displayDate()
                            var ok = 0
                            var fail = 0
                            docs.forEachIndexed { index, doc ->
                                // The Compose renderer stays on the main thread; every
                                // compress + write goes to IO (see the Android writer).
                                val image = MindMapExport.renderStored(
                                    title = doc.title,
                                    tree = doc.tree,
                                    structure = doc.structure,
                                    pattern = CanvasPattern.of(doc.canvasPattern),
                                    paperArgb = doc.canvasPaper,
                                    palette = palette,
                                    measurer = measurer,
                                    density = density.density,
                                    fontScale = exportFontScale,
                                    connectorStyle = exportConnector,
                                    watermark = if (AppearancePrefs.exportWatermark) {
                                        AppearancePrefs.profileName.ifBlank { doc.title }
                                    } else {
                                        null
                                    },
                                    watermarkAvatar = avatar,
                                    watermarkPercent = AppearancePrefs.watermarkPercent,
                                    docId = doc.id,
                                )
                                val name = ExportNames.fileName(doc.title, "pdf")
                                val result = withContext(Dispatchers.IO) {
                                    if (image == null) {
                                        ExportResult.fail("没有可导出的画布")
                                    } else {
                                        AppPlatform.current.exportPdfInFolder(
                                            "全部导出/pdf", name,
                                            image.width, image.height, image.argb,
                                            doc.title, date,
                                        )
                                    }
                                }
                                if (result.isSuccess) ok++ else fail++
                                batchDone = index + 1
                                // Let the progress value repaint between documents.
                                yield()
                            }
                            batchLabel = null
                            toastExportSummary(ok, fail, "pdf")
                        }
                    }
                }
            },
        )
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.DataObject,
            title = "导出全部（.hgmind）",
            subtitle = "每份文档一个 .hgmind，存到 全部导出/hgmind/",
            value = if (batchLabel == "hgmind") batchValue else "导出",
            onClick = {
                if (batchLabel == null) {
                    val docs = Library.docs.filter { it.deletedAt == null }
                    if (docs.isEmpty()) {
                        AppPlatform.current.toast("还没有导图")
                    } else {
                        batchLabel = "hgmind"
                        batchDone = 0
                        batchTotal = docs.size
                        scope.launch {
                            val now = System.currentTimeMillis()
                            var ok = 0
                            var fail = 0
                            withContext(Dispatchers.IO) {
                                docs.forEachIndexed { index, doc ->
                                    val text = DocSourceCodec.encode(
                                        DocSource(
                                            title = doc.title,
                                            structure = doc.structure,
                                            canvasPattern = doc.canvasPattern,
                                            canvasPaper = doc.canvasPaper,
                                            root = doc.tree,
                                            exportedAt = now,
                                        ),
                                    )
                                    val name = ExportNames.fileName(doc.title, "hgmind")
                                    val result = AppPlatform.current.exportTextInFolder(
                                        "全部导出/hgmind", name, DocSourceCodec.MIME, text,
                                    )
                                    if (result.isSuccess) ok++ else fail++
                                    batchDone = index + 1
                                }
                            }
                            batchLabel = null
                            toastExportSummary(ok, fail, "hgmind")
                        }
                    }
                }
            },
        )
    }
}

private fun toastExportSummary(ok: Int, fail: Int, kind: String) {
    AppPlatform.current.toast(
        when {
            fail == 0 -> "已导出 $ok 份到 全部导出/$kind/"
            ok == 0 -> "导出失败（全部导出/$kind/）"
            else -> "已导出 $ok 份，$fail 份失败（全部导出/$kind/）"
        },
    )
}
