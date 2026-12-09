package com.zdmgold.autoclickernega.core.vision

/**
 * Catches frames that cannot be trusted. Matching against one could make a "not found" condition pass, and so make a
 * tap on a screen that was never really seen.
 *
 * A screen showing protected content comes back from the system in one of two shapes. Sometimes it is one flat
 * colour. More often the protected window is blacked out but the system bars around it are drawn, so the frame is
 * not flat at all, only almost entirely pure black. Both are unreadable.
 */
object FrameSanity {
    /** How much of the screen's height must be pure black rows before the frame counts as blacked out. */
    private const val MASKED_ROW_SHARE = 0.85

    fun isBlank(f: Frame): Boolean {
        val first = f.px[0]
        for (b in f.px) if (b != first) return false
        return true
    }

    /**
     * True when nearly every row of the frame is pure black. Real screens, dark ones included, keep some content in
     * most rows, while a blacked-out window leaves only the system bars.
     */
    fun isMasked(f: Frame): Boolean {
        var blackRows = 0
        for (y in 0 until f.h) {
            val base = y * f.w
            var black = true
            for (x in 0 until f.w) {
                if (f.px[base + x].toInt() != 0) {
                    black = false
                    break
                }
            }
            if (black) blackRows++
        }
        return blackRows >= f.h * MASKED_ROW_SHARE
    }

    /** A frame that cannot be trusted for either reason. */
    fun isUnreadable(f: Frame): Boolean = isBlank(f) || isMasked(f)
}
