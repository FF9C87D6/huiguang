package com.huiguang.mindmap.ui.oobe

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.DeviceSnapshot
import kotlinx.coroutines.launch

/**
 * U5 (N10): the four-page first-run guide — 品牌 / 隐私 / 算力 / 名片.
 *
 * Why a separate page and not a dialog: it is the app's first frame, it owns the
 * whole window (no bottom bar, no FAB), and page 4 writes the local-card nickname
 * that the export watermark reads. The shell routes here once (`AppRoute.OOBE`) and
 * leaves for good when [onFinished] fires; Debug can replay it.
 *
 * Copy rules (from the plan): page 1 is the brand, page 2 has to make "your data
 * never leaves the device" unmistakable, page 3 reads the real device memory and
 * must say the local AI is **可开启**, never "已解锁" — no model ships with the APK.
 *
 * Layout: one centred column per page (max 560dp), swiped by [HorizontalPager].
 * Everything is transparent so the shell's [MeshBackground] shows through, exactly
 * like the settings page.
 */
private const val OOBE_PAGE_COUNT = 4

/** Total memory this app reports for a "12 GB" device is a little under 12 GB. */
private const val LIGHT_MEMORY_BYTES = 7_500_000_000L
private const val RICH_MEMORY_BYTES = 11_500_000_000L

@Composable
fun OobeScreen(
    /**
     * Ends the guide. [nickname] is what the user typed (empty when they skipped or
     * left it blank); the shell stores it and marks the guide done.
     */
    onFinished: (String) -> Unit,
) {
    val dark = AppearancePrefs.darkTheme(androidx.compose.foundation.isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    val pager = rememberPagerState(pageCount = { OOBE_PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    // Prefilled when the nickname was set before (Debug replay): never overwrite it
    // with a blank just because the guide ran again.
    var name by remember { mutableStateOf(AppearancePrefs.profileName) }
    // The snapshot is read once — memory does not change while the app runs.
    val device = remember {
        runCatching {
            AppPlatform.current.deviceSnapshot(com.huiguang.mindmap.ui.theme.GlassTokens.EightGbModelBudgetBytes)
        }.getOrNull()
    }
    val lastPage = pager.currentPage == OOBE_PAGE_COUNT - 1

    fun finish() {
        keyboard?.hide()
        onFinished(name)
    }

    // Back steps back through the guide instead of leaving it (the shell's own back
    // handler is disabled on this route). On page 1 there is no handler, so back
    // behaves like a normal app launch and exits.
    BackHandler(enabled = pager.currentPage > 0) {
        scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Hyper.Size.topBar)
                .padding(horizontal = Hyper.Space.screen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "绘光",
                color = tones.accent,
                fontSize = Hyper.Type.title,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "跳过",
                color = tones.textTertiary,
                fontSize = Hyper.Type.body,
                modifier = Modifier
                    .clip(RoundedCornerShape(Hyper.Radius.chip))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { finish() }
                    .padding(horizontal = Hyper.Space.m, vertical = Hyper.Space.m),
            )
        }

        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f),
        ) { page ->
            OobePage(
                page = page,
                tones = tones,
                device = device,
                name = name,
                onNameChange = { name = it },
                onDone = { finish() },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Hyper.Space.screen)
                .padding(bottom = Hyper.Space.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PageDots(count = OOBE_PAGE_COUNT, active = pager.currentPage, tones = tones)
            Spacer(Modifier.height(Hyper.Space.xl))
            PrimaryButton(
                label = if (lastPage) "开启绘光之旅" else "下一步",
                tones = tones,
                onClick = {
                    if (lastPage) {
                        finish()
                    } else {
                        scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    }
                },
            )
            Spacer(Modifier.height(Hyper.Space.m))
            Text(
                text = if (lastPage) "昵称随时可以在「设置 → 本地数据」里改"
                else "可以左右滑动，也可以点「跳过」",
                color = tones.textTertiary,
                fontSize = Hyper.Type.caption,
            )
        }
    }
}

// ---------------------------------------------------------------- pages

@Composable
private fun OobePage(
    page: Int,
    tones: Hyper.Tones,
    device: DeviceSnapshot?,
    name: String,
    onNameChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Hyper.Space.screen, vertical = Hyper.Space.m),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (page) {
                0 -> BrandPage(tones)
                1 -> PrivacyPage(tones)
                2 -> ComputePage(tones, device)
                else -> NamePage(tones, name, onNameChange, onDone)
            }
        }
    }
}

