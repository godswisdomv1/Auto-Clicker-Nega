package com.zdmgold.autoclickernega.ui.onboarding

import android.content.Context
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The accessibility disclosure Google Play requires before the service is switched on. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class DisclosureContentUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private fun show(
        onAgree: () -> Unit = {},
        onDecline: () -> Unit = {},
        dark: Boolean = false,
    ) {
        rule.setContent { NegaTheme(darkTheme = dark) { DisclosureContent(onAgree = onAgree, onDecline = onDecline) } }
    }

    @Test
    fun showsTheTitleTheExplanationAndBothChoices() {
        show()
        rule.onNodeWithText(text(R.string.disclosure_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.disclosure_body)).assertExists()
        rule.onNodeWithText(text(R.string.disclosure_agree)).assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithText(text(R.string.disclosure_decline)).assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun theExplanationSaysWhatTheServiceDoesAndDoesNotDo() {
        val body = text(R.string.disclosure_body)
        assertEquals(true, body.contains("tapping and swiping"))
        assertEquals(true, body.contains("capturing the screen"))
        assertEquals(true, body.contains("never saved or sent"))
        assertEquals(true, body.contains("does not read the contents of other apps"))
        assertEquals(true, body.contains("turn the service off at any time"))
    }

    @Test
    fun agreeingCallsOnlyTheAgreeAction() {
        var agreed = 0
        var declined = 0
        show(onAgree = { agreed++ }, onDecline = { declined++ })
        rule.onNodeWithText(text(R.string.disclosure_agree)).performClick()
        assertEquals(1, agreed)
        assertEquals(0, declined)
    }

    @Test
    fun decliningCallsOnlyTheDeclineAction() {
        var agreed = 0
        var declined = 0
        show(onAgree = { agreed++ }, onDecline = { declined++ })
        rule.onNodeWithText(text(R.string.disclosure_decline)).performClick()
        assertEquals(0, agreed)
        assertEquals(1, declined)
    }

    @Test
    fun nothingHappensUntilThePersonChooses() {
        var calls = 0
        show(onAgree = { calls++ }, onDecline = { calls++ })
        rule.waitForIdle()
        assertEquals(0, calls)
    }

    @Test
    fun theSameChoicesAreOfferedInDarkMode() {
        show(dark = true)
        rule.onNodeWithText(text(R.string.disclosure_agree)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.disclosure_decline)).assertIsDisplayed()
    }
}
