package com.huiguang.mindmap.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 材质系统 v2 (P0.5/P1): the three tiers the user can switch between for every
 * floating surface (`SurfaceKind.ELEVATED`).
 *
 * - [PLAIN]   = 普通 —— the current soft-light look (Haze + neutral tint).
 * - [FROSTED] = 磨砂 —— PLAIN + stronger noise + a thicker tint (雾面).
 * - [GLASS]   = 玻璃 —— true liquid glass (Kyant0 Backdrop: blur + refraction +
 *               chromatic aberration + edge highlight). Never faked.
 *
 * 「关闭高级材质」is a master switch, not a fourth tier: it stops all sampling
 * regardless of which tier is selected (see `AppearancePrefs.advancedMaterial`).
 */
enum class MaterialStyle(val index: Int, val label: String) {
    PLAIN(0, "普通"),
    FROSTED(1, "磨砂"),
    GLASS(2, "玻璃");

    companion object {
        fun of(index: Int): MaterialStyle = entries.getOrElse(index) { PLAIN }
    }
}

/**
 * One tier's tunable parameters. Every field has a hard ceiling so an extreme
 * value can never drag the device (blur ≤ 32dp, refraction ≤ 24dp, noise ≤ 0.2).
 * Parameters only affect redraw, never layout.
 *
 * - [blurDp]     模糊半径 (Haze radius / Backdrop blur radius).
 * - [tintAlpha]  膜厚 —— a **multiplier** on the palette's `blurTint` alpha.
 *                1.0 = today's look exactly; >1 = thicker, <1 = clearer.
 * - [noise]      噪声 (Haze noiseFactor only).
 * - [vibrancy]   提亮·饱和 —— saturation multiplier for the GLASS tier.
 * - [refractionDp] 折射宽度 (Backdrop lens height).
 * - [highlight]  高光强度 0..1 (Backdrop edge highlight alpha).
 */
data class MaterialParams(
    val blurDp: Dp = 24.dp,
    val tintAlpha: Float = 1f,
    val noise: Float = 0.04f,
    val vibrancy: Float = 1f,
    val refractionDp: Dp = 0.dp,
    val highlight: Float = 0f,
) {
    /** Hard ceilings from 07 §7.3 — an out-of-range value cannot freeze the device. */
    fun clamped(): MaterialParams = copy(
        blurDp = blurDp.coerceIn(0.dp, MAX_BLUR_DP),
        tintAlpha = tintAlpha.coerceIn(0f, MAX_TINT_ALPHA),
        noise = noise.coerceIn(0f, MAX_NOISE),
        vibrancy = vibrancy.coerceIn(0.5f, MAX_VIBRANCY),
        refractionDp = refractionDp.coerceIn(0.dp, MAX_REFRACTION_DP),
        highlight = highlight.coerceIn(0f, 1f),
    )

    /**
     * Compact persistence form (`blur|tint|noise|vibrancy|refraction|highlight`,
     * floats, dp fields in their raw value). `AppearancePrefs` stores one string
     * per tier because [com.huiguang.mindmap.util.Prefs] only has int/bool/string.
     */
    fun encode(): String = listOf(
        blurDp.value,
        tintAlpha,
        noise,
        vibrancy,
        refractionDp.value,
        highlight,
    ).joinToString(",") { it.toString() }

    companion object {
        val MAX_BLUR_DP: Dp = 32.dp
        const val MAX_TINT_ALPHA = 2f
        const val MAX_NOISE = 0.2f
        const val MAX_VIBRANCY = 2f
        val MAX_REFRACTION_DP: Dp = 24.dp

        fun decode(raw: String?, style: MaterialStyle): MaterialParams {
            val fallback = defaultFor(style)
            if (raw.isNullOrBlank()) return fallback
            val v = raw.split(",").map { it.trim().toFloatOrNull() }
            if (v.size < 6 || v.any { it == null }) return fallback
            return MaterialParams(
                blurDp = v[0]!!.dp,
                tintAlpha = v[1]!!,
                noise = v[2]!!,
                vibrancy = v[3]!!,
                refractionDp = v[4]!!.dp,
                highlight = v[5]!!,
            ).clamped()
        }

        /** Per-tier defaults (each tier ships its own preset). */
        fun defaultFor(style: MaterialStyle): MaterialParams = when (style) {
            MaterialStyle.PLAIN -> PLAIN_DEFAULT
            MaterialStyle.FROSTED -> FROSTED_DEFAULT
            MaterialStyle.GLASS -> GLASS_DEFAULT
        }

        /** 普通 = today's Haze look (24dp blur, 0.04 noise, current tint). */
        val PLAIN_DEFAULT = MaterialParams()

        /** 磨砂 = PLAIN + more noise + thicker膜. */
        val FROSTED_DEFAULT = MaterialParams(
            blurDp = 28.dp,
            tintAlpha = 1.25f,
            noise = 0.08f,
        )

        /** 玻璃 = liquid: blur + refraction + chromatic aberration + highlight. */
        val GLASS_DEFAULT = MaterialParams(
            blurDp = 24.dp,
            tintAlpha = 0.75f,
            noise = 0f,
            vibrancy = 1.3f,
            refractionDp = 10.dp,
            highlight = 0.9f,
        )
    }
}
