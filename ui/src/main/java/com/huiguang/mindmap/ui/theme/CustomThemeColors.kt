package com.huiguang.mindmap.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs

/**
 * 1.3.133 主题色自定义 (user 2026-12-11 22:30): resolves the four user-picked slots
 * into an accent and the three mesh blobs, for both light and dark mode.
 *
 * Storage lives in [AppearancePrefs.customThemeSlots]: four **0xRRGGBB** ints where
 * `0` means 留空. Empty slots fall back to the accent, so filling one slot gives a
 * monochrome glow and filling all four gives a multi-colour one.
 *
 * The stored value is only the *hue input*. A single colour has to read on a white
 * and on a near-black surface, so [toneForAccent] moves it to a luminance that works
 * in the current mode and [toneForBlob] makes the pale (light) / deep (dark) version
 * a mesh blob needs — the built-in palettes do exactly this by hand (light blobs sit
 * around 0.66 luminance, dark ones around 0.08). Blending towards black/white keeps
 * the pick recognisable, which a plain HSL luminance swap would not.
 */
object CustomThemeColors {
    /** Slot indices; 0 is the accent, 1–3 are the mesh blobs in draw order. */
    const val SLOT_ACCENT = 0
    const val SLOT_COUNT = AppearancePrefs.CUSTOM_THEME_SLOT_COUNT

    /** Luminance a custom accent is pushed to, per mode (matches the built-ins). */
    private const val ACCENT_LUMINANCE_LIGHT = 0.20f
    private const val ACCENT_LUMINANCE_DARK = 0.40f

    /** Luminance a custom blob is pushed to, per mode. */
    private const val BLOB_LUMINANCE_LIGHT = 0.66f
    private const val BLOB_LUMINANCE_DARK = 0.08f

    /** Blob opacity: the built-in palettes use 0.55 light / 0.42 dark. */
    private const val BLOB_ALPHA_LIGHT = 0.55f
    private const val BLOB_ALPHA_DARK = 0.42f

    /** Raw stored slot (0 = 留空). */
    fun slotArgb(index: Int): Int = AppearancePrefs.customThemeSlots.getOrElse(index) { 0 } and 0xFFFFFF

    fun isSlotSet(index: Int): Boolean = slotArgb(index) != 0

    /** True when at least one slot holds a colour (the picker's 自定义 dot uses it). */
    fun hasAny(): Boolean = (0 until SLOT_COUNT).any(::isSlotSet)

    /**
     * The colour the app uses as its accent: the accent slot, else the first filled
     * blob (so picking a single blob still recolours buttons), else the shipped blue.
     */
    fun accent(dark: Boolean): Color =
        picked(SLOT_ACCENT)?.let { toneForAccent(it, dark) }
            ?: firstFilledBlob()?.let { toneForAccent(it, dark) }
            ?: ColorTheme.CHE_BLUE.accent(dark)

    /** Kept consistent with [accent]; no surface reads it today. */
    fun accentAlt(dark: Boolean): Color =
        picked(2)?.let { toneForAccent(it, dark) } ?: accent(dark)

    /** Three blobs in draw order; a blank slot falls back to the accent's hue. */
    fun blobs(dark: Boolean): List<Color> {
        val baseAlpha = if (dark) BLOB_ALPHA_DARK else BLOB_ALPHA_LIGHT
        val primary = picked(SLOT_ACCENT) ?: firstFilledBlob()
        return (1 until SLOT_COUNT).map { index ->
            val own = picked(index)
            if (own != null) {
                toneForBlob(own, dark).copy(alpha = baseAlpha)
            } else {
                val seed = primary ?: return@map ColorTheme.CHE_BLUE.blobs(dark)[index - 1]
                // A blank slot reuses the accent; a small lightness step per slot keeps
                // a one-colour theme a gradient instead of a flat wash.
                val step = index - 1
                val shade = if (dark) {
                    mix(toneForBlob(seed, dark), Color.Black, 0.10f * step)
                } else {
                    mix(toneForBlob(seed, dark), Color.White, 0.06f * step)
                }
                shade.copy(alpha = (baseAlpha - 0.03f * step).coerceIn(0.1f, 1f))
            }
        }
    }

    /** A slot's own colour, as picked — the swatch in the dialog should not lie. */
    fun swatch(index: Int): Color? = picked(index)

    private fun picked(index: Int): Color? =
        slotArgb(index).takeIf { it != 0 }?.let { Color(0xFF000000.toInt() or it) }

    private fun firstFilledBlob(): Color? =
        (1 until SLOT_COUNT).firstNotNullOfOrNull { picked(it) }

    fun toneForAccent(color: Color, dark: Boolean): Color =
        toneTo(color, if (dark) ACCENT_LUMINANCE_DARK else ACCENT_LUMINANCE_LIGHT)

    fun toneForBlob(color: Color, dark: Boolean): Color =
        toneTo(color, if (dark) BLOB_LUMINANCE_DARK else BLOB_LUMINANCE_LIGHT)

    /**
     * Moves [color] towards black or white until [target] luminance is reached, by
     * **bisecting the mix ratio**.
     *
     * 1.3.133 (first device run): the loop used to step 14% towards black / white and
     * stop once it was within 2% of the target. Two picks that straddled the target
     * made it ping-pong, and every pair of steps pulled the channels together — an
     * orange accent came out as neutral grey (#90857F). Bisection is monotonic (the
     * blend's luminance only moves in one direction), so hue is preserved and the
     * target is hit exactly.
     */
    private fun toneTo(color: Color, target: Float): Color {
        val c = if (color.alpha >= 1f) color else color.copy(alpha = 1f)
        val start = c.luminance()
        if (abs(start - target) <= 0.01f) return c
        val edge = if (start > target) Color.Black else Color.White
        var lo = 0f
        var hi = 1f
        repeat(16) {
            val mid = (lo + hi) / 2f
            val mixedLum = mix(c, edge, mid).luminance()
            // Towards black the luminance falls, towards white it rises.
            if (start > target) {
                if (mixedLum > target) lo = mid else hi = mid
            } else {
                if (mixedLum < target) lo = mid else hi = mid
            }
        }
        return mix(c, edge, (lo + hi) / 2f)
    }

    private fun mix(a: Color, b: Color, t: Float): Color = Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = 1f,
    )
}
