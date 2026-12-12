package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassEngine
import com.huiguang.mindmap.ui.components.dialogBodyMaxHeight
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/** Settings → 诊断 → 运行日志. Lets the user hand over a crash log without adb. */
@Composable
fun DiagnosticsSection(backdrop: GlassBackdrop) {
    val p = LocalChePalette.current
    var showLog by remember { mutableStateOf(false) }
    var logText by remember { mutableStateOf("") }

    Column {
        Text(
            text = "诊断",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.micro,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(start = 6.dp, bottom = GlassTokens.Space.s),
        )
        GlassSurface(
            backdrop = LocalPageBackdrop.current ?: backdrop,
            modifier = Modifier.fillMaxWidth(),
            corner = GlassTokens.Radius.panel,
            kind = SurfaceKind.ELEVATED,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        logText = AppPlatform.current.recentLog(200)
                        showLog = true
                    }
                    .padding(horizontal = GlassTokens.Space.card),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "运行日志",
                        color = p.textPrimary,
                        fontSize = GlassTokens.Font.body,
                    )
                    Text(
                        text = "崩溃与操作记录，可复制或存到「下载」",
                        color = p.textTertiary,
                        fontSize = GlassTokens.Font.micro,
                    )
                }
                Text(
                    text = "查看",
                    color = p.accent,
                    fontSize = GlassTokens.Font.caption,
                )
            }
        }
    }

    if (showLog) {
        LogDialog(
            backdrop = backdrop,
            text = logText,
            onDismiss = { showLog = false },
            onClear = {
                AppPlatform.current.clearLog()
                logText = "（已清空）"
            },
        )
    }
}

@Composable
private fun LogDialog(
    backdrop: GlassBackdrop,
    text: String,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
) {
    val p = LocalChePalette.current
    val scroll = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.40f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
            ) {
                GlassSurface(
                    backdrop = backdrop,
                    engine = GlassEngine.FADE,
                    modifier = Modifier.fillMaxWidth(),
                    corner = GlassTokens.Radius.dialog,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(GlassTokens.Space.dialog),
                        verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "运行日志",
                                color = p.textPrimary,
                                fontSize = GlassTokens.Font.cardTitle,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "关闭",
                                color = p.textSecondary,
                                fontSize = GlassTokens.Font.caption,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onDismiss,
                                    )
                                    .padding(8.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                // 1.3.112: follow the window instead of a fixed 380dp (was 79% of a floating window).
                            .heightIn(max = dialogBodyMaxHeight(reserve = 210.dp))
                                .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                                .background(p.glassFill)
                                .padding(10.dp),
                        ) {
                            Text(
                                text = text.ifBlank { "（暂无日志）" },
                                color = p.textSecondary,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.verticalScroll(scroll),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                        ) {
                            LogAction("复制全部", Modifier.weight(1f)) {
                                val ok = AppPlatform.current.copyLog()
                                AppPlatform.current.toast(
                                    if (ok) "已复制，直接粘给我" else "复制失败",
                                )
                            }
                            LogAction("存到下载", Modifier.weight(1f)) {
                                val path = AppPlatform.current.saveLog()
                                AppPlatform.current.toast(
                                    path?.let { "已保存：$it" } ?: "保存失败",
                                )
                            }
                            LogAction("清空", Modifier.weight(1f), accent = false) {
                                onClear()
                            }
                        }
                        Text(
                            text = "存到「下载/绘光日志/」，用文件管理器或微信发给我即可。",
                            color = p.textTertiary,
                            fontSize = GlassTokens.Font.micro,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogAction(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = true,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .background(if (accent) p.accent.copy(alpha = 0.16f) else p.glassFill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (accent) p.accent else p.textSecondary,
            fontSize = GlassTokens.Font.caption,
            fontWeight = FontWeight.Medium,
        )
    }
}
