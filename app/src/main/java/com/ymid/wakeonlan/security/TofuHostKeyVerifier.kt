package com.ymid.wakeonlan.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.security.MessageDigest
import java.security.PublicKey

/**
 * Accepts only host keys the user has confirmed. An unknown or changed key is rejected before any
 * credential is sent, and kept in [rejected] so the device editor can show it and ask.
 */
class TofuHostKeyVerifier(context: Context) : HostKeyVerifier {

    class Rejected(
        val host: String,
        val port: Int,
        /** Null when no key had been confirmed for this host. */
        val storedFingerprint: String?,
        val presentedKeyType: String,
        val presentedFingerprint: String
    )

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences by lazy { knownHostsPrefs(appContext) }

    @Volatile
    var rejected: Rejected? = null
        private set

    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
        val entryKey = entryKey(hostname, port)
        val keyType = KeyType.fromKey(key).toString()
        val fingerprint = fingerprint(key)

        val storedFingerprint = prefs.getString(entryKey, null)?.substringAfterLast(' ')

        if (storedFingerprint == fingerprint) {
            return true
        }

        rejected = Rejected(hostname, port, storedFingerprint, keyType, fingerprint)
        return false
    }

    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> {
        val stored = prefs.getString(entryKey(hostname, port), null) ?: return emptyList()
        val keyType = stored.substringBefore(' ', missingDelimiterValue = "")
        return if (keyType.isEmpty()) emptyList() else listOf(keyType)
    }

    companion object {
        private const val PREFS_FILE = "ssh_known_hosts"

        /** Pins exactly the key the user has just seen, not whatever the host presents next. */
        @JvmStatic
        fun trust(context: Context, hostname: String, port: Int, keyType: String, fingerprint: String) {
            knownHostsPrefs(context.applicationContext).edit()
                .putString(entryKey(hostname, port), "$keyType $fingerprint")
                .apply()
        }

        private fun entryKey(hostname: String, port: Int) = "$hostname:$port"

        private fun knownHostsPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        private fun fingerprint(key: PublicKey): String {
            val wireBytes = Buffer.PlainBuffer().putPublicKey(key).compactData
            val digest = MessageDigest.getInstance("SHA-256").digest(wireBytes)
            return "SHA256:" + Base64.encodeToString(digest, Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
}
