package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome

/**
 * Builds the file to share for a stored script. Its images are read from the template store, because they are kept
 * beside the stored script. An image that is missing is a failure, never a bundle with a hole in it.
 */
object ScriptExporter {
    suspend fun build(
        script: Script,
        templates: TemplateStore,
        appVersion: String,
    ): Outcome<Export> {
        val images = linkedMapOf<String, ByteArray>()
        for (id in script.templates.keys) {
            when (val loaded = templates.load(script.id, id)) {
                is Outcome.Failure -> {
                    return loaded
                }

                is Outcome.Success -> {
                    images[id] = loaded.value ?: return Outcome.Failure(AppError.Storage("an image is missing"))
                }
            }
        }
        return ScriptImporter.export(script, images, appVersion)
    }
}
