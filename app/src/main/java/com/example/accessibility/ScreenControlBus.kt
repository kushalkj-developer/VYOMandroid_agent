package com.example.accessibility

import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

data class WindowChangeSnapshot(
    val packageName: String,
    val className: String,
    val eventType: Int,
    val timestampMillis: Long = System.currentTimeMillis(),
    val seq: Long = 0L,
)

/**
 * Shared live bus connecting ZioAccessibilityService, HUD Overlay, Macro Runner, and VoiceEngineViewModel.
 */
object ScreenControlBus {

    private var serviceRef: WeakReference<ZioAccessibilityService>? = null
    private val eventSeq = AtomicLong(0L)

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _numberedBadges = MutableStateFlow<List<NumberedOverlayBadge>>(emptyList())
    val numberedBadges: StateFlow<List<NumberedOverlayBadge>> = _numberedBadges.asStateFlow()

    private val _tapHighlight = MutableStateFlow<TapHighlightPulse?>(null)
    val tapHighlight: StateFlow<TapHighlightPulse?> = _tapHighlight.asStateFlow()

    private val _stepBanner = MutableStateFlow("")
    val stepBanner: StateFlow<String> = _stepBanner.asStateFlow()

    private val _windowChanges = MutableSharedFlow<WindowChangeSnapshot>(replay = 1, extraBufferCapacity = 32)
    val windowChanges: SharedFlow<WindowChangeSnapshot> = _windowChanges.asSharedFlow()

    const val PREF_AUTO_SKIP_YOUTUBE_ADS = "a11y_auto_skip_youtube_ads"
    const val AUTO_SKIP_DEBOUNCE_MS = 1_500L

    @Volatile
    var lastWindowPackage: String = ""
        private set

    @Volatile
    var autoSkipYouTubeAdsEnabled: Boolean = false

    @Volatile
    var lastAutoSkipYouTubeAdMs: Long = 0L

    @Volatile
    var abortAllRequested: Boolean = false

    fun abortAll() {
        abortAllRequested = true
    }

    fun resetAbort() {
        abortAllRequested = false
    }

    fun loadPrefs(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(
            com.example.voice.WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        autoSkipYouTubeAdsEnabled = prefs.getBoolean(PREF_AUTO_SKIP_YOUTUBE_ADS, false)
        AgentCursorController.loadPrefs(context)
    }

    fun currentEventSeq(): Long = eventSeq.get()

    fun emitWindowChange(snapshot: WindowChangeSnapshot) {
        val nextSeq = eventSeq.incrementAndGet()
        if (snapshot.packageName.isNotBlank()) {
            lastWindowPackage = snapshot.packageName
        }
        _windowChanges.tryEmit(snapshot.copy(seq = nextSeq))
    }

    suspend fun awaitNextWindowEvent(
        sinceSeq: Long,
        timeoutMs: Long,
        predicate: (WindowChangeSnapshot) -> Boolean = { true },
    ): WindowChangeSnapshot? {
        if (timeoutMs <= 0L) return null
        return withTimeoutOrNull(timeoutMs) {
            windowChanges.first { snap ->
                snap.seq > sinceSeq && predicate(snap)
            }
        }
    }

    fun attachService(service: ZioAccessibilityService) {
        serviceRef = WeakReference(service)
        _serviceConnected.value = true
    }

    fun detachService(service: ZioAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
        _serviceConnected.value = false
        _numberedBadges.value = emptyList()
    }

    fun currentService(): ZioAccessibilityService? = serviceRef?.get()

    fun publishBadges(badges: List<NumberedOverlayBadge>) {
        _numberedBadges.value = badges
        currentService()?.refreshOverlay()
    }

    fun clearBadges() {
        _numberedBadges.value = emptyList()
        currentService()?.refreshOverlay()
    }

    fun emitTapHighlight(pulse: TapHighlightPulse, showHighlightEnabled: Boolean) {
        if (!showHighlightEnabled) return
        _tapHighlight.value = pulse
        currentService()?.showTapHighlight(pulse)
    }

    fun publishStep(step: String) {
        _stepBanner.value = step
    }

    fun clearStep() {
        _stepBanner.value = ""
    }

    fun isServiceEnabledInSystem(context: Context): Boolean {
        val service = currentService()
        if (service != null) return true
        val expected = "${context.packageName}/${ZioAccessibilityService::class.java.name}"
        val shortExpected = "${context.packageName}/.accessibility.ZioAccessibilityService"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val comp = splitter.next()
            if (comp.equals(expected, ignoreCase = true) || comp.equals(shortExpected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
