package com.zdmgold.autoclickernega.ui.wizard

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.EngineState
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.testing.FakeOverlay
import com.zdmgold.autoclickernega.testing.FakeScriptStore
import com.zdmgold.autoclickernega.testing.FakeServiceBridge
import com.zdmgold.autoclickernega.testing.FakeTemplateStore
import com.zdmgold.autoclickernega.testing.TestLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Quick scenario wizard: three choices, the text scenario end to end, and leaving. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
open class QuickScenarioScreenUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The look under test: the subclasses run every test again in dark mode and at a larger font. */
    protected open val dark: Boolean = false
    protected open val fontScale: Float = 1f
    private val store = FakeScriptStore()
    private val bridge = FakeServiceBridge()
    private var closed = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun text(id: Int) = context.getString(id)

    private fun entry(label: String): SemanticsNodeInteraction {
        runCatching { rule.onNode(hasScrollAction()).performScrollToNode(hasText(label)) }
        return rule.onNodeWithText(label)
    }

    private fun show() {
        val names =
            WizardNames(
                image = text(R.string.wizard_name_image),
                text = text(R.string.wizard_name_text),
                every = text(R.string.wizard_name_every),
            )
        val deps = WizardDependencies(store, FakeTemplateStore(), FakeOverlay(), bridge)
        val viewModel = QuickScenarioViewModel(deps, ScreenSpec(1080, 2400, 420), names, "en")
        rule.setContent { TestLook(dark, fontScale) { QuickScenarioScreen(viewModel) { closed++ } } }
    }

    @Test
    fun offersTheThreeScenarios() {
        show()
        entry(text(R.string.wizard_prompt)).assertIsDisplayed()
        entry(text(R.string.wizard_choose_image)).assertExists()
        entry(text(R.string.wizard_choose_text)).assertExists()
        entry(text(R.string.wizard_choose_every)).assertExists()
    }

    @Test
    fun choosingTapEveryAsksForTheIntervalAndOffersStart() {
        show()
        entry(text(R.string.wizard_choose_every)).performClick()
        entry(text(R.string.wizard_interval_label)).assertExists()
        entry(text(R.string.wizard_start)).assertExists()
        entry(text(R.string.wizard_choose_image)).assertDoesNotExist()
    }

    @Test
    fun backFromAChoiceReturnsToTheThreeScenarios() {
        show()
        entry(text(R.string.wizard_choose_every)).performClick()
        rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        entry(text(R.string.wizard_choose_image)).assertExists()
        assertEquals(0, closed)
    }

    @Test
    fun backFromTheFirstScreenLeavesTheWizard() {
        show()
        rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        rule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun theTextScenarioNeedsTheWordsBeforeItSavesAnything() {
        show()
        entry(text(R.string.wizard_choose_text)).performClick()
        entry(text(R.string.wizard_text_hint)).assertExists()
        entry(text(R.string.wizard_text_save)).performClick()
        rule.waitForIdle()
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun theTextScenarioSavesAScriptThatCanBeRunAtOnce() {
        show()
        entry(text(R.string.wizard_choose_text)).performClick()
        entry(text(R.string.wizard_text_placeholder)).performTextInput("Collect")
        entry(text(R.string.wizard_text_save)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(text(R.string.wizard_name_text)), store.saved.map { it.name })
        entry(text(R.string.wizard_saved_title)).assertExists()
        entry(text(R.string.wizard_run)).performClick()
        rule.waitForIdle()
        assertEquals(1, bridge.started.size)
    }

    @Test
    fun aLostServiceIsNotShownAsARunButARunIs() {
        show()
        entry(text(R.string.wizard_choose_text)).performClick()
        entry(text(R.string.wizard_text_placeholder)).performTextInput("Collect")
        entry(text(R.string.wizard_text_save)).performClick()
        bridge.setState(EngineState.ServiceLost)
        rule.waitForIdle()
        entry(text(R.string.wizard_run)).assertExists()
        entry(text(R.string.run_running)).assertDoesNotExist()
        bridge.setState(EngineState.Running("s", 0L, null))
        rule.waitForIdle()
        entry(text(R.string.run_stop)).performClick()
        assertEquals(1, bridge.stops)
    }

    @Test
    fun doneAfterSavingLeavesTheWizard() {
        show()
        entry(text(R.string.wizard_choose_text)).performClick()
        entry(text(R.string.wizard_text_placeholder)).performTextInput("Collect")
        entry(text(R.string.wizard_text_save)).performClick()
        entry(text(R.string.wizard_done)).performClick()
        rule.waitForIdle()
        assertEquals(1, closed)
    }
}
