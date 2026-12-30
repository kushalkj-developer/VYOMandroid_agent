package com.example.admin

import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationParser
import com.example.macro.AppMacroRequest
import com.example.macro.MediaRouteMode
import com.example.macro.MediaSearchPlayRouter
import com.example.macro.VoiceMacroParser
import com.example.system.CommunicationsSafety
import com.example.system.PcRemoteCommandType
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
    data class CompoundChain(val commands: List<LocalDeviceCommand>) : LocalDeviceCommand

    data class OpenApp(val appQuery: String) : LocalDeviceCommand
    data class OpenAndroidSettings(val target: SettingsPanelTarget) : LocalDeviceCommand
    data class SetTimer(val durationSeconds: Int, val label: String? = null) : LocalDeviceCommand
    data class SetAlarm(val hour24: Int, val minute: Int, val label: String? = null) : LocalDeviceCommand
    data object VolumeUp : LocalDeviceCommand
    data object VolumeDown : LocalDeviceCommand
    data object VolumeMute : LocalDeviceCommand
    data object VolumeUnmute : LocalDeviceCommand
    data class SetVolumePercent(val percent: Int) : LocalDeviceCommand
    data object MediaPlayPause : LocalDeviceCommand
    data object MediaNext : LocalDeviceCommand
    data object MediaPrevious : LocalDeviceCommand
    data object VideoPause : LocalDeviceCommand
    data object VideoResume : LocalDeviceCommand
    data object VideoNext : LocalDeviceCommand
    data object VideoPrevious : LocalDeviceCommand
    data object NextShort : LocalDeviceCommand
    data object PreviousShort : LocalDeviceCommand
    data object ContextualNext : LocalDeviceCommand
    data object ContextualPrevious : LocalDeviceCommand
    data object LikeVideo : LocalDeviceCommand
    data object ToggleCaptions : LocalDeviceCommand
    data object OpenComments : LocalDeviceCommand
    data class SeekRelative(val seconds: Int, val forward: Boolean) : LocalDeviceCommand
    data object SkipAd : LocalDeviceCommand
    data object ToggleFullscreen : LocalDeviceCommand
    data object ExitFullscreen : LocalDeviceCommand
    data class PlayNativeAudio(
        val query: String,
        val appName: String,
        val targetPackage: String?,
    ) : LocalDeviceCommand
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
    data object SaveClipboardToConsole : LocalDeviceCommand
    data object OpenDeskDock : LocalDeviceCommand
    data class EnableBusyMode(val context: String? = null) : LocalDeviceCommand
    data object DisableBusyMode : LocalDeviceCommand
    data object EnableOfflineMode : LocalDeviceCommand
    data object DisableOfflineMode : LocalDeviceCommand
    data object StartDesktopHandoff : LocalDeviceCommand
    data object StopDesktopHandoff : LocalDeviceCommand
    data object OpenLiveMode : LocalDeviceCommand
    data object CloseLiveMode : LocalDeviceCommand
    data object StartHandsFreeMode : LocalDeviceCommand
    data object StopHandsFreeMode : LocalDeviceCommand
    data class AddCalendarEvent(val title: String) : LocalDeviceCommand
    data class AddTask(val title: String) : LocalDeviceCommand
    data class AddReminder(val title: String) : LocalDeviceCommand
    data object ListTasks : LocalDeviceCommand
    data class CompleteTask(val query: String) : LocalDeviceCommand
    data object ClearTasks : LocalDeviceCommand

    // Voice Library & Style Commands
    data class ChangeVoiceTo(val voiceName: String) : LocalDeviceCommand
    data object SwitchToMaleVoice : LocalDeviceCommand
    data object SwitchToFemaleVoice : LocalDeviceCommand
    data object SwitchToRandomVoice : LocalDeviceCommand
    data class SwitchVoiceStyleTo(val styleNameOrPreset: String) : LocalDeviceCommand
    data object ResetVoiceStyle : LocalDeviceCommand

    // Respect, Auto-Reply & Earbud Readout Commands
    data class SetAutoReplyEnabled(val enabled: Boolean) : LocalDeviceCommand
    data class SetAutoReplyTemplate(val template: String) : LocalDeviceCommand
    data class SetEarbudReadoutEnabled(val enabled: Boolean) : LocalDeviceCommand
    data class SetUserHonorific(val honorific: String) : LocalDeviceCommand
    data object SetRespectfulMode : LocalDeviceCommand
    data object ReadAutoReplyHistory : LocalDeviceCommand

    // Long-Term Memory & Chat Continuity Commands
    data object WhatDoYouRemember : LocalDeviceCommand
    data class ForgetMemory(val topic: String) : LocalDeviceCommand
    data object StartFreshChat : LocalDeviceCommand
    data object ContinueLastChat : LocalDeviceCommand
    data object ReadCustomPrompt : LocalDeviceCommand
    data object ListSavedRules : LocalDeviceCommand
    data class DeleteRule(val trigger: String) : LocalDeviceCommand
    data object ClearChatHistoryKeepMemory : LocalDeviceCommand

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
    data class SearchWeb(val query: String) : LocalDeviceCommand
    data class AskAboutScreen(val instruction: String) : LocalDeviceCommand
    data class ScreenAutomation(val action: ScreenAutomationCommand) : LocalDeviceCommand
    data class RunAppMacro(val request: AppMacroRequest) : LocalDeviceCommand

    // Next-Gen Productivity, Study, Digest, Interpreter & PC Remote Commands
    data class SummarizeUnreadNotifications(val appFilter: String? = null) : LocalDeviceCommand
    data class StartFocusGuard(val minutes: Int = 30) : LocalDeviceCommand
    data object StopFocusGuard : LocalDeviceCommand
    data class StartInterpreterMode(
        val sourceLanguage: String? = null,
        val targetLanguage: String? = null,
    ) : LocalDeviceCommand
    data object OpenDocumentStudyBuddy : LocalDeviceCommand
    data object SummarizeDocument : LocalDeviceCommand
    data class ExplainDocumentPage(val pageNumber: Int = 1) : LocalDeviceCommand
    data class ReadDocumentAloud(val pageNumber: Int? = null) : LocalDeviceCommand
    data object QuizDocument : LocalDeviceCommand
    data class SendPcRemote(
        val type: PcRemoteCommandType,
        val payload: String = "",
    ) : LocalDeviceCommand

    data class StartRambleDictation(
        val style: com.example.voice.DictationStyle = com.example.voice.DictationStyle.CLEAN_CASUAL,
    ) : LocalDeviceCommand
    data class ScanCameraAr(val prompt: String) : LocalDeviceCommand
    data object OpenFloatingBubble : LocalDeviceCommand
}

