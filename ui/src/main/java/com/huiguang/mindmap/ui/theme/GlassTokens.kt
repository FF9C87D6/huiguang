package com.huiguang.mindmap.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Resolved palette for one theme. */
data class ChePalette(
    val background: Color,
    val blobBlue: Color,
    val blobTeal: Color,
    val blobViolet: Color,
    val glassFill: Color,
    val glassFillStrong: Color,
    val glassBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentAlt: Color,
    val warn: Color,
    val danger: Color,
    val fallback: Color,
    val cardSurface: Color,
    val barTint: Color,
    /**
     * Colour laid over a blurred surface. More neutral and more opaque than
     * [barTint] on purpose: a very thin tint lets the mesh's blue/teal/pink blobs
     * bleed through and the glass turns muddy instead of frosted.
     */
    val blurTint: Color,
    val barBorder: Color,
    val selectedPill: Color,
)

/**
 * P5-3: the three shipped colour themes, plus 1.3.133's [CUSTOM]. A theme swaps
 * **only** the accent and the three mesh blob colours; background, surfaces and text
 * stay untouched, so contrast is never at the mercy of the theme. Each theme carries
 * a light and a dark accent — one value cannot read on both a white and a near-black
 * surface.
 *
 * [CUSTOM] keeps no colours of its own: it delegates to [CustomThemeColors], which
 * reads the four user slots stored in `AppearancePrefs` (0 = 留空 ⇒ fall back to the
 * accent). That keeps every existing `selectedColorTheme().accent(dark)` call site
 * working — the theme is still the only switch, the slots are its inputs.
 *
 * The enum lives here, next to the palettes, because this file is the only source
 * of colour.
 */
enum class ColorTheme(val index: Int, val label: String) {
    CHE_BLUE(0, "绘光蓝"),
    CELADON(1, "青瓷"),
    INK_VIOLET(2, "墨紫"),
    CUSTOM(3, "自定义");

    fun accent(dark: Boolean): Color = when (this) {
        CHE_BLUE -> if (dark) Color(0xFF6EA8FE) else Color(0xFF3D7BEA)
        CELADON -> if (dark) Color(0xFF5FD3B8) else Color(0xFF0F9480)
        INK_VIOLET -> if (dark) Color(0xFFB39CFF) else Color(0xFF6E4FD8)
        CUSTOM -> CustomThemeColors.accent(dark)
    }

    fun accentAlt(dark: Boolean): Color = when (this) {
        CHE_BLUE -> if (dark) Color(0xFF58D6C0) else Color(0xFF12A58C)
        CELADON -> if (dark) Color(0xFF8FCBFF) else Color(0xFF3A6FD0)
        INK_VIOLET -> if (dark) Color(0xFFFF9EC4) else Color(0xFFC43D7E)
        CUSTOM -> CustomThemeColors.accentAlt(dark)
    }

    /** Mesh blobs in draw order (blue-ish / teal-ish / violet-ish; names kept for history). */
    fun blobs(dark: Boolean): List<Color> = when (this) {
        CHE_BLUE -> if (dark) listOf(
            Color(0xFF1E4E8C).copy(alpha = 0.45f),
            Color(0xFF12705E).copy(alpha = 0.40f),
            Color(0xFF3A2A5E).copy(alpha = 0.35f),
        ) else listOf(
            Color(0xFFBFD6FF).copy(alpha = 0.55f),
            Color(0xFFC7F0E5).copy(alpha = 0.55f),
            Color(0xFFFFE1E8).copy(alpha = 0.55f),
        )

        CELADON -> if (dark) listOf(
            Color(0xFF14584A).copy(alpha = 0.48f),
            Color(0xFF1B4E66).copy(alpha = 0.38f),
            Color(0xFF2C5A44).copy(alpha = 0.32f),
        ) else listOf(
            Color(0xFFC9F2E6).copy(alpha = 0.55f),
            Color(0xFFD8EDF4).copy(alpha = 0.52f),
            Color(0xFFE9F2E0).copy(alpha = 0.50f),
        )

        INK_VIOLET -> if (dark) listOf(
            Color(0xFF3C2A66).copy(alpha = 0.48f),
            Color(0xFF4B2452).copy(alpha = 0.40f),
            Color(0xFF25305F).copy(alpha = 0.35f),
        ) else listOf(
            Color(0xFFE3DAFF).copy(alpha = 0.55f),
            Color(0xFFF5DBF0).copy(alpha = 0.52f),
            Color(0xFFDDE4FF).copy(alpha = 0.50f),
        )

        // 1.3.133: the user's four slots (blank ones reuse the accent).
        CUSTOM -> CustomThemeColors.blobs(dark)
    }

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { CHE_BLUE }
    }
}

