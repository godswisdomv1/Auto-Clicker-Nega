package com.zdmgold.autoclickernega.core.script

import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.model.ScreenSpec
import com.zdmgold.autoclickernega.core.model.Script
import com.zdmgold.autoclickernega.core.model.TemplateRef
import com.zdmgold.autoclickernega.core.port.ScriptStore
import com.zdmgold.autoclickernega.core.port.TemplateStore
import com.zdmgold.autoclickernega.core.result.Outcome

/**
 * Turns a picture cut from the screen into a stored 'Tap when this appears' script. The wizard and the floating
 * panel both use it, so a picture taken from either place ends up the same way.
 */
object PictureScenario {
    private const val TEMPLATE_ID = "t1"

    suspend fun save(
        name: String,
        screen: ScreenSpec,
        box: Rect,
        png: ByteArray,
        scripts: ScriptStore,
        templates: TemplateStore,
    ): Outcome<Script> {
        val ref = TemplateRef(TEMPLATE_ID, "$TEMPLATE_ID.png", box.width, box.height, screen.density)
        val script = QuickScenarioFactory.tapWhenImage("", name, screen, ref, null)
        return ScenarioSaver.save(script, TEMPLATE_ID to png, scripts, templates)
    }
}
