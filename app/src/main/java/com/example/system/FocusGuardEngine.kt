package com.example.system

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DistractingAppOption(
    val packageName: String,
    val label: String,
    val category: String = "Social & Video",
)

data class FocusGuardState(
    val active: Boolean = false,
    val totalMinutes: Int = 30,
    val remainingSeconds: Int = 0,
    val dndEnabled: Boolean = true,
    val sessionLabel: String = "Deep Study",
    val selectedPackages: Set<String> = FocusGuardEngine.DEFAULT_DISTRACTING_PACKAGES,
    val breakUntilMillis: Long = 0L,
    val blockedOverlayPackage: String? = null,
    val blockedOverlayLabel: String? = null,
    val blockedLaunchCount: Int = 0,
) {
    val isOnTemporaryBreak: Boolean
        get() = breakUntilMillis > System.currentTimeMillis()
}

/**
 * Coordinates Focus & Study Guard sessions: countdown timer, optional DND filtering,
 * user-configurable distracting app blocklist, and instant Accessibility overlay triggers.
 */
object FocusGuardEngine {

    private const val KEY_SELECTED_PACKAGES = "focus_guard_blocked_packages"
    private const val KEY_DND_ENABLED = "focus_guard_dnd_enabled"
    private const val KEY_DEFAULT_MINUTES = "focus_guard_default_minutes"

    val STARTER_DISTRACTING_APPS: List<DistractingAppOption> = listOf(
        DistractingAppOption("com.google.android.youtube", "YouTube", "Video"),
        DistractingAppOption("com.instagram.android", "Instagram", "Social"),
        DistractingAppOption("com.zhiliaoapp.musically", "TikTok", "Short Video"),
        DistractingAppOption("com.reddit.frontpage", "Reddit", "Social"),
        DistractingAppOption("com.twitter.android", "X (Twitter)", "Social"),
        DistractingAppOption("com.netflix.mediaclient", "Netflix", "Streaming"),
        DistractingAppOption("com.snapchat.android", "Snapchat", "Social"),
        DistractingAppOption("tv.twitch.android", "Twitch", "Streaming"),
        DistractingAppOption("com.facebook.katana", "Facebook", "Social"),
        DistractingAppOption("com.discord", "Discord", "Chat"),
    )

    val DEFAULT_DISTRACTING_PACKAGES: Set<String> = setOf(
        "com.google.android.youtube",
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.reddit.frontpage",
        "com.netflix.mediaclient",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null
    private var previousDndFilter: Int? = null

    private val _state = MutableStateFlow(FocusGuardState())
    val state: StateFlow<FocusGuardState> = _state.asStateFlow()

    fun loadFromPrefs(prefs: SharedPreferences) {
        val rawSet = prefs.getStringSet(KEY_SELECTED_PACKAGES, null)
        val dnd = prefs.getBoolean(KEY_DND_ENABLED, true)
        val mins = prefs.getInt(KEY_DEFAULT_MINUTES, 30).coerceIn(5, 180)
        _state.update {
            it.copy(
                selectedPackages = rawSet?.toSet() ?: DEFAULT_DISTRACTING_PACKAGES,
                dndEnabled = dnd,
                totalMinutes = if (it.active) it.totalMinutes else mins,
            )
        }
    }

    fun setPackageBlocked(prefs: SharedPreferences?, packageName: String, blocked: Boolean) {
        _state.update { current ->
            val updated = if (blocked) {
                current.selectedPackages + packageName
            } else {
                current.selectedPackages - packageName
            }
            prefs?.edit()?.putStringSet(KEY_SELECTED_PACKAGES, updated)?.apply()
            current.copy(selectedPackages = updated)
        }
    }

    fun setDndPreference(prefs: SharedPreferences?, enabled: Boolean) {
        prefs?.edit()?.putBoolean(KEY_DND_ENABLED, enabled)?.apply()
        _state.update { it.copy(dndEnabled = enabled) }
    }

    fun setDefaultMinutes(prefs: SharedPreferences?, minutes: Int) {
        val clamped = minutes.coerceIn(5, 180)
        prefs?.edit()?.putInt(KEY_DEFAULT_MINUTES, clamped)?.apply()
        _state.update {
            if (it.active) it else it.copy(totalMinutes = clamped)
        }
    }

    /**
     * Play-policy compliant discovery: uses LAUNCHER main intent query instead of QUERY_ALL_PACKAGES.
     */
    fun getSelectableApps(context: Context): List<DistractingAppOption> {
        val map = LinkedHashMap<String, DistractingAppOption>()
        STARTER_DISTRACTING_APPS.forEach { map[it.packageName] = it }
        try {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            resolved.forEach { info ->
                val pkg = info.activityInfo?.packageName ?: return@forEach
                if (pkg == context.packageName) return@forEach
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isNotEmpty() && !map.containsKey(pkg)) {
                    map[pkg] = DistractingAppOption(
                        packageName = pkg,
                        label = label,
                        category = "Installed App",
                    )
                }
            }
        } catch (_: Exception) {
        }
        return map.values.sortedWith(
            compareByDescending<DistractingAppOption> { it.packageName in _state.value.selectedPackages }
                .thenBy { it.label.lowercase() },
        )
    }

