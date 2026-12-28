package com.zdmgold.autoclickernega.ui.editor

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.ScriptBody
import com.zdmgold.autoclickernega.data.ScriptFileGateway
import com.zdmgold.autoclickernega.testing.FakeDraftStore
import com.zdmgold.autoclickernega.testing.FakeOverlay
import com.zdmgold.autoclickernega.testing.FakeScriptStore
import com.zdmgold.autoclickernega.testing.FakeSettingsStore
import com.zdmgold.autoclickernega.testing.FakeTemplateStore
import com.zdmgold.autoclickernega.testing.TestLook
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

private const val SHEET_SETTLE_MS = 1_000L

/** The Smart editor: events, their conditions and actions, and the three-condition limit. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
open class SmartEditorScreenUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The look under test: the subclasses run every test again in dark mode and at a larger font. */
    protected open val dark: Boolean = false
    protected open val fontScale: Float = 1f
    private val screen = ScreenSpec(1080, 2400, 420)

    private val store = FakeScriptStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun text(id: Int) = context.getString(id)

    /** Brings a control that a larger font or a long sheet pushed out of view into view, then finds it. */
    private fun entry(label: String): SemanticsNodeInteraction {
        runCatching { rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText(label)) }
        val node = rule.onNodeWithText(label)
        runCatching { node.performScrollTo() }
        return node
    }

    private fun clickTopmost(label: String) {
        runCatching { rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText(label)) }
        val node = rule.onAllNodesWithText(label).onLast()
        runCatching { node.performScrollTo() }
        // The control's own click action, the one a screen reader uses: a touch at a button inside a sheet that is
        // still sliding in or out can land on the sheet instead.
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(SHEET_SETTLE_MS)
    }

    private fun show() {
        val deps =
            EditorDependencies(
                scripts = store,
                drafts = FakeDraftStore(),
                settings = FakeSettingsStore(),
                templates = FakeTemplateStore(),
                overlay = FakeOverlay(),
                deleted = MutableStateFlow(null),
                files = ScriptFileGateway(context),
                appVersion = "test",
            )
        val viewModel = EditorViewModel(deps, screen, null, true, text(R.string.editor_default_name))
        rule.setContent { TestLook(dark, fontScale) { EditorScreen(viewModel, screen) {} } }
    }

    private fun addACondition(kind: Int) {
        clickTopmost(text(R.string.event_add_condition))
        entry(text(R.string.cond_pick_title)).assertIsDisplayed()
        clickTopmost(text(kind))
        clickTopmost(text(R.string.action_done))
    }

    @Test
    fun aNewSmartScriptOffersAnEventAndCannotBeSavedYet() {
        show()
        entry(text(R.string.smart_add_event)).assertIsDisplayed()
        entry(text(R.string.smart_no_events)).assertExists()
        entry(text(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun addingAnEventOpensItsSheetWithTheOptionsToFillIn() {
        show()
        entry(text(R.string.smart_add_event)).performClick()
        entry(text(R.string.event_name)).assertExists()
        entry(text(R.string.event_add_condition)).assertExists()
        entry(text(R.string.event_add_action)).assertExists()
        entry(text(R.string.event_enabled)).assertExists()
    }

    private fun texts(): String {
        val lines = rule.onRoot().printToString(maxDepth = 14).lines()
        val shown = lines.filter { "Text = " in it || "ContentDescription" in it }
        return shown.joinToString(" / ") { it.substringAfter("= ").trim() }
    }

    private fun count(id: Int) = rule.onAllNodesWithText(text(id)).fetchSemanticsNodes().size

    private fun checkpoint(
        step: String,
        ok: Boolean,
    ) = assertTrue("$step: ${texts()}", ok)

    @Test
    fun anEventWithAnActionCanBeSavedAsASmartScript() {
        show()
        entry(text(R.string.smart_add_event)).performClick()
        checkpoint("the event sheet opened", count(R.string.event_add_action) > 0)
        clickTopmost(text(R.string.event_add_action))
        entry(text(R.string.act_pick_title)).assertIsDisplayed()
        clickTopmost(text(R.string.act_stop))
        checkpoint("the stop action was added", count(R.string.act_stop) > 0)
        val done = rule.onAllNodesWithText(text(R.string.action_done)).onLast().fetchSemanticsNode()
        val root = rule.onRoot().fetchSemanticsNode()
        val doneCount = count(R.string.action_done)
        val disabled = done.config.contains(SemanticsProperties.Disabled)
        val where = "done x$doneCount disabled=$disabled at ${done.boundsInRoot}, root ${root.boundsInRoot}"
        clickTopmost(text(R.string.action_done))
        val doneNow = count(R.string.action_done)
        val closed = count(R.string.event_add_action) == 0
        checkpoint("the event sheet closed after Done ($where), Done nodes now $doneNow", closed)
        checkpoint("the event is listed", count(R.string.smart_no_events) == 0)
        entry(text(R.string.action_save)).assertIsEnabled()
        val before = texts()
        entry(text(R.string.action_save)).performClick()
        rule.waitForIdle()
        checkpoint("something was saved; before the click it showed: $before; after it", store.saved.isNotEmpty())
        val body = store.saved.single().body as ScriptBody.Smart
        assertEquals(1, body.events.size)
        val event = body.events.single()
        assertEquals(1, event.actions.size)
    }

    @Test
    fun diagnosticWhichWaysCloseTheEventSheet() {
        show()
        entry(text(R.string.smart_add_event)).performClick()
        val open0 = count(R.string.event_add_action)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        val afterBack = count(R.string.event_add_action)
        entry(text(R.string.smart_add_event)).performClick()
        val reopened = count(R.string.event_add_action)
        clickTopmost(text(R.string.action_done))
        val afterDone = count(R.string.event_add_action)
        checkpoint("open=$open0 afterBack=$afterBack reopened=$reopened afterDone=$afterDone", false)
    }

    @Test
    fun theOperatorChoiceAppearsOnlyFromTwoConditions() {
        show()
        entry(text(R.string.smart_add_event)).performClick()
        entry(text(R.string.event_op_or)).assertDoesNotExist()
        addACondition(R.string.cond_timer)
        entry(text(R.string.event_op_or)).assertExists()
        entry(text(R.string.event_op_and)).assertExists()
    }

    @Test
    fun anEventHoldsAtMostThreeConditionsAndSaysSo() {
        show()
        entry(text(R.string.smart_add_event)).performClick()
        // A new event starts with one condition, so two more reach the limit.
        addACondition(R.string.cond_timer)
        entry(text(R.string.event_condition_limit)).assertDoesNotExist()
        entry(text(R.string.event_add_condition)).assertIsEnabled()
        addACondition(R.string.cond_timer)
        entry(text(R.string.event_condition_limit)).assertExists()
        entry(text(R.string.event_add_condition)).assertIsNotEnabled()
    }
}
