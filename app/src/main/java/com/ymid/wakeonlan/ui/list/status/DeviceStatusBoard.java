package com.ymid.wakeonlan.ui.list.status;

import android.os.SystemClock;

import androidx.annotation.MainThread;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ymid.wakeonlan.persistence.models.DeviceStatus;

/**
 * In-memory record of the latest status checks, shared by the device list rows and the header.
 * Keeps a short latency history per device (for the sparkline) and remembers which devices were
 * just sent a magic packet, so a row can show "waking" until the device answers.
 * Only touched from the main thread.
 */
public final class DeviceStatusBoard {

    public static final int HISTORY_SIZE = 24;
    private static final long ACTION_WINDOW_MS = 120_000;

    private static final DeviceStatusBoard INSTANCE = new DeviceStatusBoard();

    private final Map<Integer, Deque<Long>> latencyHistory = new HashMap<>();
    private final Map<Integer, DeviceStatus> lastStatus = new HashMap<>();
    private final Map<Integer, Long> wakeSentAt = new HashMap<>();
    private final Map<Integer, Long> shutdownSentAt = new HashMap<>();
    private final MutableLiveData<Long> changes = new MutableLiveData<>(0L);

    private DeviceStatusBoard() {
    }

    public static DeviceStatusBoard getInstance() {
        return INSTANCE;
    }

    /** Emits a new value every time a status is recorded. */
    public LiveData<Long> getChanges() {
        return changes;
    }

    @MainThread
    public void record(int deviceId, DeviceStatusSnapshot snapshot) {
        DeviceStatus status = snapshot.getStatus();
        if (status == DeviceStatus.ONLINE) {
            wakeSentAt.remove(deviceId);
            Long latency = snapshot.getLatencyMs();
            if (latency != null) {
                Deque<Long> history = latencyHistory.computeIfAbsent(deviceId, id -> new ArrayDeque<>());
                history.addLast(latency);
                while (history.size() > HISTORY_SIZE) {
                    history.removeFirst();
                }
            }
        } else if (status == DeviceStatus.OFFLINE) {
            shutdownSentAt.remove(deviceId);
            latencyHistory.remove(deviceId);
        }

        DeviceStatus previous = lastStatus.put(deviceId, status);
        if (previous != status || status == DeviceStatus.ONLINE) {
            changes.setValue(SystemClock.elapsedRealtime());
        }
    }

    @MainThread
    public void markWakeSent(int deviceId) {
        shutdownSentAt.remove(deviceId);
        wakeSentAt.put(deviceId, SystemClock.elapsedRealtime());
        changes.setValue(SystemClock.elapsedRealtime());
    }

    @MainThread
    public void markShutdownSent(int deviceId) {
        wakeSentAt.remove(deviceId);
        if (getStatus(deviceId) != DeviceStatus.OFFLINE) {
            shutdownSentAt.put(deviceId, SystemClock.elapsedRealtime());
        }
        changes.setValue(SystemClock.elapsedRealtime());
    }

    @MainThread
    public boolean isWaking(int deviceId) {
        return wakeRemainingMs(deviceId) > 0;
    }

    @MainThread
    public DeviceStatus getStatus(int deviceId) {
        return lastStatus.getOrDefault(deviceId, DeviceStatus.UNKNOWN);
    }

    @MainThread
    public long wakeRemainingMs(int deviceId) {
        return getStatus(deviceId) == DeviceStatus.ONLINE ? 0 : remainingMs(wakeSentAt, deviceId);
    }

    @MainThread
    public long shutdownRemainingMs(int deviceId) {
        return remainingMs(shutdownSentAt, deviceId);
    }

    private long remainingMs(Map<Integer, Long> pending, int deviceId) {
        Long sentAt = pending.get(deviceId);
        if (sentAt == null) return 0;
        long elapsed = SystemClock.elapsedRealtime() - sentAt;
        if (elapsed > ACTION_WINDOW_MS) {
            pending.remove(deviceId);
            return 0;
        }
        return ACTION_WINDOW_MS - elapsed + 1;
    }

    @MainThread
    public List<Long> getLatencyHistory(int deviceId) {
        Deque<Long> history = latencyHistory.get(deviceId);
        return history == null ? new ArrayList<>() : new ArrayList<>(history);
    }

    @MainThread
    public int countOnline(Collection<Integer> deviceIds) {
        int online = 0;
        for (Integer id : deviceIds) {
            if (lastStatus.get(id) == DeviceStatus.ONLINE) {
                online++;
            }
        }
        return online;
    }
}
