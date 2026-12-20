package com.zdmgold.autoclickernega.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What the editor does when the system ends the app while it is in the background: the unsaved script is kept in saved
 * state, and a new editor built from that saved state comes back with it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class EditorSessionRestoreTest {
    private val dispatcher = StandardTestDispatcher()
    private val screen = ScreenSpec(1080, 2400, 420)
    private val blank = SimpleEditing.newScript("Stored", screen, AppSettings())
    private val stored: Script = SimpleEditing.add(blank, Action.Wait(100)).copy(id = "stored-1")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun editor(
        scriptId: String? = null,
        handle: SavedStateHandle = SavedStateHandle(),
        scripts: FakeScriptStore = FakeScriptStore(listOf(stored)),
    ) = EditorViewModel(
        EditorDependencies(
            scripts = scripts,
            drafts = FakeDraftStore(),
            settings = FakeSettingsStore(),
            templates = FakeTemplateStore(),
            overlay = FakeOverlay(),
            deleted = MutableStateFlow(null),
            files = ScriptFileGateway(ApplicationProvider.getApplicationContext()),
            appVersion = "test",
        ),
        screen,
        scriptId,
        false,
        "New script",
        handle,
    )

    /** What the system would hand back to a new editor after ending the old one. */
    private fun afterProcessDeath(old: SavedStateHandle) =
        SavedStateHandle(old.keys().associateWith { old.get<Any>(it) })

    private fun TestScope.started(vm: EditorViewModel): EditorViewModel {
        runCurrent()
        return vm
    }

    @Test
    fun nothingTypedKeepsNothing() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val vm = started(editor(handle = handle))
            assertTrue(vm.state.value.loaded)
            assertFalse(handle.contains(DraftKeeper.KEY))
        }

    @Test
    fun aTypedNameIsKeptInSavedState() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val vm = started(editor(handle = handle))
            vm.setName("Typed")
            runCurrent()
            assertTrue(handle.get<String>(DraftKeeper.KEY)!!.contains("Typed"))
        }

    @Test
    fun aNewEditorBuiltFromThatSavedStateComesBackWithWhatWasTyped() =
        runTest(dispatcher) {
            val first = SavedStateHandle()
            val vm = started(editor(handle = first))
            vm.setName("Typed before the kill")
            vm.update { SimpleEditing.add(it, Action.Wait(250)) }
            runCurrent()

            val back = started(editor(handle = afterProcessDeath(first)))
            val state = back.state.value
            assertEquals("Typed before the kill", state.script?.name)
            assertEquals(1, SimpleEditing.steps(state.script!!).size)
            assertTrue(state.dirty)
            assertTrue(state.canSave)
        }

    @Test
    fun anEditedStoredScriptComesBackAsAnEditOfThatSameScript() =
        runTest(dispatcher) {
            val first = SavedStateHandle()
            val vm = started(editor(scriptId = stored.id, handle = first))
            vm.setName("Edited")
            runCurrent()

            val back = started(editor(scriptId = stored.id, handle = afterProcessDeath(first)))
            val state = back.state.value
            assertEquals(stored.id, state.script?.id)
            assertEquals("Edited", state.script?.name)
            assertEquals("Stored", state.baseline?.name)
            assertFalse(state.isNew)
            assertTrue(state.dirty)
        }

    @Test
    fun aRestoredDraftIsKeptAgainSoASecondKillDoesNotLoseIt() =
        runTest(dispatcher) {
            val first = SavedStateHandle()
            val vm = started(editor(handle = first))
            vm.setName("Survives twice")
            runCurrent()
            val second = afterProcessDeath(first)
            started(editor(handle = second))
            val third = started(editor(handle = afterProcessDeath(second)))
            val script = third.state.value.script
            assertEquals("Survives twice", script?.name)
        }

    @Test
    fun savingLetsGoOfTheKeptDraft() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val scripts = FakeScriptStore()
            val vm = started(editor(handle = handle, scripts = scripts))
            vm.setName("About to be saved")
            vm.update { SimpleEditing.add(it, Action.Wait(100)) }
            runCurrent()
            assertNotNull(handle.get<String>(DraftKeeper.KEY))
            vm.save()
            runCurrent()
            assertEquals(listOf("About to be saved"), scripts.saved.map { it.name })
            assertNull(handle.get<String>(DraftKeeper.KEY))
        }

    @Test
    fun discardingLetsGoOfTheKeptDraft() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val vm = started(editor(handle = handle))
            vm.setName("Thrown away")
            runCurrent()
            assertNotNull(handle.get<String>(DraftKeeper.KEY))
            vm.discard()
            runCurrent()
            assertNull(handle.get<String>(DraftKeeper.KEY))
        }

    @Test
    fun changingBackToWhatIsStoredLetsGoOfTheKeptDraft() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val vm = started(editor(scriptId = stored.id, handle = handle))
            vm.setName("Changed")
            runCurrent()
            assertNotNull(handle.get<String>(DraftKeeper.KEY))
            vm.setName("Stored")
            runCurrent()
            assertNull(handle.get<String>(DraftKeeper.KEY))
        }

    @Test
    fun aKeptValueThatCannotBeReadIsIgnored() =
        runTest(dispatcher) {
            val handle = SavedStateHandle(mapOf(DraftKeeper.KEY to "this is not a script"))
            val vm = started(editor(handle = handle))
            val state = vm.state.value
            assertEquals("New script", state.script?.name)
            assertFalse(state.dirty)
        }

    @Test
    fun aScriptTooBigForSavedStateIsNotKeptButTheEditorStillWorks() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val vm = started(editor(handle = handle))
            vm.setName("x".repeat(DraftKeeper.MAX_CHARS + 10))
            runCurrent()
            assertNull(handle.get<String>(DraftKeeper.KEY))
            val script = vm.state.value.script
            val name = script?.name.orEmpty()
            assertEquals(DraftKeeper.MAX_CHARS + 10, name.length)
        }

    @Test
    fun aKeptDraftForAScriptThatNoLongerExistsDoesNotOpenAnEditor() =
        runTest(dispatcher) {
            val handle = SavedStateHandle(mapOf(DraftKeeper.KEY to "{}"))
            val vm = started(editor(scriptId = "gone", handle = handle))
            assertNull(vm.state.value.script)
            assertTrue(vm.state.value.finished)
        }
}
