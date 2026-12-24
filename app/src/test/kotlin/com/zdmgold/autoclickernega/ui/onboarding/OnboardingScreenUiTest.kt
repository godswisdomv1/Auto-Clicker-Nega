package com.zdmgold.autoclickernega.ui.onboarding

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.ServiceStatus
import com.zdmgold.autoclickernega.testing.TestLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** First launch end to end: welcome, the disclosure, and the link to the system settings. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
open class OnboardingScreenUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The look under test: the subclasses run every test again in dark mode and at a larger font. */
    protected open val dark: Boolean = false
    protected open val fontScale: Float = 1f
    private val service = MutableStateFlow(ServiceStatus.Off)
    private var agreed = 0
    private var declined = 0
    private var finished = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }


    /** Scrolls the list to a control that a larger font pushed off screen, then finds it. */
    private fun entry(label: String): SemanticsNodeInteraction {
        runCatching { rule.onNode(hasScrollAction()).performScrollToNode(hasText(label)) }
        return rule.onNodeWithText(label)
    }

    private fun text(id: Int) = context.getString(id)

    private fun show() {
        val viewModel = OnboardingViewModel(service, saveAgreement = { agreed++ })
        rule.setContent {
            TestLook(dark, fontScale) {
                OnboardingScreen(viewModel, onDecline = { declined++ }, onFinish = { finished++ })
            }
        }
    }

    private fun toTheDisclosure() {
        entry(text(R.string.action_continue)).performClick()
        entry(text(R.string.disclosure_title)).assertIsDisplayed()
    }

    @Test
    fun firstLaunchStartsOnTheWelcome() {
        show()
        entry(text(R.string.onboarding_welcome_title)).assertIsDisplayed()
        entry(text(R.string.disclosure_title)).assertDoesNotExist()
    }

    @Test
    fun theDisclosureComesBeforeAnyLinkToTheSettings() {
        show()
        toTheDisclosure()
        entry(text(R.string.action_open_accessibility)).assertDoesNotExist()
        assertEquals(0, agreed)
    }

    @Test
    fun agreeingIsSavedOnceAndThenOffersTheSettings() {
        show()
        toTheDisclosure()
        entry(text(R.string.disclosure_agree)).performClick()
        rule.waitForIdle()
        assertEquals(1, agreed)
        assertEquals(0, declined)
        entry(text(R.string.onboarding_enable_title)).assertIsDisplayed()
        entry(text(R.string.action_open_accessibility)).assertIsDisplayed()
    }

    @Test
    fun decliningSavesNothingAndLeaves() {
        show()
        toTheDisclosure()
        entry(text(R.string.disclosure_decline)).performClick()
        rule.waitForIdle()
        assertEquals(0, agreed)
        assertEquals(1, declined)
        entry(text(R.string.action_open_accessibility)).assertDoesNotExist()
    }

    @Test
    fun onceTheServiceIsReadyTheScreenSaysSoAndFinishes() {
        show()
        toTheDisclosure()
        entry(text(R.string.disclosure_agree)).performClick()
        service.value = ServiceStatus.Ready
        rule.waitForIdle()
        entry(text(R.string.onboarding_ready_title)).assertIsDisplayed()
        entry(text(R.string.onboarding_go_home)).performClick()
        assertEquals(1, finished)
    }
}
