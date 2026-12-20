package com.example.system

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.ContactsContract
import com.example.voice.WakeWordContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class QuickCallContact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phoneNumber: String,
    val showNumberInWidget: Boolean = false,
) {
    val initials: String
        get() {
            val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return when {
                parts.isEmpty() -> "?"
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "${parts.first().first()}${parts.last().first()}".uppercase()
            }
        }
}

/**
 * Manages up to 6 Quick-Call Speed Dial contacts for the Z.I.O Control Deck Home Screen Widget
 * and mirrors quick-toggle actions back into VoiceEngineViewModel.
 */
object QuickCallContactsStore {

    const val MAX_CONTACTS = 6
    private const val KEY_CONTACTS_JSON = "zio_quick_call_contacts_json"
    const val KEY_WIDGET_TORCH_ON = "zio_widget_torch_on"

    private val _contacts = MutableStateFlow<List<QuickCallContact>>(emptyList())
    val contacts: StateFlow<List<QuickCallContact>> = _contacts.asStateFlow()

    fun load(context: Context): List<QuickCallContact> {
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        val decoded = decodeJson(prefs.getString(KEY_CONTACTS_JSON, null))
        _contacts.value = decoded
        return decoded
    }

    fun save(context: Context, list: List<QuickCallContact>): List<QuickCallContact> {
        val clamped = list.take(MAX_CONTACTS)
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CONTACTS_JSON, encodeJson(clamped)).apply()
        _contacts.value = clamped
        ZioControlDeckWidgetProvider.refreshAllWidgets(context)
        return clamped
    }

    fun addOrUpdate(context: Context, contact: QuickCallContact): List<QuickCallContact> {
        val cleanName = contact.name.trim().ifEmpty { "Speed Dial" }
        val cleanNum = contact.phoneNumber.trim()
        if (cleanNum.isEmpty()) return load(context)
        val current = load(context).toMutableList()
        val existingIdx = current.indexOfFirst { it.id == contact.id }
        val normalized = contact.copy(name = cleanName, phoneNumber = cleanNum)
        if (existingIdx >= 0) {
            current[existingIdx] = normalized
        } else if (current.size < MAX_CONTACTS) {
            current.add(normalized)
        } else {
            current[MAX_CONTACTS - 1] = normalized
        }
        return save(context, current)
    }

    fun remove(context: Context, contactId: String): List<QuickCallContact> {
        val updated = load(context).filterNot { it.id == contactId }
        return save(context, updated)
    }

    fun toggleShowNumber(context: Context, contactId: String): List<QuickCallContact> {
        val updated = load(context).map {
            if (it.id == contactId) it.copy(showNumberInWidget = !it.showNumberInWidget) else it
        }
        return save(context, updated)
    }

    fun resolvePickedContact(context: Context, contactUri: Uri): QuickCallContact? {
        return try {
            val cr = context.contentResolver
            var displayName = ""
            var contactId: String? = null
            cr.query(
                contactUri,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idIdx = c.getColumnIndex(ContactsContract.Contacts._ID)
                    val nameIdx = c.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                    if (idIdx >= 0) contactId = c.getString(idIdx)
                    if (nameIdx >= 0) displayName = c.getString(nameIdx).orEmpty()
                }
            }

            // If URI points directly to CommonDataKinds.Phone
            var phone = ""
            cr.query(
                contactUri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { p ->
                if (p.moveToFirst()) {
                    val numIdx = p.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val dnIdx = p.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    if (numIdx >= 0) phone = p.getString(numIdx).orEmpty()
                    if (displayName.isBlank() && dnIdx >= 0) displayName = p.getString(dnIdx).orEmpty()
                }
            }

            if (phone.isBlank() && !contactId.isNullOrBlank()) {
                cr.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                    arrayOf(contactId),
                    null,
                )?.use { p ->
                    if (p.moveToFirst()) {
                        val numIdx = p.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        if (numIdx >= 0) phone = p.getString(numIdx).orEmpty()
                    }
                }
            }

            val cleanPhone = phone.trim()
            if (cleanPhone.isEmpty()) null
            else QuickCallContact(
                name = displayName.trim().ifEmpty { cleanPhone },
                phoneNumber = cleanPhone,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun buildDialOrCallIntent(context: Context, phoneNumber: String, callPhoneGranted: Boolean): Intent {
        val telUri = Uri.parse("tel:${Uri.encode(phoneNumber.trim())}")
        val action = if (callPhoneGranted) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return Intent(action, telUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun encodeJson(contacts: List<QuickCallContact>): String {
        val arr = JSONArray()
        contacts.take(MAX_CONTACTS).forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("phoneNumber", c.phoneNumber)
                    put("showNumberInWidget", c.showNumberInWidget)
                },
            )
        }
        return arr.toString()
    }

    fun decodeJson(raw: String?): List<QuickCallContact> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    if (size >= MAX_CONTACTS) break
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val num = obj.optString("phoneNumber").trim()
                    if (num.isNotEmpty()) {
                        add(
                            QuickCallContact(
                                id = obj.optString("id").ifBlank { "qc_$i" },
                                name = name.ifEmpty { num },
                                phoneNumber = num,
                                showNumberInWidget = obj.optBoolean("showNumberInWidget", false),
                            ),
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
