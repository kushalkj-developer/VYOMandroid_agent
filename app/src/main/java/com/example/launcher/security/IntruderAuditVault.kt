package com.example.launcher.security

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume

data class IntruderAuditEntry(
    val id: String,
    val timestampMs: Long,
    val targetPackage: String,
    val surfaceLabel: String,
    val failedAttempts: Int,
    val hasEncryptedPhoto: Boolean = false,
    val photoIvBase64: String = "",
)

/**
 * On-device AES-256-GCM encrypted failed-unlock audit log & optional front-camera intruder selfie store.
 * Photos are encrypted directly in app-private filesDir and never written to shared storage or uploaded.
 */
object IntruderAuditVault {
    const val PREFS_NAME = "vyom_intruder_audit_index"
    private const val KEY_RECORDS = "audit_records_json"
    private const val DIR_NAME = "vyom_private_vault/intruders"
    private const val KEY_ALIAS = "vyom_intruder_audit_aes"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val MAX_ENTRIES = 30
    private const val SELFIE_COOLDOWN_MS = 12_000L

    private val _entries = MutableStateFlow<List<IntruderAuditEntry>>(emptyList())
    val entries: StateFlow<List<IntruderAuditEntry>> = _entries.asStateFlow()

    @Volatile
    private var lastSelfieCaptureMs: Long = 0L

