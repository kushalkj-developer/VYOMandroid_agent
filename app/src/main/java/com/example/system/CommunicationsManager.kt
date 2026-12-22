package com.example.system

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.voice.EpisodicMemory
import org.json.JSONObject
import java.util.Locale

enum class PhoneTypeFilter(val label: String) {
    ANY("Any"),
    MOBILE("Mobile"),
    WORK("Work"),
    HOME("Home"),
}

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String,
    val typeLabel: String,
)

data class PendingMessageDraft(
    val recipientName: String,
    val recipientNumber: String?,
    val body: String,
    val appHint: String? = null,
)

object RelationshipCodec {
    fun encodeJson(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) ->
            val key = k.trim().lowercase(Locale.US)
            val valTrim = v.trim()
            if (key.isNotEmpty() && valTrim.isNotEmpty()) {
                obj.put(key, valTrim)
            }
        }
        return obj.toString()
    }

    fun decodeJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = obj.optString(key).trim()
                    if (key.isNotBlank() && v.isNotBlank()) {
                        put(key.trim().lowercase(Locale.US), v)
                    }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun normalizeRelationKey(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .removePrefix("my ")
            .removePrefix("the ")
            .trim()
    }

    /**
     * Resolves a spoken target like "my sister" or "mom" against saved relationships,
     * saved personal notes, or episodic memories before querying device Contacts.
     */
    fun resolveTargetAlias(
        rawTarget: String,
        relationships: Map<String, String>,
        savedNotes: List<String>,
        episodicMemories: List<EpisodicMemory>,
    ): String {
        val key = normalizeRelationKey(rawTarget)
        if (key.isEmpty()) return rawTarget.trim()

        relationships.entries.firstOrNull { (rel, _) ->
            normalizeRelationKey(rel) == key
        }?.let { return it.value }

        val pattern = Regex(
            """\b(?:my\s+)?${Regex.escape(key)}\s*(?:is|name\s+is|:|-)\s*([a-z0-9+\-()\s]{2,40})""",
            RegexOption.IGNORE_CASE,
        )
        (savedNotes + episodicMemories.map { it.fact }).forEach { line ->
            pattern.find(line)?.groupValues?.getOrNull(1)?.trim()?.let { resolved ->
                val cleaned = resolved.trimEnd('.', '!', '?')
                if (cleaned.isNotEmpty()) return cleaned
            }
        }
        return rawTarget.trim()
    }
}

object CommunicationsSafety {
    private val EMERGENCY_NUMBERS = setOf("911", "112", "999", "100", "101", "102", "108", "000", "110", "119")
    private val EMERGENCY_TERMS = listOf(
        "emergency service",
        "emergency services",
        "call emergency",
        "dial emergency",
        "police",
        "ambulance",
        "fire department",
        "fire brigade",
        "911",
        "112",
        "999",
    )
    private val PHONE_NUMBER_CANDIDATE = Regex("""^(?:\+?\d[\d\s\-().]{2,}\d|\*\d{2,4})$""")
    private val PHONE_EXTRACT_REGEX = Regex("""(?:\+?\d[\d\s\-().]{6,}\d)""")

    fun isEmergencyQueryOrNumber(raw: String): Boolean {
        val clean = raw.trim().lowercase(Locale.US)
        val digitsOnly = clean.filter { it.isDigit() }
        if (digitsOnly in EMERGENCY_NUMBERS) return true
        return EMERGENCY_TERMS.any { clean == it || clean.contains(it) }
    }

    fun extractPhoneNumberOrNull(raw: String): String? {
        val trimmed = raw.trim()
        if (PHONE_NUMBER_CANDIDATE.matches(trimmed)) {
            val sanitized = trimmed.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
            if (sanitized.length >= 3) return sanitized
        }
        return null
    }

    fun extractPhoneFromContext(text: String): String? {
        if (text.isBlank()) return null
        val match = PHONE_EXTRACT_REGEX.find(text)?.value?.trim() ?: return null
        val digits = match.filter { it.isDigit() }
        return if (digits.length >= 7) {
            match.filter { it.isDigit() || it == '+' || it == '-' || it == ' ' }.trim()
        } else {
            null
        }
    }
}

enum class CallOutcome {
    PLACED_DIRECT,
    OPENED_DIALER,
    BLOCKED_EMERGENCY,
    FAILED,
}

