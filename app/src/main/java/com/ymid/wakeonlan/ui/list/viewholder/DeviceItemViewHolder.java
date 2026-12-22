package com.ymid.wakeonlan.ui.list.viewholder;

import android.view.View;
import android.provider.Settings;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.List;

import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.common.base.Strings;

import com.ymid.wakeonlan.R;
import com.ymid.wakeonlan.persistence.models.Device;
import com.ymid.wakeonlan.persistence.models.DeviceStatus;
import com.ymid.wakeonlan.shutdown.ShutdownModelFactory;
import com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity;
import com.ymid.wakeonlan.ui.LauncherIconManager;
import com.ymid.wakeonlan.ui.ObfuscatedTextView;
import com.ymid.wakeonlan.ui.list.DeviceClickedCallback;
import com.ymid.wakeonlan.ui.list.SparklineView;
import com.ymid.wakeonlan.ui.list.status.DeviceStatusBoard;
import com.ymid.wakeonlan.ui.list.status.DeviceStatusListener;
import com.ymid.wakeonlan.ui.list.status.DeviceStatusSnapshot;
import com.ymid.wakeonlan.ui.list.status.pool.StatusTestType;
import com.ymid.wakeonlan.ui.list.status.pool.StatusTesterPool;

public class DeviceItemViewHolder extends RecyclerView.ViewHolder {

    private enum RowState { UNKNOWN, ONLINE, OFFLINE, WAKING, STOPPING }

    private final View summary;
    private final View details;
    private final View latencyGroup;
    private final TextView stateLabel;
    private final View deviceStatus;
    private final TextView deviceName;
    private final ObfuscatedTextView deviceMacAddress;
    private final TextView deviceIp;
    private final TextView deviceStatusDetails;
    private final SparklineView latencySparkline;
    private final TextView wakeLog;

    private final TextView editButton;
    private final TextView sendWolButton;
    private final TextView shutdownButton;
    private final DeviceClickedCallback deviceClickedCallback;
    private final StatusTesterPool statusTesterPool;
    private final DeviceStatusBoard statusBoard = DeviceStatusBoard.getInstance();

    private Device device;
    private boolean drivesLauncherIcon;
    private boolean shutdownAvailable;
    private RowState shownState;

