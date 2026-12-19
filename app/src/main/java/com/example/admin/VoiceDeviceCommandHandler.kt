package com.example.admin

import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationParser
import com.example.macro.AppMacroRequest
import com.example.macro.VoiceMacroParser
import com.example.system.CommunicationsSafety
import com.example.system.PhoneTypeFilter
import com.example.system.SettingsPanelTarget
import com.example.system.TravelSearchKind

sealed interface LocalDeviceCommand {
    data object LockDevice : LocalDeviceCommand
    data object SecurityAudit : LocalDeviceCommand
    data object IntruderCheck : LocalDeviceCommand
    data object ClearIntrusionLog : LocalDeviceCommand
    data class SetTorch(val enabled: Boolean) : LocalDeviceCommand
    data object ToggleTorch : LocalDeviceCommand
    data object BatteryStatus : LocalDeviceCommand
    data object OpenAdminSettings : LocalDeviceCommand

    data class OpenApp(val appQuery: String) : LocalDeviceCommand
    data class OpenAndroidSettings(val target: SettingsPanelTarget) : LocalDeviceCommand
    data class SetTimer(val durationSeconds: Int, val label: String? = null) : LocalDeviceCommand
    data class SetAlarm(val hour24: Int, val minute: Int) : LocalDeviceCommand
    data object VolumeUp : LocalDeviceCommand
    data object VolumeDown : LocalDeviceCommand
    data object VolumeMute : LocalDeviceCommand
    data class SetVolumePercent(val percent: Int) : LocalDeviceCommand
    data object MediaPlayPause : LocalDeviceCommand
    data object MediaNext : LocalDeviceCommand
    data object MediaPrevious : LocalDeviceCommand
    data object OpenWifiSettings : LocalDeviceCommand
    data object OpenBluetoothSettings : LocalDeviceCommand
    data object TimeNow : LocalDeviceCommand
    data object DateNow : LocalDeviceCommand
    data object MorningBriefing : LocalDeviceCommand
    data class RememberNote(val note: String) : LocalDeviceCommand
    data object RecallNotes : LocalDeviceCommand
    data object ClearNotes : LocalDeviceCommand
    data class CheckWeather(val cityQuery: String? = null) : LocalDeviceCommand
    data class NavigateTo(val destination: String) : LocalDeviceCommand
    data class TravelTimeTo(val destination: String) : LocalDeviceCommand
    data object ReadNotifications : LocalDeviceCommand
    data object ClearNotifications : LocalDeviceCommand
    data object ExplainClipboard : LocalDeviceCommand
    data class TranslateClipboard(val targetLanguage: String? = null) : LocalDeviceCommand
    data object SaveClipboardToNotes : LocalDeviceCommand
    data object OpenDeskDock : LocalDeviceCommand
    data class EnableBusyMode(val context: String? = null) : LocalDeviceCommand
    data object DisableBusyMode : LocalDeviceCommand
    data object EnableOfflineMode : LocalDeviceCommand
    data object DisableOfflineMode : LocalDeviceCommand
    data object StartDesktopHandoff : LocalDeviceCommand
    data object StopDesktopHandoff : LocalDeviceCommand
    data object OpenLiveMode : LocalDeviceCommand
    data object CloseLiveMode : LocalDeviceCommand
    data class AddCalendarEvent(val title: String) : LocalDeviceCommand
    data class AddTask(val title: String) : LocalDeviceCommand
    data class AddReminder(val title: String) : LocalDeviceCommand
    data object ListTasks : LocalDeviceCommand
    data class CompleteTask(val query: String) : LocalDeviceCommand
    data object ClearTasks : LocalDeviceCommand

    // Calling & Messaging
    data object CallEmergencyBlocked : LocalDeviceCommand
    data object CallVoicemail : LocalDeviceCommand
    data object CallContextPlace : LocalDeviceCommand
    data class CallBusiness(val query: String) : LocalDeviceCommand
    data class CallContact(val target: String, val typeFilter: PhoneTypeFilter = PhoneTypeFilter.ANY) : LocalDeviceCommand
    data class SendMessage(val recipient: String, val body: String? = null, val appHint: String? = null) : LocalDeviceCommand
    data class DraftAndSendMessage(val recipient: String, val instruction: String, val appHint: String? = null) : LocalDeviceCommand

    // Everyday Device, Media, Workspace, Travel & Screen Awareness
    data class TakePhoto(val isSelfie: Boolean) : LocalDeviceCommand
    data object IdentifySong : LocalDeviceCommand
    data class SmartHomeControl(val rawCommand: String) : LocalDeviceCommand
    data class SearchEmails(val query: String? = null, val summarizeRequested: Boolean = false) : LocalDeviceCommand
    data class DriveAction(val query: String? = null, val pickFromDrive: Boolean = false) : LocalDeviceCommand
    data class AddShoppingItems(val items: List<String>) : LocalDeviceCommand
    data object ReadShoppingList : LocalDeviceCommand
    data object ClearShoppingList : LocalDeviceCommand
    data object OpenKeep : LocalDeviceCommand
    data class PlayYouTubeMusic(val query: String) : LocalDeviceCommand
    data class SearchTravel(val kind: TravelSearchKind, val query: String) : LocalDeviceCommand
    data class SearchYouTube(val query: String) : LocalDeviceCommand
    data class AskAboutScreen(val instruction: String) : LocalDeviceCommand
    data class ScreenAutomation(val action: ScreenAutomationCommand) : LocalDeviceCommand
    data class RunAppMacro(val request: AppMacroRequest) : LocalDeviceCommand
}

/**
 * Recognizes instant on-device Z.I.O hardware, Device Admin, calling/messaging,
 * everyday app actions, timers/alarms, media/volume, briefing, and personal memory commands.
 */
object VoiceDeviceCommandHandler {

