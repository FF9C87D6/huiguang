package com.huiguang.mindmap.ui.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.huiguang.mindmap.util.AppPlatform

/**
 * P4 (1.3.107): runtime auto-downgrade for the material, so a heavy screen never
 * turns into a slideshow.
 *
 * The plan (`07` §7.8) says: 30 consecutive frames slower than 24 ms → blur ×0.7 →
 * noise off → GLASS drops to FROSTED; after ~2 s of healthy frames step back up one
 * level at a time.
 *
 * The level is global (one value for the whole app); [GlassSurface] reads it and
 * scales the blur / swaps the engine. Transitions are written to the app log so the
 * 诊断 page can prove the downgrade happened.
 */
object MaterialQuality {

    /** 0 = full, 1 = blur ×0.7 + no noise, 2 = no liquid glass, 3 = flat (no sampling). */
    var level by mutableIntStateOf(0)
        private set

    private const val SLOW_FRAME_NANOS = 24_000_000L
    private const val SLOW_STREAK_TO_DROP = 30
    private const val GOOD_STREAK_TO_RAISE = 120 // ~2 s at 60 fps
    private const val BLUR_SCALE = 0.7f

    private var slowStreak = 0
    private var goodStreak = 0
    private var raisedAtNanos = 0L
    private var lastFrameNanos = 0L

    /** Called once per frame from the shell. Cheap: two counters and one compare. */
    fun noteFrame(frameNanos: Long) {
        val previous = lastFrameNanos
        lastFrameNanos = frameNanos
        if (previous != 0L) {
            val delta = frameNanos - previous
            if (delta > SLOW_FRAME_NANOS) {
                slowStreak += 1
                goodStreak = 0
                if (slowStreak >= SLOW_STREAK_TO_DROP) {
                    slowStreak = 0
                    drop(reason = "连续 $SLOW_STREAK_TO_DROP 帧 > ${SLOW_FRAME_NANOS / 1_000_000}ms（本帧 ${delta / 1_000_000}ms）")
                }
            } else {
                slowStreak = 0
                goodStreak += 1
                if (level > 0 && goodStreak >= GOOD_STREAK_TO_RAISE &&
                    frameNanos - raisedAtNanos > 5_000_000_000L
                ) {
                    goodStreak = 0
                    raisedAtNanos = frameNanos
                    raise()
                }
            }
        }
    }

    /** The blur multiplier this level applies to the tier's own blur. */
    fun blurScale(): Float = if (level >= 1) BLUR_SCALE else 1f

    /** Noise is the first thing to go: it is per-pixel work with no visual payoff. */
    fun noiseEnabled(): Boolean = level == 0

    private fun drop(reason: String) {
        val next = (level + 1).coerceAtMost(3)
        if (next == level) return
        level = next
        raisedAtNanos = lastFrameNanos
        AppPlatform.current.log("材质", "自动降级 → L$next（$reason）")
    }

    private fun raise() {
        val next = (level - 1).coerceAtLeast(0)
        if (next == level) return
        level = next
        AppPlatform.current.log("材质", "自动回升 → L$next（连续 ${GOOD_STREAK_TO_RAISE} 帧正常）")
    }

    /** Used by the debug page / tests to start from a clean slate. */
    fun reset() {
        level = 0
        slowStreak = 0
        goodStreak = 0
        raisedAtNanos = 0L
        lastFrameNanos = 0L
    }
}
