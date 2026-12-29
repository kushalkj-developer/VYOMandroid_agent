package com.example.wallpaper

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.MainActivity
import com.example.launcher.VyomLauncherActivity

/**
 * Lightweight settings entry point referenced by Android's Live Wallpaper Picker.
 * Opens VYOM directly to the Launcher & Live Wallpaper Hub.
 */
class VyomOrbWallpaperSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(VyomLauncherActivity.EXTRA_OPEN_LAUNCHER_SETTINGS, true)
            },
        )
        finish()
    }
}
