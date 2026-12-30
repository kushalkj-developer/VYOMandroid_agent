package com.example.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.ui.theme.OrbThemeMode
import com.example.voice.VoiceEngineStatus
import com.example.voice.WakeWordContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.max

/**
 * Distinct live-wallpaper animation states synced in real time with VYOM's voice engine.
 */
enum class OrbAnimState(val label: String) {
    IDLE("Idle"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking"),
    LOCKDOWN("Lockdown");

    companion object {
        fun fromEngineStatus(status: VoiceEngineStatus, lockdownActive: Boolean): OrbAnimState = when {
            lockdownActive -> LOCKDOWN
            status == VoiceEngineStatus.LISTENING -> LISTENING
            status == VoiceEngineStatus.THINKING || status == VoiceEngineStatus.REQUESTING -> THINKING
            status == VoiceEngineStatus.SPEAKING -> SPEAKING
            else -> IDLE
        }
    }
}

/**
 * Physics & visual parameters tuned per assistant state so every mode feels distinctly alive.
 */
data class OrbStateProfile(
    val sphereSpinSpeed: Float,
    val ringSpeedMult: Float,
    val dustSpeedMult: Float,
    val targetCoreScale: Float,
    val haloPulseFreq: Float,
    val haloIntensity: Float,
    val spikeLengthBoost: Float,
    val spikeFlickerMult: Float,
    val waveAmplitude: Float,
    val waveFrequency: Float,
    val constellationLinkDistFactor: Float,
    val constellationAlpha: Float,
    val radarSweepActive: Boolean,
    val acousticRingActive: Boolean,
    val sonicWavesActive: Boolean,
    val preferredFps: Int,
) {
    companion object {
        fun forState(state: OrbAnimState, audioLevelNorm: Float, batterySaverCap: Boolean): OrbStateProfile {
            val lvl = audioLevelNorm.coerceIn(0f, 1f)
            return when (state) {
                OrbAnimState.IDLE -> OrbStateProfile(
                    sphereSpinSpeed = 0.28f,
                    ringSpeedMult = 0.72f,
                    dustSpeedMult = 0.70f,
                    targetCoreScale = 1.0f,
                    haloPulseFreq = 0.85f,
                    haloIntensity = 0.52f,
                    spikeLengthBoost = 0.0f,
                    spikeFlickerMult = 0.85f,
                    waveAmplitude = 0.0f,
                    waveFrequency = 2.5f,
                    constellationLinkDistFactor = 0.22f,
                    constellationAlpha = 0.22f,
                    radarSweepActive = false,
                    acousticRingActive = false,
                    sonicWavesActive = false,
                    preferredFps = if (batterySaverCap) 24 else 30,
                )

                OrbAnimState.LISTENING -> OrbStateProfile(
                    sphereSpinSpeed = 0.92f + lvl * 1.45f,
                    ringSpeedMult = 2.4f + lvl * 1.4f,
                    dustSpeedMult = 1.85f,
                    targetCoreScale = 1.08f + lvl * 0.42f,
                    haloPulseFreq = 3.6f,
                    haloIntensity = 0.88f + lvl * 0.12f,
                    spikeLengthBoost = 0.16f + lvl * 0.24f,
                    spikeFlickerMult = 2.2f,
                    waveAmplitude = 0.045f + lvl * 0.085f,
                    waveFrequency = 9.0f,
                    constellationLinkDistFactor = 0.30f,
                    constellationAlpha = 0.48f,
                    radarSweepActive = false,
                    acousticRingActive = true,
                    sonicWavesActive = false,
                    preferredFps = 60,
                )

                OrbAnimState.THINKING -> OrbStateProfile(
                    sphereSpinSpeed = 1.65f,
                    ringSpeedMult = 3.3f,
                    dustSpeedMult = 2.2f,
                    targetCoreScale = 1.02f,
                    haloPulseFreq = 2.8f,
                    haloIntensity = 0.78f,
                    spikeLengthBoost = 0.09f,
                    spikeFlickerMult = 1.7f,
                    waveAmplitude = 0.028f,
                    waveFrequency = 6.2f,
                    constellationLinkDistFactor = 0.34f,
                    constellationAlpha = 0.68f,
                    radarSweepActive = true,
                    acousticRingActive = false,
                    sonicWavesActive = false,
                    preferredFps = 60,
                )

                OrbAnimState.SPEAKING -> OrbStateProfile(
                    sphereSpinSpeed = 0.74f + lvl * 1.1f,
                    ringSpeedMult = 1.9f + lvl * 1.2f,
                    dustSpeedMult = 1.55f,
                    targetCoreScale = 1.06f + lvl * 0.38f,
                    haloPulseFreq = 4.6f,
                    haloIntensity = 0.84f + lvl * 0.16f,
                    spikeLengthBoost = 0.12f + lvl * 0.22f,
                    spikeFlickerMult = 2.6f,
                    waveAmplitude = 0.05f + lvl * 0.09f,
                    waveFrequency = 11.5f,
                    constellationLinkDistFactor = 0.28f,
                    constellationAlpha = 0.44f,
                    radarSweepActive = false,
                    acousticRingActive = false,
                    sonicWavesActive = true,
                    preferredFps = 60,
                )

                OrbAnimState.LOCKDOWN -> OrbStateProfile(
                    sphereSpinSpeed = 2.1f,
                    ringSpeedMult = 3.8f,
                    dustSpeedMult = 2.5f,
                    targetCoreScale = 1.12f,
                    haloPulseFreq = 6.0f,
                    haloIntensity = 0.96f,
                    spikeLengthBoost = 0.22f,
                    spikeFlickerMult = 3.2f,
                    waveAmplitude = 0.055f,
                    waveFrequency = 14.0f,
                    constellationLinkDistFactor = 0.32f,
                    constellationAlpha = 0.62f,
                    radarSweepActive = true,
                    acousticRingActive = false,
                    sonicWavesActive = true,
                    preferredFps = 60,
                )
            }
        }
    }
}

/**
 * Pure Kotlin gyroscope/tilt smoothing and battery-aware frame interval math.
 */
object OrbGyroPhysics {
    const val DEFAULT_MAX_TILT_RAD = 0.65f
    const val DEAD_ZONE_RAD = 0.008f

