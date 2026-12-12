package com.huiguang.mindmap.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.domain.TextSpan
import com.huiguang.mindmap.ui.theme.GlassTokens

/**
 * The node text style, from [NodeStyle]'s size / weight / align. Used for measuring
 * **and** drawing — keep it that way: material3 `Text` merges
 * [androidx.compose.material3.LocalTextStyle] (which carries letterSpacing), so building
 * the style twice is how text ended up clipped.
 */
internal fun textStyleFor(
    style: NodeStyle,
    color: Color,
    isRoot: Boolean,
    fontScale: Float = 1f,
): TextStyle {
    val fontSize = when (style.fontSize) {
        0 -> GlassTokens.Font.caption
        2 -> GlassTokens.Font.large
        else -> GlassTokens.Font.node
    }
    val weight = when (style.fontWeight) {
        0 -> FontWeight.Normal
        2 -> FontWeight.Bold
        else -> FontWeight.Medium
    }
    val align = when (style.align) {
        0 -> TextAlign.Start
        2 -> TextAlign.End
        else -> TextAlign.Center
    }
    return TextStyle(
        color = color,
        fontSize = (if (isRoot) 18.sp else fontSize) * fontScale,
        lineHeight = 22.sp * fontScale,
        fontWeight = if (isRoot) FontWeight.SemiBold else weight,
        letterSpacing = 0.sp,
        textAlign = align,
        // 1.3.41: the toolbar's I / U / S toggles live on the same style object the
        // layout measures with, otherwise text would clip the moment it is italicised.
        fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = when {
            style.underline && style.strike -> TextDecoration.combine(
                listOf(TextDecoration.Underline, TextDecoration.LineThrough),
            )
            style.underline -> TextDecoration.Underline
            style.strike -> TextDecoration.LineThrough
            else -> null
        },
    )
}

/** D5: 55 % yellow — reads as a highlighter on white paper and survives export. */
internal const val HIGHLIGHT_ARGB = 0x8CFFE082.toInt()

/**
 * 1.3.48 (D5): the label as an `AnnotatedString` with highlight backgrounds.
 *
 * Background spans do not change metrics, so this can be used for the on-screen card
 * **and** the export measurement without the box moving. Ranges are clamped here as a
 * second line of defence (the tree clamps on rename already).
 */
internal fun labelString(text: String, spans: List<TextSpan>): AnnotatedString {
    if (spans.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        spans.forEach { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(0, text.length)
            if (end > start) addStyle(SpanStyle(background = Color(span.argb)), start, end)
        }
    }
}

internal val tableCellStyle = TextStyle(
    fontSize = GlassTokens.Font.caption,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
    textAlign = TextAlign.Start,
)

internal val tableHeaderCellStyle = tableCellStyle.copy(fontWeight = FontWeight.Medium)
