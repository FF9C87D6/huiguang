package com.huiguang.mindmap.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 文本整理 (LLM, 1.3.81) tab: a **formatting tool**, not a free chat — one button, one
 * fixed preset. The OCR/vision text in the window is sent to a local text model and
 * comes back as clean Markdown; 「恢复原文」 undoes a bad rewrite.
 */
@Composable
internal fun AiTextTab(
    llmRunning: Boolean,
    llmSpec: ModelSpec?,
    llmName: String?,
    text: String,
    hasOriginal: Boolean,
    onConvert: () -> Unit,
    onRestoreOriginal: () -> Unit,
) {
    val p = LocalChePalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            ActionButton(
                label = if (llmRunning) "LLM 整理中…" else "整理为 Markdown",
                enabled = !llmRunning && text.isNotBlank() && llmSpec != null,
                filled = true,
                modifier = Modifier.weight(1.6f),
                onClick = onConvert,
            )
            ActionButton(
                label = "恢复原文",
                enabled = !llmRunning && hasOriginal,
                filled = false,
                modifier = Modifier.weight(1f),
                onClick = onRestoreOriginal,
            )
        }
        Spacer(Modifier.height(GlassTokens.Space.xs))
        Text(
            text = if (llmSpec == null) {
                "还没有可用的文本模型：到「AI 模型」下载或导入一个 .litertlm。"
            } else {
                "把窗口里的识别文字交给 ${llmName ?: "本地文本模型"}：" +
                    "只整理标题 / 列表 / 分段，不改写内容；结果写回窗口，可直接导入导图。"
            },
            color = p.textTertiary,
            fontSize = GlassTokens.Font.micro,
        )
    }
}
