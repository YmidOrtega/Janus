package com.ymid.wakeonlan.security;

/**
 * Decides when a device action needs a fingerprint or PIN.
 * Shutting down and editing always do. Waking a machine is harmless, so it keeps two shortcuts:
 * the "require authentication" setting and, for requests made inside the unlocked app, trusted Wi-Fi.
 */
final class ActionAuthPolicy {

    private ActionAuthPolicy() {
    }

    static boolean needsAuthentication(String action, boolean requireAuth, boolean externalOrigin,
                                       boolean deviceLocked, boolean onTrustedWifi) {
        if (!AuthenticatedDeviceActionActivity.ACTION_WAKE.equals(action)) {
            return true;
        }
        return requireAuth && (externalOrigin || deviceLocked || !onTrustedWifi);
    }
}