/**
 * Single source of visual constants. No other file may hard-code a dp / sp / color.
 * Legacy members at the top are still used by the stage-01 debug screen.
 */
object GlassTokens {

    // ---------- legacy (debug screen + stage 01 glass surface) ----------
    val Background = Color(0xFF0A0E14)
    val PanelBackground = Color(0xFF111620)
    val CardBackground = Color(0xFF171E29)
    val PrimaryText = Color(0xFFF2F5FA)
    val SecondaryText = Color(0xFFA7B0BE)
    val Accent = Color(0xFF6EA8FE)
    val Warning = Color(0xFFFFB35C)
    val Stroke = Color.White.copy(alpha = 0.18f)
    val SubtleStroke = Color.White.copy(alpha = 0.08f)
    val ScreenPadding = 16.dp
    val SectionSpacing = 24.dp
    val ItemSpacing = 10.dp
    val CardPadding = 12.dp
    val CapsulePadding = 20.dp
    val BackHorizontalPadding = 16.dp
    val BackVerticalPadding = 8.dp
    val TestHeight = 340.dp
    val CapsuleHeight = 64.dp
    val CapsuleWidthFraction = 0.82f
    val CapsuleCorner = 28.dp
    val PanelCorner = 24.dp
    val SampleCardCorner = 18.dp
    val CardCorner = 16.dp
    val SampleCardHeight = 64.dp
    val StrokeWidth = 1.dp
    val HazeBlurRadius = 24.dp

    /**
     * Veil blur is deliberately weaker than bar blur: a 1px stroke stays visible
     * only while radius is small, so a 24dp veil collapses into a uniform smear
     * with an abrupt end. 12dp keeps a monotonic falloff over the whole band.
     */
    val VeilBlurRadius = 12.dp
    val HazeNoise = 0.04f

    /**
     * Opacity of a blurred surface's own tint. `barTint` is 92–94% opaque, which
     * is right for the flat (FADE) material but hides the blur completely; a
     * frosted panel has to let most of the blurred backdrop through.
     */
    const val BlurTintAlpha = 0.52f
    val PageTitleSize = 22.sp
    val SectionTitleSize = 18.sp
    val BodySize = 15.sp
    val CaptionSize = 12.sp
    val UrlSize = 10.sp
    val UrlLineHeight = 14.sp
    val CapsuleLabelSize = 11.sp
    const val LongPressMillis = 3_000L
    const val SampleCardCount = 20
    const val ModelTimeoutSeconds = 15L
    const val EightGbModelBudgetBytes = 8L * 1024L * 1024L * 1024L

    // ---------- stage 02 design tokens ----------
    /**
     * Corner radii are **shared with the HyperOS language** since 0.53.0: a page
     * that has not been migrated yet still gets 24 / 28 / 32, so the app never
     * shows two different card radii side by side. Only [node] is local — a node
     * card is content, not a component, and the node style panel exposes its own
     * 8 / 18 / 28 options.
     */
    object Radius {
        val node = 18.dp
        val card = Hyper.Radius.card
        val panel = Hyper.Radius.panel
        val capsule = 28.dp
        val dialog = Hyper.Radius.dialog
        val dialogItem = Hyper.Radius.chip
        val chip = Hyper.Radius.chip
    }

    object Space {
        // T2 (1.3.142): merged into [Hyper.Space] — one source of truth for the
        // shared spacing scale. l / xl / screen now read Hyper's values (16 / 24 / 24),
        // so every page gets the canonical HyperOS rhythm. card / dialog stay local:
        // Hyper has no equivalent for card-inner / dialog-inner padding.
        val screen = Hyper.Space.screen
        val card = 16.dp
        val dialog = 24.dp
        val xs = Hyper.Space.xs
        val s = Hyper.Space.s
        val m = Hyper.Space.m
        val l = Hyper.Space.l
        val xl = Hyper.Space.xl
    }

