package com.zdmgold.autoclickernega.core.port

import com.zdmgold.autoclickernega.core.model.Rect
import com.zdmgold.autoclickernega.core.result.Outcome
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** A reference image cut from the live screen: where it was, and its PNG bytes. */
class CropResult(
    val box: Rect,
    val png: ByteArray,
    /** One flat colour: as a picture to look for, it could never be found. */
    val blank: Boolean = false,
)

/** What the app can ask of the floating overlay, which lives inside the accessibility service. */
interface OverlayPort {
    val panelVisible: StateFlow<Boolean>

    /** Crops the user took with the panel's own "add image target" button. The wizard and the editors listen here. */
    val panelCrops: SharedFlow<CropResult>

    fun showPanel(): Outcome<Unit>

    fun hidePanel(): Outcome<Unit>

    /**
     * Offers a floating Capture button, then dims the screen and lets the user drag a rectangle. Returns the cut-out image, or null when
     * the user cancels. The picture is taken from the screen as it was before the dimming.
     */
    suspend fun captureCrop(): Outcome<CropResult?>

    /**
     * Starts recording the user's taps and swipes over other apps. Each gesture is also played back, so the app under
     * the recording still receives it. Fails while a run is active.
     */
    fun startRecording(): Outcome<Unit>

    /** Ends the recording and adds what it saw to the draft as steps. Returns how many steps were added. */
    fun stopRecording(): Outcome<Int>
}
