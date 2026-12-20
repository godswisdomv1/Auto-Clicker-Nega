package com.zdmgold.autoclickernega.ui.editor

import androidx.lifecycle.SavedStateHandle
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.result.Outcome
import com.zdmgold.autoclickernega.core.script.ScriptCodec

/**
 * Keeps an unsaved script in the system's saved state, so that if the system ends the app while it is in the
 * background, the editor comes back with what was typed. Pictures are already stored beside the script, so only the
 * script itself is kept here. A script too large for saved state is not kept, since an oversized state would make the
 * system refuse all of it.
 */
class DraftKeeper(
    private val handle: SavedStateHandle,
) {
    /** What was kept before this editor started, read once so that clearing it later cannot lose it. */
    private val pending: String? = handle.get<String>(KEY)

    /** The state with the kept script put back in, or the state as it is when there is nothing usable to put back. */
    fun restore(state: EditorUiState): EditorUiState {
        val text = pending ?: return state
        val current = state.script ?: return state
        val kept = (ScriptCodec.decode(text) as? Outcome.Success)?.value ?: return state
        return state.copy(script = kept.copy(id = current.id))
    }

    /** Keeps the script while it differs from what is stored, and lets go of it once it does not. */
    fun keep(
        script: Script?,
        baseline: Script?,
    ) {
        val json = if (script != null && script != baseline) ScriptCodec.encode(script) else null
        if (json != null && json.length <= MAX_CHARS) handle[KEY] = json else handle.remove<String>(KEY)
    }

    fun forget() {
        handle.remove<String>(KEY)
    }

    companion object {
        const val KEY = "unsavedScript"
        const val MAX_CHARS = 300_000
    }
}