    object Size {
        val topBarHeight = 52.dp
        val sidebarCollapsed = 64.dp
        val docCardHeight = 200.dp
        val gridGap = 16.dp
        val iconSm = 18.dp
        val iconMd = 22.dp
        val dialogMaxWidth = 560.dp
        /** Dialogs whose content is a few short rows read better narrow. */
        val menuMaxWidth = 300.dp
        val confirmMaxWidth = 420.dp
        val dialogActionHeight = 48.dp

        /** Floating style card (Xiaomi share-sheet shape) and its controls. */
        val styleCardMaxWidth = 600.dp
        val styleRowHeight = 40.dp
        val swatchSize = 32.dp

        /** "+N" chip on a collapsed node. */
        val collapsedBadge = 30.dp

        /** Stage 04 selection: ring sits [selectionRingInset] outside the card. */
        val selectionRingInset = 3.dp
        val selectionRingWidth = 2.dp

        /** The three floating "+" buttons around a selected node. */
        val nodeActionButton = 28.dp
        val nodeActionGap = 10.dp
        val nodeActionIcon = 16.dp

        /** Stage 03 round 4: bottom-right minimap (the button, then the expanded card). */
        val minimapButton = 44.dp
        val minimapWidth = 168.dp
        val minimapHeight = 116.dp

        /**
         * Drop-target halo. Wider than the selection ring on purpose: while dragging,
         * the card under the finger covers the target, so the glow has to stick out
         * past the dragged card to be readable.
         */
        val nodeHoverInset = 8.dp

        /** Outline view (P5-1): 44dp rows, 20dp per level, 6dp dot, 3dp bar. */
        val outlineRow = 44.dp
        val outlineIndent = 20.dp
        val outlineBar = 3.dp
        val outlineDot = 6.dp
        val outlineIcon = 18.dp
        val outlineBottom = 32.dp

        /** 导图 / 大纲 segmented capsule in the editor header. */
        val editorToggleHeight = 32.dp
        val editorToggleCell = 62.dp
    }

    object Font {
        val pageTitle = 22.sp
        val cardTitle = 17.sp
        val node = 15.sp
        val body = 15.sp
        val button = 15.sp
        val caption = 13.sp
        val large = 18.sp
        val micro = 11.sp
    }

    object Motion {
        const val fast = 180
        const val dialog = 220
        const val press = 100

        /** Micro-interactions: selection ring growth, the "+" buttons popping out. */
        const val micro = 140


        /**
         * One-shot transition: home card -> editor, and back.
         *
         * One duration for both directions on purpose: the exit used to be a shorter,
         * accelerate-out curve (`heroOut = 300` + FastOutLinearIn), which read as
         * "nothing, then a sudden burst, then a hard stop". Fly out with the same
         * decelerate curve as flying in, so it settles into the card instead.
         */
        const val hero = 340

        /** N2: a top-level page switch slides horizontally for this long. */
        const val pageSlide = 220

        /** Travel distance of a page switch: the new page rises this much. */
        val pageRise = 8.dp


        /** How far a node's "+" button travels out of the ring edge when it appears. */
        val nodeButtonTravel = 6.dp
    }

    /**
     * HyperOS (澎湃) design language — the six token groups, defined 2026-12-05.
     *
     * **Status 1.3.113: every page uses these.** The migration finished at 1.3.88
     * (settings → home → dialogs/AI → editor overlays); the classes above
     * ([palette] / [Radius] / [Space] / [Font] / [Motion]) are the *older* layer.
     * They stay for the pages that have not been re-tokenised (canvas overlays, the
     * veil, the debug page), but a new surface should read `Hyper.*`, and `Size` /
     * `Space` / `Radius` / `Font` must not grow new entries.
     *
     * 1.3.113 cleanup: twelve fields that no caller ever read were deleted from the
     * old layer (`Size.floatingBar*` / `navItemHeight` / `sidebarWidth` / `fab` /
     * `gridMin` / `dialogOptionHeight` / `styleSheetHeight`, `Radius.thumb`,
     * `Font.bigTitle`, `Motion.dropSettle` / `drawerSlide`). Widths/heights that a
     * page needs at runtime come from `CheLayout`, not from here.
     *
     * Rules of the language, so a page rewrite cannot drift:
     * - one accent (the blue), only on switches / selection / primary buttons;
     * - almost no shadow: separation comes from a background step + 1px border;
     * - big radii, generous line height, quiet type.
     */
    object Hyper {
        object Radius {
            val card = 24.dp
            val panel = 28.dp
            val dialog = 32.dp
            val chip = 16.dp
            val thumb = 16.dp
        }