    fun startSession(
        context: Context?,
        minutes: Int = _state.value.totalMinutes,
        enableDnd: Boolean = _state.value.dndEnabled,
        label: String = "Study Guard",
    ) {
        val clampedMinutes = minutes.coerceIn(1, 240)
        timerJob?.cancel()
        if (context != null && enableDnd) {
            applyDndState(context, enable = true)
        }
        val cleanLabel = label.ifBlank { "Study Guard" }
        _state.update {
            it.copy(
                active = true,
                totalMinutes = clampedMinutes,
                remainingSeconds = clampedMinutes * 60,
                dndEnabled = enableDnd,
                sessionLabel = cleanLabel,
                breakUntilMillis = 0L,
                blockedOverlayPackage = null,
                blockedOverlayLabel = null,
                blockedLaunchCount = 0,
            )
        }
        if (context != null) {
            LiveUpdateNotificationManager.publishFocusGuard(context, _state.value)
        }
        timerJob = scope.launch {
            while (isActive && _state.value.active && _state.value.remainingSeconds > 0) {
                delay(1000L)
                var remainingSnapshot = 0
                var stillActive = false
                _state.update { cur ->
                    val next = (cur.remainingSeconds - 1).coerceAtLeast(0)
                    remainingSnapshot = next
                    if (next == 0) {
                        if (context != null) applyDndState(context, enable = false)
                        stillActive = false
                        cur.copy(
                            active = false,
                            remainingSeconds = 0,
                            blockedOverlayPackage = null,
                            blockedOverlayLabel = null,
                        )
                    } else {
                        stillActive = true
                        cur.copy(remainingSeconds = next)
                    }
                }
                if (context != null && (!stillActive || remainingSnapshot % 5 == 0)) {
                    LiveUpdateNotificationManager.publishFocusGuard(context, _state.value)
                }
            }
        }
    }

    fun stopSession(context: Context?) {
        timerJob?.cancel()
        timerJob = null
        _state.update {
            it.copy(
                active = false,
                remainingSeconds = 0,
                breakUntilMillis = 0L,
                blockedOverlayPackage = null,
                blockedOverlayLabel = null,
            )
        }
        if (context != null) {
            applyDndState(context, enable = false)
            LiveUpdateNotificationManager.publishFocusGuard(context, _state.value)
        }
    }

    fun allowTemporaryBreak(durationMillis: Long = 120_000L) {
        val until = System.currentTimeMillis() + durationMillis.coerceAtLeast(10_000L)
        _state.update {
            it.copy(
                breakUntilMillis = until,
                blockedOverlayPackage = null,
                blockedOverlayLabel = null,
            )
        }
    }

    fun clearOverlayPrompt() {
        _state.update {
            it.copy(blockedOverlayPackage = null, blockedOverlayLabel = null)
        }
    }

    /**
     * Evaluates an incoming foreground package change from ZioAccessibilityService.
     * Returns the blocked app's display label if Focus Guard must intervene, or null otherwise.
     */
    fun evaluateForegroundPackage(
        packageName: String,
        context: Context? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        val cur = _state.value
        if (!cur.active) return null
        if (packageName.isBlank()) return null
        if (context != null && packageName == context.packageName) {
            if (cur.blockedOverlayPackage != null) clearOverlayPrompt()
            return null
        }
        if (nowMillis < cur.breakUntilMillis) return null
        if (packageName !in cur.selectedPackages) {
            if (cur.blockedOverlayPackage != null && packageName != cur.blockedOverlayPackage) {
                clearOverlayPrompt()
            }
            return null
        }

        val label = STARTER_DISTRACTING_APPS.firstOrNull { it.packageName == packageName }?.label
            ?: run {
                try {
                    if (context != null) {
                        val info = context.packageManager.getApplicationInfo(packageName, 0)
                        context.packageManager.getApplicationLabel(info).toString()
                    } else {
                        packageName.substringAfterLast('.')
                    }
                } catch (_: Exception) {
                    packageName.substringAfterLast('.')
                }
            }

        _state.update {
            it.copy(
                blockedOverlayPackage = packageName,
                blockedOverlayLabel = label,
                blockedLaunchCount = it.blockedLaunchCount + 1,
            )
        }
        return label
    }

    fun isDndPolicyAccessGranted(context: Context): Boolean {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.isNotificationPolicyAccessGranted == true
        } catch (_: Exception) {
            false
        }
    }

    fun buildDndAccessSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun applyDndState(context: Context, enable: Boolean) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (!nm.isNotificationPolicyAccessGranted) return
            if (enable) {
                previousDndFilter = nm.currentInterruptionFilter
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            } else {
                val restore = previousDndFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(restore)
                previousDndFilter = null
            }
        } catch (_: Exception) {
        }
    }

    fun formatRemaining(seconds: Int): String {
        val m = (seconds / 60).coerceAtLeast(0)
        val s = (seconds % 60).coerceAtLeast(0)
        return "%02d:%02d".format(m, s)
    }

    fun resetForTest() {
        timerJob?.cancel()
        timerJob = null
        _state.value = FocusGuardState()
    }
}
