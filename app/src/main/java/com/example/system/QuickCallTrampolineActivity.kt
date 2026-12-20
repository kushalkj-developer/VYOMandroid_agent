package com.example.system

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/**
 * Trampoline Activity launched from Quick-Call slots in ZioControlDeckWidgetProvider.
 * Places direct call (ACTION_CALL) when CALL_PHONE permission is granted, or safely
 * falls back to pre-filled ACTION_DIAL when CALL_PHONE is denied/not granted.
 */
class QuickCallTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rawNumber = intent?.getStringExtra(EXTRA_PHONE_NUMBER)?.trim().orEmpty()
        if (rawNumber.isNotEmpty() && !CommunicationsSafety.isEmergencyQueryOrNumber(rawNumber)) {
            val hasCallPerm = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CALL_PHONE,
            ) == PackageManager.PERMISSION_GRANTED
            val primaryIntent = QuickCallContactsStore.buildDialOrCallIntent(
                context = this,
                phoneNumber = rawNumber,
                callPhoneGranted = hasCallPerm,
            )
            try {
                startActivity(primaryIntent)
            } catch (_: Exception) {
                try {
                    val dialFallback = QuickCallContactsStore.buildDialOrCallIntent(
                        context = this,
                        phoneNumber = rawNumber,
                        callPhoneGranted = false,
                    )
                    startActivity(dialFallback)
                } catch (_: Exception) {
                }
            }
        }
        finish()
    }

    companion object {
        const val EXTRA_PHONE_NUMBER = "extra_phone_number"
    }
}
