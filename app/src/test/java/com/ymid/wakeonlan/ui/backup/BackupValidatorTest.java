package com.ymid.wakeonlan.ui.backup;

import static org.junit.Assert.assertThrows;

import com.ymid.wakeonlan.ui.backup.model.DeviceBackupModel;

import org.junit.Test;

import java.util.function.Consumer;

public class BackupValidatorTest {

    private static DeviceBackupModel[] with(Consumer<DeviceBackupModel> change) {
        DeviceBackupModel device = new DeviceBackupModel();
        device.name = "Ubuntu";
        device.macAddress = "AB:12:CD:34:EF:56";
        device.port = 9;
        device.sshPort = -1;
        device.sshCommand = "sudo shutdown -h now";
        change.accept(device);
        return new DeviceBackupModel[]{device};
    }

    private static void rejects(DeviceBackupModel[] devices) {
        assertThrows(IllegalArgumentException.class, () -> BackupValidator.validate(devices));
    }

    @Test
    public void acceptsWhatTheAppExports() {
        BackupValidator.validate(with(device -> {
        }));
    }

    @Test
    public void rejectsFilesThatWouldLeaveNothing() {
        rejects(null);
        rejects(new DeviceBackupModel[0]);
        rejects(new DeviceBackupModel[]{null});
        rejects(new DeviceBackupModel[501]);
    }

    @Test
    public void rejectsBadFields() {
        rejects(with(device -> device.name = " "));
        rejects(with(device -> device.macAddress = "AB:12"));
        rejects(with(device -> device.port = 70000));
        rejects(with(device -> device.sshPort = 0));
        rejects(with(device -> device.wanPort = -5));
        rejects(with(device -> device.sshCommand = "true\npoweroff"));
        rejects(with(device -> device.sshAddress = "a".repeat(1001)));
    }
}
