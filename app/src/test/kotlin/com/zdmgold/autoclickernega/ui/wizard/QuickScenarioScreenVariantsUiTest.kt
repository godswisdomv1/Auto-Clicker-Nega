package com.zdmgold.autoclickernega.ui.wizard

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Every QuickScenario screen test again in dark mode. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class QuickScenarioScreenDarkUiTest : QuickScenarioScreenUiTest() {
    override val dark = true
}

/** Every QuickScenario screen test again with the font at 200%. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class QuickScenarioScreenLargeFontUiTest : QuickScenarioScreenUiTest() {
    override val fontScale = 2f
}

/** Dark mode and the largest font together. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class QuickScenarioScreenDarkLargeFontUiTest : QuickScenarioScreenUiTest() {
    override val dark = true
    override val fontScale = 2f
}
