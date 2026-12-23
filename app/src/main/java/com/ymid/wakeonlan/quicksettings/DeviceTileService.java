package com.ymid.wakeonlan.quicksettings;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import java.util.List;
import java.util.Optional;

import com.ymid.wakeonlan.R;
import com.ymid.wakeonlan.persistence.models.Device;
import com.ymid.wakeonlan.persistence.models.DeviceStatus;
import com.ymid.wakeonlan.persistence.repository.DeviceRepository;
import com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity;
import com.ymid.wakeonlan.ui.list.status.DeviceStatusListener;
import com.ymid.wakeonlan.ui.list.status.pool.PingStatusTesterPool;
import com.ymid.wakeonlan.ui.list.status.pool.StatusTestType;
import com.ymid.wakeonlan.ui.list.status.pool.StatusTesterPool;

public abstract class DeviceTileService extends TileService implements DeviceStatusListener {

    private final StatusTesterPool statusTesterPool = PingStatusTesterPool.getInstance();

    private DeviceRepository deviceRepository;
    private Device device;

    private DeviceStatus lastDeviceStatus = DeviceStatus.UNKNOWN;


    @Override
    public void onTileAdded() {
        super.onTileAdded();
        updateTileState();
    }

    private void updateTileState() {
        deviceRepository = DeviceRepository.getInstance(this);
        deviceRepository.getAllAsync(devices -> {
            Optional<Device> optionalMachine = getMachineAtIndex(devices, machineAtIndex());

            Tile tile = getQsTile();
            if (tile == null) {
                return;
            }

            if (optionalMachine.isPresent()) {
                Device device = optionalMachine.get();
                this.device = device;
                statusTesterPool.schedule(device, this, StatusTestType.TILE);

                tile.setLabel(device.name);
                if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.setSubtitle(getString(R.string.tile_subtitle));
                }
            } else {
                tile.setLabel(getString(R.string.tile_no_device_found));
                tile.setState(Tile.STATE_UNAVAILABLE);
            }
            tile.updateTile();
        });
    }

    private Optional<Device> getMachineAtIndex(List<Device> machineList, int index) {
        if (machineList.size() <= index) {
            return Optional.empty();
        }
        return Optional.of(machineList.get(index));
    }

    @Override
    public void onStatusAvailable(DeviceStatus deviceStatus) {
        Tile tile = getQsTile();
        tile.setState(deviceStatus == DeviceStatus.ONLINE ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();

        lastDeviceStatus = deviceStatus;
    }

    @Override
    public void onClick() {
        if (device == null) {
            return;
        }
        if (lastDeviceStatus == DeviceStatus.ONLINE) {
            if (device.remoteShutdownEnabled) {
                request(AuthenticatedDeviceActionActivity.ACTION_SHUTDOWN);
            }
        } else {
            request(AuthenticatedDeviceActionActivity.ACTION_WAKE);
        }
    }

    private void request(String action) {
        if (isLocked()) {
            unlockAndRun(() -> openGate(action));
        } else {
            openGate(action);
        }
    }

    /** startActivity from a tile is blocked since Android 14; only this call may open an activity. */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void openGate(String action) {
        Intent intent = AuthenticatedDeviceActionActivity.createIntent(this, device.id, action, true)
                .addFlags(AuthenticatedDeviceActionActivity.OUTSIDE_APP_FLAGS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, ("tile_" + action + "_" + device.id).hashCode(),
                    intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapse(intent);
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTileState();
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        if (device != null) {
            statusTesterPool.stopSingle(device, StatusTestType.TILE);
        }
    }

    abstract int machineAtIndex();
}
