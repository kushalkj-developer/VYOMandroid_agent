package com.example.hub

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
 * Encrypts and persists VYOM_SECRET on-device using AndroidKeyStore AES-256-GCM.
 * Plaintext secrets are never hardcoded, logged, or stored unencrypted in SharedPreferences.
 */
class VyomSecretStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedSecret: String? = null

    private fun hasStoredEncryptedSecret(): Boolean =
        !prefs.getString(KEY_CIPHERTEXT, null).isNullOrBlank() &&
            !prefs.getString(KEY_IV, null).isNullOrBlank()

    fun hasSecret(): Boolean = hasStoredEncryptedSecret()

    fun getMaskedPreview(): String = prefs.getString(KEY_MASKED_PREVIEW, "").orEmpty()

    fun loadSecret(): String? {
        cachedSecret?.let { return it }
        val encodedCipher = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        val encodedIv = prefs.getString(KEY_IV, null) ?: return null
        return try {
            val cipherBytes = Base64.decode(encodedCipher, Base64.NO_WRAP)
            val ivBytes = Base64.decode(encodedIv, Base64.NO_WRAP)
            val decrypted = decryptWithKeystore(cipherBytes, ivBytes)
            decrypted.takeIf { it.isNotBlank() }?.also { cachedSecret = it }
        } catch (_: Exception) {
            null
        }
    }

    fun saveSecret(rawSecret: String): Boolean {
        val clean = rawSecret.trim()
        if (clean.isEmpty()) return false
        return try {
            val (cipherBytes, ivBytes) = encryptWithKeystore(clean.toByteArray(StandardCharsets.UTF_8))
            prefs.edit()
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(ivBytes, Base64.NO_WRAP))
                .putString(KEY_MASKED_PREVIEW, maskSecret(clean))
                .apply()
            cachedSecret = clean
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearSecret() {
        cachedSecret = null
        prefs.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .remove(KEY_MASKED_PREVIEW)
            .apply()
    }

    fun loadBaseUrl(): String {
        val saved = normalizeUrl(prefs.getString(KEY_BASE_URL, null).orEmpty())
        return if (isValidBaseUrl(saved) && !isPlaceholderUrl(saved)) saved else ""
    }

    fun saveBaseUrl(url: String): String {
        val trimmed = normalizeUrl(url)
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_BASE_URL).apply()
            return ""
        }
        if (!isValidBaseUrl(trimmed) || isPlaceholderUrl(trimmed)) {
            return loadBaseUrl()
        }
        prefs.edit().putString(KEY_BASE_URL, trimmed).apply()
        return trimmed
    }

    fun isUrlInputValidOrEmpty(url: String): Boolean {
        val trimmed = normalizeUrl(url)
        return trimmed.isEmpty() || (isValidBaseUrl(trimmed) && !isPlaceholderUrl(trimmed))
    }

    fun isSpeakRepliesEnabled(): Boolean = prefs.getBoolean(KEY_SPEAK_REPLIES, false)

    fun setSpeakRepliesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SPEAK_REPLIES, enabled).apply()
    }

    fun isVibrateOnCommandEnabled(): Boolean = prefs.getBoolean(KEY_VIBRATE_ON_CMD, true)

    fun setVibrateOnCommandEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIBRATE_ON_CMD, enabled).apply()
    }

    private fun maskSecret(secret: String): String = when {
        secret.length <= 4 -> "••••"
        secret.length <= 8 -> "••••${secret.takeLast(2)}"
        else -> "${secret.take(2)}••••${secret.takeLast(4)}"
    }

    @Volatile
    internal var testSecretKeyOverride: SecretKey? = null

    private fun getOrCreateKey(): SecretKey {
        testSecretKeyOverride?.let { return it }
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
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

    private fun encryptWithKeystore(bytes: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.doFinal(bytes) to cipher.iv
    }

    private fun decryptWithKeystore(cipherBytes: ByteArray, ivBytes: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, ivBytes))
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "vyom_hub_secure_vault"
        private const val KEY_ALIAS = "vyom_hub_secret_aes256"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val KEY_CIPHERTEXT = "secret_ciphertext"
        private const val KEY_IV = "secret_iv"
        private const val KEY_MASKED_PREVIEW = "secret_masked"
        private const val KEY_BASE_URL = "hub_base_url"
        private const val KEY_SPEAK_REPLIES = "speak_replies_aloud"
        private const val KEY_VIBRATE_ON_CMD = "vibrate_on_incoming_command"

        fun normalizeUrl(raw: String): String = raw.trim()
            .trimEnd('/')
            .removeSuffix("/health")
            .removeSuffix("/ws")
            .trimEnd('/')

        fun isValidBaseUrl(raw: String): Boolean {
            val cleaned = normalizeUrl(raw)
            if (!(cleaned.startsWith("https://") || cleaned.startsWith("http://"))) return false
            val hostPart = cleaned.substringAfter("://").substringBefore("/").substringBefore(":")
            return hostPart.isNotBlank() && !hostPart.contains(" ")
        }

        fun isPlaceholderUrl(raw: String): Boolean {
            val cleaned = normalizeUrl(raw)
            return cleaned.equals(VyomHubDefaults.PLACEHOLDER_URL, ignoreCase = true)
        }
    }
}
