package com.zdmgold.autoclickernega.ui.wizard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zdmgold.autoclickernega.AppGraph
import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.EngineState
import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.port.OverlayPort
import com.zdmgold.autoclickernega.core.port.RunRequest
import com.zdmgold.autoclickernega.core.port.ScriptStore
import com.zdmgold.autoclickernega.core.port.ServiceBridge
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.core.script.PictureScenario
import com.zdmgold.autoclickernega.core.script.QuickScenarioFactory
import com.zdmgold.autoclickernega.core.script.ScenarioSaver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The names given to the three kinds of scenario, taken from resources by the screen. */
class WizardNames(
    val image: String,
    val text: String,
    val every: String,
)

/** What the wizard needs from the app. */
class WizardDependencies(
    val scripts: ScriptStore,
    val templates: TemplateStore,
    val overlay: OverlayPort,
    val engine: ServiceBridge,
)

/**
 * Builds one of the three Quick Scenario scripts. Taking a picture or a tap point follows the editor's pattern: a
 * floating Capture button to press when the other app is showing, then the crop overlay.
 */
class QuickScenarioViewModel(
    private val deps: WizardDependencies,
    private val screen: ScreenSpec,
    private val names: WizardNames,
    private val language: String,
) : ViewModel() {
    private val mutable = MutableStateFlow(WizardUiState())
    val state: StateFlow<WizardUiState> = mutable.asStateFlow()
    private var savedScript: Script? = null

    init {
        viewModelScope.launch {
            deps.engine.state.collect { engine ->
                mutable.update { it.copy(running = engine !is EngineState.Idle && engine !is EngineState.Blocked) }
            }
        }
    }

    fun stop() {
        deps.engine.stop()
    }

    fun choose(kind: WizardKind) = mutable.update { it.copy(kind = kind, error = null) }

    fun setText(text: String) = mutable.update { it.copy(text = text) }

    fun setInterval(text: String) = mutable.update { it.copy(intervalText = WizardRules.cleanDigits(text)) }

    fun dismissError() = mutable.update { it.copy(error = null) }

    /** Back goes from a scenario to the three choices, and from the choices out of the wizard. */
    fun onBack() {
        val current = mutable.value
        when {
            current.busy -> Unit
            current.saved != null || current.kind == null -> mutable.update { it.copy(finished = true) }
            else -> mutable.update { it.copy(kind = null, error = null) }
        }
    }

    /** For the image and tap-every scenarios: count down, then let the user drag a box over the target. */
    fun capture() {
        val current = mutable.value
        if (!current.canCapture) return
        viewModelScope.launch {
            mutable.update { it.copy(capturing = true, error = null) }
            when (val crop = deps.overlay.captureCrop()) {
                is Outcome.Failure -> {
                    mutable.update { it.copy(error = crop.error) }
                }

                is Outcome.Success -> {
                    val cut = crop.value
                    if (cut != null && cut.blank && current.kind == WizardKind.Image) {
                        mutable.update { it.copy(error = AppError.BlankPicture) }
                    } else if (cut != null) {
                        build(current.kind, cut.box, cut.png)
                    }
                }
            }
            mutable.update { it.copy(capturing = false) }
        }
    }

    /** For the text scenario. */
    fun saveText() {
        val text = WizardRules.textFrom(mutable.value.text) ?: return
        viewModelScope.launch {
            store(QuickScenarioFactory.tapWhenText("", names.text, screen, text, language, null), null)
        }
    }

    fun run() {
        val script = savedScript ?: return
        val started = deps.engine.start(RunRequest(script, screen))
        if (started is Outcome.Failure) mutable.update { it.copy(error = started.error) }
    }

    private suspend fun build(
        kind: WizardKind?,
        box: Rect,
        png: ByteArray,
    ) {
        when (kind) {
            WizardKind.Image -> {
                applySaved(PictureScenario.save(names.image, screen, box, png, deps.scripts, deps.templates))
            }

            WizardKind.Every -> {
                val interval = WizardRules.intervalFrom(mutable.value.intervalText) ?: return
                store(QuickScenarioFactory.tapEvery("", names.every, screen, box.center, interval), null)
            }

            else -> {
                Unit
            }
        }
    }

    private suspend fun store(
        script: Script,
        picture: Pair<String, ByteArray>?,
    ) {
        applySaved(ScenarioSaver.save(script, picture, deps.scripts, deps.templates))
    }

    private fun applySaved(result: Outcome<Script>) {
        when (result) {
            is Outcome.Failure -> {
                mutable.update { it.copy(error = result.error) }
            }

            is Outcome.Success -> {
                savedScript = result.value
                mutable.update { it.copy(saved = SavedScenario(result.value.id, result.value.name), error = null) }
            }
        }
    }

    companion object {
        fun factory(
            graph: AppGraph,
            screen: ScreenSpec,
            names: WizardNames,
            language: String,
        ) = viewModelFactory {
            initializer {
                QuickScenarioViewModel(
                    WizardDependencies(graph.scripts, graph.templates, graph.overlay, graph.engine),
                    screen,
                    names,
                    language,
                )
            }
        }
    }
}