    fun loadEntries(context: Context): List<IntruderAuditEntry> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECORDS, null)
        val parsed = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id").trim()
                        if (id.isEmpty()) continue
                        add(
                            IntruderAuditEntry(
                                id = id,
                                timestampMs = o.optLong("ts", 0L),
                                targetPackage = o.optString("pkg", ""),
                                surfaceLabel = o.optString("label", "Protected Surface"),
                                failedAttempts = o.optInt("attempts", 1),
                                hasEncryptedPhoto = o.optBoolean("hasPhoto", false),
                                photoIvBase64 = o.optString("iv", ""),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }.sortedByDescending { it.timestampMs }
        _entries.value = parsed
        return parsed
    }

    suspend fun recordFailedUnlock(
        context: Context,
        targetPackage: String,
        surfaceLabel: String,
        failedAttempts: Int,
        attemptSelfie: Boolean,
    ) {
        val appContext = context.applicationContext
        val cfg = VyomPrivacyEngine.ensureLoaded(appContext)
        if (!cfg.intruderLogEnabled) return

        val id = UUID.randomUUID().toString().replace("-", "").take(16)
        var ivB64 = ""
        var savedPhoto = false

        val now = System.currentTimeMillis()
        val hasCamPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (attemptSelfie &&
            cfg.intruderSelfieEnabled &&
            hasCamPerm &&
            (now - lastSelfieCaptureMs) >= SELFIE_COOLDOWN_MS
        ) {
            lastSelfieCaptureMs = now
            val jpegBytes = withTimeoutOrNull(4_500L) {
                captureFrontCameraSnapshotBytes(appContext)
            }
            if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                runCatching {
                    val (cipherBytes, ivBytes) = encrypt(jpegBytes)
                    File(auditDir(appContext), "$id.img.enc").writeBytes(cipherBytes)
                    ivB64 = Base64.encodeToString(ivBytes, Base64.NO_WRAP)
                    savedPhoto = true
                }
            }
        }

        val entry = IntruderAuditEntry(
            id = id,
            timestampMs = now,
            targetPackage = targetPackage,
            surfaceLabel = surfaceLabel.ifBlank { "Protected Surface" },
            failedAttempts = failedAttempts.coerceAtLeast(1),
            hasEncryptedPhoto = savedPhoto,
            photoIvBase64 = ivB64,
        )

        val existing = loadEntries(appContext)
        val combined = (listOf(entry) + existing)
        val trimmed = combined.take(MAX_ENTRIES)
        // Remove evicted encrypted photo files
        combined.drop(MAX_ENTRIES).forEach { old ->
            runCatching { File(auditDir(appContext), "${old.id}.img.enc").delete() }
        }
        persistIndex(appContext, trimmed)
        _entries.value = trimmed
        VyomPrivacyEngine.incrementUnreadIntruders(appContext)
    }

    fun loadDecryptedPhoto(context: Context, entry: IntruderAuditEntry): Bitmap? {
        if (!entry.hasEncryptedPhoto || entry.photoIvBase64.isBlank()) return null
        return runCatching {
            val file = File(auditDir(context.applicationContext), "${entry.id}.img.enc")
            if (!file.exists()) return@runCatching null
            val iv = Base64.decode(entry.photoIvBase64, Base64.NO_WRAP)
            val plain = decrypt(file.readBytes(), iv)
            BitmapFactory.decodeByteArray(plain, 0, plain.size)
        }.getOrNull()
    }

    fun deleteEntry(context: Context, id: String) {
        val appContext = context.applicationContext
        runCatching { File(auditDir(appContext), "$id.img.enc").delete() }
        val next = loadEntries(appContext).filterNot { it.id == id }
        persistIndex(appContext, next)
        _entries.value = next
    }

    fun clearAll(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            auditDir(appContext).listFiles()?.forEach { it.delete() }
        }
        persistIndex(appContext, emptyList())
        _entries.value = emptyList()
        VyomPrivacyEngine.markIntrudersRead(appContext)
    }

    private fun persistIndex(context: Context, list: List<IntruderAuditEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("ts", e.timestampMs)
                    put("pkg", e.targetPackage)
                    put("label", e.surfaceLabel)
                    put("attempts", e.failedAttempts)
                    put("hasPhoto", e.hasEncryptedPhoto)
                    put("iv", e.photoIvBase64)
                },
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS, arr.toString())
            .apply()
    }

    private fun auditDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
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
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.doFinal(plain) to cipher.iv
    }

    private fun decrypt(cipherBytes: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherBytes)
    }

    /**
     * One-shot compact JPEG capture from the front camera via Camera2 while the lock screen is in foreground.
     */
    @SuppressLint("MissingPermission")
    private suspend fun captureFrontCameraSnapshotBytes(context: Context): ByteArray? =
        suspendCancellableCoroutine { cont ->
            val resumed = AtomicBoolean(false)
            val thread = HandlerThread("vyom_intruder_cam").apply { start() }
            val handler = Handler(thread.looper)

            val mgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (mgr == null) {
                thread.quitSafely()
                cont.resume(null)
                return@suspendCancellableCoroutine
            }

            val frontId = runCatching {
                mgr.cameraIdList.firstOrNull { id ->
                    val facing = mgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                    facing == CameraCharacteristics.LENS_FACING_FRONT
                }
            }.getOrNull()

            if (frontId == null) {
                thread.quitSafely()
                cont.resume(null)
                return@suspendCancellableCoroutine
            }

            val sensorOrientation = runCatching {
                mgr.getCameraCharacteristics(frontId).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270
            }.getOrDefault(270)

            var cameraDevice: CameraDevice? = null
            var imageReader: ImageReader? = null

            fun finish(bytes: ByteArray?) {
                if (!resumed.compareAndSet(false, true)) return
                runCatching { cameraDevice?.close() }
                runCatching { imageReader?.close() }
                runCatching { thread.quitSafely() }
                if (cont.isActive) cont.resume(bytes)
            }

            cont.invokeOnCancellation { finish(null) }

            runCatching {
                imageReader = ImageReader.newInstance(320, 240, ImageFormat.JPEG, 1)
                imageReader?.setOnImageAvailableListener({ reader ->
                    val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    val result = runCatching {
                        val buf = img.planes[0].buffer
                        val raw = ByteArray(buf.remaining())
                        buf.get(raw)
                        rotateAndCompressFrontJpeg(raw, sensorOrientation)
                    }.getOrNull()
                    img.close()
                    finish(result)
                }, handler)

                mgr.openCamera(
                    frontId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            cameraDevice = camera
                            val surface = imageReader?.surface ?: run {
                                finish(null)
                                return
                            }
                            runCatching {
                                @Suppress("DEPRECATION")
                                camera.createCaptureSession(
                                    listOf(surface),
                                    object : CameraCaptureSession.StateCallback() {
                                        override fun onConfigured(session: CameraCaptureSession) {
                                            runCatching {
                                                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                                    addTarget(surface)
                                                    set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                                }
                                                session.capture(req.build(), null, handler)
                                            }.onFailure { finish(null) }
                                        }

                                        override fun onConfigureFailed(session: CameraCaptureSession) {
                                            finish(null)
                                        }
                                    },
                                    handler,
                                )
                            }.onFailure { finish(null) }
                        }

                        override fun onDisconnected(camera: CameraDevice) = finish(null)
                        override fun onError(camera: CameraDevice, error: Int) = finish(null)
                    },
                    handler,
                )
            }.onFailure { finish(null) }
        }

    private fun rotateAndCompressFrontJpeg(rawBytes: ByteArray, sensorOrientation: Int): ByteArray {
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return rawBytes
        val matrix = Matrix().apply {
            postRotate(sensorOrientation.toFloat())
            postScale(-1f, 1f) // mirror front selfie naturally
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val out = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, 68, out)
        if (rotated != decoded) decoded.recycle()
        rotated.recycle()
        return out.toByteArray()
    }
}