/** Page 1 · 品牌: the wordmark, one line of what the app is, and the map glyph. */
@Composable
private fun BrandPage(tones: Hyper.Tones) {
    BrandMapArt(tones)
    Spacer(Modifier.height(Hyper.Space.xl))
    Text(
        text = "绘光",
        color = tones.textPrimary,
        fontSize = Hyper.Type.wordmark,
        fontWeight = FontWeight.Bold,
    )
    Spacer(Modifier.height(Hyper.Space.s))
    Text(
        text = "把想法，画成一张图",
        color = tones.accent,
        fontSize = Hyper.Type.bigTitle,
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(Hyper.Space.l))
    Text(
        text = "写下一个想法，它会自己长出分支。\n画布、大纲、导出，都在同一个地方。",
        color = tones.textSecondary,
        fontSize = Hyper.Type.body,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        lineHeight = Hyper.Type.body * 1.6f,
    )
}

/** Page 2 · 隐私: the three promises, one row each. */
@Composable
private fun PrivacyPage(tones: Hyper.Tones) {
    Heading(
        title = "数据都在你的设备上",
        subtitle = "绘光不注册账号，也不上传任何一张导图。",
        tones = tones,
    )
    Spacer(Modifier.height(Hyper.Space.xxl))
    FeatureRow(Icons.Rounded.CloudOff, "不上传", "导图只写在本机存储里，没有云端账号。", tones)
    FeatureRow(Icons.Rounded.Lock, "不追踪", "没有埋点、没有广告 SDK，也不需要联网才能启动。", tones)
    FeatureRow(Icons.Rounded.WifiOff, "断网也能用", "模型下载一次之后，识别、对话都可以离线跑。", tones)
}

/** Page 3 · 算力: real memory + what that memory can run. */
@Composable
private fun ComputePage(tones: Hyper.Tones, device: DeviceSnapshot?) {
    Heading(
        title = "这台设备能跑什么",
        subtitle = "本地 AI 是可选功能；不装模型，导图的全部功能都照常可用。",
        tones = tones,
    )
    Spacer(Modifier.height(Hyper.Space.xl))
    StatCard(tones) {
        StatRow(Icons.Rounded.Smartphone, "设备", device?.model?.takeIf { it.isNotBlank() } ?: "—", tones)
        Divider(tones)
        StatRow(Icons.Rounded.Memory, "运行内存", device?.totalMemory ?: "—", tones)
        Divider(tones)
        // Stacked on purpose: the advice is a sentence, not a value — right-aligning it
        // in the same row wrapped it into a ragged two-line block.
        StatBlock(Icons.Rounded.Memory, "建议模型", memoryAdvice(device?.totalMemoryBytes ?: 0L), tones)
    }
    Spacer(Modifier.height(Hyper.Space.l))
    Text(
        text = "本地模型默认不下载，需要时在「设置 → AI 辅助」里手动装。\n装多大看运存，装完可随时删除。",
        color = tones.textSecondary,
        fontSize = Hyper.Type.body,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        lineHeight = Hyper.Type.body * 1.6f,
    )
}

/** Page 4 · 名片: the nickname that goes on the local card and the export watermark. */
@Composable
private fun NamePage(
    tones: Hyper.Tones,
    name: String,
    onNameChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    AvatarInitial(name = name, tones = tones)
    Spacer(Modifier.height(Hyper.Space.xl))
    Heading(
        title = "给自己起个名字",
        subtitle = "会出现在本地名片和导出水印上。",
        tones = tones,
    )
    Spacer(Modifier.height(Hyper.Space.xl))
    NameField(tones = tones, name = name, onNameChange = onNameChange, onDone = onDone)
    Spacer(Modifier.height(Hyper.Space.m))
    Text(
        text = "只保存在这台设备；留空也可以，以后在设置里补。",
        color = tones.textTertiary,
        fontSize = Hyper.Type.caption,
    )
}

// ---------------------------------------------------------------- pieces

