package com.ymid.wakeonlan.security;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.google.common.base.Strings;

import androidx.annotation.Nullable;

import java.security.Signature;

import com.ymid.wakeonlan.R;
import com.ymid.wakeonlan.config.RemoteConfigManager;
import com.ymid.wakeonlan.shutdown.ShutdownModel;
import com.ymid.wakeonlan.shutdown.exception.HostKeyRejectedException;
import com.ymid.wakeonlan.monitoring.LauncherIconWorker;
import com.ymid.wakeonlan.persistence.entities.ActionType;
import com.ymid.wakeonlan.persistence.models.Device;
import com.ymid.wakeonlan.persistence.repository.ActionLogRepository;
import com.ymid.wakeonlan.shutdown.ShutdownExecutor;
import com.ymid.wakeonlan.shutdown.ShutdownModelFactory;
import com.ymid.wakeonlan.shutdown.listener.IgnoringShutdownExecutorListener;
import com.ymid.wakeonlan.ui.list.status.DeviceStatusBoard;
import com.ymid.wakeonlan.ui.notifications.NotificationHelper;
import com.ymid.wakeonlan.wol.WolSender;

public final class DeviceActionExecutor {

    private DeviceActionExecutor() {
    }

    public static boolean execute(Context context, Device device, String action, @Nullable Signature signature) {
        if (AuthenticatedDeviceActionActivity.ACTION_SHUTDOWN.equals(action)) {
            return shutdown(context, device, signature);
        }
        if (AuthenticatedDeviceActionActivity.ACTION_WAKE.equals(action)) {
            return wake(context, device);
        }
        return false;
    }

    private static boolean shutdown(Context context, Device device, @Nullable Signature signature) {
        if (!RemoteConfigManager.isSshShutdownEnabled() || !ShutdownModelFactory.fromDevice(device).isPresent()) {
            return false;
        }
        Context appContext = context.getApplicationContext();
        ShutdownExecutor.shutdownDevice(appContext, device, signature, new IgnoringShutdownExecutorListener() {
            @Override
            public void onCommandExecuteSuccessful() {
                new Handler(Looper.getMainLooper()).post(() ->
                        DeviceStatusBoard.getInstance().markShutdownSent(device.id));
                ActionLogRepository.getInstance(appContext).log(device.name, ActionType.SHUTDOWN);
                NotificationHelper.INSTANCE.sendShutdownSentNotification(appContext, device.name);
            }

            @Override
            public void onSudoPromptTriggered(ShutdownModel shutdownModel) {
                NotificationHelper.INSTANCE.sendShutdownFailedNotification(appContext, device.id, device.name, false);
            }

            @Override
            public void onGeneralError(Exception exception, ShutdownModel shutdownModel) {
                NotificationHelper.INSTANCE.sendShutdownFailedNotification(appContext, device.id, device.name,
                        exception instanceof HostKeyRejectedException);
            }
        });
        Toast.makeText(context, context.getString(R.string.shutdown_toast_sending_command, device.name), Toast.LENGTH_LONG).show();
        LauncherIconWorker.scheduleFollowUp(context);
        return true;
    }

    private static boolean wake(Context context, Device device) {
        if (Strings.isNullOrEmpty(device.macAddress)) {
            return false;
        }
        WolSender.sendWolPacket(device);
        DeviceStatusBoard.getInstance().markWakeSent(device.id);
        ActionLogRepository.getInstance(context).log(device.name, ActionType.WAKE);
        Toast.makeText(context, context.getString(R.string.wol_toast_sending_packet, device.name), Toast.LENGTH_LONG).show();
        NotificationHelper.INSTANCE.sendWakeSentNotification(context, device.name);
        LauncherIconWorker.scheduleFollowUp(context);
        return true;
    }
}
