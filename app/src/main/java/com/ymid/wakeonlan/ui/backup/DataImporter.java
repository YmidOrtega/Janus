package com.ymid.wakeonlan.ui.backup;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.google.common.io.ByteStreams;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;

import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.ymid.wakeonlan.R;
import com.ymid.wakeonlan.security.UserGate;
import com.ymid.wakeonlan.persistence.models.Device;
import com.ymid.wakeonlan.persistence.repository.DeviceRepository;
import com.ymid.wakeonlan.ui.backup.contracts.ChooseImportFileDestinationContract;
import com.ymid.wakeonlan.ui.backup.model.DeviceBackupModel;

public class DataImporter implements ActivityResultCallback<Uri> {

    private final Fragment fragment;
    private final ActivityResultLauncher<Object> activityResultLauncher;

    public DataImporter(Fragment fragment) {
        this.fragment = fragment;
        activityResultLauncher = fragment.registerForActivityResult(new ChooseImportFileDestinationContract(), this);
    }

    public void importDevices() {
        activityResultLauncher.launch(null);
    }

    @Override
    public void onActivityResult(Uri uri) {
        if (uri == null) {
            return;
        }
        Context context = fragment.getContext();
        if (context == null) {
            return;
        }

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler mainHandler = new Handler(Looper.getMainLooper());

        executor.execute(() -> {
            try {
                DeviceBackupModel[] backup = new Gson().fromJson(
                        new String(readContentFromFile(uri, context), StandardCharsets.UTF_8), DeviceBackupModel[].class);
                BackupValidator.validate(backup);
                Device[] devices = Arrays.stream(backup).map(DeviceBackupModel::toModel).toArray(Device[]::new);
                int current = DeviceRepository.getInstance(context).getAll().size();
                mainHandler.post(() -> confirmReplacement(devices, current));
            } catch (Exception e) {
                mainHandler.post(() -> showError(context, e));
            }
        });
        executor.shutdown();
    }

    private void confirmReplacement(Device[] devices, int current) {
        if (!fragment.isAdded()) {
            return;
        }
        FragmentActivity activity = fragment.requireActivity();
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.backup_import_confirm_title)
                .setMessage(activity.getString(R.string.backup_import_confirm_message, current, devices.length))
                .setPositiveButton(R.string.backup_button_import, (dialog, which) -> UserGate.ask(activity,
                        activity.getString(R.string.auth_import_subtitle), null,
                        signature -> replaceDevices(devices, activity.getApplicationContext()), () -> {
                        }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void replaceDevices(Device[] devices, Context context) {
        Handler mainHandler = new Handler(Looper.getMainLooper());
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                DeviceRepository.getInstance(context).replaceAllDevices(devices);
                mainHandler.post(() -> Toast.makeText(context,
                        context.getString(R.string.backup_message_import_success, devices.length), Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                mainHandler.post(() -> showError(context, e));
            }
        });
        executor.shutdown();
    }

    private void showError(Context context, Exception e) {
        // Only the type: a parser message can quote the file, passwords included
        Log.e(getClass().getSimpleName(), "Unable to import devices: " + e.getClass().getSimpleName());
        Toast.makeText(context, R.string.backup_message_import_error, Toast.LENGTH_SHORT).show();
    }

    private byte[] readContentFromFile(Uri uri, Context context) throws IOException {
        byte[] content;

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {

            if (inputStream == null) {
                throw new IllegalStateException("Could not open File for reading");
            }

            content = ByteStreams.toByteArray(ByteStreams.limit(inputStream, BackupValidator.MAX_BYTES + 1L));
            if (content.length > BackupValidator.MAX_BYTES) {
                throw new IOException("Backup too large");
            }
        }

        return content;
    }
}