@Composable
private fun Heading(title: String, subtitle: String, tones: Hyper.Tones) {
    Text(
        text = title,
        color = tones.textPrimary,
        fontSize = Hyper.Type.hero,
        fontWeight = FontWeight.SemiBold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
    Spacer(Modifier.height(Hyper.Space.m))
    Text(
        text = subtitle,
        color = tones.textSecondary,
        fontSize = Hyper.Type.body,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        lineHeight = Hyper.Type.body * 1.5f,
    )
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String, tones: Hyper.Tones) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(Hyper.Size.button)
                .clip(RoundedCornerShape(Hyper.Radius.chip))
                .background(tones.accentSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tones.accent,
                modifier = Modifier.size(Hyper.Size.rowIcon),
            )
        }
        Spacer(Modifier.width(Hyper.Space.l))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = tones.textPrimary,
                fontSize = Hyper.Type.title,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = tones.textSecondary,
                fontSize = Hyper.Type.caption,
                lineHeight = Hyper.Type.caption * 1.5f,
            )
        }
    }
}

@Composable
private fun StatCard(tones: Hyper.Tones, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Hyper.Radius.card))
            .background(tones.cardSurface)
            .padding(horizontal = Hyper.Space.l, vertical = Hyper.Space.s),
    ) {
        content()
    }
}

@Composable
private fun StatRow(icon: ImageVector, label: String, value: String, tones: Hyper.Tones) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Hyper.Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tones.textTertiary,
            modifier = Modifier.size(Hyper.Size.rowIcon),
        )
        Spacer(Modifier.width(Hyper.Space.m))
        Text(
            text = label,
            color = tones.textSecondary,
            fontSize = Hyper.Type.body,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = tones.textPrimary,
            fontSize = Hyper.Type.body,
            fontWeight = FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.widthIn(max = 260.dp),
        )
    }
}

@Composable
private fun Divider(tones: Hyper.Tones) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(Hyper.Stroke.hairline)
            .background(tones.border),
    )
}

/** A label + a wrapped sentence, for rows whose value is prose rather than a value. */
@Composable
private fun StatBlock(icon: ImageVector, label: String, value: String, tones: Hyper.Tones) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Hyper.Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tones.textTertiary,
            modifier = Modifier.size(Hyper.Size.rowIcon),
        )
        Spacer(Modifier.width(Hyper.Space.m))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = tones.textSecondary,
                fontSize = Hyper.Type.body,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                color = tones.textPrimary,
                fontSize = Hyper.Type.body,
                fontWeight = FontWeight.Medium,
                lineHeight = Hyper.Type.body * 1.4f,
            )
        }
    }
}

