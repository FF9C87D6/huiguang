package com.huiguang.mindmap.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.ui.theme.MaterialParams
import com.huiguang.mindmap.ui.theme.MaterialStyle
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.backdrops.LayerBackdrop as LiquidBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop as liquidBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberLiquidBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/** The only file allowed to import Miuix, Haze or Kyant0 Backdrop. */
enum class GlassEngine {
    /** Real backdrop sampling (Miuix). Kept for the debug page only. */
    MIUIX,

    /** Subtle frosted blur — the default material for floating controls. */
    HAZE,

    /** Flat surface: solid fill + hairline border, no blur. */
    FADE,

    /** Liquid glass (Kyant0 Backdrop): blur + refraction + edge highlight. */
    GLASS,
}

@Stable
class GlassBackdrop internal constructor(
    internal val layer: LayerBackdrop,
    internal val haze: HazeState,
    internal val liquid: LiquidBackdrop,
)

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberLayerBackdrop()
    val haze = rememberHazeState()
    val liquid = rememberLiquidBackdrop()
    return remember(layer, haze, liquid) { GlassBackdrop(layer = layer, haze = haze, liquid = liquid) }
}

/**
 * Marks the content layer as a sampling source for every engine at once, so the
 * page code never has to care which material the shell picked.
 */
fun Modifier.glassSampleSource(
    backdrop: GlassBackdrop,
    engine: GlassEngine,
): Modifier = this
    .then(
        if (isGlassRuntimeSupported()) Modifier.layerBackdrop(backdrop.layer) else Modifier,
    )
    .hazeSource(backdrop.haze)
    .liquidBackdrop(backdrop.liquid)

fun isGlassRuntimeSupported(): Boolean = isRuntimeShaderSupported()

/**
 * P2: the page-level "what's behind" source. The shell records **only** the
 * MeshBackground on this backdrop and provides it to every page, so cards /
 * controls that sit on the background (settings rows, sidebar, AI / chat
 * controls) can follow the material tier without sampling a layer that
 * contains themselves. Null = no provider (drawer overlays, previews, tests)
 * -> those surfaces stay plain cards.
 */
val LocalPageBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassEngine(preferMiuix: Boolean = false): GlassEngine {
    val advanced = AppearancePrefs.advancedMaterial
    return when {
        !advanced -> GlassEngine.FADE
        preferMiuix && isGlassRuntimeSupported() -> GlassEngine.MIUIX
        else -> GlassEngine.HAZE
    }
}

/**
 * T3 (1.3.72): the two old booleans (`solid` / `elevated`) described the same
 * thing from different angles and could be passed together, which made `fill`
 * and `useBlur` disagree (a "solid" surface that still blurred). One enum is
 * the whole contract now:
 *
 * - [SurfaceKind.ELEVATED] floating controls (bars, FAB, top buttons, minimap):
 *   blur + `blurTint` (or `barTint` when material is off) + `barBorder`.
 * - [SurfaceKind.CARD] content cards, panels, dialogs: flat `cardSurface`
 *   + hairline `glassBorder`, never blurred.
 */
enum class SurfaceKind { ELEVATED, CARD }

/**
 * One surface for the whole app.
 *
 * @param kind [SurfaceKind.ELEVATED] for floating controls, [SurfaceKind.CARD]
 *             for content cards (the default, and the old `solid = true`).
 * @param engine `null` (default) follows the global material tier; an explicit
 *             engine always wins — the canvas floats and the debug zones pin
 *             `FADE` / `HAZE` on purpose, so those call sites stay untouched.
 * @param style explicit override of the selected tier (the debug page's
 *             three-tier comparison). Ignored when [engine] is set.
 */
