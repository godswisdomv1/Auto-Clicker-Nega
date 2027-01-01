package com.zdmgold.autoclickernega.testing

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.AppSettings
import com.zdmgold.autoclickernega.core.model.ConsentState
import com.zdmgold.autoclickernega.core.model.EngineEvent
import com.zdmgold.autoclickernega.core.model.EngineState
import com.zdmgold.autoclickernega.core.model.Entitlement
import com.zdmgold.autoclickernega.core.model.RatingState
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.ScriptBody
import com.zdmgold.autoclickernega.core.port.CropResult
import com.zdmgold.autoclickernega.core.port.DraftStore
import com.zdmgold.autoclickernega.core.port.OverlayPort
import com.zdmgold.autoclickernega.core.port.RunRequest
import com.zdmgold.autoclickernega.core.port.ScriptMode
import com.zdmgold.autoclickernega.core.port.ScriptStore
import com.zdmgold.autoclickernega.core.port.ScriptSummary
import com.zdmgold.autoclickernega.core.port.ServiceBridge
import com.zdmgold.autoclickernega.core.port.SettingsStore
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/** In-memory stand-ins for the app's ports, shared by the view-model and screen tests. */
class FakeScriptStore(
    initial: List<Script> = emptyList(),
) : ScriptStore {
    private var clock = 0L
    private val items = MutableStateFlow(initial.associateBy { it.id })
    private val stamps = mutableMapOf<String, Long>().also { m -> initial.forEach { m[it.id] = ++clock } }

    val saved: List<Script> get() = items.value.values.toList()

    override val scripts: Flow<List<ScriptSummary>> =
        items.map { all ->
            all.values
                .map { s ->
                    val mode = if (s.body is ScriptBody.Simple) ScriptMode.Simple else ScriptMode.Smart
                    ScriptSummary(s.id, s.name, mode, s.itemCount, stamps[s.id] ?: 0L)
                }.sortedByDescending { it.updatedAtMs }
        }

    override suspend fun get(id: String): Outcome<Script?> = Outcome.Success(items.value[id])

    override suspend fun save(script: Script): Outcome<Script> {
        stamps[script.id] = ++clock
        items.value = items.value + (script.id to script)
        return Outcome.Success(script)
    }

    override suspend fun delete(id: String): Outcome<Script?> {
        val gone = items.value[id]
        items.value = items.value - id
        return Outcome.Success(gone)
    }

    override suspend fun restore(script: Script): Outcome<Unit> {
        items.value = items.value + (script.id to script)
        return Outcome.Success(Unit)
    }

    override suspend fun rename(
        id: String,
        name: String,
    ): Outcome<Unit> {
        val s = items.value[id] ?: return Outcome.Failure(AppError.Storage("missing"))
        items.value = items.value + (id to s.copy(name = name))
        return Outcome.Success(Unit)
    }

    override suspend fun duplicate(
        id: String,
        newName: String,
    ): Outcome<Script> {
        val s = items.value[id] ?: return Outcome.Failure(AppError.Storage("missing"))
        val copy = s.copy(id = id + "-copy", name = newName)
        return save(copy)
    }
}

class FakeTemplateStore : TemplateStore {
    private val files = mutableMapOf<Pair<String, String>, ByteArray>()

    override suspend fun save(
        scriptId: String,
        templateId: String,
        png: ByteArray,
    ): Outcome<Unit> {
        files[scriptId to templateId] = png
        return Outcome.Success(Unit)
    }

    override suspend fun load(
        scriptId: String,
        templateId: String,
    ): Outcome<ByteArray?> = Outcome.Success(files[scriptId to templateId])

    override suspend fun delete(
        scriptId: String,
        templateId: String,
    ): Outcome<Unit> {
        files.remove(scriptId to templateId)
        return Outcome.Success(Unit)
    }

