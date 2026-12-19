package com.zdmgold.autoclickernega.ui.home

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.data.ScriptFileGateway
import com.zdmgold.autoclickernega.testing.FakeDraftStore
import com.zdmgold.autoclickernega.testing.FakeOverlay
import com.zdmgold.autoclickernega.testing.FakeScriptStore
import com.zdmgold.autoclickernega.testing.FakeServiceBridge
import com.zdmgold.autoclickernega.testing.FakeTemplateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeScriptStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun scriptText(name: String) =
        """{"schema":1,"name":"$name","mode":"simple","screen":{"w":1080,"h":2400,"density":420},""" +
            """"run":{"loops":1,"globalTimerMs":0,"startDelayMs":0,"countdownSec":0},""" +
            """"steps":[{"type":"wait","ms":100}]}"""

    private fun viewModel() =
        HomeViewModel(
            scripts = store,
            templates = FakeTemplateStore(),
            files = ScriptFileGateway(ApplicationProvider.getApplicationContext()),
            engine = FakeServiceBridge(),
            overlay = FakeOverlay(),
            screen = { ScreenSpec(1080, 2400, 420) },
            drafts = FakeDraftStore(),
            deleted = MutableStateFlow(null),
        )

    @Test
    fun onlyAConfirmationDismissesItself() {
        assertEquals(5_000L, HomeMessage.Imported("x").autoDismissMs)
        assertNull(HomeMessage.ServiceNeeded.autoDismissMs)
        assertNull(HomeMessage.Failed(AppError.Storage("disk")).autoDismissMs)
    }

    @Test
    fun anImportConfirmationGoesAwayByItselfAfterFiveSeconds() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.importText(scriptText("First"))
            runCurrent()
            assertEquals(HomeMessage.Imported("First"), vm.state.value.message)
            advanceTimeBy(4_999)
            runCurrent()
            assertEquals(HomeMessage.Imported("First"), vm.state.value.message)
            advanceTimeBy(1)
            runCurrent()
            assertNull(vm.state.value.message)
        }

    @Test
    fun aFailureStaysUntilItIsDismissed() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.importText("this is not a script")
            runCurrent()
            assertTrue(vm.state.value.message is HomeMessage.Failed)
            advanceTimeBy(600_000)
            runCurrent()
            assertTrue(vm.state.value.message is HomeMessage.Failed)
            vm.dismissMessage()
            runCurrent()
            assertNull(vm.state.value.message)
        }

    @Test
    fun anOlderTimerNeverClearsANewerMessage() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.importText(scriptText("First"))
            runCurrent()
            advanceTimeBy(3_000)
            vm.importText(scriptText("Second"))
            runCurrent()
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(HomeMessage.Imported("Second"), vm.state.value.message)
            advanceTimeBy(2_999)
            runCurrent()
            assertEquals(HomeMessage.Imported("Second"), vm.state.value.message)
            advanceTimeBy(1)
            runCurrent()
            assertNull(vm.state.value.message)
        }

    @Test
    fun dismissingAConfirmationEarlyClearsItAtOnce() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.importText(scriptText("First"))
            runCurrent()
            vm.dismissMessage()
            runCurrent()
            assertNull(vm.state.value.message)
        }

    @Test
    fun anImportedScriptIsInTheLibrary() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.state.collect {} }
            vm.importText(scriptText("Kept"))
            runCurrent()
            assertEquals(listOf("Kept"), store.saved.map { it.name })
            val listed = vm.state.value.scripts
            assertEquals(listOf("Kept"), listed.map { it.name })
        }
}
