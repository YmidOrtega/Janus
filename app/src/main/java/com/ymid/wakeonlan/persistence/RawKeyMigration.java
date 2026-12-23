package com.ymid.wakeonlan.persistence;

import android.util.Log;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * Moves the database from a passphrase to a raw key made of the same 32 random bytes.
 * SQLCipher stretches passphrases with 256,000 rounds of PBKDF2 on every connection, which helps
 * weak passwords and only costs time here: the key already has 256 bits of entropy.
 *
 * The copy is written aside and swapped in with renames, so a kill at any point leaves a database
 * that opens. A backup next to a database means the swap finished but was not recorded.
 */
final class RawKeyMigration {

    private static final String TAG = "RawKeyMigration";

    private RawKeyMigration() {
    }

    /** Returns the key that opens the database after this call. */
    static byte[] run(DatabaseKeyManager keys, File database) {
        String passphrase = keys.getOrCreatePassphrase();
        String rawKey = DatabaseKeyManager.rawKey(passphrase);
        File copy = new File(database.getParent(), database.getName() + "_rawkey_copy");
        File backup = new File(database.getParent(), database.getName() + "_rawkey_backup");

        if (keys.usesRawKey()) {
            delete(copy);
            delete(backup);
            return bytes(rawKey);
        }

        try {
            if (backup.exists() && !database.exists()) {
                rename(backup, database);
            }
            if (database.exists() && !backup.exists()) {
                delete(copy);
                export(database, passphrase, copy, rawKey);
                rename(database, backup);
                rename(copy, database);
            }
            keys.markRawKey();
            delete(backup);
            return bytes(rawKey);
        } catch (RuntimeException e) {
            Log.e(TAG, "Keeping the passphrase for now", e);
            if (!database.exists() && backup.exists()) {
                rename(backup, database);
            }
            delete(copy);
            return bytes(passphrase);
        }
    }

    private static void export(File source, String passphrase, File target, String rawKey) {
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(source, passphrase, null, null, null);
        try {
            int version = db.getVersion();
            db.execSQL("ATTACH DATABASE '" + target.getAbsolutePath() + "' AS raw KEY \"" + rawKey + "\"");
            db.rawExecSQL("SELECT sqlcipher_export('raw')");
            // sqlcipher_export leaves the version at 0, and Room would treat the copy as a new database
            db.execSQL("PRAGMA raw.user_version = " + version);
            db.execSQL("DETACH DATABASE raw");
        } finally {
            db.close();
        }
    }

    private static byte[] bytes(String key) {
        return key.getBytes(StandardCharsets.US_ASCII);
    }

    private static void rename(File from, File to) {
        if (!from.renameTo(to)) {
            throw new IllegalStateException("Could not move " + from.getName());
        }
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Could not delete " + file.getName());
        }
    }
}