    fun applyDeadZoneAndClamp(raw: Float, maxRad: Float = DEFAULT_MAX_TILT_RAD): Float {
        if (abs(raw) < DEAD_ZONE_RAD) return 0f
        return raw.coerceIn(-maxRad, maxRad)
    }

    fun smoothAngle(current: Float, target: Float, dtSec: Float, responsiveness: Float = 6.5f): Float {
        val factor = (dtSec * responsiveness).coerceIn(0f, 1f)
        return current + (target - current) * factor
    }

    /**
     * Remaps `(pitch, roll)` deltas according to the current DisplayManager rotation.
     */
    fun remapForDisplayRotation(pitch: Float, roll: Float, surfaceRotation: Int): Pair<Float, Float> =
        when (surfaceRotation) {
            1 -> roll to -pitch      // Surface.ROTATION_90
            2 -> -pitch to -roll     // Surface.ROTATION_180
            3 -> -roll to pitch      // Surface.ROTATION_270
            else -> pitch to roll    // Surface.ROTATION_0
        }

    /**
     * Adaptive frame pacing in nanoseconds (0 = unthrottled 60fps vsync).
     */
    fun targetFrameIntervalNanos(
        profile: OrbStateProfile,
        batteryPercent: Int,
        powerSaveMode: Boolean,
        hasActiveTouchOrRipple: Boolean,
    ): Long {
        if (powerSaveMode || batteryPercent in 0..19) {
            return if (hasActiveTouchOrRipple) 33_333_333L else 66_666_666L // 30 fps touch, 15 fps low-power idle
        }
        val fps = if (hasActiveTouchOrRipple) max(profile.preferredFps, 60) else profile.preferredFps
        return if (fps >= 58) 0L else (1_000_000_000L / fps.coerceAtLeast(15))
    }
}

/**
 * User-configurable live wallpaper settings stored locally in SharedPreferences.
 */
data class VyomOrbWallpaperConfig(
    val gyroParallaxEnabled: Boolean = true,
    val tiltStrength: Float = 1.0f,
    val touchReactive: Boolean = false,
    val showAmbientStars: Boolean = true,
    val signatureChronoHalo: Boolean = true,
    val batterySaverCap: Boolean = true,
    val dimPercent: Int = 8,
    val orbScale: Float = 1.0f,
    val verticalOffsetFraction: Float = -0.04f,
    val previewStateOverride: OrbAnimState? = null,
)

data class VyomOrbLiveSnapshot(
    val state: OrbAnimState = OrbAnimState.IDLE,
    val audioLevel: Float = 0f,
    val themeMode: OrbThemeMode = OrbThemeMode.AMBER_MK2,
    val focusGuardActive: Boolean = false,
    val unreadCount: Int = 0,
    val updatedAtMillis: Long = 0L,
)

/**
 * Shared real-time bridge between VoiceEngineViewModel and VyomOrbWallpaperService.
 * Falls back gracefully to persisted SharedPreferences when the wallpaper runs before MainActivity opens.
 */
object VyomOrbLiveBridge {
    private const val PREFS_NAME = "vyom_orb_live_wallpaper_prefs"
    private const val KEY_GYRO = "gyro_enabled"
    private const val KEY_TILT_STRENGTH = "tilt_strength"
    private const val KEY_TOUCH = "touch_reactive"
    private const val KEY_STARS = "show_stars"
    private const val KEY_CHRONO = "signature_chrono_halo"
    private const val KEY_BATTERY_CAP = "battery_saver_cap"
    private const val KEY_DIM = "dim_percent"
    private const val KEY_SCALE = "orb_scale"
    private const val KEY_OFFSET_Y = "offset_y_fraction"
    private const val KEY_THEME_KEY = "appearance_orb_theme"

    @Volatile
    private var liveSnapshot = VyomOrbLiveSnapshot()
    @Volatile
    private var cachedPersistedTheme: OrbThemeMode? = null
    private var loadedConfig = false

