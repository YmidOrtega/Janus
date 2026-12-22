package com.ymid.wakeonlan.ui.umbral

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.Observer
import com.ymid.wakeonlan.R
import com.ymid.wakeonlan.databinding.DialogUmbralBinding
import com.ymid.wakeonlan.persistence.models.DeviceStatus
import com.ymid.wakeonlan.ui.list.status.DeviceStatusBoard
import com.ymid.wakeonlan.ui.list.status.DeviceStatusSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "es-rES-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UmbralTest {
    private val states = listOf(Signal.ONLINE, Signal.WAKING, Signal.OFFLINE, Signal.UNKNOWN)

    @Test fun usesOnlyListedDevicesAndExpiresSilentWake() {
        val board = DeviceStatusBoard.getInstance()
        val feed = UmbralFeed()
        val obs = Observer<List<Signal>> {}
        feed.setIds(intArrayOf(7, 9, 12, 15))
        feed.observeForever(obs)
        try {
            board.record(7, DeviceStatusSnapshot(DeviceStatus.ONLINE, 5L))
            board.record(42, DeviceStatusSnapshot(DeviceStatus.ONLINE, 1L))
            board.record(9, DeviceStatusSnapshot(DeviceStatus.OFFLINE, null))
            board.markWakeSent(9)
            board.record(12, DeviceStatusSnapshot(DeviceStatus.OFFLINE, null))
            assertEquals(states, feed.value)
            shadowOf(Looper.getMainLooper()).idleFor(121, TimeUnit.SECONDS)
            assertEquals(Signal.OFFLINE, feed.value!![1])
            board.markWakeSent(9)
            board.record(9, DeviceStatusSnapshot(DeviceStatus.ONLINE, 3L))
            assertEquals(Signal.ONLINE, feed.value!![1])
            feed.setIds(intArrayOf())
            assertTrue(feed.value!!.isEmpty())
        } finally {
            feed.removeObserver(obs)
        }
    }

    @Test fun birthGateAndReducedMotionUseTheNativeCanvas() {
        val theme = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_WakeOnLan_Umbral)
        val ui = DialogUmbralBinding.inflate(LayoutInflater.from(theme))
        ui.sky.expand()
        ui.renderSignals(emptyList())
        assertEquals(theme.getString(R.string.umbral_empty), ui.summary.text)
        ui.renderSignals(states)
        assertTrue(ui.summary.text.contains(theme.getString(R.string.umbral_waking, 1)))
        fun draw(name: String, w: Int = 720, h: Int = 1440): Bitmap {
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, w, h)
            val pixels = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            pixels.eraseColor(0xFF060A12.toInt())
            ui.root.draw(Canvas(pixels))
            System.getenv("CAOS_CAPTURAS")?.let {
                File(it, "$name.png").outputStream().use { stream ->
                    pixels.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
            }
            return pixels
        }

        val sky = ui.sky.sky
        repeat(12) { sky.advance(0.04f) }
        val birth = draw("umbral-birth")
        repeat(50) { sky.advance(0.04f) }
        val gate = draw("umbral")
        assertFalse(birth.sameAs(gate))
        ui.sky.openGate()
        repeat(45) { sky.advance(0.04f) }
        assertFalse(gate.sameAs(draw("umbral-cross")))
        draw("umbral-wide", 1440, 640)
        sky.static = true
        val still = draw("umbral-still")
        sky.advance(1f)
        assertTrue(still.sameAs(draw("umbral-still")))
    }

    @Test fun gestureReturnsToCenterAndControlsOnlyAffectAnimation() {
        val view = UmbralView(RuntimeEnvironment.getApplication())
        view.layout(0, 0, 400, 600)
        view.expand()
        view.showSignals(states)
        fun gesture(action: Int, x: Float) {
            val e = MotionEvent.obtain(0, 20, action, x, 300f, 0)
            view.onTouchEvent(e)
            e.recycle()
        }
        gesture(MotionEvent.ACTION_DOWN, 200f)
        gesture(MotionEvent.ACTION_MOVE, 280f)
        assertTrue(view.sky.held)
        assertEquals(40f, view.sky.x, 0.01f)
        gesture(MotionEvent.ACTION_UP, 280f)
        assertFalse(view.sky.held)
        repeat(100) { view.sky.advance(0.04f) }
        assertEquals(0f, view.sky.x, 0.05f)
        view.launch()
        assertTrue(view.sky.x > 0)
        view.restart()
        assertEquals(0f, view.sky.x, 0f)
        assertTrue(view.toggleSlow())
        val before = view.sky.time
        view.sky.advance(0.05f)
        assertEquals(0.02f, view.sky.time - before, 0.001f)
        assertEquals(states, view.sky.signals)
    }

    @Test fun realTransitionsAreDistinctFromDiscoveryReorderingAndTimeouts() {
        val board = DeviceStatusBoard.getInstance()
        val feed = UmbralFeed()
        val transitions = mutableListOf<Signal>()
        val obs = Observer<List<Signal>> {}
        val effects = Observer<Transition> { transitions.add(it.signal) }
        // The board is process-scoped, including when Robolectric reuses its sandbox.
        for (id in intArrayOf(3, 4)) {
            board.record(id, DeviceStatusSnapshot(DeviceStatus.UNKNOWN, null))
        }
        feed.setIds(intArrayOf(3, 4))
        feed.observeForever(obs)
        feed.transitions.observeForever(effects)
        fun record(id: Int, state: DeviceStatus) {
            board.record(id, DeviceStatusSnapshot(state, null))
        }
        try {
            record(3, DeviceStatus.OFFLINE)
            record(4, DeviceStatus.ONLINE)
            feed.setIds(intArrayOf(4, 3))
            assertEquals(emptyList<Signal>(), transitions)
            board.markWakeSent(3)
            record(3, DeviceStatus.OFFLINE)
            record(3, DeviceStatus.ONLINE)
            record(3, DeviceStatus.ONLINE)
            board.markShutdownSent(3)
            record(3, DeviceStatus.ONLINE)
            assertEquals(Signal.STOPPING, feed.value!![1])
            record(3, DeviceStatus.OFFLINE)
            assertEquals(listOf(Signal.WAKING, Signal.ONLINE, Signal.STOPPING, Signal.OFFLINE), transitions)
            transitions.clear()
            board.markShutdownSent(4)
            shadowOf(Looper.getMainLooper()).idleFor(121, TimeUnit.SECONDS)
            assertEquals(Signal.ONLINE, feed.value!![0])
            assertEquals(listOf(Signal.STOPPING), transitions)
            record(4, DeviceStatus.OFFLINE)
            record(4, DeviceStatus.ONLINE)
            assertEquals(listOf(Signal.STOPPING, Signal.OFFLINE, Signal.ONLINE), transitions)
        } finally {
            feed.removeObserver(obs)
            feed.transitions.removeObserver(effects)
        }
    }

    @Test fun thePortalExpandsAndContractsOnBothSurfaces() {
        fun frame(state: Signal, compact: Boolean, static: Boolean): Bitmap {
            val sky = UmbralSky()
            sky.time = 4f
            sky.static = static
            sky.react(state, compact)
            sky.time += 1.1f
            val side = if (compact) 96 else 560
            val pixels = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            sky.draw(Canvas(pixels), side, side, compact)
            if (!compact && !static) System.getenv("CAOS_CAPTURAS")?.let {
                File(it, "janus-$state.png").outputStream().use { output ->
                    pixels.compress(Bitmap.CompressFormat.PNG, 100, output)
                }
            }
            return pixels
        }
        for (compact in listOf(true, false)) {
            assertFalse(frame(Signal.ONLINE, compact, false).sameAs(frame(Signal.OFFLINE, compact, false)))
            assertTrue(frame(Signal.ONLINE, compact, true).sameAs(frame(Signal.OFFLINE, compact, true)))
        }
    }

    /** Optional frame export uses the same clock, drawing code and signals as the app. */
    @Test fun powerCycleReturnsToIdle() {
        val sky = UmbralSky()
        val directory = System.getenv("UMBRAL_FRAMES")
        val pixels = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(pixels)
        for (frame in 0 until 240) {
            val state = when (frame) {
                0 -> Signal.OFFLINE
                45 -> Signal.WAKING
                85 -> Signal.ONLINE
                145 -> Signal.STOPPING
                185 -> Signal.OFFLINE
                else -> null
            }
            if (state != null) {
                sky.signals = listOf(state, Signal.OFFLINE, Signal.UNKNOWN)
                if (frame > 0) sky.react(state, false)
            }
            sky.advance(0.05f)
            if (directory != null) {
                sky.draw(canvas, pixels.width, pixels.height, false)
                File(directory, frame.toString().padStart(3, '0') + ".png").outputStream().use {
                    pixels.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        assertEquals(Signal.OFFLINE, sky.signals.first())
        assertEquals(12f, sky.time, 0.01f)
    }
}
