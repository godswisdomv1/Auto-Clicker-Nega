package com.zdmgold.autoclickernega.service.record

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.zdmgold.autoclickernega.core.model.Action
import com.zdmgold.autoclickernega.core.port.GesturePort
import com.zdmgold.autoclickernega.core.script.RecordToSteps
import com.zdmgold.autoclickernega.core.script.RecordedGesture
import com.zdmgold.autoclickernega.service.overlay.OverlayTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The record layer: a transparent full-screen window that sees every touch. A layer cannot watch a touch and also let
 * it through, so it takes the gesture, records it, then plays the same gesture back through the accessibility
 * gesture API so the app underneath still receives it. While the replay runs the layer lets touches pass.
 */
class RecordLayer(
    private val service: AccessibilityService,
    private val theme: OverlayTheme,
    private val gestures: GesturePort,
    private val scope: CoroutineScope,
    private val onChanged: () -> Unit,
) {
    private val windowManager: WindowManager = service.getSystemService(WindowManager::class.java)
    private val recorder = GestureRecorder(theme.dp(TAP_SLOP_DP))
    private var view: RecordView? = null
    private var params: WindowManager.LayoutParams? = null
    private var replay: Job? = null

    @Volatile
    private var replaying = false

    val isRecording: Boolean get() = view != null
    val count: Int get() = recorder.count

    fun start(): Boolean {
        if (view != null) return true
        val v = RecordView(service, theme, ::onStroke)
        val p =
            WindowManager
                .LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    TOUCHABLE_FLAGS,
                    PixelFormat.TRANSLUCENT,
                ).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.START }
        return try {
            windowManager.addView(v, p)
            view = v
            params = p
            recorder.begin(SystemClock.uptimeMillis())
            true
        } catch (_: WindowManager.BadTokenException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    /** Ends the recording and returns what was seen. */
    fun stop(): List<RecordedGesture> {
        replay?.cancel()
        replay = null
        view?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
                // Already gone.
            }
        }
        view = null
        params = null
        return recorder.finish()
    }

    private fun onStroke(samples: List<TouchSample>) {
        // A gesture the layer played back itself must never be recorded again.
        if (replaying) return
        val gesture = recorder.add(samples) ?: return
        onChanged()
        val action = RecordToSteps.toSteps(listOf(gesture)).firstOrNull() as? Action.Gesture ?: return
        replaying = true
        replay =
            scope.launch {
                try {
                    setTouchable(false)
                    delay(PASS_THROUGH_SETTLE_MS)
                    gestures.dispatch(action)
                    setTouchable(true)
                    delay(PASS_THROUGH_SETTLE_MS)
                } finally {
                    replaying = false
                }
            }
    }

    private fun setTouchable(touchable: Boolean) {
        val v = view ?: return
        val p = params ?: return
        p.flags = if (touchable) TOUCHABLE_FLAGS else TOUCHABLE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        try {
            windowManager.updateViewLayout(v, p)
        } catch (_: IllegalArgumentException) {
            // Already gone.
        }
    }

    private companion object {
        const val TAP_SLOP_DP = 12
        const val PASS_THROUGH_SETTLE_MS = 150L
        const val TOUCHABLE_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    }
}

/** Draws a thin border so it is plain that recording is on, and gathers the first finger's path. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class RecordView(
    context: Context,
    theme: OverlayTheme,
    private val onStroke: (List<TouchSample>) -> Unit,
) : View(context) {
    private val border =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = theme.dpf(BORDER_DP)
            color = theme.error
        }
    private val samples = mutableListOf<TouchSample>()
    private var activeId = MotionEvent.INVALID_POINTER_ID

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val half = border.strokeWidth / 2
        canvas.drawRect(half, half, width - half, height - half, border)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeId = event.getPointerId(0)
                samples.clear()
                addSample(event, 0)
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activeId)
                if (index >= 0) {
                    for (h in 0 until event.historySize) addHistorical(event, index, h)
                    addSample(event, index)
                }
            }

            MotionEvent.ACTION_UP -> {
                val index = event.findPointerIndex(activeId)
                if (index >= 0) addSample(event, index)
                finishStroke()
            }

            MotionEvent.ACTION_CANCEL -> {
                samples.clear()
                activeId = MotionEvent.INVALID_POINTER_ID
            }

            else -> {
                Unit
            }
        }
        return true
    }

    private fun addSample(
        event: MotionEvent,
        index: Int,
    ) {
        samples += TouchSample(screenX(event, index), screenY(event, index), event.eventTime)
    }

    private fun addHistorical(
        event: MotionEvent,
        index: Int,
        h: Int,
    ) {
        // The window is not at the screen's origin, so the shift between its coordinates and the screen's is added.
        samples +=
            TouchSample(
                (event.getHistoricalX(index, h) + shiftX(event, index)).toInt(),
                (event.getHistoricalY(index, h) + shiftY(event, index)).toInt(),
                event.getHistoricalEventTime(h),
            )
    }

    private fun shiftX(
        event: MotionEvent,
        index: Int,
    ) = event.getRawX(index) - event.getX(index)

    private fun shiftY(
        event: MotionEvent,
        index: Int,
    ) = event.getRawY(index) - event.getY(index)

    private fun screenX(
        event: MotionEvent,
        index: Int,
    ) = event.getRawX(index).toInt()

    private fun screenY(
        event: MotionEvent,
        index: Int,
    ) = event.getRawY(index).toInt()

    private fun finishStroke() {
        val stroke = samples.toList()
        samples.clear()
        activeId = MotionEvent.INVALID_POINTER_ID
        if (stroke.isNotEmpty()) onStroke(stroke)
    }

    private companion object {
        const val BORDER_DP = 3f
    }
}
