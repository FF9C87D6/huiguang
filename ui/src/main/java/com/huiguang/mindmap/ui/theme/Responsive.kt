package com.huiguang.mindmap.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class WindowClass { Compact, Medium, Expanded }

/**
 * One responsive spec for the whole app. Every screen reads from [LocalCheLayout]
 * instead of hard-coding dp, so a new device class never needs per-device editing.
 *
 * Alignment invariants (why numbers are derived, not chosen):
 *  1. sidebar left edge == nav capsule left edge == [gutter]
 *  2. sidebar width == nav capsule width == [sidebarWidth]
 *  3. sidebar bottom edge sits [bottomReserved] above the screen bottom,
 *     i.e. exactly above the floating bar
 *  4. FAB right edge == [gutter]
 *  5. grid starts at sidebar right + [gutter]
 *
 * 1.3.113: the old `fontScale` field (1.0 / 1.06 / 1.12 by window class) was removed.
 * No page ever read it — type comes from `Hyper.Type`, which is the same on every
 * window class. If breakpoint-scaled type is ever wanted, add a `LocalCheType`
 * composition local there instead of parking another unused float here.
 */
data class CheLayout(
    val windowClass: WindowClass,
    val gutter: Dp,
    val sidebarWidth: Dp,
    val navHeight: Dp,
    val fabSize: Dp,
    val buttonSize: Dp,
    val iconSize: Dp,
    val gridMin: Dp,
    val cardCorner: Dp,
    val avatarSize: Dp,
    val windowWidth: Dp,
) {
    /** Compact windows float the sidebar above content; wider ones dock it. */
    /**
     * Only truly wide windows dock the sidebar. Split-screen on a 12" tablet lands
     * in Medium (600–899dp) and must float instead of pushing the content.
     */
    val sidebarOverlays: Boolean get() = windowClass != WindowClass.Expanded

    /** Never let the floating sidebar eat the whole window (split screen). */
    val drawerWidth: Dp get() = minOf(sidebarWidth, windowWidth * 0.80f)

    /** Space consumed by the floating bar plus its margins. */
    val bottomReserved: Dp get() = navHeight + gutter + 8.dp

    /** Extra scroll padding so the last row can clear the bar. */
    val gridBottomPadding: Dp get() = bottomReserved + 24.dp

    val isExpanded: Boolean get() = windowClass == WindowClass.Expanded
    val isCompact: Boolean get() = windowClass == WindowClass.Compact

    /**
     * P9-2: width of the docked outline column in the Expanded editor. Derived from
     * the window, not a device: a 900dp window still leaves the canvas usable, and a
     * 1600dp window does not let the pane grow into a second page.
     */
    val outlinePaneWidth: Dp
        get() = minOf(sidebarWidth + 32.dp, windowWidth * 0.38f, 360.dp)
}

/**
 * Breakpoints follow Material window size classes, with tablet tuning on top:
 *  - Compact  (<600dp):  phone, one-hand; sidebar becomes a drawer
 *  - Medium   (600–899): small tablet / foldable / phone landscape; sidebar persistent
 *  - Expanded (>=900dp): 12" tablets; wider gutters, larger cards and type
 *
 * Foldable hinge (`WindowLayoutInfo`) is intentionally not handled yet: the layout
 * only sees window width, so a fold that splits the canvas is a P9 follow-up.
 */
fun layoutFor(width: Dp): CheLayout = when {
    width < 600.dp -> CheLayout(
        windowClass = WindowClass.Compact,
        gutter = 20.dp,
        sidebarWidth = 230.dp,
        navHeight = 56.dp,
        fabSize = 56.dp,
        buttonSize = 44.dp,
        iconSize = 22.dp,
        
        // 140dp instead of 160 so a 360dp phone (360 − 2×20 gutter = 320dp) gets
        // two columns instead of one; 320dp phones stay at one, which is correct.
        gridMin = 140.dp,
        cardCorner = 22.dp,
        avatarSize = 36.dp,
        windowWidth = width,
    )

    width < 900.dp -> CheLayout(
        windowClass = WindowClass.Medium,
        gutter = 24.dp,
        sidebarWidth = 260.dp,
        navHeight = 56.dp,
        fabSize = 56.dp,
        buttonSize = 44.dp,
        iconSize = 22.dp,
        gridMin = 190.dp,
        cardCorner = 24.dp,
        avatarSize = 40.dp,
        windowWidth = width,
    )

    else -> CheLayout(
        windowClass = WindowClass.Expanded,
        gutter = 28.dp,
        sidebarWidth = 300.dp,
        navHeight = 60.dp,
        fabSize = 60.dp,
        buttonSize = 48.dp,
        iconSize = 24.dp,
        gridMin = 220.dp,
        cardCorner = 26.dp,
        avatarSize = 44.dp,
        windowWidth = width,
    )
}

val LocalCheLayout = staticCompositionLocalOf { layoutFor(360.dp) }
