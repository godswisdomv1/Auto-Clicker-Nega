package com.zdmgold.autoclickernega.ui.home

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
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.AppSettings
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.ServiceStatus
import com.zdmgold.autoclickernega.data.ScriptFileGateway
import com.zdmgold.autoclickernega.testing.FakeDraftStore
import com.zdmgold.autoclickernega.testing.FakeOverlay
import com.zdmgold.autoclickernega.testing.FakeScriptStore
import com.zdmgold.autoclickernega.testing.FakeServiceBridge
import com.zdmgold.autoclickernega.testing.FakeTemplateStore
import com.zdmgold.autoclickernega.testing.TestLook
import com.zdmgold.autoclickernega.ui.AppUiState
import com.zdmgold.autoclickernega.ui.editor.SimpleEditing
import com.zdmgold.autoclickernega.ui.nav.Route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

/** The Home screen with a real view model on in-memory ports: what it shows, and what each tap does. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
open class HomeScreenUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The look under test: the subclasses run every test again in dark mode and at a larger font. */
    protected open val dark: Boolean = false
    protected open val fontScale: Float = 1f
    private val screen = ScreenSpec(1080, 2400, 420)
    private val opened = mutableListOf<Route>()
    private lateinit var store: FakeScriptStore
    private lateinit var bridge: FakeServiceBridge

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

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun script(
        id: String,
        name: String,
    ): Script = SimpleEditing.add(SimpleEditing.newScript(name, screen, AppSettings()), Action.Wait(100)).copy(id = id)

    private fun show(
        scripts: List<Script> = emptyList(),
        service: ServiceStatus = ServiceStatus.Ready,
        gone: Script? = null,
    ) {
        store = FakeScriptStore(scripts)
        bridge = FakeServiceBridge()
        val viewModel =
            HomeViewModel(
                scripts = store,
                templates = FakeTemplateStore(),
                files = ScriptFileGateway(context),
                engine = bridge,
                overlay = FakeOverlay(),
                screen = { screen },
                drafts = FakeDraftStore(),
                deleted = MutableStateFlow(gone),
            )
        val app = AppUiState(loaded = true, onboardingDone = true, service = service)
        rule.setContent { TestLook(dark, fontScale) { HomeScreen(viewModel, app) { opened += it } } }
    }

    @Test
    fun theUndoStaysInViewWhenTheListIsScrolledToTheEnd() {
        show(List(30) { script("s$it", "Script $it") }, gone = script("x", "Gone"))
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.home_import_title)))
        rule.onNodeWithText(text(R.string.action_undo)).assertIsDisplayed()
    }

    @Test
    fun showsTheBrandAndTheMainEntries() {
        show()
        entry("Nega").assertIsDisplayed()
        entry(text(R.string.home_panel_open)).assertIsDisplayed()
        entry(text(R.string.home_new_script)).assertIsDisplayed()
        entry(text(R.string.home_new_smart)).assertIsDisplayed()
        entry(text(R.string.home_quick_title)).assertIsDisplayed()
    }

    @Test
    fun anEmptyLibrarySaysSo() {
        show()
        entry(text(R.string.home_empty_title)).assertExists()
    }

    @Test
    fun savedScriptsAreListedAndTheEmptyMessageGoesAway() {
        show(listOf(script("a", "Alpha"), script("b", "Beta")))
        entry("Alpha").assertExists()
        entry("Beta").assertExists()
        entry(text(R.string.home_empty_title)).assertDoesNotExist()
    }

    @Test
    fun theEntriesOpenTheRightScreens() {
        show(listOf(script("a", "Alpha")))
        entry(text(R.string.home_new_script)).performClick()
        entry(text(R.string.home_new_smart)).performClick()
        entry(text(R.string.home_quick_title)).performClick()
        entry("Alpha").performClick()
        assertEquals(
            listOf(Route.Editor(null, false), Route.Editor(null, true), Route.QuickScenario, Route.Editor("a", false)),
            opened,
        )
    }

    @Test
    fun theRunButtonStartsThatScript() {
        show(listOf(script("a", "Alpha"), script("b", "Beta")))
        rule.onNodeWithContentDescription(text(R.string.script_run, "Beta")).performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), bridge.started.map { it.script.id })
    }

    @Test
    fun whenTheServiceIsOffHomeSaysSoAndOffersToTurnItOn() {
        show(service = ServiceStatus.Off)
        entry(text(R.string.status_service_off)).assertExists()
        entry(text(R.string.home_turn_on)).assertExists()
    }

    @Test
    fun whenTheServiceIsReadyThereIsNothingToTurnOn() {
        show(service = ServiceStatus.Ready)
        entry(text(R.string.status_service_ready)).assertExists()
        entry(text(R.string.home_turn_on)).assertDoesNotExist()
    }

    @Test
    fun pastedTextIsImportedAndConfirmed() {
        show()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.home_import_title)))
        entry(text(R.string.home_import_title)).performClick()
        entry(text(R.string.import_choose_file)).assertExists()
        val json =
            """{"schema":1,"name":"Pasted","mode":"simple","screen":{"w":1080,"h":2400,"density":420},""" +
                """"run":{"loops":1,"globalTimerMs":0,"startDelayMs":0,"countdownSec":0},""" +
                """"steps":[{"type":"wait","ms":100}]}"""
        entry(text(R.string.import_paste_hint)).performTextInput(json)
        entry(text(R.string.import_paste_action)).performClick()
        rule.waitForIdle()
        assertEquals(listOf("Pasted"), store.saved.map { it.name })
        entry(text(R.string.msg_imported, "Pasted")).assertExists()
    }

    @Test
    fun aBrokenPastedTextStoresNothing() {
        show()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.home_import_title)))
        entry(text(R.string.home_import_title)).performClick()
        entry(text(R.string.import_paste_hint)).performTextInput("this is not a script")
        entry(text(R.string.import_paste_action)).performClick()
        rule.waitForIdle()
        assertTrue(store.saved.isEmpty())
    }
}
