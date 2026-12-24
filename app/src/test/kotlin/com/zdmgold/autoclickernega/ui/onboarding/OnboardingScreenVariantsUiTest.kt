package com.zdmgold.autoclickernega.ui.onboarding

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Every Onboarding screen test again in dark mode. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class OnboardingScreenDarkUiTest : OnboardingScreenUiTest() {
    override val dark = true
}

/** Every Onboarding screen test again with the font at 200%. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class OnboardingScreenLargeFontUiTest : OnboardingScreenUiTest() {
    override val fontScale = 2f
}

/** Dark mode and the largest font together. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class OnboardingScreenDarkLargeFontUiTest : OnboardingScreenUiTest() {
    override val dark = true
    override val fontScale = 2f
}
