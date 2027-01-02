package com.zdmgold.autoclickernega.service.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.zdmgold.autoclickernega.R
import com.zdmgold.autoclickernega.ui.theme.Tokens

/**
 * The step before a crop: a small floating 'Capture' and 'Cancel'. The rest of the screen stays usable, so the user
 * can go to any app, taking as long as they need, and capture when what they want is showing.
 */
class ReadyOverlay(
    private val service: AccessibilityService,
    private val theme: OverlayTheme,
) {
    private val windowManager: WindowManager = service.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null

    val isShown: Boolean get() = root != null

    /** Shows the buttons. [onChoice] gets true for Capture and false for Cancel. */
    fun show(onChoice: (Boolean) -> Unit) {
        if (root != null) return
        val bar = LinearLayout(service)
        bar.addView(button(R.string.capture_now, theme.accent, theme.onAccent) { onChoice(true) })
        bar.addView(button(R.string.capture_cancel, theme.surface, theme.text) { onChoice(false) })
        val params =
            WindowManager
                .LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    y = theme.dp(ABOVE_BOTTOM_DP)
                }
        try {
            windowManager.addView(bar, params)
            root = bar
        } catch (_: WindowManager.BadTokenException) {
            onChoice(false)
        } catch (_: IllegalStateException) {
            onChoice(false)
        }
    }

    fun hide() {
        root?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
                // Already gone.
            }
        }
        root = null
    }

    private fun button(
        label: Int,
        fill: Int,
        tint: Int,
        onClick: () -> Unit,
    ): TextView =
        TextView(service).apply {
            setText(label)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP)
            setTextColor(tint)
            typeface = theme.semibold
            background = roundedFill(fill, theme.dpf(Tokens.Radius.button))
            val pad = theme.dp(PADDING_DP)
            setPadding(pad * 2, pad, pad * 2, pad)
            minHeight = theme.dp(TOUCH_DP)
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
            pressFeedback()
        }

    private companion object {
        const val ABOVE_BOTTOM_DP = 72
        const val LABEL_SP = 17f
        const val PADDING_DP = 12
        const val TOUCH_DP = 48
    }
}
