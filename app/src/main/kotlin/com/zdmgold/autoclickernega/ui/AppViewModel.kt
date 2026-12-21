package com.zdmgold.autoclickernega.ui

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zdmgold.autoclickernega.AppGraph
import com.zdmgold.autoclickernega.ui.nav.BackStack
import com.zdmgold.autoclickernega.ui.nav.Route
import com.zdmgold.autoclickernega.ui.nav.RouteCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The state shared by every screen, and the navigation. Each screen has its own view model for everything else. */
class AppViewModel(
    private val graph: AppGraph,
    private val handle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    val state: StateFlow<AppUiState> =
        combine(
            graph.settings.settings,
            graph.settings.entitlement,
            graph.settings.consent,
            graph.settings.onboardingDone,
            graph.accessibility.status,
        ) { settings, entitlement, consent, onboarding, service ->
            AppUiState.from(settings, entitlement, consent, onboarding, service)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())

    private val mutableStack = MutableStateFlow(BackStack())
    val stack: StateFlow<BackStack> = mutableStack.asStateFlow()

    init {
        viewModelScope.launch {
            val done = graph.settings.onboardingDone.first()
            // After the system ended the app in the background, come back to the screens that were open. Until
            // onboarding is done nothing is restored, so the disclosure can never be skipped.
            val kept = handle.get<ArrayList<String>>(STACK_KEY)
            val restored = if (done) RouteCodec.decodeStack(kept) else null
            Log.i("NegaRestore", "onboardingDone=$done kept=$kept restored=${restored != null}")
            mutableStack.value = restored ?: BackStack.start(done)
            mutableStack.collect { handle[STACK_KEY] = RouteCodec.encodeStack(it) }
        }
    }

    fun navigate(route: Route) = mutableStack.update { it.push(route) }

    fun back() = mutableStack.update { it.pop() }

    /** The disclosure was agreed to. This is what marks onboarding done, so the link to the settings never comes first. */
    suspend fun agreeDisclosure() = graph.settings.setOnboardingDone(true)

    /** The disclosure was declined. Home replaces onboarding, which is offered again from the status card. */
    fun declineOnboarding() = mutableStack.update { it.reset(Route.Home) }

    /** Onboarding is done. Home replaces it, so Back never returns to onboarding. */
    fun finishOnboarding() {
        viewModelScope.launch {
            graph.settings.setOnboardingDone(true)
            mutableStack.update { it.reset(Route.Home) }
        }
    }

    companion object {
        private const val STACK_KEY = "backStack"

        fun factory(graph: AppGraph) =
            viewModelFactory {
                initializer { AppViewModel(graph, createSavedStateHandle()) }
            }
    }
}
