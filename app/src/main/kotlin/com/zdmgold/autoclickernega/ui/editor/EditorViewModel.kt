package com.zdmgold.autoclickernega.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zdmgold.autoclickernega.AppGraph
import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.RunConfig
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.TemplateRef
import com.zdmgold.autoclickernega.core.port.DraftStore
import com.zdmgold.autoclickernega.core.port.OverlayPort
import com.zdmgold.autoclickernega.core.port.ScriptStore
import com.zdmgold.autoclickernega.core.port.ScriptSummary
import com.zdmgold.autoclickernega.core.port.SettingsStore
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.core.script.ExportKind
import com.zdmgold.autoclickernega.core.script.ScriptDuplicator
import com.zdmgold.autoclickernega.core.script.ScriptExporter
import com.zdmgold.autoclickernega.core.script.ScriptValidator
import com.zdmgold.autoclickernega.data.ScriptExportFile
import com.zdmgold.autoclickernega.data.ScriptFileGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The things the editor reads and writes besides the script itself. */
class EditorDependencies(
    val scripts: ScriptStore,
    val drafts: DraftStore,
    val settings: SettingsStore,
    val templates: TemplateStore,
    val overlay: OverlayPort,
    val deleted: MutableStateFlow<Script?>,
    val files: ScriptFileGateway,
    val appVersion: String,
)

/**
 * Edits one script: an existing one by id, the Simple script placed with the floating panel, or a new empty Simple
 * or Smart one. The editing rules are in [SimpleEditing], [SmartEditing] and [RunSettingsEditing], applied through
 * [update]. Saving goes through the validator.
 */
