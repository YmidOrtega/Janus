package com.ymid.wakeonlan.ui.umbral

import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/** Only a direction and a monotonic timestamp cross into the visual layer. */
data class Transition(val signal: Signal, val startedAt: Long)

class UmbralView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    internal val sky = UmbralSky()
    private var compact = true
    private var last = 0L
    private var startX = 0f
    private var startY = 0f
    private var activePointer = -1
    private var visible = false
    var onMotionChanged: ((Boolean) -> Unit)? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = updateMotion()
    }

    private fun updateMotion() {
        sky.static = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (sky.static) cancelDrag()
        onMotionChanged?.invoke(!sky.static)
        last = 0
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer
        )
        updateMotion()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        cancelDrag()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) cancelDrag()
        last = 0
        if (hasWindowFocus) invalidate()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        last = 0
        if (visible) invalidate()
    }

    fun expand() {
        compact = false
        isClickable = true
        invalidate()
    }

    fun showSignals(signals: List<Signal>) {
        if (sky.signals == signals) return
        sky.signals = signals
        invalidate()
    }

    fun react(change: Transition) {
        // Returning to a screen must not replay an old power action.
        if (sky.static || SystemClock.elapsedRealtime() - change.startedAt > 3000L) return
        sky.react(change.signal, compact)
        invalidate()
    }

    fun restart() {
        sky.birth = sky.time
        sky.split = -5f
        sky.pulse = -5f
        sky.x = 0f
        sky.y = 0f
    }

    fun toggleSlow(): Boolean {
        sky.slow = !sky.slow
        return sky.slow
    }

    fun launch() {
        sky.x = 48f
        sky.y = -35f
    }

    fun openGate() { sky.split = sky.time }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visible && hasWindowFocus() && !sky.static) {
            val now = SystemClock.uptimeMillis()
            if (last != 0L) sky.advance((now - last) / 1000f)
            last = now
            postInvalidateDelayed(if (compact) 65L else 32L)
        }
        sky.draw(canvas, width, height, compact)
    }

    private fun cancelDrag() {
        activePointer = -1
        sky.held = false
    }

    override fun performClick(): Boolean {
        if (compact) return super.performClick()
        super.performClick()
        if (!sky.static) sky.pulse = sky.time
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (compact) return super.onTouchEvent(event)
        if (sky.static || width == 0 || height == 0) return false
        val z = min(width, height) / 200f
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointer = event.getPointerId(0)
                startX = event.x / z - sky.x
                startY = event.y / z - sky.y
                sky.held = true
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointer)
                if (index < 0) return true
                val x = event.getX(index)
                val y = event.getY(index)
                sky.x = (x / z - startX).coerceIn(-width / (2*z), width / (2*z))
                sky.y = (y / z - startY).coerceIn(-height / (2*z), height / (2*z))
                sky.gazeX = (2*x / width - 1).coerceIn(-1f, 1f)
                sky.gazeY = (2*y / height - 1).coerceIn(-1f, 1f)
            }
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == activePointer) cancelDrag()
            MotionEvent.ACTION_UP -> {
                if (sky.held) performClick()
                cancelDrag()
            }
            MotionEvent.ACTION_CANCEL -> cancelDrag()
        }
        return true
    }
}
