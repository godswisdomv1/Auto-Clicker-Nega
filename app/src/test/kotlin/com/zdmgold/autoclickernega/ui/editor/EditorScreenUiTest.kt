package com.zdmgold.autoclickernega.ui.editor

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.model.AppSettings
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.data.ScriptFileGateway
import com.zdmgold.autoclickernega.testing.FakeDraftStore
import com.zdmgold.autoclickernega.testing.FakeOverlay
import com.zdmgold.autoclickernega.testing.FakeScriptStore
import com.zdmgold.autoclickernega.testing.FakeSettingsStore
import com.zdmgold.autoclickernega.testing.FakeTemplateStore
import com.zdmgold.autoclickernega.ui.theme.NegaTheme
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

/** The Simple editor with a real view model on in-memory ports: building a script step by step, and leaving safely. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class EditorScreenUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val screen = ScreenSpec(1080, 2400, 420)
    private val blank = SimpleEditing.newScript("Stored", screen, AppSettings())
    private val stored: Script = SimpleEditing.add(blank, Action.Wait(100)).copy(id = "stored-1")
    private lateinit var store: FakeScriptStore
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

    private fun show(scriptId: String? = null) {
        store = FakeScriptStore(listOf(stored))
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
        val viewModel = EditorViewModel(deps, screen, scriptId, false, text(R.string.editor_default_name))
        rule.setContent { NegaTheme(darkTheme = false) { EditorScreen(viewModel, screen) { closed++ } } }
    }

    private fun addATap() {
        rule.onNodeWithText(text(R.string.editor_add_step)).performClick()
        rule.onNodeWithText(text(R.string.editor_add_step_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.kind_tap)).performClick()
    }

    @Test
    fun aNewScriptStartsEmptyWithItsDefaultNameAndCannotBeSavedYet() {
        show()
        rule.onNodeWithText(text(R.string.editor_default_name)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.editor_no_steps)).assertExists()
        rule.onNodeWithText(text(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun addingAStepListsItAndLetsTheScriptBeSaved() {
        show()
        addATap()
        rule.onNodeWithText(text(R.string.editor_no_steps)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.action_save)).assertIsEnabled()
    }

    @Test
    fun savingStoresTheScriptUnderItsName() {
        show()
        addATap()
        rule.onNodeWithText(text(R.string.action_save)).performClick()
        rule.waitForIdle()
        val names = store.saved.map { it.name }
        assertTrue("saved: $names", names.contains(text(R.string.editor_default_name)))
        rule.onNodeWithText(text(R.string.msg_saved)).assertExists()
    }

    @Test
    fun aTypedNameIsWhatGetsSaved() {
        show()
        addATap()
        rule.onNodeWithText(text(R.string.editor_default_name)).performTextReplacement("Typed name")
        rule.onNodeWithText(text(R.string.action_save)).performClick()
        rule.waitForIdle()
        assertTrue(store.saved.any { it.name == "Typed name" })
    }

    @Test
    fun openingAStoredScriptShowsItsNameAndNothingToSave() {
        show(scriptId = stored.id)
        rule.onAllNodesWithText("Stored").onFirst().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_save)).assertIsNotEnabled()
    }

    @Test
    fun leavingWithNoChangesClosesAtOnce() {
        show()
        rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        rule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun leavingWithChangesAsksFirstAndKeepEditingStays() {
        show()
        addATap()
        rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        rule.onNodeWithText(text(R.string.editor_discard_title)).assertIsDisplayed()
        assertEquals(0, closed)
        rule.onNodeWithText(text(R.string.action_keep_editing)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.editor_discard_title)).assertDoesNotExist()
        assertEquals(0, closed)
    }

    @Test
    fun discardingLeavesAndStoresNothing() {
        show()
        addATap()
        rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        rule.onNodeWithText(text(R.string.action_discard)).performClick()
        rule.waitForIdle()
        assertEquals(1, closed)
        assertEquals(listOf("Stored"), store.saved.map { it.name })
    }
}