/**
 * Recognizes instant on-device VYOM hardware, Device Admin, calling/messaging,
 * everyday app actions, timers/alarms, media/volume, briefing, and personal memory commands.
 */
object VoiceDeviceCommandHandler {

    private val TIMER_REGEX = Regex(
        """\b(?:set\s+(?:a\s+)?)?timer(?:\s+for|\s+of)?\s+(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|min|sec|hr|ghante?)\b""",
    )
    private val HINGLISH_TIMER_REGEX = Regex(
        """\b(\d+)\s*(seconds?|secs?|sec|minutes?|mins?|min|hours?|hrs?|hr|ghante?)\s+(?:ka\s+)?timer\b""",
    )
    private val ALARM_REGEX = Regex(
        """\b(?:set\s+(?:an\s+)?alarm(?:\s+(?:for|at|on))?|wake\s+me\s+(?:up\s+)?at|alarm(?:\s+(?:laga|lagao|laga\s+do|laga\s+de|set\s+kar|set\s+karo|kar\s+do|kar\s+de|baje|for|at))?)\s+(?:(subah|morning|dopahar|afternoon|sham|shaam|evening|raat|night)\s+)?(\d{1,2})(?::(\d{2}))?\s*(?:baje)?\s*(am|pm)?\b""",
    )
    private val HINGLISH_ALARM_TIME_FIRST_REGEX = Regex(
        """\b(?:(subah|morning|dopahar|afternoon|sham|shaam|evening|raat|night)\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje)?(?:\s*(?:am|pm))?\s*(?:pe|par|ko|ka|ke|for|at)?\s*(?:(?:[a-z0-9\s]{1,24}?)\s+ka\s+)?(?:alarm(?:\s+(?:laga|lagao|laga\s+do|laga\s+de|laga\s+dena|lagana(?:\s+hai)?|set\s+kar|set\s+karo|kar\s+do|kar\s+de))?|utha\s+de(?:na)?)\b""",
    )
    private val VOLUME_PERCENT_REGEX = Regex("""\b(?:set\s+)?volume\s+(?:to\s+)?(\d{1,3})\s*(?:percent|%)?\b""")
    private val SEEK_FORWARD_REGEX = Regex(
        """^(?:please\s+)?(?:fast\s+forward|skip\s+forward|forward|seek\s+forward|jump\s+forward|ahead)\s+(?:by\s+)?(\d{1,3})\s*(?:seconds?|secs?|s)\b""",
    )
    private val SEEK_REWIND_REGEX = Regex(
        """^(?:please\s+)?(?:rewind|skip\s+back|go\s+back|back|seek\s+back|jump\s+back|backward)\s+(?:by\s+)?(\d{1,3})\s*(?:seconds?|secs?|s)\b""",
    )
    private val OPEN_APP_REGEX = Regex("""^(?:(?:hey|hi|ok|okay)\s+vyom[,:\s]+|vyom[,:\s]+)?(?:(?:can|could|would)\s+you\s+)?(?:please\s+)?(?:open|launch|start|run)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val HINGLISH_OPEN_APP_REGEX = Regex("""^(.+?)\s+(?:khol\s+dena|khol\s+do|khol\s+de|kholo|open\s+kar\s+do|open\s+kar\s+de|open\s+karo|launch\s+karo|chalu\s+karo|start\s+karo)[.!?]*$""", RegexOption.IGNORE_CASE)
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
    private val SEARCH_WEB_REGEX = Regex(
        """^(?:please\s+)?(?:google|search\s+(?:on\s+)?google(?:\s+for)?|search\s+(?:the\s+)?web(?:\s+for)?|web\s+search(?:\s+for)?|look\s+up)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(
        rawUtterance: String,
        whatsappMacroEnabled: Boolean = true,
        youtubeMacroEnabled: Boolean = true,
        genericSearchMacroEnabled: Boolean = true,
    ): LocalDeviceCommand? {
        val cleanPreserveColon = rawUtterance.trim().replace(Regex("\\s+"), " ")
        if (cleanPreserveColon.isEmpty()) return null

        // 1. Explicitly check single commands whose grammar inherently uses the conjunction "and"
        VoiceMacroParser.parseCrossAppAiPrompt(cleanPreserveColon)?.let {
            return LocalDeviceCommand.RunAppMacro(it)
        }
        val screenCmd = com.example.accessibility.ScreenAutomationParser.parse(cleanPreserveColon)
        if (screenCmd is com.example.accessibility.ScreenAutomationCommand.TypeAndSend) {
            return LocalDeviceCommand.ScreenAutomation(screenCmd)
        }
        parseAddTask(cleanPreserveColon)?.let { return it }
        parseAddReminder(cleanPreserveColon)?.let { return it }
        parseAddCalendarEvent(cleanPreserveColon)?.let { return it }
        parseCompleteTask(cleanPreserveColon)?.let { return it }
        // 2. Try compound command splitting (e.g. "turn on torch and go home", "open YouTube and scroll down")
        val compoundParts = splitCompoundUtterance(cleanPreserveColon)
        if (compoundParts.size > 1) {
            val subCmds = compoundParts.mapNotNull { part ->
                parseSingleCommand(part, whatsappMacroEnabled, youtubeMacroEnabled, genericSearchMacroEnabled)
            }
            if (subCmds.size > 1) {
                return LocalDeviceCommand.CompoundChain(subCmds)
            }
        }

        // 3. Fallback to standard single command parsing
        return parseSingleCommand(cleanPreserveColon, whatsappMacroEnabled, youtubeMacroEnabled, genericSearchMacroEnabled)
    }

    private fun splitCompoundUtterance(raw: String): List<String> {
        val regex = Regex("""[,;]\s*|\b(?:then|after\s+that|aur|phir|fir)\b|\s+and\s+(?![^"]*"(?:[^"]*"[^"]*")*[^"]*$)""", RegexOption.IGNORE_CASE)
        return raw.split(regex).map { it.trim().trim(',', ';') }.filter { it.length >= 3 }
    }

    private fun parseSingleCommand(
        cleanPreserveColon: String,
        whatsappMacroEnabled: Boolean,
        youtubeMacroEnabled: Boolean,
        genericSearchMacroEnabled: Boolean,
    ): LocalDeviceCommand? {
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
        if (isStopHandsFreeModeCommand(norm)) return LocalDeviceCommand.StopHandsFreeMode
        if (isStartHandsFreeModeCommand(norm)) return LocalDeviceCommand.StartHandsFreeMode
        if (isClearTasksCommand(norm)) return LocalDeviceCommand.ClearTasks
        if (isListTasksCommand(norm)) return LocalDeviceCommand.ListTasks
        parseCompleteTask(cleanPreserveColon)?.let { return it }
        parseAddTask(cleanPreserveColon)?.let { return it }
        parseAddReminder(cleanPreserveColon)?.let { return it }
        parseAddCalendarEvent(cleanPreserveColon)?.let { return it }
        VoiceMacroParser.parseCrossAppAiPrompt(cleanPreserveColon)?.let {
            return LocalDeviceCommand.RunAppMacro(it)
        }
        if (isSaveClipboardToConsoleCommand(norm)) return LocalDeviceCommand.SaveClipboardToConsole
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

        // Voice & Style switching commands
        parseRespectAutoReplyEarbud(norm, cleanPreserveColon)?.let { return it }
        parseVoiceSwitching(norm, cleanPreserveColon)?.let { return it }
        parseStyleSwitching(norm, cleanPreserveColon)?.let { return it }

        // Long-term memory & chat thread continuity voice commands
        parseMemoryAndChatCommands(norm, cleanPreserveColon)?.let { return it }

        // Next-Gen Digest, Study Guard, Interpreter, Document Study & PC Remote Commands
        parseNextGenCommands(cleanPreserveColon, norm)?.let { return it }

        // Check memory / notes first so "remember ..." isn't hijacked by other keywords
        REMEMBER_REGEX.find(cleanPreserveColon)?.let { m ->
            val note = m.groupValues[1].trim()
            if (note.isNotEmpty()) return LocalDeviceCommand.RememberNote(note)
        }
        if (isRecallNotesCommand(norm)) return LocalDeviceCommand.RecallNotes
        if (isClearNotesCommand(norm)) return LocalDeviceCommand.ClearNotes

        // Screen awareness
        parseAskAboutScreen(norm, cleanPreserveColon)?.let { return it }

        // Live playback & YouTube power controls (checked before generic nav/LLM)
        if (isSkipAdCommand(norm)) return LocalDeviceCommand.SkipAd
        parseSeekRelative(norm)?.let { return it }
        if (isExitFullscreenCommand(norm)) return LocalDeviceCommand.ExitFullscreen
        if (isFullscreenCommand(norm)) return LocalDeviceCommand.ToggleFullscreen
        if (isToggleCaptionsCommand(norm)) return LocalDeviceCommand.ToggleCaptions
        if (isOpenCommentsCommand(norm)) return LocalDeviceCommand.OpenComments
        if (isLikeVideoCommand(norm)) return LocalDeviceCommand.LikeVideo
        if (isNextShortCommand(norm)) return LocalDeviceCommand.NextShort
        if (isPreviousShortCommand(norm)) return LocalDeviceCommand.PreviousShort
        if (isVideoNextCommand(norm)) return LocalDeviceCommand.VideoNext
        if (isVideoPreviousCommand(norm)) return LocalDeviceCommand.VideoPrevious
        if (isVideoPauseCommand(norm)) return LocalDeviceCommand.VideoPause
        if (isVideoResumeCommand(norm)) return LocalDeviceCommand.VideoResume
        if (isVolumeUnmuteCommand(norm)) return LocalDeviceCommand.VolumeUnmute
        if (norm == "next") return LocalDeviceCommand.ContextualNext
        if (norm == "previous" || norm == "prev") return LocalDeviceCommand.ContextualPrevious

        // Native audio app playback routing (Spotify, Apple Music, Amazon Music, etc.)
        // Keep YouTube Music on LocalDeviceCommand.PlayYouTubeMusic for full compatibility.
        MediaSearchPlayRouter.route(cleanPreserveColon)?.let { decision ->
            if (decision.mode == MediaRouteMode.AUDIO_NATIVE_PLAY &&
                decision.targetPackage != MediaSearchPlayRouter.YOUTUBE_MUSIC_PACKAGE
            ) {
                return LocalDeviceCommand.PlayNativeAudio(
                    query = decision.query,
                    appName = decision.appName,
                    targetPackage = decision.targetPackage,
                )
            }
        }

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
            parseWebSearch(cleanPreserveColon) != null -> parseWebSearch(cleanPreserveColon)
            isTimeCommand(norm) -> LocalDeviceCommand.TimeNow
            isDateCommand(norm) -> LocalDeviceCommand.DateNow
            isClearNotifsCommand(norm) -> LocalDeviceCommand.ClearNotifications
            isReadNotifsCommand(norm) -> LocalDeviceCommand.ReadNotifications
            parseNavigate(cleanPreserveColon) != null -> parseNavigate(cleanPreserveColon)
            parseWeather(norm, cleanPreserveColon) != null -> parseWeather(norm, cleanPreserveColon)
            ScreenAutomationParser.parse(cleanPreserveColon) != null ->
                LocalDeviceCommand.ScreenAutomation(ScreenAutomationParser.parse(cleanPreserveColon)!!)
            parseOpenApp(cleanPreserveColon) != null -> parseOpenApp(cleanPreserveColon)
            else -> null
        }
    }

