package com.ymid.wakeonlan.shutdown.exception;

import com.ymid.wakeonlan.security.TofuHostKeyVerifier;

/** The server showed a host key the user has not confirmed. No credential was sent. */
public class HostKeyRejectedException extends Exception {

    private final TofuHostKeyVerifier.Rejected key;

    public HostKeyRejectedException(TofuHostKeyVerifier.Rejected key) {
        super(key.getStoredFingerprint() == null ? "Host key not confirmed yet" : "Host key changed");
        this.key = key;
    }

    public TofuHostKeyVerifier.Rejected getKey() {
        return key;
    }
}