    private val TIMER_REGEX = Regex(
        """\b(?:set\s+(?:a\s+)?)?timer(?:\s+for)?\s+(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)\b""",
    )
    private val ALARM_REGEX = Regex(
        """\b(?:set\s+(?:an\s+)?alarm(?:\s+for)?|wake\s+me\s+(?:up\s+)?at)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""",
    )
    private val VOLUME_PERCENT_REGEX = Regex("""\b(?:set\s+)?volume\s+(?:to\s+)?(\d{1,3})\s*(?:percent|%)?\b""")
    private val OPEN_APP_REGEX = Regex("""^(?:open|launch|start)\s+(.+)$""")
    private val REMEMBER_REGEX = Regex(
        """^(?:remember(?:\s+that)?|save\s+(?:a\s+)?note(?:\s+that)?|note\s+that)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val WEATHER_IN_CITY_REGEX = Regex(
        """\bweather(?:\s+forecast)?(?:\s+in|\s+for|\s+at)\s+([a-z0-9\s,'\-]+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val NAVIGATE_REGEX = Regex(
        """^(?:navigate\s+to|directions\s+to|take\s+me\s+to|route\s+to|find\s+nearby)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAVEL_TIME_REGEX = Regex(
        """^(?:(?:what'?s|what\s+is|check|get)\s+(?:the\s+)?)?(?:travel\s+time|commute\s+time|drive\s+time|how\s+long(?:\s+to\s+get)?)\s+to\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val TRANSLATE_CLIPBOARD_TO_REGEX = Regex(
        """\btranslate\s+(?:my\s+|the\s+)?(?:clipboard|what\s+i\s+copied)\s+(?:to|into)\s+([a-z\s\-]+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val BUSY_CONTEXT_REGEX = Regex(
        """^(?:i'?m|i\s+am)\s+busy(?:\s+(?:in|with|at|on|right\s+now|because))?\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val ADD_CALENDAR_REGEX = Regex(
        """^(?:add\s+(?:a\s+)?(?:calendar\s+)?event(?:\s+for|\s+called)?|add\s+to\s+(?:my\s+)?calendar|create\s+(?:a\s+)?calendar\s+event(?:\s+for|\s+called)?|calendar\s+event|schedule(?:\s+an?\s+event|\s+a\s+meeting)?)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val ADD_TASK_REGEX = Regex(
        """^(?:add\s+(?:a\s+)?(?:task|to-?do)|create\s+(?:a\s+)?(?:task|to-?do)|new\s+(?:task|to-?do)|to-?do)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val REMIND_ME_REGEX = Regex(
        """^(?:remind\s+me\s+to|add\s+(?:a\s+)?reminder(?:\s+to|\s+for)?|set\s+(?:a\s+)?reminder(?:\s+to|\s+for)?)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val COMPLETE_TASK_REGEX = Regex(
        """^(?:complete\s+task|finish\s+task|check\s+off|done\s+with\s+task)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val MARK_DONE_REGEX = Regex(
        """^mark\s+(?:task\s+)?(.+?)\s+(?:as\s+)?(?:done|complete|completed|finished)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val CALL_PREFIX_REGEX = Regex(
        """^(?:please\s+)?(?:call|dial|ring|phone)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val DRAFT_AND_SEND_REGEX = Regex(
        """^(?:help\s+me\s+)?(?:draft|write|compose)\s+(?:a\s+)?(?:message|text|sms)\s+(?:to\s+([a-z0-9\s'+.\-]{1,40}?)(?:\s+(?:about|saying|explaining|that)\s+(.+))?|(.+?)\s+and\s+send\s+it\s+to\s+(.+?))[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEND_MSG_SAYING_REGEX = Regex(
        """^(?:please\s+)?(?:send\s+(?:a\s+)?(?:text(?:\s+message)?|sms|message)|text|message)\s+(?:to\s+)?(.+?)\s+(?:saying|that|:)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEND_MSG_SIMPLE_REGEX = Regex(
        """^(?:please\s+)?(?:send\s+(?:a\s+)?(?:text(?:\s+message)?|sms|message)\s+to|text|message)\s+([a-z0-9\s'+.\-]+?)(?:\s+on\s+(whatsapp|sms))?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SHOPPING_ADD_REGEX = Regex(
        """^(?:create\s+(?:a\s+)?shopping\s+list(?:\s+with|\s+of)?|add\s+(.+?)\s+to\s+(?:my\s+)?shopping\s+list)\s*(.*?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val PLAY_YT_MUSIC_REGEX = Regex(
        """^play\s+(.+?)(?:\s+on\s+(?:youtube\s+music|yt\s+music|youtube))?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEARCH_TRAVEL_REGEX = Regex(
        """^(?:search|find|check|look\s+up)\s+(?:for\s+)?(flights?|hotels?)\s+(?:to|in|near|for)?\s*(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEARCH_EMAIL_REGEX = Regex(
        """^(?:search|find|check)\s+(?:my\s+)?(?:emails?|gmail|inbox)(?:\s+for|\s+about|\s+from)?\s*(.*?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEARCH_DRIVE_REGEX = Regex(
        """^(?:search|find|pull\s+info\s+from|check)\s+(?:files\s+in\s+|my\s+)?(?:google\s+)?drive(?:\s+for|\s+about)?\s*(.*?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEARCH_YOUTUBE_REGEX = Regex(
        """^(?:search\s+youtube(?:\s+for)?|find\s+on\s+youtube)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(
        rawUtterance: String,
        whatsappMacroEnabled: Boolean = true,
        youtubeMacroEnabled: Boolean = true,
        genericSearchMacroEnabled: Boolean = true,
    ): LocalDeviceCommand? {
        val cleanPreserveColon = rawUtterance.trim().replace(Regex("\\s+"), " ")
        val lowerColon = cleanPreserveColon.lowercase()
        val norm = lowerColon
            .replace("'", "")
            .replace("\u2019", "")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (norm.isEmpty()) return null

        // Check live mode, clipboard & desk dock actions before generic remember/open matchers
        if (isCloseLiveModeCommand(norm)) return LocalDeviceCommand.CloseLiveMode
        if (isOpenLiveModeCommand(norm)) return LocalDeviceCommand.OpenLiveMode
        if (isClearTasksCommand(norm)) return LocalDeviceCommand.ClearTasks
        if (isListTasksCommand(norm)) return LocalDeviceCommand.ListTasks
        parseCompleteTask(cleanPreserveColon)?.let { return it }
        parseAddTask(cleanPreserveColon)?.let { return it }
        parseAddReminder(cleanPreserveColon)?.let { return it }
        parseAddCalendarEvent(cleanPreserveColon)?.let { return it }
        if (isSaveClipboardCommand(norm)) return LocalDeviceCommand.SaveClipboardToNotes
        parseTranslateClipboard(cleanPreserveColon, norm)?.let { return it }
        if (isExplainClipboardCommand(norm)) return LocalDeviceCommand.ExplainClipboard
        if (isDeskDockCommand(norm)) return LocalDeviceCommand.OpenDeskDock
        if (isStopHandoffCommand(norm)) return LocalDeviceCommand.StopDesktopHandoff
        if (isStartHandoffCommand(norm)) return LocalDeviceCommand.StartDesktopHandoff
        if (isDisableOfflineCommand(norm)) return LocalDeviceCommand.DisableOfflineMode
        if (isEnableOfflineCommand(norm)) return LocalDeviceCommand.EnableOfflineMode
        if (isDisableBusyCommand(norm)) return LocalDeviceCommand.DisableBusyMode
        parseEnableBusy(cleanPreserveColon, norm)?.let { return it }

        // Check memory / notes first so "remember ..." isn't hijacked by other keywords
        REMEMBER_REGEX.find(cleanPreserveColon)?.let { m ->
            val note = m.groupValues[1].trim()
            if (note.isNotEmpty()) return LocalDeviceCommand.RememberNote(note)
        }
        if (isRecallNotesCommand(norm)) return LocalDeviceCommand.RecallNotes
        if (isClearNotesCommand(norm)) return LocalDeviceCommand.ClearNotes

        // Screen awareness
        parseAskAboutScreen(norm, cleanPreserveColon)?.let { return it }

        // App-Specific Voice Macros (WhatsApp Messaging, YouTube Play, Generic App Search)
        VoiceMacroParser.parseBuiltIn(
            rawInput = cleanPreserveColon,
            whatsappEnabled = whatsappMacroEnabled,
            youtubeEnabled = youtubeMacroEnabled,
            genericSearchEnabled = genericSearchMacroEnabled,
        )?.let { return LocalDeviceCommand.RunAppMacro(it) }

        // Calling & Messaging
        parseCallingCommand(cleanPreserveColon, norm)?.let { return it }
        parseMessagingCommand(cleanPreserveColon, norm)?.let { return it }

        // Everyday device, shopping list, Gmail, Drive, Travel, YouTube, Smart Home
        parsePhotoCommand(norm)?.let { return it }
        if (isIdentifySongCommand(norm)) return LocalDeviceCommand.IdentifySong
        if (isClearShoppingListCommand(norm)) return LocalDeviceCommand.ClearShoppingList
        if (isReadShoppingListCommand(norm)) return LocalDeviceCommand.ReadShoppingList
        parseAddShoppingItems(cleanPreserveColon)?.let { return it }
        if (norm == "open google keep" || norm == "open keep" || norm == "open keep notes") {
            return LocalDeviceCommand.OpenKeep
        }
        parseEmailCommand(cleanPreserveColon, norm)?.let { return it }
        parseDriveCommand(cleanPreserveColon, norm)?.let { return it }
        parseTravelSearch(cleanPreserveColon)?.let { return it }
        parseTravelTime(cleanPreserveColon)?.let { return it }
        parseSmartHomeCommand(cleanPreserveColon, norm)?.let { return it }

        return when {
            isMorningBriefingCommand(norm) -> LocalDeviceCommand.MorningBriefing
            isLockCommand(norm) -> LocalDeviceCommand.LockDevice
            isOpenAdminCommand(norm) -> LocalDeviceCommand.OpenAdminSettings
            isClearIntruderCommand(norm) -> LocalDeviceCommand.ClearIntrusionLog
            isIntruderCommand(norm) -> LocalDeviceCommand.IntruderCheck
            isSecurityAuditCommand(norm) -> LocalDeviceCommand.SecurityAudit
            isTorchOnCommand(norm) -> LocalDeviceCommand.SetTorch(true)
            isTorchOffCommand(norm) -> LocalDeviceCommand.SetTorch(false)
            isTorchToggleCommand(norm) -> LocalDeviceCommand.ToggleTorch
            isBatteryCommand(norm) -> LocalDeviceCommand.BatteryStatus
            norm == "open wifi" || norm == "open wi fi" || norm.contains("wifi settings") || norm.contains("wi fi settings") ->
                LocalDeviceCommand.OpenWifiSettings
            norm == "open bluetooth" || norm.contains("bluetooth settings") ->
                LocalDeviceCommand.OpenBluetoothSettings
            parseAndroidSettingsPanel(norm) != null -> parseAndroidSettingsPanel(norm)
            parseTimer(norm) != null -> parseTimer(norm)
            parseAlarm(lowerColon) != null -> parseAlarm(lowerColon)
            parseVolumePercent(norm) != null -> parseVolumePercent(norm)
            isVolumeUpCommand(norm) -> LocalDeviceCommand.VolumeUp
            isVolumeDownCommand(norm) -> LocalDeviceCommand.VolumeDown
            isVolumeMuteCommand(norm) -> LocalDeviceCommand.VolumeMute
            isMediaNextCommand(norm) -> LocalDeviceCommand.MediaNext
            isMediaPrevCommand(norm) -> LocalDeviceCommand.MediaPrevious
            isMediaPlayPauseCommand(norm) -> LocalDeviceCommand.MediaPlayPause
            parsePlayYouTubeMusic(cleanPreserveColon, norm) != null -> parsePlayYouTubeMusic(cleanPreserveColon, norm)
            parseYouTubeSearch(cleanPreserveColon) != null -> parseYouTubeSearch(cleanPreserveColon)
            isTimeCommand(norm) -> LocalDeviceCommand.TimeNow
            isDateCommand(norm) -> LocalDeviceCommand.DateNow
            isClearNotifsCommand(norm) -> LocalDeviceCommand.ClearNotifications
            isReadNotifsCommand(norm) -> LocalDeviceCommand.ReadNotifications
            parseNavigate(cleanPreserveColon) != null -> parseNavigate(cleanPreserveColon)
            parseWeather(norm, cleanPreserveColon) != null -> parseWeather(norm, cleanPreserveColon)
            ScreenAutomationParser.parse(cleanPreserveColon) != null ->
                LocalDeviceCommand.ScreenAutomation(ScreenAutomationParser.parse(cleanPreserveColon)!!)
            parseOpenApp(norm) != null -> parseOpenApp(norm)
            else -> null
        }
    }

    private fun parseTimer(norm: String): LocalDeviceCommand.SetTimer? {
        val m = TIMER_REGEX.find(norm) ?: return null
        val qty = m.groupValues[1].toIntOrNull() ?: return null
        val unit = m.groupValues[2]
        val seconds = when {
            unit.startsWith("sec") -> qty
            unit.startsWith("min") -> qty * 60
            unit.startsWith("h") -> qty * 3600
            else -> qty * 60
        }
        return LocalDeviceCommand.SetTimer(durationSeconds = seconds.coerceAtLeast(1))
    }

    private fun parseAlarm(lowerWithColon: String): LocalDeviceCommand.SetAlarm? {
        val m = ALARM_REGEX.find(lowerWithColon) ?: return null
        val rawHour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val amPm = m.groupValues[3]
        if (rawHour !in 0..23 || minute !in 0..59) return null

        val hour24 = when {
            amPm == "pm" && rawHour in 1..11 -> rawHour + 12
            amPm == "am" && rawHour == 12 -> 0
            else -> rawHour
        }
        return LocalDeviceCommand.SetAlarm(hour24 = hour24, minute = minute)
    }

    private fun parseVolumePercent(norm: String): LocalDeviceCommand.SetVolumePercent? {
        val m = VOLUME_PERCENT_REGEX.find(norm) ?: return null
        val pct = m.groupValues[1].toIntOrNull() ?: return null
        return LocalDeviceCommand.SetVolumePercent(pct.coerceIn(0, 100))
    }

    private fun parseOpenApp(norm: String): LocalDeviceCommand.OpenApp? {
        val m = OPEN_APP_REGEX.find(norm) ?: return null
        val target = m.groupValues[1].trim()
        if (target.isEmpty() || target == "app" || target == "the app") return null
        return LocalDeviceCommand.OpenApp(target)
    }

    private fun isRecallNotesCommand(norm: String): Boolean {
        return norm.contains("what did i ask you to remember") ||
            norm.contains("read my notes") ||
            norm.contains("my saved notes") ||
            norm == "my notes" ||
            norm == "what do you remember"
    }

    private fun isClearNotesCommand(norm: String): Boolean {
        return (norm.contains("clear") || norm.contains("forget") || norm.contains("delete")) &&
            (norm.contains("my notes") || norm.contains("memory notes") || norm.contains("memories"))
    }

    private fun isMorningBriefingCommand(norm: String): Boolean {
        return norm.contains("good morning") ||
            norm.contains("daily briefing") ||
            norm.contains("morning briefing") ||
            norm.contains("morning report")
    }

    private fun isLockCommand(norm: String): Boolean {
        return norm in setOf(
            "lock",
            "lock phone",
            "lock my phone",
            "lock device",
            "lock the device",
            "lock my device",
            "lock screen",
            "lock the screen",
            "activate lockdown",
            "lockdown",
            "secure phone",
            "secure my phone",
        ) || norm.startsWith("lock the phone") || norm.startsWith("lock my screen")
    }

    private fun isOpenAdminCommand(norm: String): Boolean {
        return norm.contains("device admin") ||
            norm.contains("admin settings") ||
            norm == "open security settings"
    }

    private fun isClearIntruderCommand(norm: String): Boolean {
        return (norm.contains("clear") || norm.contains("reset")) &&
            (norm.contains("intruder") || norm.contains("intrusion") || norm.contains("failed unlock") || norm.contains("security log"))
    }

    private fun isIntruderCommand(norm: String): Boolean {
        return norm.contains("intruder") ||
            norm.contains("intrusion") ||
            norm.contains("failed unlock") ||
            norm.contains("failed attempt") ||
            norm.contains("who tried to unlock")
    }

    private fun isSecurityAuditCommand(norm: String): Boolean {
        return norm.contains("security scan") ||
            norm.contains("security status") ||
            norm.contains("security diagnostic") ||
            norm.contains("security audit") ||
            norm.contains("check security") ||
            norm.contains("admin status")
    }

    private fun isTorchOnCommand(norm: String): Boolean {
        val tokens = norm.split(' ')
        return (norm.contains("flashlight") || norm.contains("torch") || norm.contains("flash light")) &&
            tokens.any { it == "on" || it == "enable" || it == "start" } ||
            norm == "lumos"
    }

    private fun isTorchOffCommand(norm: String): Boolean {
        val tokens = norm.split(' ')
        return (norm.contains("flashlight") || norm.contains("torch") || norm.contains("flash light")) &&
            tokens.any { it == "off" || it == "disable" || it == "stop" } ||
            norm == "nox"
    }

    private fun isTorchToggleCommand(norm: String): Boolean {
        return norm == "flashlight" || norm == "torch" || norm == "toggle flashlight" || norm == "toggle torch"
    }

    private fun isBatteryCommand(norm: String): Boolean {
        return norm.contains("battery") || norm == "power status" || norm == "power level"
    }

    private fun isVolumeUpCommand(norm: String): Boolean {
        return norm == "volume up" || norm == "turn up volume" || norm == "increase volume" || norm == "louder"
    }

    private fun isVolumeDownCommand(norm: String): Boolean {
        return norm == "volume down" || norm == "turn down volume" || norm == "decrease volume" || norm == "quieter"
    }

    private fun isVolumeMuteCommand(norm: String): Boolean {
        return norm == "mute" || norm == "mute volume" || norm == "mute phone" || norm == "silence volume"
    }

    private fun isMediaNextCommand(norm: String): Boolean {
        return norm == "next track" || norm == "next song" || norm == "skip song" || norm == "skip track"
    }

    private fun isMediaPrevCommand(norm: String): Boolean {
        return norm == "previous track" || norm == "previous song" || norm == "last song"
    }

    private fun isMediaPlayPauseCommand(norm: String): Boolean {
        return norm == "pause music" || norm == "stop music" || norm == "play music" || norm == "resume music"
    }

    private fun isTimeCommand(norm: String): Boolean {
        return norm == "what time is it" || norm == "whats the time" || norm == "what is the time" || norm == "current time"
    }

    private fun isDateCommand(norm: String): Boolean {
        return norm == "what day is it" || norm == "whats the date" || norm == "what is todays date" || norm == "todays date"
    }

    private fun parseWeather(norm: String, cleanOriginal: String): LocalDeviceCommand.CheckWeather? {
        WEATHER_IN_CITY_REGEX.find(cleanOriginal)?.let { m ->
            val city = m.groupValues[1].trim().trimEnd('.', '!', '?')
            if (city.isNotEmpty()) return LocalDeviceCommand.CheckWeather(city)
        }
        return if (
            norm == "weather" ||
            norm == "whats the weather" ||
            norm == "what is the weather" ||
            norm == "weather forecast" ||
            norm == "check weather" ||
            norm == "whats the forecast"
        ) {
            LocalDeviceCommand.CheckWeather(null)
        } else {
            null
        }
    }

    private fun parseNavigate(clean: String): LocalDeviceCommand.NavigateTo? {
        val m = NAVIGATE_REGEX.find(clean) ?: return null
        val dest = m.groupValues[1].trim().trimEnd('.', '!', '?')
        return if (dest.isNotEmpty()) LocalDeviceCommand.NavigateTo(dest) else null
    }

    private fun isReadNotifsCommand(norm: String): Boolean {
        return norm.contains("read my notifications") ||
            norm.contains("any new notifications") ||
            norm.contains("check notifications") ||
            norm.contains("any urgent alert") ||
            norm.contains("read urgent alert") ||
            norm.contains("urgent notifications") ||
            norm == "notifications" ||
            norm == "catch me up"
    }

    private fun isClearNotifsCommand(norm: String): Boolean {
        return (norm.contains("clear") || norm.contains("dismiss")) && norm.contains("notification")
    }

    private fun isSaveClipboardCommand(norm: String): Boolean {
        return norm.contains("save clipboard") ||
            norm.contains("save my clipboard") ||
            norm.contains("remember clipboard") ||
            norm.contains("remember my clipboard") ||
            norm.contains("save what i copied") ||
            norm.contains("note what i copied")
    }

    private fun parseTranslateClipboard(cleanOriginal: String, norm: String): LocalDeviceCommand.TranslateClipboard? {
        TRANSLATE_CLIPBOARD_TO_REGEX.find(cleanOriginal)?.let { m ->
            val lang = m.groupValues[1].trim().trimEnd('.', '!', '?')
            if (lang.isNotEmpty()) return LocalDeviceCommand.TranslateClipboard(lang)
        }
        return if (
            norm.contains("translate clipboard") ||
            norm.contains("translate my clipboard") ||
            norm.contains("translate the clipboard") ||
            norm.contains("translate what i copied")
        ) {
            LocalDeviceCommand.TranslateClipboard(null)
        } else {
            null
        }
    }

    private fun isExplainClipboardCommand(norm: String): Boolean {
        return norm.contains("explain what i copied") ||
            norm.contains("explain clipboard") ||
            norm.contains("explain my clipboard") ||
            norm.contains("explain the clipboard") ||
            norm.contains("summarize clipboard") ||
            norm.contains("summarize what i copied") ||
            norm.contains("read my clipboard") ||
            norm.contains("read clipboard") ||
            norm.contains("what did i copy") ||
            norm.contains("whats on my clipboard") ||
            norm.contains("what is on my clipboard")
    }

    private fun isDeskDockCommand(norm: String): Boolean {
        return norm.contains("desk dock") ||
            norm.contains("nightstand mode") ||
            norm.contains("night stand mode") ||
            norm.contains("dock mode") ||
            norm == "open nightstand" ||
            norm == "night clock" ||
            norm == "open night clock"
    }

    private fun parseEnableBusy(cleanOriginal: String, norm: String): LocalDeviceCommand.EnableBusyMode? {
        BUSY_CONTEXT_REGEX.find(cleanOriginal)?.let { m ->
            val ctx = m.groupValues[1].trim().trimEnd('.', '!', '?')
            if (ctx.isNotEmpty() && !ctx.equals("free", ignoreCase = true)) {
                return LocalDeviceCommand.EnableBusyMode(ctx)
            }
        }
        return if (
            norm == "im busy" ||
            norm == "i am busy" ||
            norm.contains("enable busy mode") ||
            norm.contains("turn on busy mode") ||
            norm == "busy mode" ||
            norm == "busy mode on" ||
            norm.contains("enable focus mode") ||
            norm.contains("turn on focus mode") ||
            norm == "focus mode"
        ) {
            LocalDeviceCommand.EnableBusyMode(null)
        } else {
            null
        }
    }

    private fun isDisableBusyCommand(norm: String): Boolean {
        return norm.contains("disable busy mode") ||
            norm.contains("turn off busy mode") ||
            norm == "busy mode off" ||
            norm.contains("end busy mode") ||
            norm.contains("disable focus mode") ||
            norm.contains("turn off focus mode") ||
            norm.contains("end focus mode") ||
            norm == "i am free" ||
            norm == "im free" ||
            norm.contains("no longer busy")
    }

    private fun isEnableOfflineCommand(norm: String): Boolean {
        return norm == "go offline" ||
            norm.contains("enable offline mode") ||
            norm.contains("turn on offline mode") ||
            norm == "offline mode" ||
            norm == "offline mode on"
    }

    private fun isDisableOfflineCommand(norm: String): Boolean {
        return norm == "go online" ||
            norm == "go back online" ||
            norm.contains("disable offline mode") ||
            norm.contains("turn off offline mode") ||
            norm == "offline mode off" ||
            norm == "online mode"
    }

    private fun isStartHandoffCommand(norm: String): Boolean {
        return norm.contains("hand off to desktop") ||
            norm.contains("handoff to desktop") ||
            norm.contains("start desktop handoff") ||
            norm.contains("start handoff") ||
            norm.contains("open desktop client") ||
            norm.contains("move hud to desktop") ||
            norm.contains("mirror to desktop")
    }

    private fun isStopHandoffCommand(norm: String): Boolean {
        return norm.contains("stop desktop handoff") ||
            norm.contains("stop handoff") ||
            norm.contains("disconnect desktop") ||
            norm.contains("close desktop client")
    }

    private fun isOpenLiveModeCommand(norm: String): Boolean {
        return norm.contains("start live mode") ||
            norm.contains("open live mode") ||
            norm.contains("enter live mode") ||
            norm.contains("live voice mode") ||
            norm.contains("open live chat") ||
            norm.contains("start live chat") ||
            norm == "live mode" ||
            norm == "gemini live"
    }

    private fun isCloseLiveModeCommand(norm: String): Boolean {
        return norm.contains("end live mode") ||
            norm.contains("exit live mode") ||
            norm.contains("close live mode") ||
            norm.contains("leave live mode") ||
            norm.contains("stop live mode")
    }

    private fun parseAddCalendarEvent(clean: String): LocalDeviceCommand.AddCalendarEvent? {
        val m = ADD_CALENDAR_REGEX.find(clean) ?: return null
        val title = m.groupValues[1].trim().trimEnd('.', '!', '?')
        return title.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.AddCalendarEvent(it) }
    }

    private fun parseAddTask(clean: String): LocalDeviceCommand.AddTask? {
        val m = ADD_TASK_REGEX.find(clean) ?: return null
        val title = m.groupValues[1].trim().trimEnd('.', '!', '?')
        return title.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.AddTask(it) }
    }

    private fun parseCompleteTask(clean: String): LocalDeviceCommand.CompleteTask? {
        MARK_DONE_REGEX.find(clean)?.let { m ->
            val q = m.groupValues[1].trim().trimEnd('.', '!', '?')
            if (q.isNotEmpty()) return LocalDeviceCommand.CompleteTask(q)
        }
        COMPLETE_TASK_REGEX.find(clean)?.let { m ->
            val q = m.groupValues[1].trim().trimEnd('.', '!', '?')
            if (q.isNotEmpty()) return LocalDeviceCommand.CompleteTask(q)
        }
        return null
    }

    private fun isListTasksCommand(norm: String): Boolean {
        return norm == "tasks" ||
            norm == "my tasks" ||
            norm.contains("show my tasks") ||
            norm.contains("read my tasks") ||
            norm.contains("list tasks") ||
            norm.contains("list my tasks") ||
            norm.contains("what are my tasks")
    }

    private fun isClearTasksCommand(norm: String): Boolean {
        return (norm.contains("clear") || norm.contains("delete") || norm.contains("remove")) &&
            (norm.contains("all tasks") || norm == "clear tasks" || norm == "delete tasks")
    }

    private fun parseAddReminder(clean: String): LocalDeviceCommand.AddReminder? {
        val m = REMIND_ME_REGEX.find(clean) ?: return null
        val title = m.groupValues[1].trim().trimEnd('.', '!', '?')
        return title.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.AddReminder(it) }
    }

    private fun parseCallingCommand(clean: String, norm: String): LocalDeviceCommand? {
        val m = CALL_PREFIX_REGEX.find(clean) ?: return null
        val targetRaw = m.groupValues[1].trim()
        val targetNorm = targetRaw.lowercase()
        if (targetNorm.isEmpty()) return null

        if (CommunicationsSafety.isEmergencyQueryOrNumber(targetNorm) || CommunicationsSafety.isEmergencyQueryOrNumber(norm)) {
            return LocalDeviceCommand.CallEmergencyBlocked
        }
        if (targetNorm.contains("voicemail") || targetNorm.contains("voice mail")) {
            return LocalDeviceCommand.CallVoicemail
        }
        if (targetNorm in setOf("this place", "that place", "them", "that number", "this number", "back")) {
            return LocalDeviceCommand.CallContextPlace
        }

        val isBusinessHint = targetNorm.startsWith("the closest ") ||
            targetNorm.startsWith("closest ") ||
            targetNorm.startsWith("the nearest ") ||
            targetNorm.startsWith("nearest ") ||
            targetNorm.contains(" on ") && (targetNorm.contains("street") || targetNorm.contains("st") || targetNorm.contains("ave") || targetNorm.contains("road") || targetNorm.contains("rd") || targetNorm.contains("blvd"))
        if (isBusinessHint) {
            return LocalDeviceCommand.CallBusiness(targetRaw)
        }

        var typeFilter = PhoneTypeFilter.ANY
        var cleanedName = targetRaw
        when {
            Regex("""(?:'s|\u2019s)?\s+mobile(?:\s+number)?$""", RegexOption.IGNORE_CASE).containsMatchIn(cleanedName) -> {
                typeFilter = PhoneTypeFilter.MOBILE
                cleanedName = cleanedName.replace(Regex("""(?:'s|\u2019s)?\s+mobile(?:\s+number)?$""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""(?:'s|\u2019s)?\s+cell(?:\s+number)?$""", RegexOption.IGNORE_CASE).containsMatchIn(cleanedName) -> {
                typeFilter = PhoneTypeFilter.MOBILE
                cleanedName = cleanedName.replace(Regex("""(?:'s|\u2019s)?\s+cell(?:\s+number)?$""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""(?:'s|\u2019s)?\s+work(?:\s+number)?$""", RegexOption.IGNORE_CASE).containsMatchIn(cleanedName) -> {
                typeFilter = PhoneTypeFilter.WORK
                cleanedName = cleanedName.replace(Regex("""(?:'s|\u2019s)?\s+work(?:\s+number)?$""", RegexOption.IGNORE_CASE), "")
            }
            Regex("""(?:'s|\u2019s)?\s+home(?:\s+number)?$""", RegexOption.IGNORE_CASE).containsMatchIn(cleanedName) -> {
                typeFilter = PhoneTypeFilter.HOME
                cleanedName = cleanedName.replace(Regex("""(?:'s|\u2019s)?\s+home(?:\s+number)?$""", RegexOption.IGNORE_CASE), "")
            }
        }
        val finalTarget = cleanedName.trim().removeSuffix("'s").removeSuffix("\u2019s").trim()
        if (finalTarget.isEmpty()) return null
        return LocalDeviceCommand.CallContact(target = finalTarget, typeFilter = typeFilter)
    }

    private fun parseMessagingCommand(clean: String, norm: String): LocalDeviceCommand? {
        DRAFT_AND_SEND_REGEX.find(clean)?.let { m ->
            val toRecipientFirst = m.groupValues[1].trim()
            val topicAfterTo = m.groupValues[2].trim()
            val topicBeforeAndSend = m.groupValues[3].trim()
            val recipientAtEnd = m.groupValues[4].trim()
            return if (recipientAtEnd.isNotEmpty()) {
                LocalDeviceCommand.DraftAndSendMessage(
                    recipient = recipientAtEnd,
                    instruction = topicBeforeAndSend.ifEmpty { "a short friendly check-in" },
                )
            } else if (toRecipientFirst.isNotEmpty()) {
                LocalDeviceCommand.DraftAndSendMessage(
                    recipient = toRecipientFirst,
                    instruction = topicAfterTo.ifEmpty { "a quick message" },
                )
            } else {
                null
            }
        }

        if (norm.contains("help me draft a message") || norm.contains("draft a message")) {
            val sendIdx = clean.lowercase().lastIndexOf("send it to ")
            if (sendIdx > 0) {
                val recipient = clean.substring(sendIdx + "send it to ".length).trim().trimEnd('.', '!', '?')
                val instruction = clean.substring(0, sendIdx).trim()
                if (recipient.isNotEmpty()) {
                    return LocalDeviceCommand.DraftAndSendMessage(recipient = recipient, instruction = instruction)
                }
            }
        }

        SEND_MSG_SAYING_REGEX.find(clean)?.let { m ->
            var recipient = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            var appHint: String? = null
            if (recipient.lowercase().endsWith(" on whatsapp")) {
                appHint = "whatsapp"
                recipient = recipient.substringBeforeLast(" on ").trim()
            }
            if (recipient.isNotEmpty() && body.isNotEmpty()) {
                return LocalDeviceCommand.SendMessage(recipient = recipient, body = body, appHint = appHint)
            }
        }

        SEND_MSG_SIMPLE_REGEX.find(clean)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val appHint = m.groupValues[2].trim().lowercase().takeIf { it.isNotEmpty() }
            if (recipient.isNotEmpty() && !recipient.equals("settings", ignoreCase = true)) {
                return LocalDeviceCommand.SendMessage(recipient = recipient, body = null, appHint = appHint)
            }
        }

        return null
    }

    private fun parsePhotoCommand(norm: String): LocalDeviceCommand.TakePhoto? {
        return when {
            norm.contains("take a selfie") || norm == "take selfie" || norm == "selfie" ->
                LocalDeviceCommand.TakePhoto(isSelfie = true)
            norm.contains("take a photo") || norm.contains("take a picture") || norm.contains("take photo") || norm.contains("take picture") ->
                LocalDeviceCommand.TakePhoto(isSelfie = false)
            else -> null
        }
    }

    private fun isIdentifySongCommand(norm: String): Boolean {
        return norm.contains("what song is this") ||
            norm.contains("what song is playing") ||
            norm.contains("whats playing") ||
            norm.contains("what is playing") ||
            norm.contains("identify this song") ||
            norm.contains("identify the song") ||
            norm.contains("name this song") ||
            norm.contains("recognize this song")
    }

    private fun parseSmartHomeCommand(clean: String, norm: String): LocalDeviceCommand.SmartHomeControl? {
        if (norm.contains("flashlight") || norm.contains("torch") || norm.contains("busy mode") || norm.contains("offline mode")) {
            return null
        }
        val smartTargets = listOf("light", "lights", "lamp", "thermostat", "ac ", "fan", "smart plug", "switch", "blinds", "smart home", "google home")
        val smartVerbs = listOf("turn on", "turn off", "switch on", "switch off", "dim", "brighten", "set thermostat", "open smart home", "open google home")
        if (smartTargets.any { norm.contains(it) } && smartVerbs.any { norm.contains(it) }) {
            return LocalDeviceCommand.SmartHomeControl(clean)
        }
        return null
    }

    private fun parseEmailCommand(clean: String, norm: String): LocalDeviceCommand.SearchEmails? {
        if (norm.contains("summarize") && (norm.contains("email") || norm.contains("gmail") || norm.contains("inbox"))) {
            return LocalDeviceCommand.SearchEmails(query = null, summarizeRequested = true)
        }
        if (norm == "open gmail" || norm == "check my emails" || norm == "check emails") {
            return LocalDeviceCommand.SearchEmails(query = null, summarizeRequested = norm.contains("check"))
        }
        SEARCH_EMAIL_REGEX.find(clean)?.let { m ->
            val q = m.groupValues[1].trim().takeIf { it.isNotEmpty() }
            return LocalDeviceCommand.SearchEmails(query = q, summarizeRequested = false)
        }
        return null
    }

    private fun parseDriveCommand(clean: String, norm: String): LocalDeviceCommand.DriveAction? {
        if (norm == "open google drive" || norm == "open drive") {
            return LocalDeviceCommand.DriveAction(query = null, pickFromDrive = false)
        }
        if (norm.contains("pick a file from drive") || norm.contains("pull info from drive") || norm.contains("pull info from my files in drive")) {
            return LocalDeviceCommand.DriveAction(query = null, pickFromDrive = true)
        }
        SEARCH_DRIVE_REGEX.find(clean)?.let { m ->
            val q = m.groupValues[1].trim().takeIf { it.isNotEmpty() }
            return LocalDeviceCommand.DriveAction(query = q, pickFromDrive = false)
        }
        return null
    }

    private fun isReadShoppingListCommand(norm: String): Boolean {
        return norm.contains("whats on my shopping list") ||
            norm.contains("what is on my shopping list") ||
            norm.contains("read my shopping list") ||
            norm.contains("show my shopping list") ||
            norm == "shopping list"
    }

    private fun isClearShoppingListCommand(norm: String): Boolean {
        return (norm.contains("clear") || norm.contains("delete")) && norm.contains("shopping list")
    }

    private fun parseAddShoppingItems(clean: String): LocalDeviceCommand.AddShoppingItems? {
        val m = SHOPPING_ADD_REGEX.find(clean) ?: return null
        val singleItem = m.groupValues[1].trim()
        val tailItems = m.groupValues[2].trim()
        val rawChunk = singleItem.ifEmpty { tailItems }
        if (rawChunk.isEmpty()) return null
        val items = rawChunk.split(Regex("""\s*(?:,| and )\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (items.isNotEmpty()) LocalDeviceCommand.AddShoppingItems(items) else null
    }

    private fun parseTravelSearch(clean: String): LocalDeviceCommand.SearchTravel? {
        val m = SEARCH_TRAVEL_REGEX.find(clean) ?: return null
        val kindWord = m.groupValues[1].lowercase()
        val query = m.groupValues[2].trim()
        if (query.isEmpty()) return null
        val kind = if (kindWord.startsWith("flight")) TravelSearchKind.FLIGHTS else TravelSearchKind.HOTELS
        return LocalDeviceCommand.SearchTravel(kind = kind, query = query)
    }

    private fun parseTravelTime(clean: String): LocalDeviceCommand.TravelTimeTo? {
        val m = TRAVEL_TIME_REGEX.find(clean) ?: return null
        val dest = m.groupValues[1].trim()
        return dest.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.TravelTimeTo(it) }
    }

    private fun parsePlayYouTubeMusic(clean: String, norm: String): LocalDeviceCommand.PlayYouTubeMusic? {
        if (isMediaPlayPauseCommand(norm)) return null
        if (!norm.startsWith("play ")) return null
        val m = PLAY_YT_MUSIC_REGEX.find(clean) ?: return null
        val q = m.groupValues[1].trim()
        return q.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.PlayYouTubeMusic(it) }
    }

    private fun parseYouTubeSearch(clean: String): LocalDeviceCommand.SearchYouTube? {
        val m = SEARCH_YOUTUBE_REGEX.find(clean) ?: return null
        val q = m.groupValues[1].trim()
        return q.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.SearchYouTube(it) }
    }

    private fun parseAndroidSettingsPanel(norm: String): LocalDeviceCommand.OpenAndroidSettings? {
        return when (norm) {
            "open settings", "system settings", "open system settings" ->
                LocalDeviceCommand.OpenAndroidSettings(SettingsPanelTarget.MAIN)
            "open sound settings", "sound settings" ->
                LocalDeviceCommand.OpenAndroidSettings(SettingsPanelTarget.SOUND)
            "open display settings", "display settings" ->
                LocalDeviceCommand.OpenAndroidSettings(SettingsPanelTarget.DISPLAY)
            "open app settings", "app settings" ->
                LocalDeviceCommand.OpenAndroidSettings(SettingsPanelTarget.APPS)
            "open battery settings", "battery settings" ->
                LocalDeviceCommand.OpenAndroidSettings(SettingsPanelTarget.BATTERY)
            else -> null
        }
    }

    private fun parseAskAboutScreen(norm: String, clean: String): LocalDeviceCommand.AskAboutScreen? {
        val screenHints = listOf(
            "ask about screen",
            "ask about my screen",
            "whats on my screen",
            "what is on my screen",
            "summarize my screen",
            "summarize this page",
            "summarize screen",
            "translate my screen",
            "translate whats on my screen",
            "translate what is on my screen",
        )
        return if (screenHints.any { norm.contains(it) }) {
            LocalDeviceCommand.AskAboutScreen(clean)
        } else {
            null
        }
    }
}
