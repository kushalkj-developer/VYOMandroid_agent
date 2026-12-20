package com.example.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.voice.WakeWordContract

/**
 * Lightweight HUD home-screen widget providing instant one-tap voice activation
 * and Daily Briefing launch.
 */
class JarvisWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        const val EXTRA_RUN_BRIEFING = "com.example.voice.EXTRA_RUN_BRIEFING"

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            val phrase = prefs.getString(WakeWordContract.KEY_WAKE_PHRASE, WakeWordContract.DEFAULT_WAKE_PHRASE)
                ?: WakeWordContract.DEFAULT_WAKE_PHRASE

            val speakIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_ASSIST
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(com.example.voice.SwitchOffWordContract.EXTRA_ASSIST_TRIGGERED, true)
            }
            val speakPi = PendingIntent.getActivity(
                context,
                1001,
                speakIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val briefingIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_RUN_BRIEFING, true)
            }
            val briefingPi = PendingIntent.getActivity(
                context,
                1002,
                briefingIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val views = RemoteViews(context.packageName, R.layout.widget_jarvis).apply {
                setTextViewText(R.id.widget_subtitle, "Tap or hold Power · Zero standby mic")
                setOnClickPendingIntent(R.id.widget_speak_btn, speakPi)
                setOnClickPendingIntent(R.id.widget_briefing_btn, briefingPi)
                setOnClickPendingIntent(R.id.widget_root, speakPi)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun refreshAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, JarvisWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                for (id in ids) {
                    updateSingleWidget(context, mgr, id)
                }
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = AppWidgetManager.getInstance(context)
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, JarvisWidgetProvider::class.java)
            return mgr.requestPinAppWidget(provider, null, null)
        }
    }
}
