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
private const val MAX_PATH_POINTS = 400

/** One touch, first finger down to last finger up: where it began and ended, extra fingers, and the first path. */
private class Gesture(
    val down: Pair<Int, Int>,
) {
    var up: Pair<Int, Int> = down
    var maxPointers = 1
    val extraFingers = mutableListOf<Pair<Int, Int>>()
    val path = mutableListOf<Pair<Int, Int>>()

    private fun pairs(list: List<Pair<Int, Int>>) = list.joinToString(",", "[", "]") { "[${it.first},${it.second}]" }

    fun json() =
        "{\"down\":[${down.first},${down.second}],\"up\":[${up.first},${up.second}],\"max\":$maxPointers," +
            "\"extra\":${pairs(extraFingers)},\"path\":${pairs(path)}}"
}

private class GestureLog {
    private val done = mutableListOf<Gesture>()
    private var current: Gesture? = null

    fun onEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                current = Gesture(event.rawX.toInt() to event.rawY.toInt())
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                current?.extraFingers?.add(event.getRawX(i).toInt() to event.getRawY(i).toInt())
            }

            MotionEvent.ACTION_MOVE -> {
                current?.let {
                    if (it.path.size < MAX_PATH_POINTS) {
                        it.path.add(event.getRawX(0).toInt() to event.getRawY(0).toInt())
                    }
                }
            }

            else -> {
                Unit
            }
        }
        current?.let { it.maxPointers = maxOf(it.maxPointers, event.pointerCount) }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            current?.let {
                it.up = event.rawX.toInt() to event.rawY.toInt()
                done.add(it)
            }
            current = null
        }
    }

    fun json() = done.joinToString(",", "[", "]") { it.json() }
}

private class SinkView(
    context: Context,
) : View(context) {
    private val downs = mutableListOf<Triple<Long, Int, Int>>()
    private var ups = 0
    private var moves = 0
    private val gestures = GestureLog()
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
        gestures.onEvent(event)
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
        val json = "{\"downs\":[$body],\"ups\":$ups,\"moves\":$moves,\"gestures\":${gestures.json()}}"
        File(context.filesDir, "taps.json").writeText(json)
    }
}
