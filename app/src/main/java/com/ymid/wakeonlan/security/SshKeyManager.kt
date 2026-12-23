package com.ymid.wakeonlan.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.util.UUID

object SshKeyManager {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val EC_CURVE = "secp256r1"
    private const val ECDSA_KEY_TYPE = "ecdsa-sha2-nistp256"
    private const val ECDSA_CURVE_NAME = "nistp256"
    private const val EC_COORDINATE_LENGTH = 32
    // The app was called Aweken: keys already in the Keystore live under this prefix
    const val ALIAS_PREFIX = "aweken_ssh_"

    /** Below Android 11 a key cannot ask for a PIN on each use, so it stays open this long after one. */
    private const val LEGACY_UNLOCK_SECONDS = 30

    /**
     * The Keystore itself refuses to sign with this key until the user shows a fingerprint or PIN.
     * Throws if the phone has no screen lock, because there is nothing to tie the key to.
     */
    @JvmStatic
    @Throws(GeneralSecurityException::class)
    fun generateKeyPair(): String {
        val alias = "$ALIAS_PREFIX${UUID.randomUUID()}"
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(
                        0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    setUserAuthenticationValidityDurationSeconds(LEGACY_UNLOCK_SECONDS)
                }
            }
            .build()

        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
            .apply { initialize(spec) }
            .generateKeyPair()

        return alias
    }

    /** False for keys made before signing required the user; they keep working until replaced. */
    @JvmStatic
    fun requiresUser(alias: String): Boolean = runCatching {
        val key = privateKey(alias)
        KeyFactory.getInstance(key.algorithm, KEYSTORE_PROVIDER)
            .getKeySpec(key, KeyInfo::class.java)
            .isUserAuthenticationRequired
    }.getOrDefault(false)

    /**
     * The signature the user has to unlock before connecting, or null when the key does not need
     * one: old keys, and Android 10 and older, where the prompt opens the key for a few seconds.
     */
    @JvmStatic
    @Throws(GeneralSecurityException::class)
    fun signatureToUnlock(alias: String): Signature? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !requiresUser(alias)) return null
        return Signature.getInstance("SHA256withECDSA").apply { initSign(privateKey(alias)) }
    }

    /**
     * The authorized_keys line for this key. The server runs [command] and nothing else, whatever
     * the client asks for, so a stolen key can only shut the machine down.
     * Null when the command could break out of its quotes.
     */
    @JvmStatic
    fun authorizedKeysLine(publicKey: String, command: String): String? {
        val clean = command.trim()
        if (clean.isEmpty() || clean.endsWith("\\") || clean.any { it.isISOControl() }) return null
        return "restrict,pty,command=\"${clean.replace("\"", "\\\"")}\" $publicKey"
    }

    private fun privateKey(alias: String): PrivateKey =
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }.getKey(alias, null) as? PrivateKey
            ?: throw InvalidKeyException("No SSH key in the Keystore")

    @JvmStatic
    fun getOpenSshPublicKey(alias: String): String? = try {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val entry = keyStore.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
        when (val pubKey = entry?.certificate?.publicKey) {
            is ECPublicKey ->
                "$ECDSA_KEY_TYPE ${Base64.encodeToString(encodeSshEcdsa(pubKey), Base64.NO_WRAP)} janus"
            is RSAPublicKey ->
                "ssh-rsa ${Base64.encodeToString(encodeSshRsa(pubKey), Base64.NO_WRAP)} janus"
            else -> null
        }
    } catch (_: Exception) { null }

    @JvmStatic
    fun deleteKeyPair(alias: String) {
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        }
    }

    private fun encodeSshEcdsa(key: ECPublicKey): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { dos ->
            write(dos, ECDSA_KEY_TYPE.toByteArray())
            write(dos, ECDSA_CURVE_NAME.toByteArray())
            write(dos, encodeUncompressedPoint(key.w))
        }
        return baos.toByteArray()
    }

    private fun encodeUncompressedPoint(point: ECPoint): ByteArray {
        return byteArrayOf(0x04) +
                toFixedLength(point.affineX, EC_COORDINATE_LENGTH) +
                toFixedLength(point.affineY, EC_COORDINATE_LENGTH)
    }

    private fun toFixedLength(value: BigInteger, length: Int): ByteArray {
        val raw = value.toByteArray()
        if (raw.size == length) return raw

        val result = ByteArray(length)
        if (raw.size > length) {
            System.arraycopy(raw, raw.size - length, result, 0, length)
        } else {
            System.arraycopy(raw, 0, result, length - raw.size, raw.size)
        }
        return result
    }

    private fun encodeSshRsa(key: RSAPublicKey): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { dos ->
            write(dos, "ssh-rsa".toByteArray())
            write(dos, key.publicExponent.toByteArray())
            write(dos, key.modulus.toByteArray())
        }
        return baos.toByteArray()
    }

    private fun write(dos: DataOutputStream, bytes: ByteArray) {
        dos.writeInt(bytes.size)
        dos.write(bytes)
    }
}
