package com.ymid.wakeonlan.security;

import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.google.common.base.Strings;

import java.security.GeneralSecurityException;
import java.security.Signature;
import java.util.Collections;
import java.util.Set;

import com.ymid.wakeonlan.R;
import com.ymid.wakeonlan.persistence.models.Device;
import com.ymid.wakeonlan.persistence.repository.DeviceRepository;
import com.ymid.wakeonlan.ui.modify.EditDeviceActivity;
import com.ymid.wakeonlan.ui.notifications.NotificationHelper;

public class AuthenticatedDeviceActionActivity extends AppCompatActivity {

    public static final String EXTRA_DEVICE_ID = "deviceId";
    public static final String EXTRA_DEVICE_ACTION = "deviceAction";
    public static final String EXTRA_EXTERNAL_ORIGIN = "externalOrigin";

    public static final String ACTION_WAKE = "wake";
    public static final String ACTION_SHUTDOWN = "shutdown";
    public static final String ACTION_EDIT = "edit";

    private static final String TAG = "AuthDeviceAction";
    private static final String PREF_REQUIRE_AUTH = "pref_require_auth";

    /** A task of its own: with only NEW_TASK, an editor left open would come to the front and swallow the request. */
    public static final int OUTSIDE_APP_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK;

    @Nullable
    private Runnable pendingPrompt;

    public static void startWake(Context context, int deviceId) {
        start(context, deviceId, ACTION_WAKE, false);
    }

    public static void startWake(Context context, int deviceId, boolean externalOrigin) {
        start(context, deviceId, ACTION_WAKE, externalOrigin);
    }

    public static void startShutdown(Context context, int deviceId) {
        start(context, deviceId, ACTION_SHUTDOWN, false);
    }

    public static void startShutdown(Context context, int deviceId, boolean externalOrigin) {
        start(context, deviceId, ACTION_SHUTDOWN, externalOrigin);
    }

    public static void startEdit(Context context, int deviceId) {
        start(context, deviceId, ACTION_EDIT, false);
    }

    public static void requestFromBackground(Context context, Device device, String action) {
        if (ACTION_WAKE.equals(action) && !isAuthRequired(context)) {
            if (!DeviceActionExecutor.execute(context, device, action, null)) {
                Log.w(TAG, "Could not execute " + action);
            }
            return;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            start(context, device.id, action, true);
            return;
        }

        Intent intent = createIntent(context, device.id, action, true);
        intent.addFlags(OUTSIDE_APP_FLAGS);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, (action + "_" + device.id).hashCode(),
                intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationHelper.INSTANCE.sendActionConfirmationNotification(context, device.name,
                ACTION_SHUTDOWN.equals(action), pendingIntent);
    }

