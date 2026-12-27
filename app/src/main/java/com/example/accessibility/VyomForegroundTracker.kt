package com.example.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks whether VYOM's UI (`MainActivity`) is currently in the foreground so permission
 * prompts appear in ONLY one place at a time: inside VYOM when foregrounded, or above
 * the floating cursor overlay when the user is in another app.
 */
object VyomForegroundTracker {
    private val _isInForeground = MutableStateFlow(true)
    val isInForeground: StateFlow<Boolean> = _isInForeground.asStateFlow()

    fun setForeground(inForeground: Boolean) {
        _isInForeground.value = inForeground
    }
}