    public DeviceItemViewHolder(View view, DeviceClickedCallback deviceClickedCallback, StatusTesterPool statusTesterPool) {
        super(view);
        summary = view.findViewById(R.id.device_summary);
        details = view.findViewById(R.id.device_details);
        latencyGroup = view.findViewById(R.id.latency_group);
        stateLabel = view.findViewById(R.id.device_state_label);
        summary.setOnClickListener(v -> {
            if (Settings.Global.getFloat(v.getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f) {
                TransitionManager.beginDelayedTransition((ViewGroup) itemView, new AutoTransition().setDuration(95));
            }
            setExpanded(details.getVisibility() != View.VISIBLE);
        });
        deviceStatus = view.findViewById(R.id.device_status);
        deviceName = view.findViewById(R.id.device_name);
        deviceMacAddress = view.findViewById(R.id.device_mac);
        deviceIp = view.findViewById(R.id.device_ip);
        deviceStatusDetails = view.findViewById(R.id.device_status_details);
        latencySparkline = view.findViewById(R.id.device_latency_sparkline);
        wakeLog = view.findViewById(R.id.device_wake_log);

        editButton = view.findViewById(R.id.edit);
        sendWolButton = view.findViewById(R.id.send_wol);
        shutdownButton = view.findViewById(R.id.shutdown);
        this.deviceClickedCallback = deviceClickedCallback;
        this.statusTesterPool = statusTesterPool;
    }

    public synchronized void fromDevice(Device device, boolean drivesLauncherIcon) {
        if (this.device == null || this.device.id != device.id) {
            TransitionManager.endTransitions((ViewGroup) itemView);
            setExpanded(false);
        }
        this.device = device;
        this.drivesLauncherIcon = drivesLauncherIcon;

        deviceName.setText(device.name);
        deviceMacAddress.setObfuscatedText(device.macAddress);
        // Without a status IP there is no meaningful address to show; the broadcast address would mislead
        if (Strings.isNullOrEmpty(device.statusIp)) {
            deviceIp.setText(R.string.device_status_short_unknown);
        } else {
            deviceIp.setText(device.statusIp);
        }

        setOnClickHandler(device);
        setOnEditClickHandler(device);
        setShutdownClickHandler(device);
        startDeviceStatusQuery(device);
    }

    private void setExpanded(boolean expanded) {
        details.setVisibility(expanded ? View.VISIBLE : View.GONE);
        deviceName.setMaxLines(expanded ? Integer.MAX_VALUE : 1);
        deviceIp.setMaxLines(expanded ? Integer.MAX_VALUE : 1);
    }

    public void setOnClickHandler(Device device) {
        sendWolButton.setOnClickListener(view -> {
            AuthenticatedDeviceActionActivity.startWake(view.getContext(), device.id);
            deviceClickedCallback.onDeviceClicked(deviceName.getText().toString());
        });
    }

    public void setOnEditClickHandler(Device device) {
        editButton.setOnClickListener(view -> {
            AuthenticatedDeviceActionActivity.startEdit(view.getContext(), device.id);
        });
    }

    public void setShutdownClickHandler(Device device) {
        shutdownAvailable = ShutdownModelFactory.fromDevice(device).isPresent();
        if (shutdownAvailable) {
            shutdownButton.setOnClickListener(v -> {
                AuthenticatedDeviceActionActivity.startShutdown(v.getContext(), device.id);
            });
        } else {
            shutdownButton.setOnClickListener(null);
        }
    }

    public void startDeviceStatusQuery(Device device) {
        shownState = null;
        refreshFromBoard();

        final int deviceId = device.id;
        statusTesterPool.schedule(device, new DeviceStatusListener() {
            @Override
            public void onStatusAvailable(DeviceStatus deviceStatus) {
                updateStatusDetails(deviceId, new DeviceStatusSnapshot(deviceStatus, null));
            }

            @Override
            public void onStatusSnapshotAvailable(DeviceStatusSnapshot statusSnapshot) {
                updateStatusDetails(deviceId, statusSnapshot);
            }
        }, StatusTestType.LIST);
    }

    private void updateStatusDetails(int deviceId, DeviceStatusSnapshot statusSnapshot) {
        itemView.post(() -> {
            statusBoard.record(deviceId, statusSnapshot);
            // The row may have been rebound to another device while the check was running
            if (device == null || device.id != deviceId) {
                return;
            }

            DeviceStatus status = statusSnapshot.getStatus();
            if (status != DeviceStatus.UNKNOWN) updateLauncherIconIfNeeded(status == DeviceStatus.ONLINE);
            render(currentState(), statusSnapshot.getLatencyMs());
        });
    }

    private RowState currentState() {
        if (statusBoard.isWaking(device.id)) return RowState.WAKING;
        if (statusBoard.shutdownRemainingMs(device.id) > 0) return RowState.STOPPING;
        switch (statusBoard.getStatus(device.id)) {
            case ONLINE: return RowState.ONLINE;
            case OFFLINE: return RowState.OFFLINE;
            default: return RowState.UNKNOWN;
        }
    }

    public void refreshFromBoard() {
        if (device == null) return;
        RowState state = currentState();
        if (state == shownState) return;
        List<Long> history = statusBoard.getLatencyHistory(device.id);
        render(state, history.isEmpty() ? null : history.get(history.size() - 1));
    }

    private void render(RowState state, Long latencyMs) {
        if (state == RowState.ONLINE) {
            deviceStatusDetails.setText(latencyMs == null ? "--" : String.valueOf(latencyMs));
            latencySparkline.setValues(statusBoard.getLatencyHistory(device.id));
        }
        if (state == shownState) {
            return;
        }
        shownState = state;

        int led;
        int label;
        switch (state) {
            case ONLINE:
                led = R.drawable.device_status_online;
                label = R.string.console_online;
                break;
            case OFFLINE:
                led = R.drawable.device_status_offline;
                label = R.string.device_status_short_offline;
                break;
            case WAKING:
                led = R.drawable.device_status_waking;
                label = R.string.device_status_short_waking;
                break;
            case STOPPING:
                led = R.drawable.device_status_offline;
                label = R.string.console_stopping;
                break;
            default:
                led = R.drawable.device_status_unknown;
                label = R.string.execution_error_unknown;
        }
        deviceStatus.setBackground(AppCompatResources.getDrawable(itemView.getContext(), led));
        stateLabel.setText(label);
        summary.setContentDescription(device.name + ", " + itemView.getContext().getString(label)
                + (Strings.isNullOrEmpty(device.statusIp) ? "" : ", " + device.statusIp));
        latencySparkline.setColor(ContextCompat.getColor(itemView.getContext(), R.color.ledOnlineColor));
        latencyGroup.setVisibility(state == RowState.ONLINE ? View.VISIBLE : View.GONE);
        sendWolButton.setVisibility(state == RowState.OFFLINE || state == RowState.UNKNOWN ? View.VISIBLE : View.GONE);
        shutdownButton.setVisibility(shutdownAvailable && (state == RowState.ONLINE || state == RowState.UNKNOWN)
                ? View.VISIBLE : View.GONE);
        boolean pending = state == RowState.WAKING || state == RowState.STOPPING;
        editButton.setVisibility(state == RowState.WAKING ? View.GONE : View.VISIBLE);
        wakeLog.setVisibility(pending ? View.VISIBLE : View.GONE);
        wakeLog.setText(state == RowState.STOPPING ? R.string.console_stop_log : R.string.device_waking_log);
        wakeLog.setTextColor(ContextCompat.getColor(itemView.getContext(),
                state == RowState.STOPPING ? R.color.ledOfflineColor : R.color.ledWakingColor));
    }

    private void updateLauncherIconIfNeeded(boolean online) {
        if (!drivesLauncherIcon) {
            return;
        }
        LauncherIconManager.updateLauncherIcon(itemView.getContext(), online);
    }

    public void cancelStatusUpdates() {
        if (statusTesterPool != null && device != null) {
            statusTesterPool.stopSingle(device, StatusTestType.LIST);
        }
    }
}
