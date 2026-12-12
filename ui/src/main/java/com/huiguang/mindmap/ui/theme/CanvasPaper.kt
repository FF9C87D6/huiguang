package com.huiguang.mindmap.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * The 画纸 behind the map: a solid colour (custom, else pure white on light and pure
 * black on dark) plus an optional dot / grid texture.
 *
 * [offset] and [scale] are the canvas transform, so the texture pans and zooms with
 * the map instead of sitting still behind it.
 */
@Composable
fun CanvasPaper(
    pattern: CanvasPattern,
    /** Custom paper colour (ARGB); null = auto (white on light, black on dark). */
    paperArgb: Int?,
    offset: Offset,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val paper = Color(AppearancePrefs.canvasBackgroundColor(paperArgb, dark))
    Canvas(modifier.fillMaxSize()) {
        drawRect(paper)
        if (pattern == CanvasPattern.SOLID) return@Canvas
        val step = (22.dp.toPx() * scale).coerceIn(9f, 140f)
        drawPaperPattern(pattern, paper, step, offset)
    }
}

/** Texture drawing shared by the live canvas and the PNG/PDF renderer. */
fun DrawScope.drawPaperPattern(
    pattern: CanvasPattern,
    paper: Color,
    step: Float,
    phase: Offset = Offset.Zero,
) {
    if (pattern == CanvasPattern.SOLID || step <= 1f) return
    val onDark = paper.luminance() < 0.5f
    val tint = if (onDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val w = size.width
    val h = size.height
    var startX = phase.x % step
    if (startX > 0f) startX -= step
    var startY = phase.y % step
    if (startY > 0f) startY -= step
    when (pattern) {
        CanvasPattern.DOTS -> {
            val radius = (step / 18f).coerceIn(1f, 2.6f)
            var y = startY
            while (y < h + step) {
                var x = startX
                while (x < w + step) {
                    drawCircle(tint, radius = radius, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        CanvasPattern.GRID -> {
            var x = startX
            while (x < w + step) {
                drawLine(tint, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = startY
            while (y < h + step) {
                drawLine(tint, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
        }
        CanvasPattern.SOLID -> Unit
    }
}

/** Export background: white (or the custom colour) with the selected texture. */
fun DrawScope.drawPaperBackground(
    paper: Color,
    pattern: CanvasPattern,
    stepPx: Float = 42f,
) {
    drawRect(paper)
    drawPaperPattern(pattern, paper, stepPx)
}