    private static boolean isAuthRequired(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_REQUIRE_AUTH, true);
    }

    public static Intent createIntent(Context context, int deviceId, String action, boolean externalOrigin) {
        Intent intent = new Intent(context, AuthenticatedDeviceActionActivity.class);
        intent.putExtra(EXTRA_DEVICE_ID, deviceId);
        intent.putExtra(EXTRA_DEVICE_ACTION, action);
        intent.putExtra(EXTRA_EXTERNAL_ORIGIN, externalOrigin);
        return intent;
    }

    private static void start(Context context, int deviceId, String action, boolean externalOrigin) {
        Intent intent = createIntent(context, deviceId, action, externalOrigin);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(OUTSIDE_APP_FLAGS);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int deviceId = getIntent().getIntExtra(EXTRA_DEVICE_ID, -1);
        String action = getIntent().getStringExtra(EXTRA_DEVICE_ACTION);
        if (deviceId == -1 || Strings.isNullOrEmpty(action)) {
            showErrorAndFinish();
            return;
        }

        DeviceRepository.getInstance(this).getByIdAsync(deviceId, device -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (device == null) {
                showErrorAndFinish();
                return;
            }
            handleDeviceAction(device, action);
        });
    }

    private void handleDeviceAction(Device device, String action) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean externalOrigin = getIntent().getBooleanExtra(EXTRA_EXTERNAL_ORIGIN, false);
        boolean needsAuthentication = ActionAuthPolicy.needsAuthentication(action,
                prefs.getBoolean(PREF_REQUIRE_AUTH, true), externalOrigin, isDeviceLocked(), isOnTrustedWifi(prefs));

        if (!needsAuthentication) {
            executeDeviceAction(device, action, null);
            finish();
            return;
        }

        pendingPrompt = () -> authenticate(device, action);
        askWhenFocused();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        askWhenFocused();
    }

    /** The system dismisses a prompt shown before this activity is on top, or while the phone is locked. */
    private void askWhenFocused() {
        if (pendingPrompt != null && hasWindowFocus()) {
            Runnable prompt = pendingPrompt;
            pendingPrompt = null;
            prompt.run();
        }
    }

    private void authenticate(Device device, String action) {
        Signature signature = null;
        if (ACTION_SHUTDOWN.equals(action) && "key".equalsIgnoreCase(device.sshAuthType)) {
            try {
                signature = SshKeyManager.signatureToUnlock(device.sshKeyAlias);
            } catch (GeneralSecurityException e) {
                Log.e(TAG, "The SSH key can no longer be used", e);
                Toast.makeText(this, R.string.ssh_key_unusable, Toast.LENGTH_LONG).show();
                finish();
                return;
            }
        }

        UserGate.ask(this, getSubtitle(device, action), signature, unlocked -> {
            executeDeviceAction(device, action, unlocked);
            finish();
        }, this::finish);
    }

    private String getSubtitle(Device device, String action) {
        if (ACTION_EDIT.equals(action)) {
            return getString(R.string.auth_edit_device_subtitle, device.name);
        }
        if (ACTION_SHUTDOWN.equals(action)) {
            return getString(R.string.auth_shutdown_device_subtitle, device.name);
        }
        return getString(R.string.auth_wake_device_subtitle, device.name);
    }

    private void executeDeviceAction(Device device, String action, @Nullable Signature signature) {
        if (ACTION_EDIT.equals(action)) {
            Intent intent = new Intent(this, EditDeviceActivity.class);
            Bundle bundle = new Bundle();
            bundle.putParcelable(EditDeviceActivity.DEVICE_PARCELABLE_KEY, device);
            intent.putExtras(bundle);
            startActivity(intent);
            return;
        }
        if (!DeviceActionExecutor.execute(this, device, action, signature)) {
            showActionError();
        }
    }

    private void showActionError() {
        Toast.makeText(this, R.string.auth_device_action_error, Toast.LENGTH_SHORT).show();
    }

    private boolean isDeviceLocked() {
        KeyguardManager keyguardManager = getSystemService(KeyguardManager.class);
        return keyguardManager != null && keyguardManager.isDeviceLocked();
    }

    private boolean isOnTrustedWifi(SharedPreferences prefs) {
        Set<String> trustedSsids = prefs.getStringSet("pref_trusted_ssids", Collections.emptySet());
        if (trustedSsids == null || trustedSsids.isEmpty()) {
            return false;
        }

        String currentSsid = getCurrentWifiSsid();
        if (Strings.isNullOrEmpty(currentSsid)) {
            return false;
        }

        return trustedSsids.contains(currentSsid);
    }

    private String getCurrentWifiSsid() {
        if (!hasWifiSsidPermission()) {
            return null;
        }

        ConnectivityManager connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (connectivityManager == null || wifiManager == null) {
            return null;
        }

        Network network = connectivityManager.getActiveNetwork();
        if (network == null) {
            return null;
        }

        NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
        if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return null;
        }

        WifiInfo wifiInfo = wifiManager.getConnectionInfo();
        if (wifiInfo == null) {
            return null;
        }

        String ssid = wifiInfo.getSSID();
        if (ssid == null) {
            return null;
        }

        if ("<unknown ssid>".equalsIgnoreCase(ssid)) {
            return null;
        }

        if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() > 1) {
            ssid = ssid.substring(1, ssid.length() - 1);
        }

        return ssid;
    }

    private boolean hasWifiSsidPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, android.Manifest.permission.NEARBY_WIFI_DEVICES)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void finish() {
        super.finish();
        // The theme drops the window animations; this also covers launchers that apply their own
        overridePendingTransition(0, 0);
    }

    private void showErrorAndFinish() {
        showActionError();
        finish();
    }
}