@Composable
fun GlassSurface(
    backdrop: GlassBackdrop,
    engine: GlassEngine? = null,
    modifier: Modifier = Modifier,
    corner: Dp = GlassTokens.CapsuleCorner,
    kind: SurfaceKind = SurfaceKind.CARD,
    style: MaterialStyle? = null,
    /** Overrides the palette's `blurTint` (the debug page compares tints). */
    tint: Color? = null,
    /** Overrides the hairline colour (e.g. a clearly visible input-box edge). */
    edgeColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalChePalette.current
    val shape = RoundedCornerShape(corner)
    val advanced = AppearancePrefs.advancedMaterial
    val elevated = kind == SurfaceKind.ELEVATED

    // P4 (1.3.107): the runtime quality level (auto-downgrade) scales the tier's own
    // params instead of replacing them, so the user's tuning is preserved.
    val quality = MaterialQuality.level

    // null engine = follow the global tier (PLAIN/FROSTED -> Haze, GLASS -> Backdrop);
    // the master switch (advancedMaterial=false) forces FADE no matter the tier.
    val selectedStyle = style ?: AppearancePrefs.selectedMaterialStyle()
    val baseParams = AppearancePrefs.materialParams(selectedStyle)
    val params = if (quality >= 1) {
        baseParams.copy(
            blurDp = baseParams.blurDp * MaterialQuality.blurScale(),
            noise = if (MaterialQuality.noiseEnabled()) baseParams.noise else 0f,
        )
    } else {
        baseParams
    }
    val resolvedEngine = engine ?: when {
        !advanced -> GlassEngine.FADE
        quality >= 3 -> GlassEngine.FADE
        quality >= 2 && selectedStyle == MaterialStyle.GLASS -> GlassEngine.HAZE
        selectedStyle == MaterialStyle.GLASS -> GlassEngine.GLASS
        else -> GlassEngine.HAZE
    }
    val useGlass = elevated && advanced && resolvedEngine == GlassEngine.GLASS
    val useBlur = elevated && advanced && resolvedEngine != GlassEngine.FADE &&
        resolvedEngine != GlassEngine.GLASS

    val fill = if (elevated) palette.barTint else palette.cardSurface
    // 膜厚 = a multiplier on the palette tint's own alpha, so 1.0 == today's look.
    val baseTint = tint ?: palette.blurTint
    val effectiveTint = baseTint.copy(alpha = (baseTint.alpha * params.tintAlpha).coerceIn(0f, 1f))
    val borderColor = edgeColor ?: if (elevated) palette.barBorder else palette.glassBorder

    val surface: Modifier = when {
        useGlass -> Modifier
            .clip(shape)
            .drawBackdrop(
                backdrop = backdrop.liquid,
                shape = { shape },
                effects = {
                    blur(params.blurDp.toPx())
                    if (params.refractionDp > 0.dp) {
                        lens(
                            refractionHeight = params.refractionDp.toPx(),
                            refractionAmount = params.refractionDp.toPx() * 0.5f,
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    }
                    if (params.vibrancy != 1f) {
                        colorControls(saturation = params.vibrancy)
                    }
                },
                highlight = if (params.highlight > 0f) {
                    { Highlight(width = 1.dp, blurRadius = 0.5.dp, alpha = params.highlight) }
                } else {
                    null
                },
                // The call sites already draw their own drop shadow; the glass
                // effect must not double it.
                shadow = null,
                innerShadow = null,
                onDrawSurface = { drawRect(effectiveTint) },
            )
            .border(GlassTokens.StrokeWidth, borderColor, shape)

        useBlur -> Modifier
            .clip(shape)
            // 1.3.113: the old `veil` parameter (a page-local VeilSource a top bar
            // could sample) was never passed by any call site — pages use
            // `glassPageSource` + their own backdrop now, so this is always the
            // backdrop's own Haze state.
            .hazeEffect(state = backdrop.haze) {
                blurRadius = params.blurDp
                noiseFactor = params.noise
            }
            // Neutral, slightly opaque tint: a very thin one lets the
            // background's colour blobs bleed through and the glass muddies.
            .background(effectiveTint)
            .border(GlassTokens.StrokeWidth, borderColor, shape)

        else -> Modifier
            .clip(shape)
            .background(fill)
            .border(GlassTokens.StrokeWidth, borderColor, shape)
    }

    Box(
        modifier = modifier.then(surface),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * 1.3.114: a **free-standing liquid-glass shape** — the Coolapk-style selection pill
 * on the bottom nav bar.
 *
 * [GlassSurface] can only paint a rounded rectangle it owns the whole subtree of;
 * the nav pill is a small capsule that moves inside another surface, so it needs the
 * same `drawBackdrop` + `lens` recipe applied to its own shape. The parameters come
 * from the material tier ([GlassTokens]-independent on purpose: the caller decides
 * whether the tier allows the real effect).
 *
 * `lens` is what makes it read as *liquid*: it magnifies and bends what is behind the
 * rim, with chromatic aberration, exactly like the glass in the reference. Callers
 * that cannot afford a per-frame sample pass `refractionDp = 0.dp` and get a plain
 * tinted pill from the same code path.
 */
fun Modifier.liquidGlassShape(
    backdrop: GlassBackdrop,
    shape: Shape,
    blurDp: Dp,
    refractionDp: Dp,
    highlight: Float,
    tint: Color,
    /**
     * 1.3.115: how much of [refractionDp] becomes the rim displacement. The default
     * matches the big surfaces; the nav pill passes a larger value because a small
     * shape is all rim — there is no "middle" to hide a gentle bend.
     */
    refractionAmountScale: Float = 0.6f,
    /**
     * 1.3.115: saturation boost inside the glass. It makes the chromatic aberration at
     * the rim obvious even when the content behind is a flat pastel (the bend of a
     * near-white card is normally invisible).
     */
    vibrancy: Float = 1f,
): Modifier = drawBackdrop(
    backdrop = backdrop.liquid,
    shape = { shape },
    effects = {
        if (blurDp > 0.dp) blur(blurDp.toPx())
        if (refractionDp > 0.dp) {
            lens(
                refractionHeight = refractionDp.toPx(),
                refractionAmount = refractionDp.toPx() * refractionAmountScale,
                depthEffect = true,
                chromaticAberration = true,
            )
        }
        if (vibrancy != 1f) colorControls(saturation = vibrancy)
    },
    highlight = if (highlight > 0f) {
        { Highlight(width = 1.dp, blurRadius = 0.5.dp, alpha = highlight) }
    } else {
        null
    },
    shadow = null,
    innerShadow = null,
    onDrawSurface = { drawRect(tint) },
)

/**
 * Page-local sample source for a page's own floating controls (top bar / input bar /
 * chips). Those live **inside** the shell's content source, so they cannot read the
 * shell [GlassBackdrop] directly (Haze / Backdrop refuse to sample a layer that
 * contains themselves). The page marks its scroll content with this and gives its
 * controls a page-local [GlassBackdrop]; only Haze + the Backdrop layer are recorded
 * here (a page never uses the Miuix engine).
 */
fun Modifier.glassPageSource(backdrop: GlassBackdrop): Modifier = this
    .hazeSource(backdrop.haze)
    .liquidBackdrop(backdrop.liquid)

/**
 * Progressive blur veil — the content underneath dissolves into blur instead of
 * being cut by a hard edge (same idea as OriginOS "soft" translucency).
 * Only the top of the band is blurred; intensity falls to zero at the bottom.
 *
 * Haze requires the effect to be a **sibling** of what it samples: a `hazeEffect`
 * inside its own `hazeSource` subtree samples a layer that already contains itself
 * and Haze then draws nothing (verified on device: the veil node was laid out
 * correctly but the content underneath stayed perfectly sharp). So the page feeds
 * [backdrop]'s Haze state with `glassPageSource` and puts this band next to it.
 */
@Composable
fun ProgressiveTopVeil(
    backdrop: GlassBackdrop,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    if (!AppearancePrefs.advancedMaterial) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .hazeEffect(state = backdrop.haze) {
                blurRadius = GlassTokens.VeilBlurRadius
                noiseFactor = 0f
                progressive = HazeProgressive.verticalGradient(
                    startIntensity = 1f,
                    endIntensity = 0f,
                )
            },
    )
}