    private val _config = MutableStateFlow(VyomOrbWallpaperConfig())
    val config: StateFlow<VyomOrbWallpaperConfig> = _config.asStateFlow()

    fun updateLiveState(
        status: VoiceEngineStatus,
        audioLevel: Float,
        themeMode: OrbThemeMode,
        lockdownActive: Boolean,
        focusGuardActive: Boolean,
        unreadCount: Int,
    ) {
        liveSnapshot = VyomOrbLiveSnapshot(
            state = OrbAnimState.fromEngineStatus(status, lockdownActive),
            audioLevel = audioLevel.coerceIn(0f, 100f),
            themeMode = if (lockdownActive) OrbThemeMode.CRIMSON_LOCKDOWN else themeMode,
            focusGuardActive = focusGuardActive,
            unreadCount = unreadCount.coerceAtLeast(0),
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    fun currentSnapshot(context: Context): VyomOrbLiveSnapshot {
        val snap = liveSnapshot
        val effectiveTheme = if (snap.state == OrbAnimState.LOCKDOWN) {
            OrbThemeMode.CRIMSON_LOCKDOWN
        } else if (snap.updatedAtMillis > 0L) {
            snap.themeMode
        } else {
            cachedPersistedTheme ?: refreshPersistedTheme(context)
        }
        val overrideState = _config.value.previewStateOverride
        val effectiveState = overrideState ?: snap.state
        val simulatedAudio = when {
            overrideState == OrbAnimState.LISTENING -> 56f
            overrideState == OrbAnimState.SPEAKING -> 64f
            overrideState == OrbAnimState.THINKING -> 26f
            else -> snap.audioLevel
        }
        return snap.copy(
            state = effectiveState,
            audioLevel = simulatedAudio,
            themeMode = effectiveTheme,
        )
    }

    fun refreshPersistedTheme(context: Context): OrbThemeMode {
        val raw = context.applicationContext
            .getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME_KEY, OrbThemeMode.AMBER_MK2.name)
        val resolved = OrbThemeMode.entries.firstOrNull { it.name == raw } ?: OrbThemeMode.AMBER_MK2
        cachedPersistedTheme = resolved
        return resolved
    }

    fun invalidateThemeCache() {
        cachedPersistedTheme = null
    }

    fun resetForTest() {
        liveSnapshot = VyomOrbLiveSnapshot()
        cachedPersistedTheme = null
    }

    fun ensureLoaded(context: Context): VyomOrbWallpaperConfig {
        if (!loadedConfig) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _config.value = VyomOrbWallpaperConfig(
                gyroParallaxEnabled = prefs.getBoolean(KEY_GYRO, true),
                tiltStrength = prefs.getFloat(KEY_TILT_STRENGTH, 1.0f).coerceIn(0.3f, 1.6f),
                touchReactive = false, // Pure passive wallpaper: never intercept or react to screen touches.
                showAmbientStars = prefs.getBoolean(KEY_STARS, true),
                signatureChronoHalo = prefs.getBoolean(KEY_CHRONO, true),
                batterySaverCap = prefs.getBoolean(KEY_BATTERY_CAP, true),
                dimPercent = prefs.getInt(KEY_DIM, 8).coerceIn(0, 70),
                orbScale = prefs.getFloat(KEY_SCALE, 1.0f).coerceIn(0.65f, 1.35f),
                verticalOffsetFraction = prefs.getFloat(KEY_OFFSET_Y, -0.04f).coerceIn(-0.25f, 0.25f),
            )
            loadedConfig = true
        }
        return _config.value
    }

    fun updateConfig(context: Context, transform: (VyomOrbWallpaperConfig) -> VyomOrbWallpaperConfig) {
        val next = transform(ensureLoaded(context))
        _config.value = next
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_GYRO, next.gyroParallaxEnabled)
            .putFloat(KEY_TILT_STRENGTH, next.tiltStrength)
            .putBoolean(KEY_TOUCH, next.touchReactive)
            .putBoolean(KEY_STARS, next.showAmbientStars)
            .putBoolean(KEY_CHRONO, next.signatureChronoHalo)
            .putBoolean(KEY_BATTERY_CAP, next.batterySaverCap)
            .putInt(KEY_DIM, next.dimPercent)
            .putFloat(KEY_SCALE, next.orbScale)
            .putFloat(KEY_OFFSET_Y, next.verticalOffsetFraction)
            .apply()
    }

    /**
     * Builds Android's official live wallpaper chooser intent pre-targeted to VYOM Orb.
     * Android lets the user apply it to Home Screen or Home + Lock Screen directly.
     */
    fun buildApplyIntent(context: Context): Intent {
        val component = ComponentName(context, VyomOrbWallpaperService::class.java)
        val targeted = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (targeted.resolveActivity(context.packageManager) != null) {
            targeted
        } else {
            Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun isVyomWallpaperActive(context: Context): Boolean = runCatching {
        val wm = WallpaperManager.getInstance(context)
        val info = wm.wallpaperInfo ?: return@runCatching false
        info.packageName == context.packageName && info.serviceName == VyomOrbWallpaperService::class.java.name
    }.getOrDefault(false)
}
