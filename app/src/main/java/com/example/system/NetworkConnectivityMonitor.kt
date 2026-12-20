package com.example.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Observes real Android network availability so VoiceOrb can automatically fall back
 * to on-device commands when offline without hanging on cloud requests.
 */
class NetworkConnectivityMonitor(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isOnline.value = true
        }

        override fun onLost(network: Network) {
            _isOnline.value = checkCurrentlyOnline()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _isOnline.value = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }

    init {
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Gracefully ignore in restricted/unit test environments.
        }
    }

    private fun checkCurrentlyOnline(): Boolean {
        return try {
            val cm = connectivityManager ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun release() {
        try {
            connectivityManager?.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
            // Already unregistered.
        }
    }
}

/**
 * Lightweight on-device responder used when Offline Fallback Mode is active
 * (either forced manually or when no network connection is available).
 */
object OfflineFallbackResponder {
    fun buildReply(
        query: String,
        batteryPercent: Int,
        charging: Boolean,
        noteCount: Int,
        failedUnlockCount: Int,
        cachedWeatherSummary: String?,
        manualOfflineForced: Boolean,
        etiquetteConfig: RespectEtiquetteConfig? = null,
    ): String {
        val norm = query.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").trim()
        val reason = if (manualOfflineForced) "Offline mode is enabled" else "No internet connection is detected"

        val base = when {
            norm.contains("status") || norm.contains("report") || norm.contains("online") -> {
                val batteryPart = if (batteryPercent >= 0) {
                    "Battery $batteryPercent percent${if (charging) " and charging" else ""}."
                } else {
                    "Battery status unavailable."
                }
                val secPart = if (failedUnlockCount > 0) {
                    "$failedUnlockCount failed unlock attempts recorded."
                } else {
                    "Zero failed unlock attempts."
                }
                "$reason. Running local core: $batteryPart $secPart $noteCount saved notes ready."
            }

            norm.contains("help") || norm.contains("what can you do") || norm.contains("commands") -> {
                "$reason. Offline core commands available: lock phone, flashlight, battery status, timers, alarms, volume, media, time, date, notes, save clipboard, routines, desk dock, and notification summaries."
            }

            norm.contains("weather") && !cachedWeatherSummary.isNullOrBlank() -> {
                "$reason. Showing last cached forecast: $cachedWeatherSummary"
            }

            norm.contains("time") -> {
                val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
                "It is currently $time (offline clock)."
            }

            norm.contains("date") || norm.contains("day") -> {
                val date = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(Date())
                "Today is $date (offline calendar)."
            }

            else -> {
                "$reason, so cloud AI replies are paused. Core device commands, timers, notes, routines, security scans, and notification summaries remain active locally."
            }
        }
        return if (etiquetteConfig != null) {
            RespectEtiquetteEngine.applyToOfflineReply(base, etiquetteConfig)
        } else {
            base
        }
    }
}
