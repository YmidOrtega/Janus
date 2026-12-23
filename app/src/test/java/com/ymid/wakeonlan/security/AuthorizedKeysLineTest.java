package com.ymid.wakeonlan.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AuthorizedKeysLineTest {

    private static final String KEY = "ecdsa-sha2-nistp256 AAAA janus";

    @Test
    public void limitsTheKeyToTheCommand() {
        assertEquals("restrict,pty,command=\"sudo shutdown -h now\" " + KEY,
                SshKeyManager.authorizedKeysLine(KEY, " sudo shutdown -h now "));
    }

    @Test
    public void quotesStayInsideTheCommand() {
        assertEquals("restrict,pty,command=\"sh -c \\\"poweroff\\\"\" " + KEY,
                SshKeyManager.authorizedKeysLine(KEY, "sh -c \"poweroff\""));
    }

    @Test
    public void refusesCommandsThatCouldEscapeTheLine() {
        assertNull(SshKeyManager.authorizedKeysLine(KEY, ""));
        assertNull(SshKeyManager.authorizedKeysLine(KEY, "poweroff\\"));
        assertNull(SshKeyManager.authorizedKeysLine(KEY, "poweroff\nssh-rsa AAAA intruder"));
    }
}
