package com.zdmgold.autoclickernega.ui.home

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Every Home screen test again in dark mode. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class HomeScreenDarkUiTest : HomeScreenUiTest() {
    override val dark = true
}

/** Every Home screen test again with the font at 200%. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HomeScreenLargeFontUiTest : HomeScreenUiTest() {
    override val fontScale = 2f
}

/** Dark mode and the largest font together. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class HomeScreenDarkLargeFontUiTest : HomeScreenUiTest() {
    override val dark = true
    override val fontScale = 2f
}
