package com.ymid.wakeonlan.security;

import static com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity.ACTION_EDIT;
import static com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity.ACTION_SHUTDOWN;
import static com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity.ACTION_WAKE;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ActionAuthPolicyTest {

    @Test
    public void shutdownAndEditAlwaysAsk() {
        for (String action : new String[]{ACTION_SHUTDOWN, ACTION_EDIT, "unknown"}) {
            for (int bits = 0; bits < 16; bits++) {
                assertTrue(action + " " + bits, ActionAuthPolicy.needsAuthentication(action,
                        (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0));
            }
        }
    }

    @Test
    public void wakeSkipsOnlyInsideTheUnlockedAppOnTrustedWifi() {
        assertFalse(ActionAuthPolicy.needsAuthentication(ACTION_WAKE, true, false, false, true));
        assertTrue(ActionAuthPolicy.needsAuthentication(ACTION_WAKE, true, false, false, false));
        assertTrue(ActionAuthPolicy.needsAuthentication(ACTION_WAKE, true, true, false, true));
        assertTrue(ActionAuthPolicy.needsAuthentication(ACTION_WAKE, true, false, true, true));
    }

    @Test
    public void wakeNeverAsksWhenTheSettingIsOff() {
        assertFalse(ActionAuthPolicy.needsAuthentication(ACTION_WAKE, false, true, true, false));
    }
}
