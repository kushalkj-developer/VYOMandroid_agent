package com.example.live

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import java.util.Calendar

/**
 * Zero-permission direct integrations for Calendar, Tasks, and Browser links during Live Voice mode.
 */
object LiveIntegrations {

    fun openCalendarInsertEvent(
        context: Context,
        title: String,
        startMillis: Long? = null,
        description: String = "Scheduled via Z.I.O Live",
    ): Boolean {
        val begin = startMillis ?: defaultNextHourMillis()
        val end = begin + 60 * 60 * 1000L
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.trim().ifEmpty { "Z.I.O Event" })
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.applicationContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.applicationContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun defaultNextHourMillis(): Long {
        val cal = Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 1)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
