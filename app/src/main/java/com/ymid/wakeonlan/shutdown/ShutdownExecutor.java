package com.ymid.wakeonlan.shutdown;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.security.Security;
import java.security.Signature;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import com.ymid.wakeonlan.config.RemoteConfigManager;
import com.ymid.wakeonlan.persistence.models.Device;
import com.ymid.wakeonlan.security.TofuHostKeyVerifier;
import com.ymid.wakeonlan.shutdown.listener.ShutdownExecutorListener;

public class ShutdownExecutor {

    private static final Executor executor = Executors.newSingleThreadExecutor();

    static {
        // Override Android's BC implementation with official BC Provider
        Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME);
        Security.insertProviderAt(new BouncyCastleProvider(), 1);
    }

    /** @param signature the key's signature, already unlocked by the user, when the key requires it */
    public static void shutdownDevice(Context context, Device device, @Nullable Signature signature,
                                      ShutdownExecutorListener shutdownExecutorListener) {
        execute(context, device, device.shutdownOs, signature, shutdownExecutorListener, false);
    }

    /** Goes through every step but stops before running a command that would power the machine off. */
    public static void shutdownDeviceForTest(Context context, Device device, String os, @Nullable Signature signature,
                                             ShutdownExecutorListener shutdownExecutorListener) {
        execute(context, device, os, signature, shutdownExecutorListener, true);
    }

    private static void execute(Context context, Device device, String os, @Nullable Signature signature,
                                ShutdownExecutorListener shutdownExecutorListener, boolean blockDangerousCommands) {
        if (!RemoteConfigManager.isSshShutdownEnabled()) {
            shutdownExecutorListener.onGeneralError(new IllegalStateException("Remote shutdown is disabled"), null);
            return;
        }
        Optional<ShutdownModel> optionalShutdownModel = ShutdownModelFactory.fromDevice(device);
        if (!optionalShutdownModel.isPresent()) {
            Log.w(ShutdownExecutor.class.getSimpleName(), "Can not shutdown device. Not all required fields were set");
            shutdownExecutorListener.onGeneralError(new IllegalArgumentException("Can not shutdown device. Not all required fields were set"), null);
            return;
        }

        executor.execute(new ShutdownRunnable(optionalShutdownModel.get(), shutdownExecutorListener, os,
                blockDangerousCommands, new TofuHostKeyVerifier(context), signature));
    }
}
