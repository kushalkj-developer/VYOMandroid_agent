package com.example.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.util.Log
import com.example.R

private const val TAG = "JarvisDeviceAdmin"

/**
 * Receives Android Device Administration lifecycle and login-watch events.
 * Logs failed unlock attempts locally so J.A.R.V.I.S can alert the user in Security Diagnostics.
 */
class JarvisDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "J.A.R.V.I.S Device Admin enabled.")
        JarvisAdminPrefs.setAdminEnabledTimestamp(context, System.currentTimeMillis())
        DeviceAdminEvents.notifyChanged()
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return context.getString(R.string.device_admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.i(TAG, "J.A.R.V.I.S Device Admin disabled.")
        JarvisAdminPrefs.clearOnDeactivate(context)
        DeviceAdminEvents.notifyChanged()
    }

    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        super.onPasswordFailed(context, intent, user)
        JarvisAdminPrefs.recordFailedAttempt(context, System.currentTimeMillis())
        DeviceAdminEvents.notifyChanged()
    }

    override fun onPasswordSucceeded(context: Context, intent: Intent, user: UserHandle) {
        super.onPasswordSucceeded(context, intent, user)
        JarvisAdminPrefs.recordSuccessfulUnlock(context, System.currentTimeMillis())
        DeviceAdminEvents.notifyChanged()
    }
}