    private fun parseTimer(norm: String): LocalDeviceCommand.SetTimer? {
        val m = TIMER_REGEX.find(norm) ?: HINGLISH_TIMER_REGEX.find(norm) ?: return null
        val qty = m.groupValues[1].toIntOrNull() ?: return null
        val unit = m.groupValues[2]
        val seconds = when {
            unit.startsWith("sec") -> qty
            unit.startsWith("min") -> qty * 60
            unit.startsWith("h") || unit.startsWith("ghant") -> qty * 3600
            else -> qty * 60
        }
        return LocalDeviceCommand.SetTimer(durationSeconds = seconds.coerceAtLeast(1))
    }

    private fun parseAlarm(lowerWithColon: String): LocalDeviceCommand.SetAlarm? {
        val hasAlarmCue = lowerWithColon.contains("alarm") ||
            Regex("""\bwake\s+me\b|\butha\s+de""").containsMatchIn(lowerWithColon)
        if (!hasAlarmCue) return null

        val clean = lowerWithColon.trim()
        val (periodCue, rawHourStr, rawMinStr, suffixRaw) = HINGLISH_ALARM_TIME_FIRST_REGEX.find(clean)?.let { m ->
            listOf(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
        } ?: ALARM_REGEX.find(clean)?.let { m ->
            listOf(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
        } ?: return null

        val rawHour = rawHourStr.toIntOrNull() ?: return null
        val minute = rawMinStr.toIntOrNull() ?: 0
        if (rawHour !in 0..23 || minute !in 0..59) return null

        val explicitAmPm = Regex("""\b\d{1,2}(?::\d{2})?\s*(am|pm)\b""", RegexOption.IGNORE_CASE)
            .find(clean)?.groupValues?.getOrNull(1)?.lowercase()
            ?: suffixRaw.lowercase().takeIf { it == "am" || it == "pm" }
            ?: ""

        val effectivePeriod = when {
            explicitAmPm == "am" || explicitAmPm == "pm" -> explicitAmPm
            periodCue.lowercase() in setOf("subah", "sawere", "morning") -> "am"
            periodCue.lowercase() in setOf("dopahar", "afternoon", "sham", "shaam", "evening", "raat", "night") -> "pm"
            Regex("""\b(?:subah|sawere|morning)\b""").containsMatchIn(clean) -> "am"
            Regex("""\b(?:dopahar|afternoon|sham|shaam|evening|raat|night)\b""").containsMatchIn(clean) -> "pm"
            else -> ""
        }

        val hour24 = when {
            effectivePeriod == "pm" && rawHour in 1..11 -> rawHour + 12
            effectivePeriod == "am" && rawHour == 12 -> 0
            else -> rawHour
        }
        val afterTimeSegment = HINGLISH_ALARM_TIME_FIRST_REGEX.find(clean)?.let { m ->
            val timeEnd = listOfNotNull(
                m.groups[4]?.range?.last,
                m.groups[3]?.range?.last,
                m.groups[2]?.range?.last,
            ).maxOrNull() ?: -1
            if (timeEnd >= 0 && timeEnd + 1 < clean.length) clean.substring(timeEnd + 1) else ""
        }.orEmpty()
        val labelMatch = Regex("""\b([a-z][a-z0-9\s]{1,22}?)\s+(?:ka|for)\s+alarm\b""")
            .find(afterTimeSegment.ifBlank { clean })
        val rawLabel = labelMatch?.groupValues?.getOrNull(1)?.trim()
            ?.replace(
                Regex("""^(?:(?:subah|sawere|kal|aaj|sham|shaam|raat|dopahar|morning|afternoon|evening|night|am|pm|baje|pe|par|ko|ka|ke|for|at|on|set)\s+)+"""),
                "",
            )
            ?.trim()
            .orEmpty()
        val label = rawLabel.takeIf {
            it.isNotBlank() && it !in setOf(
                "subah", "sawere", "kal", "aaj", "sham", "shaam", "raat", "dopahar",
                "morning", "afternoon", "evening", "night", "baje", "am", "pm", "set",
                "pe", "par", "ko", "ka", "ke",
            ) && !Regex("""^\d+(?::\d{2})?$""").matches(it)
        }
        return LocalDeviceCommand.SetAlarm(hour24 = hour24, minute = minute, label = label)
    }

    private fun parseVolumePercent(norm: String): LocalDeviceCommand.SetVolumePercent? {
        val m = VOLUME_PERCENT_REGEX.find(norm) ?: return null
        val pct = m.groupValues[1].toIntOrNull() ?: return null
        return LocalDeviceCommand.SetVolumePercent(pct.coerceIn(0, 100))
    }

    private fun parseOpenApp(rawInput: String): LocalDeviceCommand.OpenApp? {
        val m = OPEN_APP_REGEX.find(rawInput.trim()) ?: HINGLISH_OPEN_APP_REGEX.find(rawInput.trim()) ?: return null
        val rawTarget = m.groupValues[1].trim()
        val target = com.example.hub.VyomCommandRegistry.cleanAppQuery(rawTarget).ifBlank { rawTarget }
        if (Regex("""(?i)\b(?:and|aur|phir|fir|then|karke|kar\s+ke|ask|search|dhund|find|look\s+up|play|bajao|chalao|tell|prompt|type|write|likh|message|msg|send|bhej|email|mail|scroll|click|tap)\b""").containsMatchIn(target)) {
            return null
        }
        val lowerTarget = target.lowercase()
        if (target.isEmpty() || lowerTarget == "app" || lowerTarget == "the app") return null
        return LocalDeviceCommand.OpenApp(lowerTarget)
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
        return norm == "flashlight" || norm == "torch" || norm == "toggle flashlight" || norm == "toggle torch" ||
            norm == "turn on flashlight" || norm == "turn on torch" || norm == "turn off flashlight" || norm == "turn off torch"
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

    private fun isVolumeUnmuteCommand(norm: String): Boolean {
        return norm == "unmute" || norm == "unmute volume" || norm == "unmute phone" || norm == "restore volume" || norm == "sound on"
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

    private fun isVideoPauseCommand(norm: String): Boolean {
        return norm == "pause" || norm == "pause video" || norm == "pause the video" || norm == "pause playback" || norm == "stop video"
    }

    private fun isVideoResumeCommand(norm: String): Boolean {
        return norm == "resume" || norm == "resume video" || norm == "resume the video" || norm == "resume playback"
    }

    private fun isVideoNextCommand(norm: String): Boolean {
        return norm == "next video" || norm == "skip video" || norm == "skip to next video"
    }

    private fun isVideoPreviousCommand(norm: String): Boolean {
        return norm == "previous video" || norm == "prev video" || norm == "last video"
    }

    private fun isNextShortCommand(norm: String): Boolean {
        return norm == "next short" || norm == "next reel" || norm == "skip short" || norm == "next shorts"
    }

    private fun isPreviousShortCommand(norm: String): Boolean {
        return norm == "previous short" || norm == "prev short" || norm == "last short" ||
            norm == "previous reel" || norm == "prev reel" || norm == "last reel"
    }

    private fun isLikeVideoCommand(norm: String): Boolean {
        return norm == "like video" || norm == "like the video" || norm == "like this video" ||
            norm == "like" || norm == "thumbs up"
    }

    private fun isToggleCaptionsCommand(norm: String): Boolean {
        return norm == "toggle captions" || norm == "captions" || norm == "subtitles" ||
            norm == "toggle subtitles" || norm == "turn on captions" || norm == "turn off captions" ||
            norm == "enable captions" || norm == "disable captions" || norm == "cc"
    }

    private fun isOpenCommentsCommand(norm: String): Boolean {
        return norm == "open comments" || norm == "show comments" || norm == "comments" ||
            norm == "view comments" || norm == "read comments"
    }

    private fun parseSeekRelative(norm: String): LocalDeviceCommand.SeekRelative? {
        SEEK_FORWARD_REGEX.find(norm)?.let { m ->
            val sec = m.groupValues[1].toIntOrNull()?.coerceIn(5, 120) ?: return@let
            return LocalDeviceCommand.SeekRelative(seconds = sec, forward = true)
        }
        SEEK_REWIND_REGEX.find(norm)?.let { m ->
            val sec = m.groupValues[1].toIntOrNull()?.coerceIn(5, 120) ?: return@let
            return LocalDeviceCommand.SeekRelative(seconds = sec, forward = false)
        }
        return null
    }

    private fun isSkipAdCommand(norm: String): Boolean {
        return norm == "skip ad" || norm == "skip the ad" || norm == "skip ads" || norm == "skip this ad"
    }

    private fun isExitFullscreenCommand(norm: String): Boolean {
        return norm == "exit fullscreen" ||
            norm == "exit full screen" ||
            norm == "close fullscreen" ||
            norm == "leave fullscreen" ||
            norm == "leave full screen" ||
            norm == "minimize player"
    }

    private fun isFullscreenCommand(norm: String): Boolean {
        return norm == "fullscreen" ||
            norm == "full screen" ||
            norm == "enter fullscreen" ||
            norm == "enter full screen" ||
            norm == "go fullscreen" ||
            norm == "go full screen" ||
            norm == "toggle fullscreen"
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

    private fun isSaveClipboardToConsoleCommand(norm: String): Boolean {
        return norm.contains("save clipboard to console") ||
            norm.contains("save my clipboard to console") ||
            norm.contains("paste to console") ||
            norm.contains("paste clipboard to console") ||
            norm.contains("clipboard to console") ||
            norm.contains("save to console")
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

    private fun parseVoiceSwitching(norm: String, original: String): LocalDeviceCommand? {
        val changeVoiceRegex = Regex("""^(?:change|switch|set)\s+(?:the\s+)?voice(?:\s+to)?\s+([a-z0-9\s\-]+?)[.!?]*$""", RegexOption.IGNORE_CASE)
        changeVoiceRegex.find(original)?.let { m ->
            val target = m.groupValues[1].trim().lowercase(java.util.Locale.US)
            if (target == "male" || target == "a male voice" || target == "male voice") return LocalDeviceCommand.SwitchToMaleVoice
            if (target == "female" || target == "a female voice" || target == "female voice") return LocalDeviceCommand.SwitchToFemaleVoice
            if (target == "random" || target == "random voice" || target == "a random voice") return LocalDeviceCommand.SwitchToRandomVoice
            if (target.isNotEmpty()) return LocalDeviceCommand.ChangeVoiceTo(m.groupValues[1].trim())
        }
        if (norm == "switch to a male voice" || norm == "switch to male voice" || norm == "male voice" || norm == "use a male voice" || norm == "use male voice") {
            return LocalDeviceCommand.SwitchToMaleVoice
        }
        if (norm == "switch to a female voice" || norm == "switch to female voice" || norm == "female voice" || norm == "use a female voice" || norm == "use female voice") {
            return LocalDeviceCommand.SwitchToFemaleVoice
        }
        if (norm == "random voice" || norm == "pick a random voice" || norm == "switch to a random voice" || norm == "choose a random voice" || norm == "switch to random voice") {
            return LocalDeviceCommand.SwitchToRandomVoice
        }
        return null
    }

    private fun parseStyleSwitching(norm: String, original: String): LocalDeviceCommand? {
        if (norm == "reset voice style" || norm == "reset style" || norm == "default voice style" || norm == "reset voice") {
            return LocalDeviceCommand.ResetVoiceStyle
        }
        if (norm == "switch to jarvis mode" || norm == "jarvis mode" || norm == "british butler" || norm == "switch to british butler") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("british_butler")
        }
        if (norm == "turn on whisper mode" || norm == "whisper mode" || norm == "whisper to me" || norm == "enter whisper mode" || norm == "enable whisper mode") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("whisper_mode")
        }
        if (norm == "excited mode" || norm == "switch to excited mode" || norm == "hype mode" || norm == "switch to hype mode") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("excited_hype")
        }
        if (norm == "calm focus" || norm == "calm mode" || norm == "switch to calm focus") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("calm_focus")
        }
        if (norm == "use a british accent" || norm == "british accent" || norm == "use british accent" || norm == "switch to british accent") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("british_butler")
        }
        if (norm == "use an indian accent" || norm == "indian accent" || norm == "use indian accent" || norm == "switch to indian accent") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("indian_english")
        }
        if (norm == "sarcastic mode" || norm == "sarcastic scifi" || norm == "sarcastic sci fi") {
            return LocalDeviceCommand.SwitchVoiceStyleTo("sarcastic_scifi")
        }
        val switchStyleRegex = Regex("""^(?:switch\s+to|use)\s+(.+?)(?:\s+mode|\s+style|\s+accent)?[.!?]*$""", RegexOption.IGNORE_CASE)
        switchStyleRegex.find(original)?.let { m ->
            val captured = m.groupValues[1].trim()
            if (captured.equals("jarvis", ignoreCase = true) || captured.equals("british butler", ignoreCase = true)) {
                return LocalDeviceCommand.SwitchVoiceStyleTo("british_butler")
            }
            if (captured.equals("whisper", ignoreCase = true)) {
                return LocalDeviceCommand.SwitchVoiceStyleTo("whisper_mode")
            }
            if (captured.equals("excited", ignoreCase = true) || captured.equals("hype", ignoreCase = true)) {
                return LocalDeviceCommand.SwitchVoiceStyleTo("excited_hype")
            }
            if (captured.equals("british", ignoreCase = true)) {
                return LocalDeviceCommand.SwitchVoiceStyleTo("british_butler")
            }
            if (captured.equals("indian", ignoreCase = true)) {
                return LocalDeviceCommand.SwitchVoiceStyleTo("indian_english")
            }
        }
        return null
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

    private fun isStartHandsFreeModeCommand(norm: String): Boolean {
        val compact = norm.replace("hands free", "hand free")
            .replace("handsfree", "hand free")
            .replace("handfree", "hand free")
            .replace("hand gesture ", "hand gestures ")
        if (compact in setOf(
                "hand free",
                "hand free mode",
                "hand free mode on",
                "air hand mouse",
                "air mouse",
                "both hand gestures",
                "hand gestures",
                "gesture mode",
                "air mouse mode",
            )
        ) {
            return true
        }
        return compact.contains("start hand free") ||
            compact.contains("enable hand free") ||
            compact.contains("turn on hand free") ||
            compact.contains("activate hand free") ||
            compact.contains("open hand free") ||
            compact.contains("enter hand free") ||
            compact.contains("engage hand free") ||
            compact.contains("start air hand mouse") ||
            compact.contains("enable air hand mouse") ||
            compact.contains("turn on air hand mouse") ||
            compact.contains("activate air hand mouse") ||
            compact.contains("start air mouse") ||
            compact.contains("enable air mouse") ||
            compact.contains("turn on air mouse") ||
            compact.contains("activate air mouse") ||
            compact.contains("start hand gestures") ||
            compact.contains("start both hand gestures") ||
            compact.contains("start both gestures") ||
            compact.contains("enable hand gestures") ||
            compact.contains("enable both hand gestures") ||
            compact.contains("enable both gestures") ||
            compact.contains("turn on hand gestures") ||
            compact.contains("turn on both hand gestures") ||
            compact.contains("turn on both gestures") ||
            compact.contains("activate hand gestures") ||
            compact.contains("activate both hand gestures") ||
            compact.contains("start gesture mode") ||
            compact.contains("enable gesture mode") ||
            compact.contains("turn on gesture mode") ||
            compact.contains("activate gesture mode") ||
            compact.contains("start extra air gestures") ||
            compact.contains("enable extra air gestures")
    }

    private fun isStopHandsFreeModeCommand(norm: String): Boolean {
        val compact = norm.replace("hands free", "hand free")
            .replace("handsfree", "hand free")
            .replace("handfree", "hand free")
        return compact.contains("stop hand free") ||
            compact.contains("end hand free") ||
            compact.contains("exit hand free") ||
            compact.contains("close hand free") ||
            compact.contains("disable hand free") ||
            compact.contains("turn off hand free") ||
            compact.contains("hand free mode off") ||
            compact.contains("stop air hand mouse") ||
            compact.contains("disable air hand mouse") ||
            compact.contains("turn off air hand mouse") ||
            compact.contains("stop air mouse") ||
            compact.contains("disable air mouse") ||
            compact.contains("turn off air mouse") ||
            compact.contains("stop hand gestures") ||
            compact.contains("stop both hand gestures") ||
            compact.contains("disable hand gestures") ||
            compact.contains("turn off hand gestures") ||
            compact.contains("stop gesture mode") ||
            compact.contains("disable gesture mode") ||
            compact.contains("turn off gesture mode")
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

    private fun parseWebSearch(clean: String): LocalDeviceCommand.SearchWeb? {
        val m = SEARCH_WEB_REGEX.find(clean) ?: return null
        val q = m.groupValues[1].trim().trimEnd('.', '!', '?')
        return q.takeIf { it.isNotEmpty() }?.let { LocalDeviceCommand.SearchWeb(it) }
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

    private fun parseRespectAutoReplyEarbud(norm: String, clean: String): LocalDeviceCommand? {
        if (norm in setOf(
                "who did you auto reply to",
                "who did you reply to",
                "who have you auto replied to",
                "auto reply history",
                "read reply history",
                "show reply history",
            )
        ) {
            return LocalDeviceCommand.ReadAutoReplyHistory
        }
        if (norm in setOf(
                "turn on auto reply",
                "enable auto reply",
                "start auto reply",
                "turn on smart reply",
                "enable smart auto reply",
            )
        ) {
            return LocalDeviceCommand.SetAutoReplyEnabled(true)
        }
        if (norm in setOf(
                "turn off auto reply",
                "disable auto reply",
                "stop auto reply",
                "turn off smart reply",
                "disable smart auto reply",
            )
        ) {
            return LocalDeviceCommand.SetAutoReplyEnabled(false)
        }
        if (norm in setOf(
                "turn on earbud readout",
                "enable earbud readout",
                "turn on headphone readout",
                "enable headphone readout",
                "read messages on earbuds",
            )
        ) {
            return LocalDeviceCommand.SetEarbudReadoutEnabled(true)
        }
        if (norm in setOf(
                "turn off earbud readout",
                "disable earbud readout",
                "turn off headphone readout",
                "disable headphone readout",
                "stop reading messages on earbuds",
            )
        ) {
            return LocalDeviceCommand.SetEarbudReadoutEnabled(false)
        }
        if (norm in setOf(
                "switch to respectful mode",
                "be more polite",
                "enable respectful mode",
                "respectful mode",
                "loyal butler mode",
                "ultra respectful mode",
            )
        ) {
            return LocalDeviceCommand.SetRespectfulMode
        }
        Regex("""^set\s+(?:the\s+)?auto[\s-]?reply\s+(?:message|template|text)\s+to\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val tmpl = m.groupValues[1].trim()
                if (tmpl.isNotEmpty()) return LocalDeviceCommand.SetAutoReplyTemplate(tmpl)
            }
        Regex("""^(?:call\s+me|address\s+me\s+as)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val title = m.groupValues[1].trim().trimEnd('.', '!', '?')
                if (title.isNotEmpty() && title.length <= 24) return LocalDeviceCommand.SetUserHonorific(title)
            }
        return null
    }

    private fun parseMemoryAndChatCommands(norm: String, clean: String): LocalDeviceCommand? {
        if (norm in setOf(
                "read my custom prompt",
                "show my custom prompt",
                "whats my custom prompt",
                "what is my custom prompt",
                "read custom prompt",
                "my custom prompt",
                "read my master prompt",
                "show my master prompt",
            )
        ) {
            return LocalDeviceCommand.ReadCustomPrompt
        }
        if (norm in setOf(
                "list my saved rules",
                "list my rules",
                "show my saved rules",
                "show my rules",
                "read my saved rules",
                "read my rules",
                "what are my rules",
                "what are my saved rules",
                "my standing rules",
            )
        ) {
            return LocalDeviceCommand.ListSavedRules
        }
        Regex("""^(?:delete|remove)\s+(?:the\s+)?rule\s+(?:for\s+)?["']?(.+?)["']?[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val trigger = m.groupValues[1].trim().trim('"', '\'')
                if (trigger.isNotEmpty()) return LocalDeviceCommand.DeleteRule(trigger)
            }
        if (norm.contains("clear chat history") ||
            norm.contains("wipe chat history") ||
            norm == "clear history keep memory" ||
            norm == "clear conversation keep memory"
        ) {
            return LocalDeviceCommand.ClearChatHistoryKeepMemory
        }
        if (norm in setOf(
                "what do you remember about me",
                "what do you know about me",
                "tell me what you remember about me",
                "show my memory vault",
                "read my memory",
                "what do you remember",
            )
        ) {
            return LocalDeviceCommand.WhatDoYouRemember
        }
        if (norm in setOf(
                "start a fresh chat",
                "start fresh chat",
                "fresh chat",
                "start a new chat",
                "new chat",
                "start new conversation",
                "start a fresh conversation",
            )
        ) {
            return LocalDeviceCommand.StartFreshChat
        }
        if (norm in setOf(
                "continue our last chat",
                "continue last chat",
                "continue the last chat",
                "resume our last chat",
                "resume last chat",
                "continue previous chat",
                "continue our previous chat",
                "resume previous chat",
            )
        ) {
            return LocalDeviceCommand.ContinueLastChat
        }
        Regex("""^forget(?:\s+that|\s+about)?\s+(.+?)[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val topic = m.groupValues[1].trim().trimEnd('.', '!', '?')
                val lower = topic.lowercase(java.util.Locale.US)
                if (topic.isNotEmpty() &&
                    lower !in setOf("my notes", "all my notes", "memory notes", "all memories", "memories")
                ) {
                    return LocalDeviceCommand.ForgetMemory(topic)
                }
            }
        return null
    }

    private fun parseNextGenCommands(clean: String, norm: String): LocalDeviceCommand? {
        // 1. AI Notification Digest ("Notification digest", "Catch me up on notifications", "Summarize my WhatsApp messages")
        if (norm == "notification digest" ||
            norm == "unread digest" ||
            norm.contains("catch me up on notification") ||
            norm.contains("catch me up on unread") ||
            norm.contains("summarize unread notification") ||
            norm.contains("summarize my unread notification") ||
            norm.contains("summarize my notification") ||
            norm.contains("summarize notification")
        ) {
            return LocalDeviceCommand.SummarizeUnreadNotifications(appFilter = null)
        }
        Regex("""^summarize\s+(?:my\s+)?([a-z0-9\s]+?)\s+(?:messages?|notifications?|alerts?)[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val app = m.groupValues[1].trim()
                if (app.isNotEmpty() &&
                    !app.equals("unread", ignoreCase = true) &&
                    !app.equals("email", ignoreCase = true) &&
                    !app.equals("emails", ignoreCase = true) &&
                    !app.equals("gmail", ignoreCase = true)
                ) {
                    return LocalDeviceCommand.SummarizeUnreadNotifications(appFilter = app)
                }
            }

        // 2. Focus & Study Guard
        if (norm in setOf(
                "stop study guard",
                "stop study mode",
                "end study guard",
                "end study mode",
                "stop focus guard",
                "end focus guard",
            )
        ) {
            return LocalDeviceCommand.StopFocusGuard
        }
        if (norm == "study guard" || norm == "open study guard" || norm == "focus guard" || norm == "open focus guard") {
            return LocalDeviceCommand.StartFocusGuard(minutes = 30)
        }
        Regex(
            """^(?:start|begin|enable)\s+(?:a\s+)?(?:(\d{1,3})[\s-]*(?:minute|min|minutes|mins)\s+)?(?:study|focus)\s*(?:mode|guard|session)[.!?]*$""",
            RegexOption.IGNORE_CASE,
        ).find(clean)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull()?.coerceIn(5, 240) ?: 30
            return LocalDeviceCommand.StartFocusGuard(minutes = mins)
        }

        // 3. Two-Way Live Interpreter Mode
        if (norm in setOf(
                "start interpreter mode",
                "open interpreter mode",
                "live interpreter",
                "open live interpreter",
                "start live interpreter",
                "interpreter mode",
            )
        ) {
            return LocalDeviceCommand.StartInterpreterMode()
        }
        Regex("""^translate\s+between\s+([a-z]+)\s+and\s+([a-z]+)[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                return LocalDeviceCommand.StartInterpreterMode(
                    sourceLanguage = m.groupValues[1].trim(),
                    targetLanguage = m.groupValues[2].trim(),
                )
            }

        // 4. PDF & Document Study Buddy
        if (norm in setOf(
                "open document study buddy",
                "document study buddy",
                "open study buddy",
                "open pdf buddy",
                "study document",
            )
        ) {
            return LocalDeviceCommand.OpenDocumentStudyBuddy
        }
        if (norm in setOf("summarize this document", "summarize document", "summarize this pdf", "summarize the document", "summarize the pdf")) {
            return LocalDeviceCommand.SummarizeDocument
        }
        Regex("""^explain\s+page\s+(\d{1,4})(?:\s+simply)?[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val page = m.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                return LocalDeviceCommand.ExplainDocumentPage(pageNumber = page)
            }
        if (norm == "read aloud" || norm == "read document aloud" || norm == "read this document aloud") {
            return LocalDeviceCommand.ReadDocumentAloud(pageNumber = null)
        }
        Regex("""^read\s+page\s+(\d{1,4})(?:\s+aloud)?[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                val page = m.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                return LocalDeviceCommand.ReadDocumentAloud(pageNumber = page)
            }
        if (norm in setOf("quiz me on this document", "quiz me on document", "quiz me on this pdf", "start document quiz")) {
            return LocalDeviceCommand.QuizDocument
        }

        // 5. PC Remote Control via DesktopHandoffServer
        if (norm in setOf("pause my pc", "play pause my pc", "pause pc", "play my pc", "resume my pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.MEDIA_PLAY_PAUSE)
        }
        if (norm in setOf("next track on pc", "next song on pc", "skip track on pc", "skip on my pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.MEDIA_NEXT)
        }
        if (norm in setOf("pc volume up", "turn up pc volume", "volume up on pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.VOLUME_UP)
        }
        if (norm in setOf("pc volume down", "turn down pc volume", "volume down on pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.VOLUME_DOWN)
        }
        if (norm in setOf("lock my laptop", "lock laptop", "lock my pc", "lock pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.LOCK_PC)
        }
        if (norm in setOf("send clipboard to pc", "push clipboard to pc", "send my clipboard to pc", "send my clipboard to my pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.PUSH_CLIPBOARD)
        }
        if (norm in setOf("open this link on my pc", "open link on my pc", "open link on pc", "open this link on pc")) {
            return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.OPEN_URL, "")
        }
        Regex("""^open\s+(https?://\S+)\s+on\s+(?:my\s+)?(?:pc|laptop)[.!?]*$""", RegexOption.IGNORE_CASE)
            .find(clean)
            ?.let { m ->
                return LocalDeviceCommand.SendPcRemote(PcRemoteCommandType.OPEN_URL, m.groupValues[1].trim())
            }

        // 6. Floating Bubble, Ramble Dictation & AR Camera HUD
        if (norm in setOf("dock as floating bubble", "open floating bubble", "floating bubble", "bubble mode", "minimize to bubble")) {
            return LocalDeviceCommand.OpenFloatingBubble
        }
        if (norm in setOf("dictate formal email", "dictate a formal email", "formal email dictation")) {
            return LocalDeviceCommand.StartRambleDictation(com.example.voice.DictationStyle.FORMAL_EMAIL)
        }
        if (norm in setOf("dictate bullet notes", "dictate notes", "take bullet notes", "bullet notes dictation")) {
            return LocalDeviceCommand.StartRambleDictation(com.example.voice.DictationStyle.BULLET_NOTES)
        }
        if (norm in setOf("dictate cleanly", "take dictation", "start dictation", "ramble dictation", "dictate mode")) {
            return LocalDeviceCommand.StartRambleDictation(com.example.voice.DictationStyle.CLEAN_CASUAL)
        }
        if (com.example.live.ArCameraVisionEngine.isArScanPrompt(clean)) {
            return LocalDeviceCommand.ScanCameraAr(clean)
        }

        return null
    }
}
