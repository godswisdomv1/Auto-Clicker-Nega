package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.port.ScriptStore
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome

/**
 * Stores a wizard script, and its one picture if it has one. If the picture cannot be stored the script is taken
 * back out, so the library never holds a script whose image is missing.
 */
object ScenarioSaver {
    suspend fun save(
        script: Script,
        picture: Pair<String, ByteArray>?,
        scripts: ScriptStore,
        templates: TemplateStore,
    ): Outcome<Script> {
        val stored =
            when (val saved = scripts.save(script)) {
                is Outcome.Failure -> return saved
                is Outcome.Success -> saved.value
            }
        if (picture != null) {
            val result = templates.save(stored.id, picture.first, picture.second)
            if (result is Outcome.Failure) {
                scripts.delete(stored.id)
                templates.deleteAll(stored.id)
                return result
            }
        }
        return Outcome.Success(stored)
    }
}
