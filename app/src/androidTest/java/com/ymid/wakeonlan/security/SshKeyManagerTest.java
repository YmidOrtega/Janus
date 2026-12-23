package com.ymid.wakeonlan.security;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.security.Signature;
import java.security.SignatureException;

/** Needs a phone or emulator with a screen lock. */
@RunWith(AndroidJUnit4.class)
public class SshKeyManagerTest {

    @Test
    public void theKeystoreRefusesToSignWithoutTheUser() throws Exception {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R);
        assumeTrue(UserGate.hasScreenLock(InstrumentationRegistry.getInstrumentation().getTargetContext()));

        String alias = SshKeyManager.generateKeyPair();
        try {
            assertTrue(SshKeyManager.requiresUser(alias));
            Signature signature = SshKeyManager.signatureToUnlock(alias);
            signature.update(new byte[]{1, 2, 3});
            assertThrows(SignatureException.class, signature::sign);
        } finally {
            SshKeyManager.deleteKeyPair(alias);
        }
        assertNull(SshKeyManager.getOpenSshPublicKey(alias));
    }
}
