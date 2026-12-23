package com.ymid.wakeonlan.persistence;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import android.util.Base64;

import com.google.common.io.BaseEncoding;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

/** Opening the encrypted preferences is slow, so one instance serves a whole database start. */
final class DatabaseKeyManager {
    private static final String PREFS_FILE = "db_key_prefs";
    private static final String KEY_DB_PASSPHRASE = "db_passphrase";
    private static final String KEY_RAW = "db_raw_key";

    private final SharedPreferences prefs;

    DatabaseKeyManager(Context context) {
        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            prefs = EncryptedSharedPreferences.create(
                    context,
                    PREFS_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (GeneralSecurityException | IOException e) {
            throw new RuntimeException("Failed to open the DB key", e);
        }
    }

    String getOrCreatePassphrase() {
        String passphrase = prefs.getString(KEY_DB_PASSPHRASE, null);
        if (passphrase == null) {
            passphrase = generatePassphrase();
            // commit: a database created with a key that was never written could not be opened again
            if (!prefs.edit().putString(KEY_DB_PASSPHRASE, passphrase).commit()) {
                throw new IllegalStateException("Could not store the DB passphrase");
            }
        }
        return passphrase;
    }

    boolean usesRawKey() {
        return prefs.getBoolean(KEY_RAW, false);
    }

    void markRawKey() {
        if (!prefs.edit().putBoolean(KEY_RAW, true).commit()) {
            throw new IllegalStateException("Could not store the DB key format");
        }
    }

    /** The passphrase bytes in SQLCipher's x'…' form, which skips key derivation. */
    static String rawKey(String passphrase) {
        return "x'" + BaseEncoding.base16().lowerCase().encode(BaseEncoding.base64().decode(passphrase)) + "'";
    }

    private static String generatePassphrase() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }
}
