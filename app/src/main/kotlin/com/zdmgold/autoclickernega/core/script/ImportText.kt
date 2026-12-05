package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.error.AppError
import com.zdmgold.autoclickernega.core.error.ImportProblem
import com.zdmgold.autoclickernega.core.model.Limits
import com.zdmgold.autoclickernega.core.result.Outcome

/** Turns pasted text into the bytes the importer reads. Only plain JSON can be pasted, never a .nega bundle. */
object ImportText {
    fun toBytes(text: String): Outcome<ByteArray> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Outcome.Failure(AppError.MalformedImport(ImportProblem.BadJson))
        val bytes = trimmed.toByteArray(Charsets.UTF_8)
        if (bytes.size > Limits.MAX_SCRIPT_JSON_BYTES) {
            return Outcome.Failure(AppError.MalformedImport(ImportProblem.TooLarge))
        }
        return Outcome.Success(bytes)
    }
}
