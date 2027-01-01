package com.example.dualstorage

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.nio.charset.StandardCharsets

private val Context.vyomDualStorageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vyom_dual_storage_prefs",
)

/**
 * Encrypted configuration persistence backed by Jetpack DataStore + Google Tink (Android Keystore).
 * Never uses deprecated EncryptedSharedPreferences and never logs credentials or API keys.
 */
class UserConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.vyomDualStorageDataStore

    private val aead: Aead? by lazy {
        runCatching {
            AeadConfig.register()
            val keysetHandle = AndroidKeysetManager.Builder()
                .withSharedPref(appContext, TINK_KEYSET_NAME, TINK_PREF_FILE)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri(ANDROID_KEYSTORE_URI)
                .build()
                .keysetHandle
            keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }.getOrNull()
    }

    val storageModeFlow: Flow<StorageMode> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_STORAGE_MODE]
        runCatching { StorageMode.valueOf(raw ?: StorageMode.UNSET.name) }
            .getOrDefault(StorageMode.UNSET)
    }

    val onboardingCompleteFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_COMPLETE] ?: false
    }

    val guestModeActiveFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_GUEST_MODE_ACTIVE] ?: false
    }

    val firebaseConfigFlow: Flow<UserFirebaseConfig?> = dataStore.data.map { prefs ->
        val cipher = prefs[KEY_ENCRYPTED_FIREBASE_CONFIG] ?: return@map null
        decryptConfig(cipher)?.copy(
            lastVerifiedMs = prefs[KEY_FIREBASE_VERIFIED_MS] ?: 0L,
        )
    }

    suspend fun getStorageMode(): StorageMode = storageModeFlow.first()

    suspend fun isOnboardingComplete(): Boolean = onboardingCompleteFlow.first()

    suspend fun isGuestModeActive(): Boolean = guestModeActiveFlow.first()

    suspend fun getFirebaseConfig(): UserFirebaseConfig? = firebaseConfigFlow.first()

    suspend fun setStorageMode(mode: StorageMode) {
        dataStore.edit { prefs ->
            prefs[KEY_STORAGE_MODE] = mode.name
            if (mode != StorageMode.UNSET) {
                prefs[KEY_ONBOARDING_COMPLETE] = true
            }
        }
    }

    suspend fun setGuestModeActive(active: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_GUEST_MODE_ACTIVE] = active
        }
    }

    suspend fun saveFirebaseConfig(config: UserFirebaseConfig) {
        val encrypted = encryptConfig(config) ?: return
        dataStore.edit { prefs ->
            prefs[KEY_ENCRYPTED_FIREBASE_CONFIG] = encrypted
            prefs[KEY_FIREBASE_VERIFIED_MS] = config.lastVerifiedMs
        }
    }

    suspend fun clearFirebaseConfig() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ENCRYPTED_FIREBASE_CONFIG)
            prefs.remove(KEY_FIREBASE_VERIFIED_MS)
        }
    }

    private fun encryptConfig(config: UserFirebaseConfig): String? {
        return runCatching {
            val json = JSONObject().apply {
                put("projectId", config.projectId.trim())
                put("appId", config.appId.trim())
                put("apiKey", config.apiKey.trim())
                put("userEmail", config.userEmail.trim())
            }.toString()
            val plaintext = json.toByteArray(StandardCharsets.UTF_8)
            val cipher = aead ?: return null
            val encrypted = cipher.encrypt(plaintext, ASSOCIATED_DATA)
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decryptConfig(encoded: String): UserFirebaseConfig? {
        return runCatching {
            val cipher = aead ?: return null
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val decrypted = cipher.decrypt(bytes, ASSOCIATED_DATA)
            val obj = JSONObject(String(decrypted, StandardCharsets.UTF_8))
            val config = UserFirebaseConfig(
                projectId = obj.optString("projectId"),
                appId = obj.optString("appId"),
                apiKey = obj.optString("apiKey"),
                userEmail = obj.optString("userEmail"),
            )
            config.takeIf { it.isComplete }
        }.getOrNull()
    }

    companion object {
        private const val TINK_KEYSET_NAME = "vyom_dual_storage_tink_keyset"
        private const val TINK_PREF_FILE = "vyom_dual_storage_tink_prefs"
        private const val ANDROID_KEYSTORE_URI = "android-keystore://vyom_dual_storage_master_key"
        private val ASSOCIATED_DATA = "vyom_user_firebase_config_v1".toByteArray(StandardCharsets.UTF_8)

        private val KEY_STORAGE_MODE = stringPreferencesKey("storage_mode")
        private val KEY_ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        private val KEY_GUEST_MODE_ACTIVE = booleanPreferencesKey("guest_mode_active")
        private val KEY_ENCRYPTED_FIREBASE_CONFIG = stringPreferencesKey("encrypted_firebase_config")
        private val KEY_FIREBASE_VERIFIED_MS = longPreferencesKey("firebase_verified_ms")
    }
}