    override suspend fun deleteAll(scriptId: String): Outcome<Unit> {
        files.keys.removeAll { it.first == scriptId }
        return Outcome.Success(Unit)
    }

    override suspend fun list(scriptId: String): Outcome<List<String>> =
        Outcome.Success(files.keys.filter { it.first == scriptId }.map { it.second })
}

class FakeServiceBridge : ServiceBridge {
    private val engine = MutableStateFlow<EngineState>(EngineState.Idle)
    override val state: StateFlow<EngineState> = engine.asStateFlow()
    override val events: SharedFlow<EngineEvent> = MutableSharedFlow()
    override val counters: StateFlow<Map<String, Int>> = MutableStateFlow(emptyMap())
    val started = mutableListOf<RunRequest>()
    var stops = 0

    override fun start(request: RunRequest): Outcome<Unit> {
        started += request
        return Outcome.Success(Unit)
    }

    override fun pause(): Outcome<Unit> = Outcome.Success(Unit)

    override fun resume(): Outcome<Unit> = Outcome.Success(Unit)

    override fun stop(): Outcome<Unit> {
        stops++
        return Outcome.Success(Unit)
    }

    fun setState(state: EngineState) {
        engine.value = state
    }
}

class FakeOverlay : OverlayPort {
    private val visible = MutableStateFlow(false)
    override val panelVisible: StateFlow<Boolean> = visible.asStateFlow()
    override val panelCrops: SharedFlow<CropResult> = MutableSharedFlow()
    var shown = 0

    override fun showPanel(): Outcome<Unit> {
        shown++
        visible.value = true
        return Outcome.Success(Unit)
    }

    override fun hidePanel(): Outcome<Unit> {
        visible.value = false
        return Outcome.Success(Unit)
    }

    var crop: CropResult? = null

    override suspend fun captureCrop(): Outcome<CropResult?> = Outcome.Success(crop)

    override fun startRecording(): Outcome<Unit> = Outcome.Success(Unit)

    override fun stopRecording(): Outcome<Int> = Outcome.Success(0)
}

class FakeDraftStore : DraftStore {
    private val current = MutableStateFlow<Script?>(null)
    override val draft: StateFlow<Script?> = current.asStateFlow()

    override fun begin(script: Script) {
        current.value = script
    }

    override fun update(transform: (Script) -> Script) {
        current.value = current.value?.let(transform)
    }

    override fun clear() {
        current.value = null
    }
}

class FakeSettingsStore(
    onboardingDone: Boolean = true,
) : SettingsStore {
    private val app = MutableStateFlow(AppSettings())
    private val consentState = MutableStateFlow(ConsentState())
    private val entitlementState = MutableStateFlow(Entitlement())
    private val ratingState = MutableStateFlow(RatingState())
    private val onboarding = MutableStateFlow(onboardingDone)

    override val settings: Flow<AppSettings> = app
    override val consent: Flow<ConsentState> = consentState
    override val entitlement: Flow<Entitlement> = entitlementState
    override val rating: Flow<RatingState> = ratingState
    override val onboardingDone: Flow<Boolean> = onboarding

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings): Outcome<Unit> {
        app.value = transform(app.value)
        return Outcome.Success(Unit)
    }

    override suspend fun saveConsent(state: ConsentState): Outcome<Unit> {
        consentState.value = state
        return Outcome.Success(Unit)
    }

    override suspend fun saveEntitlement(entitlement: Entitlement): Outcome<Unit> {
        entitlementState.value = entitlement
        return Outcome.Success(Unit)
    }

    override suspend fun updateRating(transform: (RatingState) -> RatingState): Outcome<Unit> {
        ratingState.value = transform(ratingState.value)
        return Outcome.Success(Unit)
    }

    override suspend fun setOnboardingDone(done: Boolean): Outcome<Unit> {
        onboarding.value = done
        return Outcome.Success(Unit)
    }

    override suspend fun clearAll(): Outcome<Unit> = Outcome.Success(Unit)
}
