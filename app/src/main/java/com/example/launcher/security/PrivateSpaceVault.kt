package com.example.launcher.security

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.launcher.LauncherAppEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class PrivateSpaceTab(val label: String) {
    ALL("All"),
    APPS("Apps"),
    MEDIA("Media"),
    FILES("Files"),
    NOTES("Notes"),
}

data class PrivateNoteEntry(
    val id: String,
    val title: String,
    val body: String,
    val tag: String = "Personal",
    val pinned: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    val preview: String
        get() = body.trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(120)
}

private data class PrivateNoteIndexRecord(
    val id: String,
    val tag: String,
    val pinned: Boolean,
    val updatedAtMillis: Long,
    val ivBase64: String,
)

/**
 * AES-256-GCM encrypted Private Notes vault stored inside `filesDir/vyom_private_vault/notes/`.
 * Plaintext titles and note contents are never stored unencrypted in SharedPreferences.
 */
object PrivateNoteVault {
    private const val PREFS_NAME = "vyom_private_notes_index"
    private const val KEY_RECORDS = "note_records_json"
    private const val NOTES_DIR_NAME = "vyom_private_vault/notes"
    private const val KEY_ALIAS = "vyom_private_notes_aes"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    @Volatile
    internal var testSecretKeyOverride: SecretKey? = null

    private val _notes = MutableStateFlow<List<PrivateNoteEntry>>(emptyList())
    val notes: StateFlow<List<PrivateNoteEntry>> = _notes.asStateFlow()

    fun loadNotes(context: Context): List<PrivateNoteEntry> {
        val records = loadIndex(context)
        val dir = notesDir(context)
        val decrypted = records.mapNotNull { rec ->
            runCatching {
                val encFile = File(dir, "${rec.id}.note.enc")
                if (!encFile.exists()) return@mapNotNull null
                val iv = Base64.decode(rec.ivBase64, Base64.NO_WRAP)
                val plainBytes = decrypt(encFile.readBytes(), iv)
                val json = JSONObject(String(plainBytes, StandardCharsets.UTF_8))
                PrivateNoteEntry(
                    id = rec.id,
                    title = json.optString("title", "Untitled"),
                    body = json.optString("body", ""),
                    tag = rec.tag,
                    pinned = rec.pinned,
                    updatedAtMillis = rec.updatedAtMillis,
                )
            }.getOrNull()
        }.sortedWith(compareByDescending<PrivateNoteEntry> { it.pinned }.thenByDescending { it.updatedAtMillis })
        _notes.value = decrypted
        return decrypted
    }

    fun upsertNote(
        context: Context,
        id: String? = null,
        title: String,
        body: String,
        tag: String = "Personal",
        pinned: Boolean = false,
    ): Result<PrivateNoteEntry> = runCatching {
        val cleanTitle = title.trim().ifBlank { "Private Note" }
        val cleanBody = body.trim()
        require(cleanBody.isNotEmpty() || title.trim().isNotEmpty()) {
            "Note cannot be empty."
        }
        val noteId = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString().replace("-", "").take(16)
        val now = System.currentTimeMillis()
        val payload = JSONObject().apply {
            put("title", cleanTitle)
            put("body", cleanBody)
        }.toString().toByteArray(StandardCharsets.UTF_8)

        val (cipherBytes, ivBytes) = encrypt(payload)
        File(notesDir(context), "$noteId.note.enc").writeBytes(cipherBytes)

        val cleanTag = tag.trim().ifBlank { "Personal" }
        val record = PrivateNoteIndexRecord(
            id = noteId,
            tag = cleanTag,
            pinned = pinned,
            updatedAtMillis = now,
            ivBase64 = Base64.encodeToString(ivBytes, Base64.NO_WRAP),
        )
        val updatedRecords = listOf(record) + loadIndex(context).filterNot { it.id == noteId }
        saveIndex(context, updatedRecords)

        val entry = PrivateNoteEntry(
            id = noteId,
            title = cleanTitle,
            body = cleanBody,
            tag = cleanTag,
            pinned = pinned,
            updatedAtMillis = now,
        )
        loadNotes(context)
        entry
    }

    fun togglePinned(context: Context, noteId: String) {
        val existing = loadIndex(context)
        val updated = existing.map { rec ->
            if (rec.id == noteId) rec.copy(pinned = !rec.pinned) else rec
        }
        saveIndex(context, updated)
        loadNotes(context)
    }

