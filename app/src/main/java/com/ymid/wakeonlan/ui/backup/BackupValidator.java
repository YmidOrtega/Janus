package com.ymid.wakeonlan.ui.backup;

import com.ymid.wakeonlan.ui.backup.model.DeviceBackupModel;

import java.util.regex.Pattern;

/** A backup replaces every device, so one bad entry rejects the whole file before anything is touched. */
final class BackupValidator {

    static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_DEVICES = 500;
    private static final int MAX_TEXT = 1000;
    private static final Pattern MAC =
            Pattern.compile("^[0-9A-Fa-f]{2}([:-])(?:[0-9A-Fa-f]{2}\\1){4}[0-9A-Fa-f]{2}$");

    private BackupValidator() {
    }

    static void validate(DeviceBackupModel[] devices) {
        require(devices != null && devices.length > 0 && devices.length <= MAX_DEVICES, "device count");
        for (DeviceBackupModel device : devices) {
            require(device != null, "empty entry");
            require(device.name != null && !device.name.trim().isEmpty(), "name");
            require(device.macAddress != null && MAC.matcher(device.macAddress).matches(), "MAC address");
            require(isPort(device.port), "port");
            require(device.wanPort == null || isPort(device.wanPort), "WAN port");
            // The editor stores an empty SSH port as -1
            require(device.sshPort == null || device.sshPort == -1 || isPort(device.sshPort), "SSH port");
            for (String text : new String[]{device.name, device.broadcastAddress, device.statusIp, device.secureOnPassword,
                    device.sshAddress, device.sshUsername, device.sshPassword, device.sshCommand, device.shutdownOs,
                    device.groupName, device.wanIp}) {
                require(isPlainText(text), "text");
            }
        }
    }

    private static boolean isPort(int port) {
        return port > 0 && port <= 65535;
    }

    private static boolean isPlainText(String text) {
        return text == null || (text.length() <= MAX_TEXT && text.chars().noneMatch(Character::isISOControl));
    }

    private static void require(boolean condition, String field) {
        if (!condition) {
            throw new IllegalArgumentException("Invalid backup: " + field);
        }
    }
}
