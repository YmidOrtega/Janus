package com.ymid.wakeonlan.ui.umbral

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.MediatorLiveData
import com.ymid.wakeonlan.persistence.models.DeviceStatus
import com.ymid.wakeonlan.ui.list.status.DeviceStatusBoard

/** Observe only the existing list checks. The canvas never receives endpoints or credentials. */
class UmbralFeed : MediatorLiveData<List<Signal>>() {
    private val board = DeviceStatusBoard.getInstance()
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { refresh() }
    private var ids = IntArray(0)
    private var previous = emptyMap<Int, Signal>()
    private val events = MutableLiveData<Transition>()
    val transitions: LiveData<Transition> get() = events

    init {
        addSource(board.changes) { refresh() }
    }

    fun setIds(snapshot: IntArray) {
        ids = snapshot
        refresh()
    }

    override fun onActive() {
        super.onActive()
        refresh()
    }

    override fun onInactive() {
        main.removeCallbacks(expire)
        super.onInactive()
    }

    private fun refresh() {
        if (!hasActiveObservers()) return
        main.removeCallbacks(expire)
        var next = Long.MAX_VALUE
        val current = ids.associateWith { id ->
            val wake = board.wakeRemainingMs(id)
            val stop = board.shutdownRemainingMs(id)
            if (wake > 0 || stop > 0) {
                next = minOf(next, maxOf(wake, stop))
                if (wake > 0) Signal.WAKING else Signal.STOPPING
            } else when (board.getStatus(id)) {
                DeviceStatus.ONLINE -> Signal.ONLINE
                DeviceStatus.OFFLINE -> Signal.OFFLINE
                else -> Signal.UNKNOWN
            }
        }
        val signals = current.values.toList()
        val changes = current.mapNotNull { (id, state) ->
            val before = previous[id] ?: return@mapNotNull null
            if (before == state) return@mapNotNull null
            // A timeout, initial discovery or a reordered list is not a power event.
            when (state) {
                Signal.WAKING, Signal.STOPPING -> state
                Signal.ONLINE -> state.takeIf { before == Signal.OFFLINE || before == Signal.WAKING }
                Signal.OFFLINE -> state.takeIf { before == Signal.ONLINE || before == Signal.STOPPING }
                Signal.UNKNOWN -> null
            }
        }
        previous = current
        if (signals != value) value = signals
        changes.lastOrNull()?.let { events.value = Transition(it, SystemClock.elapsedRealtime()) }
        // A silent device can stay offline without emitting another status change.
        if (next != Long.MAX_VALUE) main.postDelayed(expire, next)
    }
}
