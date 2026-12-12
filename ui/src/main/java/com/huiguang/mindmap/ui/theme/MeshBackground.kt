package com.huiguang.mindmap.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Full-screen mesh gradient: base color + three radial blobs + a very faint
 * diagonal sheen. This layer is also what the glass panels sample.
 */
@Composable
fun MeshBackground(modifier: Modifier = Modifier) {
    val p = LocalChePalette.current
    // P5-2 外观 → 背景强度. Read in composition so flipping the setting recomposes
    // this layer immediately; only blob alpha changes, layout never does.
    val strength = BackgroundStrength.of(AppearancePrefs.backgroundStrength).factor
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(p.background)
                val w = size.width
                val h = size.height
                blob(p.blobBlue, Offset(w * 0.15f, h * 0.10f), w * 0.9f, strength)
                blob(p.blobTeal, Offset(w * 0.90f, h * 0.85f), w * 0.9f, strength)
                blob(p.blobViolet, Offset(w * 0.55f, h * 0.65f), w * 0.9f, strength)
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.02f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h * 0.6f),
                    )
                )
            }
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.blob(
    color: Color,
    center: Offset,
    radius: Float,
    strength: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = (color.alpha * strength).coerceIn(0f, 1f)),
                Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}
