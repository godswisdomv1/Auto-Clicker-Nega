package com.zdmgold.autoclickernega.ui.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Every component test again in dark mode. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class ComponentsDarkUiTest : ComponentsUiTest() {
    override val dark = true
}

/** Every component test again with the font at 200%, the largest the system offers. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ComponentsLargeFontUiTest : ComponentsUiTest() {
    override val fontScale = 2f
}

/** Dark mode and the largest font together. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class ComponentsDarkLargeFontUiTest : ComponentsUiTest() {
    override val dark = true
    override val fontScale = 2f
}
