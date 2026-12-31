package com.example.chatspace.model

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts API keys and local Chat Space files using Android Keystore AES-256-GCM.
 * Ciphertext format: `[1-byte magic/version][12-byte IV][GCM ciphertext+tag]` encoded as Base64
 * for string API keys or written directly for files. Never logs plaintext or secrets.
 */
object ChatKeystoreCrypto {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "vyom_chat_space_master_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val VERSION_KEYSTORE: Byte = 0x01
    private const val VERSION_TEST_FALLBACK: Byte = 0x02

    @Volatile
    private var testOnlyKey: SecretKey? = null

    fun encryptBytes(plainBytes: ByteArray): ByteArray {
        val (key, version) = resolveKeyAndVersion()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        if (version == VERSION_KEYSTORE) {
            cipher.init(Cipher.ENCRYPT_MODE, key)
        } else {
            val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainBytes)
        return ByteBuffer.allocate(1 + iv.size + cipherBytes.size)
            .put(version)
            .put(iv)
            .put(cipherBytes)
            .array()
    }

    fun decryptBytes(payload: ByteArray): ByteArray {
        require(payload.size > 1 + IV_BYTES) { "Encrypted payload is truncated." }
        val version = payload[0]
        val iv = payload.copyOfRange(1, 1 + IV_BYTES)
        val cipherBytes = payload.copyOfRange(1 + IV_BYTES, payload.size)
        val key = when (version) {
            VERSION_KEYSTORE -> getOrCreateKeystoreKey()
            VERSION_TEST_FALLBACK -> testOnlyKey
                ?: error("Encrypted test payload cannot be decrypted without test key.")
            else -> error("Unsupported encryption payload version.")
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherBytes)
    }

    fun encryptString(plainText: String): String {
        val encrypted = encryptBytes(plainText.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptString(encodedPayload: String): String {
        val raw = Base64.decode(encodedPayload, Base64.NO_WRAP)
        return String(decryptBytes(raw), StandardCharsets.UTF_8)
    }

    fun maskApiKey(rawKey: String): String {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return ""
        return if (clean.length <= 8) {
            "••••${clean.takeLast(2)}"
        } else {
            "${clean.take(4)}••••${clean.takeLast(4)}"
        }
    }

    private fun resolveKeyAndVersion(): Pair<SecretKey, Byte> {
        return try {
            getOrCreateKeystoreKey() to VERSION_KEYSTORE
        } catch (t: Throwable) {
            // Only allowed when AndroidKeyStore provider is absent (local JVM/Robolectric tests).
            if (isUnitTestEnvironment()) {
                getOrCreateTestKey() to VERSION_TEST_FALLBACK
            } else {
                throw IllegalStateException("Android Keystore encryption unavailable.", t)
            }
        }
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    @Synchronized
    private fun getOrCreateTestKey(): SecretKey {
        testOnlyKey?.let { return it }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return SecretKeySpec(bytes, "AES").also { testOnlyKey = it }
    }

    private fun isUnitTestEnvironment(): Boolean {
        val fingerprint = try {
            android.os.Build.FINGERPRINT
        } catch (_: Throwable) {
            null
        }
        return fingerprint.equals("robolectric", ignoreCase = true) ||
            System.getProperty("java.runtime.name")?.contains("OpenJDK", ignoreCase = true) == true &&
            fingerprint.isNullOrBlank()
    }
}