        object Space {
            val xs = 4.dp
            val s = 8.dp
            val m = 12.dp
            val l = 16.dp
            val xl = 24.dp
            val xxl = 32.dp
            val screen = 24.dp
        }

        object Type {
            val bigTitle = 20.sp
            val title = 17.sp
            val body = 15.sp
            val caption = 13.sp
            val micro = 12.sp

            /** N9: the initial letter drawn inside the empty avatar. */
            val avatarInitial = 22.sp

            /**
             * U5 OOBE: the one large line per onboarding page. Bigger than any page
             * title on purpose — the guide has a single message per screen, no list
             * chrome around it.
             */
            val hero = 30.sp

            /** U5 OOBE: the brand wordmark on the first page (「绘光」). */
            val wordmark = 40.sp
        }

        object Stroke {
            /** Everything is separated by a hairline, never by a shadow. */
            val hairline = 1.dp
        }

        object Size {
            /** Grouped list row: the HyperOS core component. */
            val row = 56.dp
            val rowIcon = 20.dp
            val chevron = 16.dp

            /** Home: the top bar is deliberately smaller than the old 52dp one. */
            val topBar = 44.dp
            val barButton = 36.dp
            val searchHeight = 36.dp

            /**
             * Home sidebar: one row height for every row — nav *and* folders.
             * 1.3.121 removed `folderRow = 40.dp`: a shorter folder row plus a smaller
             * type made the folder list read as a second, lesser list.
             */
            val sidebarRow = 44.dp

            /** Library card: padding + preview band height. */
            val cardPadding = 12.dp
            val docThumb = 118.dp

            /** Empty library: illustration + primary button. */
            val emptyArt = 72.dp
            val emptyArtIcon = 28.dp
            val button = 44.dp

            /** Settings P5-3: palette dots (ring + dot) and the template preview band. */
            val themeDotRing = 26.dp
            val themeDot = 18.dp
            val themeDotStroke = 1.5.dp
            val templatePreview = 64.dp

            /** N9 本地名片: the round avatar in the settings card. */
            val avatar = 56.dp
        }

        object Elevation {
            /** HyperOS: no drop shadows at all. */
            val none = 0.dp
        }

        /** One 6-value colour set per theme. Background step + border do the layering. */
        data class Tones(
            val background: Color,
            val cardSurface: Color,
            val barTint: Color,
            val border: Color,
            val textPrimary: Color,
            val textSecondary: Color,
            val textTertiary: Color,
            val accent: Color,
            /** Accent at switch / selection fill strength. */
            val accentSubtle: Color,
            val danger: Color,
        )
        /** Foreground on an accent-filled button. */
        val onAccent = Color(0xFFFFFFFF)

        val light = Tones(
            background = Color(0xFFF7F8FA),
            cardSurface = Color(0xFFFFFFFF),
            barTint = Color(0xFFFFFFFF),
            border = Color.Black.copy(alpha = 0.06f),
            textPrimary = Color(0xFF101418),
            textSecondary = Color(0xFF101418).copy(alpha = 0.60f),
            textTertiary = Color(0xFF101418).copy(alpha = 0.38f),
            accent = Color(0xFF3482FF),
            accentSubtle = Color(0xFF3482FF).copy(alpha = 0.12f),
            danger = Color(0xFFE5484D),
        )

        val dark = Tones(
            background = Color(0xFF0E0F12),
            cardSurface = Color(0xFF1A1B1E),
            barTint = Color(0xFF1F2023),
            border = Color.White.copy(alpha = 0.08f),
            textPrimary = Color(0xFFF2F4F8),
            textSecondary = Color(0xFFF2F4F8).copy(alpha = 0.60f),
            textTertiary = Color(0xFFF2F4F8).copy(alpha = 0.38f),
            accent = Color(0xFF3482FF),
            accentSubtle = Color(0xFF3482FF).copy(alpha = 0.16f),
            danger = Color(0xFFFF6B6B),
        )

        /**
         * Hyper tones for one mode, with the selected [ColorTheme]'s accent.
         * Everything else in the surface stack is theme-independent on purpose.
         */
        fun tones(
            isDark: Boolean,
            accent: Color = if (isDark) dark.accent else light.accent,
        ): Tones {
            val base = if (isDark) dark else light
            return base.copy(
                accent = accent,
                accentSubtle = accent.copy(alpha = if (isDark) 0.16f else 0.12f),
            )
        }
    }

