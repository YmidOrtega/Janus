package com.ymid.wakeonlan.ui.umbral

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.MediatorLiveData
import com.ymid.wakeonlan.persistence.models.DeviceStatus
import com.ymid.wakeonlan.ui.list.status.DeviceStatusBoard

/** Observe only the existing list checks. The canvas never receives endpoints or credentials. */
class UmbralFeed : MediatorLiveData<List<Signal>>() {
    private val board = DeviceStatusBoard.getInstance()
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { refresh() }
    private var ids = IntArray(0)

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
        val signals = ids.map { id ->
            val remaining = board.wakeRemainingMs(id)
            if (remaining > 0) {
                next = minOf(next, remaining)
                Signal.WAKING
            } else when (board.getStatus(id)) {
                DeviceStatus.ONLINE -> Signal.ONLINE
                DeviceStatus.OFFLINE -> Signal.OFFLINE
                else -> Signal.UNKNOWN
            }
        }
        if (signals != value) value = signals
        // A silent device can stay offline without emitting another status change.
        if (next != Long.MAX_VALUE) main.postDelayed(expire, next)
    }
}
