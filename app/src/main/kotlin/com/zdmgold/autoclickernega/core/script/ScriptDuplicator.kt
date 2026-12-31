package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.port.ScriptStore
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome

/**
 * Copies a stored script together with its pictures. Pictures are kept per script, so copying the script alone
 * would leave the copy looking for pictures it does not have. A copy that cannot be completed is taken back.
 */
object ScriptDuplicator {
    suspend fun duplicate(
        id: String,
        newName: String,
        scripts: ScriptStore,
        templates: TemplateStore,
    ): Outcome<Script> {
        val pictures = LinkedHashMap<String, ByteArray>()
        val source =
            when (val found = scripts.get(id)) {
                is Outcome.Failure -> return found
                is Outcome.Success -> found.value
            }
        for (templateId in source?.templates?.keys.orEmpty()) {
            when (val picture = templates.load(id, templateId)) {
                is Outcome.Failure -> return picture
                is Outcome.Success -> pictures[templateId] = picture.value ?: return missingPicture()
            }
        }
        return when (val copy = scripts.duplicate(id, newName)) {
            is Outcome.Failure -> copy
            is Outcome.Success -> copyPictures(copy.value, pictures, scripts, templates)
        }
    }

    private suspend fun copyPictures(
        copy: Script,
        pictures: Map<String, ByteArray>,
        scripts: ScriptStore,
        templates: TemplateStore,
    ): Outcome<Script> {
        for ((templateId, png) in pictures) {
            val stored = templates.save(copy.id, templateId, png)
            if (stored is Outcome.Failure) {
                templates.deleteAll(copy.id)
                scripts.delete(copy.id)
                return stored
            }
        }
        return Outcome.Success(copy)
    }

    private fun missingPicture() = Outcome.Failure(AppError.Storage("a picture is missing"))
}