    // ---------- palettes ----------
    private val darkPalette = ChePalette(
        background = Color(0xFF0A0E14),
        blobBlue = Color(0xFF1E4E8C).copy(alpha = 0.45f),
        blobTeal = Color(0xFF12705E).copy(alpha = 0.40f),
        blobViolet = Color(0xFF3A2A5E).copy(alpha = 0.35f),
        glassFill = Color.White.copy(alpha = 0.06f),
        glassFillStrong = Color.White.copy(alpha = 0.10f),
        glassBorder = Color.White.copy(alpha = 0.18f),
        textPrimary = Color(0xFFF2F5FA),
        textSecondary = Color(0xFFF2F5FA).copy(alpha = 0.62f),
        textTertiary = Color(0xFFF2F5FA).copy(alpha = 0.38f),
        accent = Color(0xFF6EA8FE),
        accentAlt = Color(0xFF58D6C0),
        warn = Color(0xFFFFB35C),
        danger = Color(0xFFFF6B7A),
        fallback = Color(0xFF111620),
        cardSurface = Color(0xFF15151A),
        barTint = Color(0xFF1C1C1E).copy(alpha = 0.94f),
        // Neutral smoke, slightly translucent: the blur stays readable and the
        // background's colour blobs do not tint the whole control.
        blurTint = Color(0xFF17181B).copy(alpha = 0.68f),
        barBorder = Color.White.copy(alpha = 0.10f),
        selectedPill = Color.White.copy(alpha = 0.14f),
    )

    private val lightPalette = ChePalette(
        background = Color(0xFFF3F6FB),
        blobBlue = Color(0xFFBFD6FF).copy(alpha = 0.55f),
        blobTeal = Color(0xFFC7F0E5).copy(alpha = 0.55f),
        blobViolet = Color(0xFFFFE1E8).copy(alpha = 0.55f),
        glassFill = Color.White.copy(alpha = 0.62f),
        glassFillStrong = Color.White.copy(alpha = 0.78f),
        glassBorder = Color.White.copy(alpha = 0.70f),
        textPrimary = Color(0xFF10151C),
        textSecondary = Color(0xFF10151C).copy(alpha = 0.62f),
        textTertiary = Color(0xFF10151C).copy(alpha = 0.38f),
        accent = Color(0xFF3D7BEA),
        accentAlt = Color(0xFF12A58C),
        warn = Color(0xFFB26A00),
        danger = Color(0xFFD33B4C),
        fallback = Color.White.copy(alpha = 0.90f),
        cardSurface = Color(0xFFFFFFFF),
        barTint = Color.White.copy(alpha = 0.92f),
        // Warm-neutral white rather than pure white: pure white over the blue-ish
        // mesh reads as a cold grey plate.
        blurTint = Color(0xFFFDFDFE).copy(alpha = 0.76f),
        barBorder = Color.Black.copy(alpha = 0.06f),
        selectedPill = Color.Black.copy(alpha = 0.06f),
    )

    /**
     * Fixed node swatches. [NodeStyle] stores an **index** into this list, so the
     * order must not change without migrating stored documents.
     */
    val nodeSwatches = listOf(
        Color(0xFF5B9CF6), // 1 蓝
        Color(0xFF38C6A8), // 2 青
        Color(0xFF9B8CF6), // 3 紫
        Color(0xFFF07CA0), // 4 粉
        Color(0xFFF5A34B), // 5 橙
        Color(0xFFE8C547), // 6 黄
        Color(0xFF7BC96F), // 7 绿
        Color(0xFF8A93A6), // 8 灰
    )

    fun swatch(index: Int?): Color? = index?.let { nodeSwatches.getOrNull(it) }

    /**
     * Palette for one mode, with [theme]'s accent and mesh blobs. The default theme
     * resolves to the exact colours the app shipped before P5-3.
     */
    fun palette(dark: Boolean, theme: ColorTheme = ColorTheme.CHE_BLUE): ChePalette {
        val base = if (dark) darkPalette else lightPalette
        val blobs = theme.blobs(dark)
        return base.copy(
            accent = theme.accent(dark),
            accentAlt = theme.accentAlt(dark),
            blobBlue = blobs[0],
            blobTeal = blobs[1],
            blobViolet = blobs[2],
        )
    }

    fun frostBrush(p: ChePalette): Brush = Brush.verticalGradient(
        listOf(p.glassFillStrong, p.glassFill),
    )
}

