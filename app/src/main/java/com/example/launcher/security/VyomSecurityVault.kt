package com.example.launcher.security

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class VaultFileType(val label: String) {
    PHOTO("Photos"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    DOCUMENT("Docs"),
    OTHER("Files"),
    ;

    companion object {
        fun fromMime(mimeType: String): VaultFileType {
            val m = mimeType.lowercase()
            return when {
                m.startsWith("image/") -> PHOTO
                m.startsWith("video/") -> VIDEO
                m.startsWith("audio/") -> AUDIO
                m.contains("pdf") || m.startsWith("text/") || m.contains("document") ||
                    m.contains("word") || m.contains("sheet") || m.contains("presentation") -> DOCUMENT
                else -> OTHER
            }
        }
    }
}

data class VaultFileEntry(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val fileType: VaultFileType,
    val sizeBytes: Long,
    val addedAtMillis: Long,
    val dataIvBase64: String,
    val thumbIvBase64: String = "",
) {
    val hasThumbnail: Boolean get() = thumbIvBase64.isNotBlank()
}

data class SecurityVaultConfig(
    val hideLockEnabled: Boolean = true,
    val appLockEnabled: Boolean = false,
    val biometricAllowed: Boolean = true,
    val pinSaltBase64: String = "",
    val pinHashBase64: String = "",
    val lockedPackages: Set<String> = emptySet(),
    val relockTimeoutMillis: Long = 0L,
) {
    val hasCustomPin: Boolean get() = pinSaltBase64.isNotBlank() && pinHashBase64.isNotBlank()
}

/**
 * Coordinates Hide Lock (Hidden Apps + Private File Vault protection), per-app App Lock,
 * salted SHA-256 custom PIN verification, and temporary unlock sessions.
 */
object VyomSecurityVault {
    private const val PREFS_NAME = "vyom_security_vault_prefs"
    private const val KEY_HIDE_LOCK = "hide_lock_enabled"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_BIOMETRIC = "biometric_allowed"
    private const val KEY_PIN_SALT = "pin_salt_b64"
    private const val KEY_PIN_HASH = "pin_hash_b64"
    private const val KEY_LOCKED_PACKAGES = "locked_packages_json"
    private const val KEY_RELOCK_TIMEOUT = "relock_timeout_ms"

    private val _config = MutableStateFlow(SecurityVaultConfig())
    val config: StateFlow<SecurityVaultConfig> = _config.asStateFlow()

    private val unlockedUntilMs = ConcurrentHashMap<String, Long>()
    private var vaultSessionUnlockedUntilMs: Long = 0L
    private var loadedFromPrefs = false

    fun ensureLoaded(context: Context): SecurityVaultConfig {
        if (!loadedFromPrefs) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lockedRaw = prefs.getString(KEY_LOCKED_PACKAGES, null)
            val locked = if (lockedRaw.isNullOrBlank()) {
                emptySet()
            } else {
                runCatching {
                    val arr = JSONArray(lockedRaw)
                    buildSet {
                        for (i in 0 until arr.length()) {
                            val p = arr.optString(i).trim()
                            if (p.isNotEmpty()) add(p)
                        }
                    }
                }.getOrDefault(emptySet())
            }
            _config.value = SecurityVaultConfig(
                hideLockEnabled = prefs.getBoolean(KEY_HIDE_LOCK, true),
                appLockEnabled = prefs.getBoolean(KEY_APP_LOCK, false),
                biometricAllowed = prefs.getBoolean(KEY_BIOMETRIC, true),
                pinSaltBase64 = prefs.getString(KEY_PIN_SALT, "").orEmpty(),
                pinHashBase64 = prefs.getString(KEY_PIN_HASH, "").orEmpty(),
                lockedPackages = locked,
                relockTimeoutMillis = prefs.getLong(KEY_RELOCK_TIMEOUT, 0L),
            )
            loadedFromPrefs = true
        }
        return _config.value
    }

    fun updateConfig(context: Context, transform: (SecurityVaultConfig) -> SecurityVaultConfig) {
        val current = ensureLoaded(context)
        val next = transform(current)
        _config.value = next
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_HIDE_LOCK, next.hideLockEnabled)
            .putBoolean(KEY_APP_LOCK, next.appLockEnabled)
            .putBoolean(KEY_BIOMETRIC, next.biometricAllowed)
            .putString(KEY_PIN_SALT, next.pinSaltBase64)
            .putString(KEY_PIN_HASH, next.pinHashBase64)
            .putString(KEY_LOCKED_PACKAGES, JSONArray(next.lockedPackages.sorted()).toString())
            .putLong(KEY_RELOCK_TIMEOUT, next.relockTimeoutMillis)
            .apply()
    }

    fun toggleLockedPackage(context: Context, packageName: String) {
        updateConfig(context) { cfg ->
            val next = if (packageName in cfg.lockedPackages) {
                cfg.lockedPackages - packageName
            } else {
                cfg.lockedPackages + packageName
            }
            cfg.copy(lockedPackages = next)
        }
    }

    fun isAppLocked(context: Context, packageName: String): Boolean {
        val cfg = ensureLoaded(context)
        return cfg.appLockEnabled && packageName in cfg.lockedPackages
    }

    fun setPin(context: Context, rawPin: String): Boolean {
        val clean = rawPin.filter { it.isDigit() }
        if (clean.length !in 4..6) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = sha256Salted(clean, salt)
        updateConfig(context) {
            it.copy(
                pinSaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                pinHashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
            )
        }
        return true
    }

    fun clearPin(context: Context) {
        updateConfig(context) { it.copy(pinSaltBase64 = "", pinHashBase64 = "") }
    }

    fun verifyPin(rawPin: String, config: SecurityVaultConfig = _config.value): Boolean {
        if (!config.hasCustomPin) return false
        val salt = runCatching { Base64.decode(config.pinSaltBase64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val expected = runCatching { Base64.decode(config.pinHashBase64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actual = sha256Salted(rawPin.filter { it.isDigit() }, salt)
        return MessageDigest.isEqual(actual, expected)
    }

    fun sha256Salted(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        return digest.digest(pin.toByteArray(StandardCharsets.UTF_8))
    }

    fun markAppTemporarilyUnlocked(packageName: String, timeoutMillis: Long = _config.value.relockTimeoutMillis) {
        val grace = timeoutMillis.coerceAtLeast(12_000L) // Minimum grace to prevent immediate re-trigger loop.
        unlockedUntilMs[packageName] = System.currentTimeMillis() + grace
    }

    fun clearAppUnlockSession(packageName: String) {
        unlockedUntilMs.remove(packageName)
    }

    fun clearAllUnlockSessions() {
        unlockedUntilMs.clear()
        vaultSessionUnlockedUntilMs = 0L
    }

    fun markVaultUnlocked(timeoutMillis: Long = _config.value.relockTimeoutMillis) {
        vaultSessionUnlockedUntilMs = if (timeoutMillis <= 0L) Long.MAX_VALUE else System.currentTimeMillis() + timeoutMillis
    }

    fun isVaultUnlocked(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!_config.value.hideLockEnabled) return true
        return nowMillis < vaultSessionUnlockedUntilMs
    }

    fun lockVaultSession(context: Context? = null) {
        vaultSessionUnlockedUntilMs = 0L
        PrivateNoteVault.clearInMemoryCache()
        if (context != null) EncryptedFileVault.clearPreviewCache(context)
    }

    private val NEVER_LOCK_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

    fun shouldInterceptApp(
        packageName: String,
        selfPackageName: String,
        config: SecurityVaultConfig = _config.value,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!config.appLockEnabled) return false
        if (packageName.isBlank() || packageName == selfPackageName) return false
        if (packageName in NEVER_LOCK_PACKAGES) return false
        if (packageName !in config.lockedPackages) return false
        val unlockedUntil = unlockedUntilMs[packageName] ?: 0L
        return nowMillis >= unlockedUntil
    }

    fun resetForTests() {
        loadedFromPrefs = false
        unlockedUntilMs.clear()
        vaultSessionUnlockedUntilMs = 0L
        _config.value = SecurityVaultConfig()
    }
}

/**
 * Encrypted on-device Private File Vault for photos, videos, audio, and documents.
 * Uses Android Keystore AES-256-GCM inside app-private storage (`filesDir/vyom_private_vault/`).
 * Zero broad storage permissions required—imports use Android Photo Picker / SAF.
 */
object EncryptedFileVault {
    private const val PREFS_NAME = "vyom_private_file_vault_index"
    private const val KEY_ENTRIES = "vault_entries_json"
    private const val VAULT_DIR_NAME = "vyom_private_vault"
    private const val PREVIEW_CACHE_DIR = "vault_preview"
    private const val KEY_ALIAS = "vyom_private_file_vault_aes"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val MAX_FILE_BYTES = 40L * 1024L * 1024L // 40 MB safety cap for in-memory GCM

    private val _entries = MutableStateFlow<List<VaultFileEntry>>(emptyList())
    val entries: StateFlow<List<VaultFileEntry>> = _entries.asStateFlow()

    fun loadEntries(context: Context): List<VaultFileEntry> {
        val raw = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null)
        val list = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val typeName = o.optString("fileType", VaultFileType.OTHER.name)
                        add(
                            VaultFileEntry(
                                id = o.getString("id"),
                                displayName = o.optString("displayName", "File"),
                                mimeType = o.optString("mimeType", "application/octet-stream"),
                                fileType = runCatching { VaultFileType.valueOf(typeName) }.getOrDefault(VaultFileType.OTHER),
                                sizeBytes = o.optLong("sizeBytes", 0L),
                                addedAtMillis = o.optLong("addedAtMillis", 0L),
                                dataIvBase64 = o.optString("dataIvBase64", ""),
                                thumbIvBase64 = o.optString("thumbIvBase64", ""),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
        _entries.value = list
        return list
    }

    private fun saveEntries(context: Context, list: List<VaultFileEntry>) {
        val arr = JSONArray().apply {
            list.forEach { e ->
                put(
                    JSONObject().apply {
                        put("id", e.id)
                        put("displayName", e.displayName)
                        put("mimeType", e.mimeType)
                        put("fileType", e.fileType.name)
                        put("sizeBytes", e.sizeBytes)
                        put("addedAtMillis", e.addedAtMillis)
                        put("dataIvBase64", e.dataIvBase64)
                        put("thumbIvBase64", e.thumbIvBase64)
                    },
                )
            }
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, arr.toString())
            .apply()
        _entries.value = list
    }

    private fun vaultDir(context: Context): File =
        File(context.applicationContext.filesDir, VAULT_DIR_NAME).apply { mkdirs() }

    private fun previewDir(context: Context): File =
        File(context.applicationContext.cacheDir, PREVIEW_CACHE_DIR).apply { mkdirs() }

    fun importFromUri(context: Context, uri: Uri): Result<VaultFileEntry> = runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.ifBlank { "application/octet-stream" } ?: "application/octet-stream"
        val displayName = queryDisplayName(context, uri) ?: "vault_item_${System.currentTimeMillis()}"
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_FILE_BYTES) {
                    throw IllegalArgumentException("File exceeds 40 MB vault limit.")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: throw IllegalStateException("Unable to read selected file.")

        val id = UUID.randomUUID().toString().replace("-", "").take(16)
        val (cipherBytes, ivBytes) = encrypt(bytes)
        File(vaultDir(context), "$id.enc").writeBytes(cipherBytes)

        val fileType = VaultFileType.fromMime(mime)
        var thumbIvB64 = ""
        if (fileType == VaultFileType.PHOTO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 240 || bounds.outHeight / sample > 240) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
                if (bmp != null) {
                    val thumbOut = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 78, thumbOut)
                    bmp.recycle()
                    val (thumbEnc, thumbIv) = encrypt(thumbOut.toByteArray())
                    File(vaultDir(context), "$id.thumb.enc").writeBytes(thumbEnc)
                    thumbIvB64 = Base64.encodeToString(thumbIv, Base64.NO_WRAP)
                }
            }
        }

        val entry = VaultFileEntry(
            id = id,
            displayName = displayName,
            mimeType = mime,
            fileType = fileType,
            sizeBytes = bytes.size.toLong(),
            addedAtMillis = System.currentTimeMillis(),
            dataIvBase64 = Base64.encodeToString(ivBytes, Base64.NO_WRAP),
            thumbIvBase64 = thumbIvB64,
        )
        val updated = listOf(entry) + loadEntries(context)
        saveEntries(context, updated)
        entry
    }

    fun decryptThumbnail(context: Context, entry: VaultFileEntry): Bitmap? {
        if (!entry.hasThumbnail) return null
        return runCatching {
            val file = File(vaultDir(context), "${entry.id}.thumb.enc")
            if (!file.exists()) return null
            val iv = Base64.decode(entry.thumbIvBase64, Base64.NO_WRAP)
            val plain = decrypt(file.readBytes(), iv)
            BitmapFactory.decodeByteArray(plain, 0, plain.size)
        }.getOrNull()
    }

    fun decryptToPreviewFile(context: Context, entry: VaultFileEntry): Result<File> = runCatching {
        val encFile = File(vaultDir(context), "${entry.id}.enc")
        if (!encFile.exists()) throw IllegalStateException("Encrypted file missing.")
        val iv = Base64.decode(entry.dataIvBase64, Base64.NO_WRAP)
        val plain = decrypt(encFile.readBytes(), iv)
        val safeName = entry.displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val outFile = File(previewDir(context), "${entry.id}_$safeName")
        outFile.writeBytes(plain)
        outFile
    }

    fun exportToUri(context: Context, entry: VaultFileEntry, destUri: Uri): Result<Unit> = runCatching {
        val encFile = File(vaultDir(context), "${entry.id}.enc")
        if (!encFile.exists()) throw IllegalStateException("Encrypted file missing.")
        val iv = Base64.decode(entry.dataIvBase64, Base64.NO_WRAP)
        val plain = decrypt(encFile.readBytes(), iv)
        context.contentResolver.openOutputStream(destUri)?.use { out ->
            out.write(plain)
        } ?: throw IllegalStateException("Unable to open destination file.")
    }

    fun deleteEntry(context: Context, id: String) {
        File(vaultDir(context), "$id.enc").delete()
        File(vaultDir(context), "$id.thumb.enc").delete()
        previewDir(context).listFiles()?.filter { it.name.startsWith("${id}_") }?.forEach { it.delete() }
        val updated = loadEntries(context).filterNot { it.id == id }
        saveEntries(context, updated)
    }

    fun clearPreviewCache(context: Context) {
        runCatching {
            previewDir(context).listFiles()?.forEach { it.delete() }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.doFinal(plain) to cipher.iv
    }

    private fun decrypt(cipherBytes: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherBytes)
    }
}