/**
 * Play-Policy compliant Phone Calling & Messaging helper supporting direct ACTION_CALL
 * (when CALL_PHONE is granted, never for emergency numbers) with ACTION_DIAL fallback,
 * ACTION_SENDTO messaging, and optional runtime READ_CONTACTS resolution.
 */
class CommunicationsManager(private val context: Context) {
    private val appContext = context.applicationContext

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCallPhonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isDeviceLocked(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked
    }

    fun lookupContact(query: String, typeFilter: PhoneTypeFilter = PhoneTypeFilter.ANY): ContactMatch? {
        if (!hasContactsPermission()) return null
        val cleanQuery = query.trim().lowercase(Locale.US)
        if (cleanQuery.isEmpty()) return null

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
        )
        val matches = mutableListOf<ContactMatch>()
        try {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    val typeInt = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    if (name.isEmpty() || num.isEmpty()) continue
                    val lowerName = name.lowercase(Locale.US)
                    if (lowerName == cleanQuery || lowerName.contains(cleanQuery) || cleanQuery.contains(lowerName)) {
                        matches.add(ContactMatch(name, num, mapPhoneTypeLabel(typeInt)))
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }

        if (matches.isEmpty()) return null
        val exactNameMatches = matches.filter { it.displayName.equals(query.trim(), ignoreCase = true) }
        val pool = exactNameMatches.ifEmpty { matches }
        return when (typeFilter) {
            PhoneTypeFilter.ANY -> pool.firstOrNull { it.typeLabel == "Mobile" } ?: pool.first()
            else -> pool.firstOrNull { it.typeLabel.equals(typeFilter.label, ignoreCase = true) } ?: pool.first()
        }
    }

    fun callNumber(phoneNumber: String, allowDirectCall: Boolean = true): CallOutcome {
        val sanitized = phoneNumber.trim().filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (sanitized.isEmpty()) return CallOutcome.FAILED
        if (CommunicationsSafety.isEmergencyQueryOrNumber(sanitized)) {
            return CallOutcome.BLOCKED_EMERGENCY
        }
        if (allowDirectCall && hasCallPhonePermission()) {
            val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(sanitized, "+")}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(callIntent)) return CallOutcome.PLACED_DIRECT
        }
        return if (dialNumber(sanitized)) CallOutcome.OPENED_DIALER else CallOutcome.FAILED
    }

    fun callVoicemail(allowDirectCall: Boolean = true): CallOutcome {
        if (allowDirectCall && hasCallPhonePermission()) {
            val vmCall = Intent(Intent.ACTION_CALL, Uri.parse("voicemail:")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(vmCall)) return CallOutcome.PLACED_DIRECT
            val star86 = callNumber("*86", allowDirectCall = true)
            if (star86 == CallOutcome.PLACED_DIRECT) return star86
        }
        return if (dialVoicemail()) CallOutcome.OPENED_DIALER else CallOutcome.FAILED
    }

    fun dialNumber(phoneNumber: String): Boolean {
        val sanitized = phoneNumber.trim().filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (sanitized.isEmpty()) return false
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(sanitized, "+")}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafely(intent)
    }

    fun dialVoicemail(): Boolean {
        val vmIntent = Intent(Intent.ACTION_DIAL, Uri.parse("voicemail:")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(vmIntent)) return true
        return dialNumber("*86")
    }

    fun openSmsComposer(phoneNumber: String?, messageBody: String): Boolean {
        val target = phoneNumber?.trim()?.filter { it.isDigit() || it == '+' }.orEmpty()
        val uri = if (target.isNotEmpty()) Uri.parse("smsto:${Uri.encode(target)}") else Uri.parse("smsto:")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", messageBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafely(intent)
    }

    fun openWhatsAppComposer(phoneNumber: String?, messageBody: String): Boolean {
        val digits = phoneNumber?.filter { it.isDigit() }.orEmpty()
        if (digits.isNotEmpty()) {
            val waUri = Uri.parse("https://wa.me/$digits?text=${Uri.encode(messageBody)}")
            val waIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(waIntent)) return true
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, messageBody)
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(shareIntent)) return true
        return openSmsComposer(phoneNumber, messageBody)
    }

    private fun startSafely(intent: Intent): Boolean {
        return try {
            appContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun mapPhoneTypeLabel(type: Int): String = when (type) {
        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Mobile"
        ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Work"
        ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Home"
        ContactsContract.CommonDataKinds.Phone.TYPE_MAIN -> "Main"
        else -> "Phone"
    }
}
