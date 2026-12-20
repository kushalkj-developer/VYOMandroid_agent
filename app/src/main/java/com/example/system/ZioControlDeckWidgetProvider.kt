package com.example.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.voice.WakeWordContract
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class WidgetSyncCommand {
    WHISPER_TOGGLED,
    AUTO_REPLY_TOGGLED,
    TORCH_TOGGLED,
}

object WidgetSyncBus {
    private val _events = MutableSharedFlow<WidgetSyncCommand>(extraBufferCapacity = 8)
    val events: SharedFlow<WidgetSyncCommand> = _events.asSharedFlow()

    fun emit(cmd: WidgetSyncCommand) {
        _events.tryEmit(cmd)
    }
}

/**
 * Resizable dark amber/gold Z.I.O Control Deck & Quick-Call Home Screen Widget.
 * Features Live Orb launch, Whisper Mode / Auto-Reply / Flashlight live toggles,
 * and up to 6 Quick-Call speed dial contacts.
 */
class ZioControlDeckWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id ->
            updateWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        when (intent.action) {
            ACTION_TOGGLE_WHISPER -> {
                val curPreset = prefs.getString("voice_active_preset_id", "").orEmpty()
                val nextPreset = if (curPreset.equals("whisper_mode", ignoreCase = true)) "default" else "whisper_mode"
                prefs.edit().putString("voice_active_preset_id", nextPreset).apply()
                WidgetSyncBus.emit(WidgetSyncCommand.WHISPER_TOGGLED)
                refreshAllWidgets(context)
            }
            ACTION_TOGGLE_AUTO_REPLY -> {
                val curMode = prefs.getString("auto_reply_mode", AutoReplyMode.OFF.name).orEmpty()
                val nextMode = if (curMode == AutoReplyMode.OFF.name) AutoReplyMode.SMART_TEMPLATE.name else AutoReplyMode.OFF.name
                prefs.edit().putString("auto_reply_mode", nextMode).apply()
                WidgetSyncBus.emit(WidgetSyncCommand.AUTO_REPLY_TOGGLED)
                refreshAllWidgets(context)
            }
            ACTION_TOGGLE_FLASHLIGHT -> {
                val curTorch = prefs.getBoolean(QuickCallContactsStore.KEY_WIDGET_TORCH_ON, false)
                val nextTorch = !curTorch
                val ok = toggleTorchHardware(context, nextTorch)
                prefs.edit().putBoolean(
                    QuickCallContactsStore.KEY_WIDGET_TORCH_ON,
                    if (ok) nextTorch else curTorch,
                ).apply()
                WidgetSyncBus.emit(WidgetSyncCommand.TORCH_TOGGLED)
                refreshAllWidgets(context)
            }
        }
    }

    private fun toggleTorchHardware(context: Context, enabled: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
            val camId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(camId, enabled)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val ACTION_TOGGLE_WHISPER = "com.example.widget.ACTION_TOGGLE_WHISPER"
        const val ACTION_TOGGLE_AUTO_REPLY = "com.example.widget.ACTION_TOGGLE_AUTO_REPLY"
        const val ACTION_TOGGLE_FLASHLIGHT = "com.example.widget.ACTION_TOGGLE_FLASHLIGHT"
        const val EXTRA_OPEN_LIVE_MODE = "extra_open_live_mode"

        private val SLOT_CONTAINER_IDS = intArrayOf(
            R.id.widget_call_slot_0,
            R.id.widget_call_slot_1,
            R.id.widget_call_slot_2,
            R.id.widget_call_slot_3,
            R.id.widget_call_slot_4,
            R.id.widget_call_slot_5,
        )
        private val SLOT_INITIALS_IDS = intArrayOf(
            R.id.widget_call_initials_0,
            R.id.widget_call_initials_1,
            R.id.widget_call_initials_2,
            R.id.widget_call_initials_3,
            R.id.widget_call_initials_4,
            R.id.widget_call_initials_5,
        )
        private val SLOT_NAME_IDS = intArrayOf(
            R.id.widget_call_name_0,
            R.id.widget_call_name_1,
            R.id.widget_call_name_2,
            R.id.widget_call_name_3,
            R.id.widget_call_name_4,
            R.id.widget_call_name_5,
        )

        fun refreshAllWidgets(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(context, ZioControlDeckWidgetProvider::class.java))
                ids.forEach { id -> updateWidget(context, mgr, id) }
            } catch (_: Exception) {
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            return try {
                val mgr = AppWidgetManager.getInstance(context) ?: return false
                if (!mgr.isRequestPinAppWidgetSupported) return false
                val provider = ComponentName(context, ZioControlDeckWidgetProvider::class.java)
                mgr.requestPinAppWidget(provider, null, null)
            } catch (_: Exception) {
                false
            }
        }

        internal fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            val isWhisper = prefs.getString("voice_active_preset_id", "").equals("whisper_mode", ignoreCase = true)
            val isAutoReply = prefs.getString("auto_reply_mode", AutoReplyMode.OFF.name) != AutoReplyMode.OFF.name
            val isTorch = prefs.getBoolean(QuickCallContactsStore.KEY_WIDGET_TORCH_ON, false)
            val contacts = QuickCallContactsStore.load(context)

            val views = RemoteViews(context.packageName, R.layout.widget_zio_control_deck)

            // Live Orb launch PendingIntent
            val liveIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_LIVE_MODE, true)
            }
            val livePi = PendingIntent.getActivity(
                context,
                9101,
                liveIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_btn_live_orb, livePi)

            // Toggle buttons
            views.setOnClickPendingIntent(R.id.widget_btn_whisper, broadcastPi(context, ACTION_TOGGLE_WHISPER, 9102))
            views.setOnClickPendingIntent(R.id.widget_btn_auto_reply, broadcastPi(context, ACTION_TOGGLE_AUTO_REPLY, 9103))
            views.setOnClickPendingIntent(R.id.widget_btn_torch, broadcastPi(context, ACTION_TOGGLE_FLASHLIGHT, 9104))

            views.setTextViewText(R.id.widget_btn_whisper, if (isWhisper) "WHISPER ON" else "WHISPER")
            views.setInt(
                R.id.widget_btn_whisper,
                "setBackgroundResource",
                if (isWhisper) R.drawable.bg_widget_chip_active else R.drawable.bg_widget_chip_idle,
            )

            views.setTextViewText(R.id.widget_btn_auto_reply, if (isAutoReply) "REPLY ON" else "AUTO-REPLY")
            views.setInt(
                R.id.widget_btn_auto_reply,
                "setBackgroundResource",
                if (isAutoReply) R.drawable.bg_widget_chip_active else R.drawable.bg_widget_chip_idle,
            )

            views.setTextViewText(R.id.widget_btn_torch, if (isTorch) "TORCH ON" else "TORCH")
            views.setInt(
                R.id.widget_btn_torch,
                "setBackgroundResource",
                if (isTorch) R.drawable.bg_widget_chip_active else R.drawable.bg_widget_chip_idle,
            )

            // Quick-Call Contact slots (0..5)
            views.setViewVisibility(
                R.id.widget_empty_contacts_hint,
                if (contacts.isEmpty()) View.VISIBLE else View.GONE,
            )
            for (i in 0 until QuickCallContactsStore.MAX_CONTACTS) {
                val c = contacts.getOrNull(i)
                val slotId = SLOT_CONTAINER_IDS[i]
                if (c == null) {
                    views.setViewVisibility(slotId, View.GONE)
                } else {
                    views.setViewVisibility(slotId, View.VISIBLE)
                    views.setTextViewText(SLOT_INITIALS_IDS[i], c.initials)
                    val displayLabel = if (c.showNumberInWidget) {
                        "${c.name}\n${c.phoneNumber}"
                    } else {
                        c.name
                    }
                    views.setTextViewText(SLOT_NAME_IDS[i], displayLabel)
                    val callIntent = Intent(context, QuickCallTrampolineActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                        putExtra(QuickCallTrampolineActivity.EXTRA_PHONE_NUMBER, c.phoneNumber)
                    }
                    val callPi = PendingIntent.getActivity(
                        context,
                        9200 + i,
                        callIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(slotId, callPi)
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun broadcastPi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, ZioControlDeckWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
