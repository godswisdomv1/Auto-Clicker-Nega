package com.zdmgold.autoclickernega.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The helper the screen tests use must really apply the look, or their dark and large runs mean nothing. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TestLookTest {
    @get:Rule
    val rule = createComposeRule()

    private fun seen(
        dark: Boolean,
        fontScale: Float,
    ): Pair<Color, Float> {
        var background = Color.Unspecified
        var scale = 0f
        rule.setContent {
            TestLook(dark, fontScale) {
                background = NegaTheme.colors.bgPrimary
                scale = LocalDensity.current.fontScale
            }
        }
        rule.waitForIdle()
        return background to scale
    }

    @Test
    fun theLightLookIsLightAtNormalSize() {
        val (background, scale) = seen(dark = false, fontScale = 1f)
        assertTrue(background.luminance() > 0.8f)
        assertEquals(1f, scale, 0.001f)
    }

    @Test
    fun theDarkLookIsDark() {
        val (background, _) = seen(dark = true, fontScale = 1f)
        assertTrue(background.luminance() < 0.1f)
    }

    @Test
    fun theLargeFontReachesTheContent() {
        val (_, scale) = seen(dark = false, fontScale = 2f)
        assertEquals(2f, scale, 0.001f)
    }
}