/** The round initial avatar the settings card will show once the guide is done. */
@Composable
private fun AvatarInitial(name: String, tones: Hyper.Tones) {
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(tones.accentSubtle),
        contentAlignment = Alignment.Center,
    ) {
        val initial = name.trim().firstOrNull()?.toString()
        if (initial != null) {
            Text(
                text = initial,
                color = tones.accent,
                fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = tones.accent,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

/**
 * One-line nickname field. Same visual contract as the folder-name dialog, but sized
 * as a hero input (56dp) because it is the only control on the page.
 */
@Composable
private fun NameField(
    tones: Hyper.Tones,
    name: String,
    onNameChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(Hyper.Radius.chip)
    Box(
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(Hyper.Size.row)
            .clip(shape)
            .background(tones.cardSurface)
            .border(
                Hyper.Stroke.hairline,
                if (focused) tones.accent.copy(alpha = 0.55f) else tones.border,
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            // The 56dp box is taller than the text line, so a tap in its padding would
            // otherwise miss the field. Anywhere in the box focuses it.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                focus.requestFocus()
                keyboard?.show()
            }
            .padding(horizontal = Hyper.Space.l),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = name,
            onValueChange = { next -> onNameChange(next.take(24)) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus),
            singleLine = true,
            textStyle = TextStyle(
                color = tones.textPrimary,
                fontSize = Hyper.Type.bigTitle,
                fontWeight = FontWeight.Medium,
            ),
            cursorBrush = SolidColor(tones.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (name.isEmpty()) {
                        Text(
                            text = "比如：绘光",
                            color = tones.textTertiary,
                            fontSize = Hyper.Type.bigTitle,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun PageDots(count: Int, active: Int, tones: Hyper.Tones) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Hyper.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val on = index == active
            val width by animateDpAsState(
                targetValue = if (on) 22.dp else 6.dp,
                animationSpec = tween(DOT_MOTION_MS),
                label = "oobeDot",
            )
            Box(
                modifier = Modifier
                    .width(width)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(if (on) tones.accent else tones.textPrimary.copy(alpha = 0.16f)),
            )
        }
    }
}

@Composable
private fun PrimaryButton(label: String, tones: Hyper.Tones, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Hyper.Size.row / 2f)
    Box(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(Hyper.Size.row)
            .clip(shape)
            .background(tones.accent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Hyper.onAccent,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * The brand glyph: a root pill on the left, three branch pills on the right joined by
 * curved connectors — the same figure as the launcher icon, drawn from the theme
 * colours so it follows 深/浅色 and the selected accent.
 *
 * Everything is relative to the canvas size, so it also fits a 320dp phone window.
 */
@Composable
private fun BrandMapArt(tones: Hyper.Tones) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier = Modifier.fillMaxWidth().height(168.dp)) {
        val w = size.width
        val h = size.height
        val rootW = w * 0.30f
        val rootH = h * 0.24f
        val pillW = w * 0.40f
        val pillH = h * 0.20f
        val rootTop = (h - rootH) / 2f
        val pillX = w - pillW
        val pillTops = listOf(h * 0.02f, (h - pillH) / 2f, h * 0.78f)
        val line = 2.dp.toPx()
        val hairline = 1.dp.toPx()

        // Connectors first: the pills then cover their end caps.
        pillTops.forEachIndexed { index, top ->
            val cy = top + pillH / 2f
            val path = Path().apply {
                moveTo(rootW, rootTop + rootH / 2f)
                cubicTo(
                    rootW + (pillX - rootW) * 0.45f, rootTop + rootH / 2f,
                    pillX - (pillX - rootW) * 0.45f, cy,
                    pillX, cy,
                )
            }
            drawPath(
                path = path,
                color = tones.accent.copy(alpha = if (index == 1) 0.70f else 0.32f),
                style = Stroke(width = line, cap = StrokeCap.Round),
            )
        }

        drawRoundRect(
            color = tones.accent,
            topLeft = Offset(0f, rootTop),
            size = Size(rootW, rootH),
            cornerRadius = CornerRadius(rootH / 2f),
        )
        pillTops.forEachIndexed { index, top ->
            val active = index == 1
            drawRoundRect(
                color = if (active) tones.accentSubtle else tones.cardSurface,
                topLeft = Offset(pillX, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f),
            )
            drawRoundRect(
                color = if (active) tones.accent.copy(alpha = 0.55f)
                else tones.textPrimary.copy(alpha = 0.10f),
                topLeft = Offset(pillX, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f),
                style = Stroke(hairline),
            )
        }

        fun label(text: String, centerX: Float, centerY: Float, color: Color, sizeSp: Float) {
            val layout = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(
                    color = color,
                    fontSize = sizeSp.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    centerX - layout.size.width / 2f,
                    centerY - layout.size.height / 2f,
                ),
            )
        }

        label("想法", rootW / 2f, rootTop + rootH / 2f, Hyper.onAccent, 14f)
        val branchLabels = listOf("梳理", "AI 辅助", "分享")
        pillTops.forEachIndexed { index, top ->
            label(
                text = branchLabels[index],
                centerX = pillX + pillW / 2f,
                centerY = top + pillH / 2f,
                color = if (index == 1) tones.accent else tones.textPrimary,
                sizeSp = 13f,
            )
        }
    }
}

/** Motion length for the dot morph; matches the app's fast tier. */
private const val DOT_MOTION_MS = 180

/**
 * What the reported memory can actually run. The thresholds are a little under the
 * marketing sizes on purpose: a "12 GB" phone reports ~11.5 GB of `totalMem`.
 */
private fun memoryAdvice(bytes: Long): String = when {
    bytes <= 0L -> "未读取到"
    bytes < LIGHT_MEMORY_BYTES -> "轻量 · 0.6B–1.7B 文本"
    bytes < RICH_MEMORY_BYTES -> "均衡 · 0.6B–2.5B 文本 / 2B 视觉"
    else -> "充裕 · 2.5B–4B 文本 / 2B 视觉"
}
