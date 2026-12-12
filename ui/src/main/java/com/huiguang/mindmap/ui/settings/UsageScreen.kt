package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.data.Library
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.util.UsageStats

/**
 * U10 (N21) — 本地使用数据，**内联卡片**版（2026-12-09 12:50 用户要求）：
 * 不再有独立页面，卡片直接放在「本地数据」页、个人名片下面。
 *
 * 三个数字 + 本月热力图。使用天数来自 [UsageStats]，文档篇数 / 编辑字数从
 * [Library.docs] 现算（回收站过滤），所以永远和资料库一致。
 */
@Composable
internal fun UsageStatsCard(tones: Hyper.Tones) {
    val usage = remember { UsageStats.load() }
    val docs = Library.docs.filter { it.deletedAt == null }
    val openDays = usage.days.size
    val docCount = docs.size
    val totalChars = docs.sumOf { textLength(it.tree) }
    val info = UsageStats.monthInfo(System.currentTimeMillis())

    Group(title = "本地使用数据", tones = tones) {
        SettingsCard(tones = tones) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Hyper.Space.l, vertical = Hyper.Space.m),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatItem("使用天数", "$openDays", tones)
                StatItem("文档篇数", "$docCount", tones)
                StatItem("编辑字数", "$totalChars", tones)
            }
        }
        RowDivider(tones)
        SettingsCard(tones = tones) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Hyper.Space.l, vertical = Hyper.Space.m),
            ) {
                Text(
                    text = "${info.year}年${info.month}月",
                    color = tones.textSecondary,
                    fontSize = Hyper.Type.caption,
                )
                Spacer(Modifier.height(Hyper.Space.xs))
                Column(verticalArrangement = Arrangement.spacedBy(Hyper.Space.xs)) {
                    (1..info.dayCount).toList().chunked(7).forEach { rowDays ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Hyper.Space.xs)) {
                            rowDays.forEach { day ->
                                val opened = UsageStats.dayKey(info.year, info.month, day) in usage.days
                                HeatCell(opened = opened, tones = tones)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Hyper.Space.s))
                Text(
                    text = "这里是本月每天使用的热力图，当日打开后标颜色。",
                    color = tones.textTertiary,
                    fontSize = Hyper.Type.caption,
                )
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, tones: Hyper.Tones) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = tones.accent,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(Hyper.Space.xs))
        Text(
            text = label,
            color = tones.textTertiary,
            fontSize = Hyper.Type.caption,
        )
    }
}

@Composable
private fun HeatCell(opened: Boolean, tones: Hyper.Tones) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(shape)
            .background(if (opened) tones.accent else tones.background)
            .border(Hyper.Stroke.hairline, tones.border, shape),
    )
}

/** 编辑字数 = the total body-text length across all non-deleted documents. */
private fun textLength(node: MindNode): Int =
    node.text.length + node.children.sumOf { textLength(it) }
