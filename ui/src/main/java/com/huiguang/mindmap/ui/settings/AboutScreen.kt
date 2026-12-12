package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.util.AppPlatform

private const val GITHUB_URL = "https://github.com/FF9C87D6/huiguang"

/**
 * 1.3.102: the About content, so the settings page can show it **in the right pane**
 * (关于 category) instead of pushing a whole page over the settings.
 */
@Composable
fun AboutBody(
    tones: Hyper.Tones,
    appVersion: String,
    backdrop: GlassBackdrop,
    onOpenDebug: () -> Unit,
) {
    // Hero: the app name. Long-press here enters Debug (U9 moved the entry off
    // the home top bar; this is the only door left).
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onOpenDebug() }) }
            .padding(vertical = Hyper.Space.s),
    ) {
        Text(
            text = "绘光导图",
            color = tones.textPrimary,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.SemiBold,
        )
    }
    Text(
        text = if (appVersion.isBlank()) "版本未知" else "版本 $appVersion · 全部本地处理 · 开源许可",
        color = tones.textTertiary,
        fontSize = Hyper.Type.caption,
    )

    Spacer(Modifier.height(Hyper.Space.xl))

    Group(title = "版本与许可", tones = tones) {
        AboutInfoRow("数据", "所有导图只保存在本机，不上传、不联网", tones)
        RowDivider(tones)
        AboutInfoRow("导出", "Markdown / PNG / PDF 写到「下载/绘光/」", tones)
        RowDivider(tones)
        AboutInfoRow("开源", "绘光导图以 GPLv3 发布，完整文本见仓库 LICENSE", tones)
        RowDivider(tones)
        AboutLinkRow(
            label = "仓库",
            value = "github.com/FF9C87D6/huiguang",
            tones = tones,
            onClick = { AppPlatform.current.openUrl(GITHUB_URL) },
        )
        RowDivider(tones)
        AboutInfoRow("依赖", "Jetpack Compose · Haze · Miuix · Kyant Backdrop（液态玻璃）· LiteRT · Kotlin（各自许可）", tones)
        RowDivider(tones)
        AboutInfoRow("模型", "不随安装包分发；按需下载或本地导入，遵守各自许可", tones)
        RowDivider(tones)
        AboutInfoRow("开发", "由 AI 编译并构建：DeepSeek-v4.0-Pro · DeepSeek-v4.1-Flash · Kimi-k3.1-Pro · MiniMax-M4", tones)
    }

    Spacer(Modifier.height(Hyper.Space.xl))

    DiagnosticsSection(backdrop = backdrop)
}

@Composable
private fun AboutInfoRow(label: String, value: String, tones: Hyper.Tones) {
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = Hyper.Space.l, vertical = Hyper.Space.m),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = label,
                color = tones.textTertiary,
                fontSize = Hyper.Type.caption,
                modifier = Modifier.width(52.dp),
            )
            Text(
                text = value,
                color = tones.textSecondary,
                fontSize = Hyper.Type.caption,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier.fillMaxWidth(),
            corner = Hyper.Radius.chip,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        val shape = RoundedCornerShape(Hyper.Radius.chip)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, shape),
        ) { content() }
    }
}

/** A clickable About row (same look as [AboutInfoRow]) that opens an external URL. */
@Composable
private fun AboutLinkRow(label: String, value: String, tones: Hyper.Tones, onClick: () -> Unit) {
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = Hyper.Space.l, vertical = Hyper.Space.m),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = label,
                color = tones.textTertiary,
                fontSize = Hyper.Type.caption,
                modifier = Modifier.width(52.dp),
            )
            Text(
                text = value,
                color = tones.accent,
                fontSize = Hyper.Type.caption,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier.fillMaxWidth(),
            corner = Hyper.Radius.chip,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        val shape = RoundedCornerShape(Hyper.Radius.chip)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, shape),
        ) { content() }
    }
}
