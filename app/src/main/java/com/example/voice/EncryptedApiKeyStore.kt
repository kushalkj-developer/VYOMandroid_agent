package com.example.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and stores the user's 5-Project Gemini API keys (`API-1`..`API-5`) on-device using
 * AndroidKeyStore AES-256-GCM. Only ciphertext, IV, and a short masked display preview are
 * persisted; plaintext is never written to SharedPreferences or logs.
 */
class EncryptedApiKeyStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasSlotKey(slotId: String): Boolean {
        val p = slotPrefix(slotId)
        return !prefs.getString("${p}_ciphertext", null).isNullOrBlank() &&
            !prefs.getString("${p}_masked_preview", null).isNullOrBlank()
    }

    fun getSlotMaskedPreview(slotId: String): String {
        val p = slotPrefix(slotId)
        return prefs.getString("${p}_masked_preview", "").orEmpty()
    }

    fun loadSlotKey(slotId: String): String? {
        cachedSlotPlaintext[slotId]?.let { return it }
        val p = slotPrefix(slotId)
        val encodedCipher = prefs.getString("${p}_ciphertext", null) ?: return null
        val encodedIv = prefs.getString("${p}_iv", null) ?: return null
        val mode = prefs.getString("${p}_scheme", SCHEME_KEYSTORE) ?: SCHEME_KEYSTORE
        return try {
            val decrypted = when (mode) {
                SCHEME_KEYSTORE -> decryptWithKeystore(
                    Base64.decode(encodedCipher, Base64.NO_WRAP),
                    Base64.decode(encodedIv, Base64.NO_WRAP),
                )
                else -> null
            }
            decrypted?.takeIf { it.isNotBlank() }?.also { cachedSlotPlaintext[slotId] = it }
        } catch (_: Exception) {
            null
        }
    }

    fun saveSlotKey(slotId: String, rawKey: String): Boolean {
        val clean = GeminiApiKeyHelper.sanitizeInput(rawKey)
        if (!GeminiApiKeyHelper.isPlausibleKey(clean)) return false
        val p = slotPrefix(slotId)
        return try {
            val (cipherBytes, ivBytes) = encryptWithKeystore(clean.toByteArray(StandardCharsets.UTF_8))
            val preview = GeminiApiKeyHelper.maskForDisplay(clean)
            prefs.edit()
                .putString("${p}_scheme", SCHEME_KEYSTORE)
                .putString("${p}_ciphertext", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
                .putString("${p}_iv", Base64.encodeToString(ivBytes, Base64.NO_WRAP))
                .putString("${p}_masked_preview", preview)
                .apply()
            cachedSlotPlaintext[slotId] = clean
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearSlotKey(slotId: String) {
        cachedSlotPlaintext.remove(slotId)
        val p = slotPrefix(slotId)
        prefs.edit()
            .remove("${p}_scheme")
            .remove("${p}_ciphertext")
            .remove("${p}_iv")
            .remove("${p}_masked_preview")
            .apply()
    }

    @androidx.annotation.VisibleForTesting
    internal fun seedSlotKeyForJvmTest(slotId: String, rawKey: String): Boolean {
        val clean = GeminiApiKeyHelper.sanitizeInput(rawKey)
        if (!GeminiApiKeyHelper.isPlausibleKey(clean)) return false
        cachedSlotPlaintext[slotId] = clean
        val p = slotPrefix(slotId)
        prefs.edit()
            .putString("${p}_masked_preview", GeminiApiKeyHelper.maskForDisplay(clean))
            .apply()
        return true
    }

    private fun slotPrefix(slotId: String): String =
        "slot_${slotId.replace(Regex("[^A-Za-z0-9_]"), "_")}"

    private val cachedSlotPlaintext = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun getOrCreateSecretKey(): SecretKey {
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

    private fun encryptWithKeystore(plainBytes: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        return cipher.doFinal(plainBytes) to cipher.iv
    }

    private fun decryptWithKeystore(cipherBytes: ByteArray, ivBytes: ByteArray): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        val spec = GCMParameterSpec(GCM_TAG_BITS, ivBytes)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
        val plain = cipher.doFinal(cipherBytes)
        return String(plain, StandardCharsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "zio_secure_key_vault"
        private const val KEY_ALIAS = "zio_gemini_api_key_aes"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val SCHEME_KEYSTORE = "aes_gcm_keystore_v1"
    }
}
