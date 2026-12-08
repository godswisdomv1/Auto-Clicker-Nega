package com.zdmgold.autoclickernega.sink

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import java.io.File

/**
 * Debug builds only. A plain full-screen orange page that counts every touch it receives, so the emulator harness
 * can check exactly how many taps a run delivered, where, and when. It writes `taps.json` into the app's files after
 * each touch. Started with `secure=true` it marks its window secure, which makes the screen impossible to capture.
 */
class TapSinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("secure", false)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val sink = SinkView(this)
        setContentView(sink)
        sink.save()
    }
}

private const val ORANGE_RED = 255
private const val ORANGE_GREEN = 136
private const val ORANGE_BLUE = 0
private const val LABEL_SIZE = 64f
private const val LABEL_X = 40f
private const val LABEL_Y = 300f

private class SinkView(
    context: Context,
) : View(context) {
    private val downs = mutableListOf<Triple<Long, Int, Int>>()
    private var ups = 0
    private var moves = 0
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = LABEL_SIZE
        }

    init {
        setBackgroundColor(Color.rgb(ORANGE_RED, ORANGE_GREEN, ORANGE_BLUE))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawText("taps ${downs.size}  swipes-moves $moves", LABEL_X, LABEL_Y, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> downs += Triple(event.eventTime, event.rawX.toInt(), event.rawY.toInt())
            MotionEvent.ACTION_MOVE -> moves++
            MotionEvent.ACTION_UP -> ups++
            else -> Unit
        }
        save()
        invalidate()
        return true
    }

    fun save() {
        val body = downs.joinToString(",") { "[${it.first},${it.second},${it.third}]" }
        File(context.filesDir, "taps.json").writeText("{\"downs\":[$body],\"ups\":$ups,\"moves\":$moves}")
    }
}
