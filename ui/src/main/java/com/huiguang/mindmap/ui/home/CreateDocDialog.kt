package com.huiguang.mindmap.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import com.huiguang.mindmap.ui.theme.DefaultTemplate
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 1.3.110: 「新建导图」dialog — pick 结构 / 模板 / 连线, then create.
 *
 * The three choices start from the settings'「快速新建默认格式」, so opening the
 * dialog and pressing 创建 reproduces 快速新建; changing one only affects this map
 * (the structure is per-document; the connector is applied to the canvas for now).
 */
@Composable
fun CreateDocDialog(
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
    onCreate: (Structure, DefaultTemplate, ConnectorStyle) -> Unit,
) {
    val p = LocalChePalette.current
    var structure by remember {
        mutableIntStateOf(AppearancePrefs.defaultStructure.coerceIn(0, Structure.entries.lastIndex))
    }
    var template by remember {
        mutableIntStateOf(AppearancePrefs.defaultTemplate.coerceIn(0, DefaultTemplate.entries.lastIndex))
    }
    var connector by remember {
        mutableIntStateOf(AppearancePrefs.connectorStyle.coerceIn(0, ConnectorStyle.entries.lastIndex))
    }

    GlassDialog(onDismiss = onDismiss, backdrop = backdrop) {
        Text(
            text = "新建导图",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        ChoiceRow("结构", listOf("导图", "树形", "组织", "时间轴"), structure) { structure = it }
        Spacer(Modifier.height(GlassTokens.Space.m))
        ChoiceRow("模板", listOf("空白", "经典", "分叉"), template) { template = it }
        Spacer(Modifier.height(GlassTokens.Space.m))
        ChoiceRow("连线", listOf("曲线", "折线", "直线"), connector) { connector = it }
        Spacer(Modifier.height(GlassTokens.Space.l))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DialogAction("取消", p.textSecondary) { onDismiss() }
            Spacer(Modifier.width(GlassTokens.Space.s))
            DialogAction("创建", p.accent) {
                onCreate(
                    Structure.entries.getOrElse(structure) { Structure.MIND },
                    DefaultTemplate.entries.getOrElse(template) { DefaultTemplate.BLANK },
                    ConnectorStyle.entries.getOrElse(connector) { ConnectorStyle.CURVE },
                )
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val p = LocalChePalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, color = p.textSecondary, fontSize = GlassTokens.Font.caption)
        Spacer(Modifier.height(GlassTokens.Space.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
            options.forEachIndexed { index, option ->
                val active = index == selected
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                        .background(if (active) p.accent.copy(alpha = 0.14f) else p.selectedPill)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(index) }
                        .padding(horizontal = GlassTokens.Space.m),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option,
                        color = if (active) p.accent else p.textSecondary,
                        fontSize = GlassTokens.Font.caption,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogAction(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = color, fontSize = GlassTokens.Font.caption, fontWeight = FontWeight.Medium)
    }
}
