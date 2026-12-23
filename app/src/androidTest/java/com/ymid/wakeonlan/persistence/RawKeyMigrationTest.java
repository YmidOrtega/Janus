package com.ymid.wakeonlan.persistence;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import net.zetetic.database.sqlcipher.SQLiteDatabase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;

@RunWith(AndroidJUnit4.class)
public class RawKeyMigrationTest {

    private static final String PREFIX = "raw_key_test_";

    private Context context;
    private File database;
    private File backup;
    private String passphrase;

    @Before
    public void setUp() {
        System.loadLibrary("sqlcipher");
        // Its own preferences, so running this on a phone never touches the real key
        context = new ContextWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext()) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences(PREFIX + name, mode);
            }
        };
        clean();
        database = new File(context.getCacheDir(), PREFIX + "db");
        backup = new File(context.getCacheDir(), PREFIX + "db_rawkey_backup");
        passphrase = keys().getOrCreatePassphrase();
    }

    @After
    public void clean() {
        for (File file : context.getCacheDir().listFiles()) {
            if (file.getName().startsWith(PREFIX)) {
                assertTrue(file.delete());
            }
        }
        context.deleteSharedPreferences(PREFIX + "db_key_prefs");
    }

    private DatabaseKeyManager keys() {
        return new DatabaseKeyManager(context);
    }

    private void createWithPassphrase() {
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(database, passphrase, null, null, null);
        db.enableWriteAheadLogging();
        db.execSQL("CREATE TABLE t (name TEXT)");
        db.execSQL("INSERT INTO t VALUES ('Ubuntu')");
        db.setVersion(8);
        db.close();
    }

    private void assertDataWithRawKey() {
        assertTrue(keys().usesRawKey());
        assertFalse(backup.exists());
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(database, DatabaseKeyManager.rawKey(passphrase), null, null, null);
        assertEquals(8, db.getVersion());
        assertEquals("Ubuntu", db.compileStatement("SELECT name FROM t").simpleQueryForString());
        db.close();
    }

    private void migrate() {
        assertArrayEquals(DatabaseKeyManager.rawKey(passphrase).getBytes(StandardCharsets.US_ASCII),
                RawKeyMigration.run(keys(), database));
    }

    @Test
    public void keepsDataAndSchemaVersion() {
        createWithPassphrase();
        migrate();
        assertDataWithRawKey();
        migrate();
        assertDataWithRawKey();
    }

    @Test
    public void newInstallStartsWithTheRawKey() {
        migrate();
        assertTrue(keys().usesRawKey());
    }

    @Test
    public void killedBetweenRenames() {
        createWithPassphrase();
        assertTrue(database.renameTo(backup));
        migrate();
        assertDataWithRawKey();
    }

    @Test
    public void killedBeforeRecordingTheSwap() {
        createWithPassphrase();
        migrate();
        // Same files as right after the swap: the new database, its backup and no mark
        context.deleteSharedPreferences(PREFIX + "db_key_prefs");
        String current = passphrase;
        passphrase = keys().getOrCreatePassphrase();
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(database, DatabaseKeyManager.rawKey(current), null, null, null);
        db.changePassword(DatabaseKeyManager.rawKey(passphrase));
        db.close();
        assertTrue(createEmpty(backup));

        migrate();
        assertDataWithRawKey();
    }

    @Test
    public void keepsThePassphraseWhenTheCopyFails() throws Exception {
        createWithPassphrase();
        File blocker = new File(context.getCacheDir(), PREFIX + "db_rawkey_copy");
        assertTrue(blocker.mkdir());
        File inside = new File(blocker, "x");
        assertTrue(inside.createNewFile());
        try {
            assertArrayEquals(passphrase.getBytes(StandardCharsets.US_ASCII),
                    RawKeyMigration.run(keys(), database));
            assertFalse(keys().usesRawKey());
        } finally {
            assertTrue(inside.delete());
        }
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(database, passphrase, null, null, null);
        assertEquals("Ubuntu", db.compileStatement("SELECT name FROM t").simpleQueryForString());
        db.close();
    }

    private static boolean createEmpty(File file) {
        try {
            return file.createNewFile();
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }
}