class EditorViewModel(
    private val deps: EditorDependencies,
    private val screen: ScreenSpec,
    private val scriptId: String?,
    private val smart: Boolean,
    private val defaultName: String,
    handle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val keeper = DraftKeeper(handle)
    private val mutable = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = mutable.asStateFlow()

    /** The library, so a script can be chosen to run from an event. */
    val library: StateFlow<List<ScriptSummary>> =
        deps.scripts.scripts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var fromPanel = false

    init {
        viewModelScope.launch {
            load()
            mutable.update { keeper.restore(it) }
            mutable.map { it.script to it.baseline }.distinctUntilChanged().collect { (script, baseline) ->
                keeper.keep(script, baseline)
            }
        }
    }

    private suspend fun load() {
        val defaults = deps.settings.settings.first()
        mutable.update { it.copy(defaults = defaults) }
        if (scriptId != null) {
            loadStored(scriptId)
            return
        }
        val panel = deps.drafts.draft.value
        val script =
            when {
                smart -> {
                    SmartEditing.newScript(defaultName, screen, defaults)
                }

                panel != null && SimpleEditing.steps(panel).isNotEmpty() -> {
                    fromPanel = true
                    panel.copy(name = panel.name.ifBlank { defaultName })
                }

                else -> {
                    SimpleEditing.newScript(defaultName, screen, defaults)
                }
            }
        mutable.update { it.copy(loaded = true, script = script, baseline = script, isNew = true) }
    }

    private suspend fun loadStored(id: String) {
        when (val loaded = deps.scripts.get(id)) {
            is Outcome.Failure -> {
                mutable.update { it.copy(loaded = true, message = EditorMessage.Failed(loaded.error), finished = true) }
            }

            is Outcome.Success -> {
                val script = loaded.value
                if (script == null) {
                    mutable.update { it.copy(loaded = true, finished = true) }
                } else {
                    mutable.update { it.copy(loaded = true, script = script, baseline = script, isNew = false) }
                }
            }
        }
    }

    /** Applies any change to the script, such as one of the [SimpleEditing] or [SmartEditing] functions. */
    fun update(transform: (Script) -> Script) =
        mutable.update { state ->
            state.script?.let { state.copy(script = transform(it), problem = null, message = null) } ?: state
        }

    fun setName(name: String) = update { it.copy(name = name) }

    fun setRun(transform: (RunConfig) -> RunConfig) = update { it.copy(run = transform(it.run)) }

    fun dismissMessage() = mutable.update { it.copy(message = null) }

    /** Validates and stores the script. Returns the stored script, or null after showing why not. */
    private suspend fun store(announce: Boolean): Script? {
        val current = mutable.value.script ?: return null
        val checked =
            when (val result = ScriptValidator.validate(current)) {
                is Outcome.Failure -> {
                    mutable.update { it.copy(problem = result.error) }
                    return null
                }

                is Outcome.Success -> {
                    result.value
                }
            }
        val saved =
            when (val result = deps.scripts.save(checked)) {
                is Outcome.Failure -> {
                    mutable.update { it.copy(message = EditorMessage.Failed(result.error)) }
                    return null
                }

                is Outcome.Success -> {
                    result.value
                }
            }
        if (fromPanel) deps.drafts.clear()
        fromPanel = false
        mutable.update {
            it.copy(
                script = saved,
                baseline = saved,
                isNew = false,
                problem = null,
                message = if (announce) EditorMessage.Saved else it.message,
            )
        }
        return saved
    }

    fun save() {
        viewModelScope.launch { store(announce = true) }
    }

    /**
     * After a countdown, to switch to the app, the crop overlay opens over the screen. With no [pickFor], the
     * cut-out becomes a new image target; the script is stored first, because images are kept beside a stored
     * script. With [pickFor], the box is handed to that condition and nothing is stored.
     */
    fun capture(pickFor: String? = null) {
        if (mutable.value.countdown != null) return
        viewModelScope.launch {
            val saved = if (pickFor == null) store(announce = false) ?: return@launch else null
            if (saved != null && !SmartEditing.canAddTemplate(saved)) {
                mutable.update {
                    it.copy(
                        message = EditorMessage.Failed(AppError.Storage("an image limit was reached")),
                    )
                }
                return@launch
            }
            for (left in CAPTURE_COUNTDOWN_SECONDS downTo 1) {
                mutable.update { it.copy(countdown = left) }
                delay(MS_PER_SECOND)
            }
            mutable.update { it.copy(countdown = null) }
            when (val crop = deps.overlay.captureCrop()) {
                is Outcome.Failure -> {
                    mutable.update { it.copy(message = EditorMessage.Failed(crop.error)) }
                }

                is Outcome.Success -> {
                    val cut = crop.value ?: return@launch
                    if (saved != null) {
                        keepCrop(saved, cut.box.width, cut.box.height, cut.png)
                    } else if (pickFor != null) {
                        val pick = ScreenPick(pickFor, cut.box, cut.png, screen)
                        mutable.update { it.copy(pick = pick) }
                    }
                }
            }
        }
    }

    private suspend fun keepCrop(
        script: Script,
        width: Int,
        height: Int,
        png: ByteArray,
    ) {
        val current = mutable.value.script ?: script
        val id = SmartEditing.nextTemplateId(current)
        when (val stored = deps.templates.save(script.id, id, png)) {
            is Outcome.Failure -> {
                mutable.update { it.copy(message = EditorMessage.Failed(stored.error)) }
            }

            is Outcome.Success -> {
                val ref = TemplateRef(id, "$id.png", width, height, screen.density)
                update { SmartEditing.addTemplate(it, ref) }
                mutable.update { it.copy(capturedTemplate = id) }
            }
        }
    }

    /** Removes an image from the script, and its file. Events that looked for it lose that condition. */
    fun removeImage(id: String) {
        val owner =
            mutable.value.script
                ?.id
                .orEmpty()
        update { SmartEditing.removeTemplate(it, id) }
        if (owner.isNotBlank()) viewModelScope.launch { deps.templates.delete(owner, id) }
    }

    /**
     * A capture has been put to use. After a screen pick the typed fields are counted on to be filled afresh, and
     * that happens here, once the new values are in the script, not when the box arrives.
     */
    fun clearCapture() =
        mutable.update {
            val picks = if (it.pick != null) it.picks + 1 else it.picks
            it.copy(capturedTemplate = null, pick = null, picks = picks)
        }

    /** The PNG of an image target, for the thumbnail. Null when the script is not stored yet or the file is gone. */
    suspend fun templatePng(id: String): ByteArray? {
        val owner =
            mutable.value.script
                ?.id
                .orEmpty()
        if (owner.isBlank()) return null
        return (deps.templates.load(owner, id) as? Outcome.Success)?.value
    }

    /** Closes whichever confirmation is open. Only one can be at a time. */
    fun dismissDialog() =
        mutable.update { it.copy(confirmDiscard = false, confirmExport = false, confirmDelete = false) }

    /** Back: leaves at once when nothing changed, otherwise asks first. */
    fun onBack() =
        mutable.update { if (it.needsDiscardCheck) it.copy(confirmDiscard = true) else it.copy(finished = true) }

    fun discard() {
        keeper.forget()
        mutable.update { it.copy(confirmDiscard = false, finished = true) }
    }

    /**
     * Shares the script. One with pictures asks first unless [confirmed], because the pictures are cut from the
     * screen and may be private.
     */
    fun export(confirmed: Boolean = false) {
        val script = mutable.value.script ?: return
        if (!confirmed && script.templates.isNotEmpty()) {
            mutable.update { it.copy(confirmExport = true) }
            return
        }
        mutable.update { it.copy(confirmExport = false) }
        shareSaved()
    }

    /** Saves first, so the copy is of what is on screen, then copies the script and its pictures. */
    fun duplicate(copyName: String) {
        viewModelScope.launch {
            val saved = store(announce = false) ?: return@launch
            when (val copy = ScriptDuplicator.duplicate(saved.id, copyName, deps.scripts, deps.templates)) {
                is Outcome.Failure -> mutable.fail(copy.error)
                is Outcome.Success -> mutable.update { it.copy(message = EditorMessage.Duplicated(copy.value.name)) }
            }
        }
    }

    /** Saves first, since images are kept beside a stored script, then writes the file and asks the screen to share. */
    private fun shareSaved() {
        viewModelScope.launch {
            val saved = store(announce = false) ?: return@launch
            val exported =
                when (val built = ScriptExporter.build(saved, deps.templates, deps.appVersion)) {
                    is Outcome.Failure -> return@launch mutable.fail(built.error)
                    is Outcome.Success -> built.value
                }
            val file = ScriptExportFile(saved.name, exported.extension, exported.bytes)
            when (val written = deps.files.writeExport(file)) {
                is Outcome.Failure -> {
                    mutable.fail(written.error)
                }

                is Outcome.Success -> {
                    val mime = if (exported.kind == ExportKind.Json) MIME_JSON else MIME_BUNDLE
                    mutable.update { it.copy(share = ShareRequest(written.value, mime)) }
                }
            }
        }
    }

    fun shareHandled() = mutable.update { it.copy(share = null) }

    fun shareIntent(
        request: ShareRequest,
        title: String,
    ) = deps.files.shareIntent(request.uri, request.mime, title)

    fun askDelete() = mutable.update { it.copy(confirmDelete = true) }

    /** Deletes the stored script and leaves a copy for Home to offer an undo. A script never stored is just dropped. */
    fun confirmDelete() {
        val script = mutable.value.script ?: return
        viewModelScope.launch {
            if (script.id.isBlank()) {
                mutable.update { it.copy(confirmDelete = false, finished = true) }
                return@launch
            }
            when (val result = deps.scripts.delete(script.id)) {
                is Outcome.Failure -> {
                    mutable.update { it.copy(confirmDelete = false, message = EditorMessage.Failed(result.error)) }
                }

                is Outcome.Success -> {
                    deps.deleted.value = result.value ?: script
                    mutable.update { it.copy(confirmDelete = false, finished = true) }
                }
            }
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val CAPTURE_COUNTDOWN_SECONDS = 5
        private const val MS_PER_SECOND = 1000L
        private const val MIME_JSON = "application/json"
        private const val MIME_BUNDLE = "application/octet-stream"

        fun factory(
            graph: AppGraph,
            screen: ScreenSpec,
            scriptId: String?,
            smart: Boolean,
            defaultName: String,
        ) = viewModelFactory {
            initializer {
                val deps =
                    EditorDependencies(
                        graph.scripts,
                        graph.drafts,
                        graph.settings,
                        graph.templates,
                        graph.overlay,
                        graph.deletedScript,
                        graph.files,
                        graph.appVersion,
                    )
                EditorViewModel(deps, screen, scriptId, smart, defaultName, createSavedStateHandle())
            }
        }
    }
}

private fun MutableStateFlow<EditorUiState>.fail(error: AppError) {
    update { it.copy(message = EditorMessage.Failed(error)) }
}
