package com.huiguang.mindmap.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.util.ColorMath

/**
 * N5 (1.3.29): the "色图" — an S×V field (white → pure hue left to right,
 * black at the bottom) plus a hue strip. Tap or drag either one; the existing
 * RGB / HSV / CMYK sliders, HEX field and preset swatches are untouched.
 *
 * The field is derived from [hue] only, so it stays stable while the finger
 * moves (recomputing the hue from the new rgb would drift on greys).
 */
@Composable
fun ColorMap(
    hue: Float,
    saturation: Float,
    value: Float,
    onChange: (hue: Float, saturation: Float, value: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val purity = Color(ColorMath.fromHsv(hue.coerceIn(0f, 359.9f), 1f, 1f) or 0xFF000000.toInt())
    // 1.3.101: `pointerInput(Unit)` keeps its original lambda, so reading the
    // parameters directly captured the FIRST composition's s/v — dragging the hue
    // strip then snapped the field marker back to the previous colour. Read the
    // latest values through rememberUpdatedState instead.
    val liveHue = rememberUpdatedState(hue)
    val liveSat = rememberUpdatedState(saturation)
    val liveVal = rememberUpdatedState(value)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .clip(RoundedCornerShape(14.dp))
                .pointerInput(hue) {
                    detectTapGestures { offset ->
                        onChange(
                            liveHue.value,
                            (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                            (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f),
                        )
                    }
                }
                .pointerInput(hue) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            onChange(
                                liveHue.value,
                                (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                                (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f),
                            )
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            onChange(
                                liveHue.value,
                                (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f),
                            )
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(purity)
                drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val cx = saturation.coerceIn(0f, 1f) * size.width
                val cy = (1f - value.coerceIn(0f, 1f)) * size.height
                drawCircle(Color.Black.copy(alpha = 0.35f), 10.dp.toPx(), Offset(cx, cy), style = Stroke(1.dp.toPx()))
                drawCircle(Color.White, 8.dp.toPx(), Offset(cx, cy), style = Stroke(2.dp.toPx()))
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onChange((offset.x / size.width.toFloat()) * 360f, liveSat.value, liveVal.value)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            onChange((offset.x / size.width.toFloat()) * 360f, liveSat.value, liveVal.value)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            onChange((change.position.x / size.width.toFloat()) * 360f, liveSat.value, liveVal.value)
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Red, Color.Yellow, Color.Green, Color.Cyan,
                            Color.Blue, Color.Magenta, Color.Red,
                        ),
                    ),
                )
                val x = (hue.coerceIn(0f, 359.9f) / 360f) * size.width
                drawCircle(Color.White, 7.dp.toPx(), Offset(x, size.height / 2f), style = Stroke(2.dp.toPx()))
            }
        }
    }
}
