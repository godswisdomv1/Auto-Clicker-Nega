package com.zdmgold.autoclickernega.ui.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Every Editor screen test again in dark mode. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class EditorScreenDarkUiTest : EditorScreenUiTest() {
    override val dark = true
}

/** Every Editor screen test again with the font at 200%. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class EditorScreenLargeFontUiTest : EditorScreenUiTest() {
    override val fontScale = 2f
}

/** Dark mode and the largest font together. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class EditorScreenDarkLargeFontUiTest : EditorScreenUiTest() {
    override val dark = true
    override val fontScale = 2f
}
