package com.zdmgold.autoclickernega.core.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureCheckTest {
    private val dark = 0xFF0B0D10.toInt()
    private val light = 0xFFF2F4F7.toInt()

    @Test
    fun oneFlatColourIsBlank() {
        assertTrue(PictureCheck.isBlank(IntArray(400) { dark }))
        assertTrue(PictureCheck.isBlank(IntArray(0)))
    }

    @Test
    fun anythingWithDetailIsNot() {
        assertFalse(PictureCheck.isBlank(IntArray(400) { if (it % 20 == 0) light else dark }))
    }
}
