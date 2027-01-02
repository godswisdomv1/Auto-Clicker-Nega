package com.zdmgold.autoclickernega.core.vision

import kotlin.math.sqrt

/** Whether a cut-out has anything in it to look for. The matcher cannot find a picture of one flat colour. */
object PictureCheck {
    private const val FLAT_STD = 1.5
    private const val RED = 299
    private const val GREEN = 587
    private const val BLUE = 114
    private const val WEIGHT = 1000
    private const val CHANNEL = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8

    fun isBlank(argb: IntArray): Boolean {
        if (argb.isEmpty()) return true
        var sum = 0.0
        var squares = 0.0
        for (pixel in argb) {
            val red = pixel shr RED_SHIFT and CHANNEL
            val green = pixel shr GREEN_SHIFT and CHANNEL
            val blue = pixel and CHANNEL
            val grey = (red * RED + green * GREEN + blue * BLUE) / WEIGHT
            sum += grey
            squares += grey.toDouble() * grey
        }
        val mean = sum / argb.size
        return sqrt((squares / argb.size - mean * mean).coerceAtLeast(0.0)) < FLAT_STD
    }
}
