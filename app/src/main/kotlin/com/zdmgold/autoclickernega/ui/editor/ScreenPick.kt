package com.zdmgold.autoclickernega.ui.editor

import com.zdmgold.autoclickernega.core.model.Condition
import com.zdmgold.autoclickernega.core.model.Point
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.script.CoordinateScaler

/** A box drawn on the live screen for one condition. [target] names that condition; [device] is the screen drawn on. */
class ScreenPick(
    val target: String,
    val box: Rect,
    val png: ByteArray,
    val device: ScreenSpec,
)

/**
 * Puts a box drawn on the screen into a condition, in the coordinates of the script's own screen. A colour
 * condition takes the middle of the box as its point and [rgb] as its colour; the others search inside the box.
 */
fun applyPick(
    condition: Condition,
    box: Rect,
    rgb: Int?,
    device: ScreenSpec,
    script: ScreenSpec,
): Condition {
    val area = CoordinateScaler.scale(box, device, script)
    return when (condition) {
        is Condition.Image -> {
            condition.copy(region = area)
        }

        is Condition.Text -> {
            condition.copy(region = area)
        }

        is Condition.Number -> {
            condition.copy(region = area)
        }

        is Condition.Color -> {
            val middle = Point((box.l + box.r) / 2, (box.t + box.b) / 2)
            condition.copy(
                point = CoordinateScaler.scale(middle, device, script),
                rgb = rgb ?: condition.rgb,
                region = null,
            )
        }

        is Condition.Timer, is Condition.Counter -> {
            condition
        }
    }
}
