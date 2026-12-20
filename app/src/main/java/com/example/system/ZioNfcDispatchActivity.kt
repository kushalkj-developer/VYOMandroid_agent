package com.example.system

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.example.MainActivity

/**
 * Invisible trampoline Activity that intercepts `zio://routine/<id>` and `zio://mode/study`
 * NDEF NFC tag scans and routes them into the running Z.I.O MainActivity cleanly.
 */
class ZioNfcDispatchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rawUri = intent?.dataString
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            if (!rawUri.isNullOrBlank()) {
                putExtra(EXTRA_NFC_URI, rawUri)
            }
        }
        startActivity(mainIntent)
        finish()
    }

    companion object {
        const val EXTRA_NFC_URI = "extra_zio_nfc_uri"
    }
}