    fun deleteNote(context: Context, noteId: String) {
        File(notesDir(context), "$noteId.note.enc").delete()
        val updated = loadIndex(context).filterNot { it.id == noteId }
        saveIndex(context, updated)
        loadNotes(context)
    }

    fun clearInMemoryCache() {
        _notes.value = emptyList()
    }

    fun resetForTests() {
        testSecretKeyOverride = null
        _notes.value = emptyList()
    }

    private fun notesDir(context: Context): File =
        File(context.applicationContext.filesDir, NOTES_DIR_NAME).apply { mkdirs() }

    private fun loadIndex(context: Context): List<PrivateNoteIndexRecord> {
        val raw = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECORDS, null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val iv = o.optString("ivBase64").trim()
                    if (id.isNotEmpty() && iv.isNotEmpty()) {
                        add(
                            PrivateNoteIndexRecord(
                                id = id,
                                tag = o.optString("tag", "Personal"),
                                pinned = o.optBoolean("pinned", false),
                                updatedAtMillis = o.optLong("updatedAtMillis", 0L),
                                ivBase64 = iv,
                            ),
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveIndex(context: Context, records: List<PrivateNoteIndexRecord>) {
        val arr = JSONArray().apply {
            records.forEach { r ->
                put(
                    JSONObject().apply {
                        put("id", r.id)
                        put("tag", r.tag)
                        put("pinned", r.pinned)
                        put("updatedAtMillis", r.updatedAtMillis)
                        put("ivBase64", r.ivBase64)
                    },
                )
            }
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS, arr.toString())
            .apply()
    }

    private fun getOrCreateKey(): SecretKey {
        testSecretKeyOverride?.let { return it }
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

/**
 * Safe sharing utility for Private Space items (Photos, Videos, Files, Notes, and Installed Apps).
 * All decrypted temporary shares live inside `cacheDir/vault_preview/` and are automatically
 * wiped when Private Space locks (`VyomSecurityVault.lockVaultSession`).
 */
object PrivateSpaceShareHelper {
    private const val PREVIEW_CACHE_DIR = "vault_preview"

    fun shareVaultFile(context: Context, entry: VaultFileEntry): Result<Unit> = runCatching {
        val file = EncryptedFileVault.decryptToPreviewFile(context, entry).getOrThrow()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = entry.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, entry.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Share ${entry.displayName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun sharePrivateNote(context: Context, note: PrivateNoteEntry): Result<Unit> = runCatching {
        val formatted = buildString {
            if (note.title.isNotBlank()) appendLine(note.title)
            if (note.body.isNotBlank()) append(note.body)
        }.trim()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, note.title)
            putExtra(Intent.EXTRA_TEXT, formatted)
        }
        val chooser = Intent.createChooser(sendIntent, "Share ${note.title}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareAppPlayLink(context: Context, entry: LauncherAppEntry): Result<Unit> = runCatching {
        val url = "https://play.google.com/store/apps/details?id=${entry.packageName}"
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, entry.displayLabel)
            putExtra(Intent.EXTRA_TEXT, "Check out ${entry.displayLabel}: $url")
        }
        val chooser = Intent.createChooser(sendIntent, "Share ${entry.displayLabel} Link").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun prepareApkShareFile(context: Context, packageName: String, displayLabel: String): Result<File> = runCatching {
        val pm = context.packageManager
        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
        val srcPath = appInfo.publicSourceDir ?: appInfo.sourceDir
            ?: throw IllegalStateException("APK source unavailable for $displayLabel")
        val srcFile = File(srcPath)
        require(srcFile.exists() && srcFile.canRead()) {
            "This app's APK is protected or split-packaged."
        }
        val dir = File(context.applicationContext.cacheDir, PREVIEW_CACHE_DIR).apply { mkdirs() }
        val safeName = displayLabel.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app" }.take(40)
        val outFile = File(dir, "share_${safeName}.apk")
        srcFile.inputStream().use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        }
        outFile
    }

    fun shareAppApk(context: Context, entry: LauncherAppEntry): Result<Unit> = runCatching {
        val apkFile = prepareApkShareFile(context, entry.packageName, entry.displayLabel).getOrThrow()
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${entry.displayLabel}.apk")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Share ${entry.displayLabel} APK").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
