package com.huiguang.mindmap.util

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure colour conversions for the picker. Colours are opaque `0xRRGGBB` ints here;
 * the UI adds alpha when it needs a Compose `Color`. No Android types, so this can
 * live in `:core` and be unit-tested later.
 */
object ColorMath {

    fun toHsv(rgb: Int): FloatArray {
        val r = (rgb shr 16 and 0xFF) / 255f
        val g = (rgb shr 8 and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        var h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }
        if (h < 0f) h += 360f
        val s = if (max == 0f) 0f else d / max
        return floatArrayOf(h, s, max)
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f
        val c = v * s
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return pack(r + m, g + m, b + m)
    }

    fun toCmyk(rgb: Int): FloatArray {
        val r = (rgb shr 16 and 0xFF) / 255f
        val g = (rgb shr 8 and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val k = 1f - maxOf(r, g, b)
        if (k >= 1f) return floatArrayOf(0f, 0f, 0f, 1f)
        val d = 1f - k
        return floatArrayOf((1f - r - k) / d, (1f - g - k) / d, (1f - b - k) / d, k)
    }

    fun fromCmyk(c: Float, m: Float, y: Float, k: Float): Int =
        pack((1f - c) * (1f - k), (1f - m) * (1f - k), (1f - y) * (1f - k))

    /** `RRGGBB`, upper case, no leading `#`. */
    fun toHex(rgb: Int): String = "%06X".format(rgb and 0xFFFFFF)

    fun parseHex(text: String): Int? {
        val s = text.trim().removePrefix("#").trim()
        if (s.length != 6) return null
        if (s.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        return s.toIntOrNull(16)
    }

    private fun pack(r: Float, g: Float, b: Float): Int =
        (r.coerceIn(0f, 1f) * 255f).roundToInt() shl 16 or
            ((g.coerceIn(0f, 1f) * 255f).roundToInt() shl 8) or
            (b.coerceIn(0f, 1f) * 255f).roundToInt()
}
