package com.example

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.system.HudSoundCue
import com.example.system.HudSoundEngine
import com.example.system.SoundPack
import com.example.system.WhisperSfxBehavior
import com.example.voice.GeminiDirectRestClient
import com.example.voice.GeminiVoiceCatalog
import com.example.voice.PresetCategory
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceGender
import com.example.voice.VoiceStyleDeliveryEngine
import com.example.voice.WakeWordContract
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceStudioAndSoundTest {

    @Test
    fun `prebuilt gemini catalog has 30 unique voices with 13 female and 17 male`() {
        val all = GeminiVoiceCatalog.ALL_PREBUILT_VOICES
        val female = GeminiVoiceCatalog.PREBUILT_FEMALE_VOICES
        val male = GeminiVoiceCatalog.PREBUILT_MALE_VOICES

        assertEquals(30, all.size)
        assertEquals(13, female.size)
        assertEquals(17, male.size)
        assertEquals(30, all.map { it.name.lowercase(Locale.US) }.toSet().size)

        val expectedFemale = setOf(
            "Zephyr", "Kore", "Leda", "Aoede", "Callirrhoe", "Autonoe", "Despina",
            "Erinome", "Laomedeia", "Achernar", "Gacrux", "Vindemiatrix", "Sulafat",
        )
        val expectedMale = setOf(
            "Puck", "Charon", "Fenrir", "Orus", "Enceladus", "Iapetus", "Umbriel",
            "Algieba", "Algenib", "Rasalgethi", "Alnilam", "Schedar", "Pulcherrima",
            "Achird", "Zubenelgenubi", "Sadachbia", "Sadaltager",
        )
        assertEquals(expectedFemale, female.map { it.name }.toSet())
        assertEquals(expectedMale, male.map { it.name }.toSet())

        all.forEach { voice ->
            assertTrue("Expected non-blank style tag for ${voice.name}", voice.styleTag.isNotBlank())
            assertTrue("Expected non-blank pitch tag for ${voice.name}", voice.pitchTag.isNotBlank())
            assertTrue("Expected non-blank description for ${voice.name}", voice.description.isNotBlank())
        }
    }

    @Test
    fun `catalog filtering, lookup, random voice, and offline label formatting work correctly`() {
        assertEquals("Kore", GeminiVoiceCatalog.findVoice("kore")?.name)
        assertEquals("Charon", GeminiVoiceCatalog.findVoice("  CHARON ")?.name)
        assertNull(GeminiVoiceCatalog.findVoice("NonExistentVoice"))
        assertNull(GeminiVoiceCatalog.findVoice("   "))

        assertEquals(VoiceGender.FEMALE, GeminiVoiceCatalog.randomVoice(VoiceGender.FEMALE).gender)
        assertEquals(VoiceGender.MALE, GeminiVoiceCatalog.randomVoice(VoiceGender.MALE).gender)

        val brightVoices = GeminiVoiceCatalog.filterVoices(query = "bright")
        assertTrue(brightVoices.any { it.name == "Zephyr" })
        assertTrue(brightVoices.any { it.name == "Autonoe" })

        val favMale = GeminiVoiceCatalog.filterVoices(
            genderFilter = VoiceGender.MALE,
            favoritesOnly = true,
            favoriteNames = setOf("Kore", "Orus", "Charon"),
        )
        assertEquals(setOf("Orus", "Charon"), favMale.map { it.name }.toSet())

        val formattedFemale = GeminiVoiceCatalog.formatOfflineVoiceLabel("en-us-x-sfg#female_2-local", Locale.US)
        assertTrue(formattedFemale.contains("English"))
        assertTrue(formattedFemale.contains("Female"))
        assertTrue(formattedFemale.contains("Voice 2"))

        val formattedMale = GeminiVoiceCatalog.formatOfflineVoiceLabel("en-gb-x-rjs#male_1-local", Locale.UK)
        assertTrue(formattedMale.contains("English"))
        assertTrue(formattedMale.contains("Male"))
        assertFalse(formattedMale.contains("rjs"))
    }

    @Test
    fun `tts payload injects selected voice name and extended voice json parses safely`() {
        val payload = GeminiDirectRestClient.buildTtsPayloadJson(
            text = "VYOM online. Voice module calibrated.",
            voiceName = "Sulafat",
        )
        val root = JSONObject(payload)
        val voiceName = root
            .getJSONObject("generationConfig")
            .getJSONObject("speechConfig")
            .getJSONObject("voiceConfig")
            .getJSONObject("prebuiltVoiceConfig")
            .getString("voiceName")
        assertEquals("Sulafat", voiceName)

        val sampleJson = """
            {
              "voices": [
                {
                  "name": "voices/nova_uk",
                  "displayName": "Nova UK",
                  "gender": "FEMALE",
                  "accent": "british",
                  "pitch": "medium",
                  "languageCodes": ["en-GB"]
                },
                {
                  "name": "voices/atlas_in",
                  "gender": "male",
                  "languageCodes": ["en-IN"]
                }
              ]
            }
        """.trimIndent()
        val parsed = GeminiDirectRestClient.parseExtendedVoicesJson(sampleJson)
        assertEquals(2, parsed.size)
        assertEquals("Nova UK", parsed[0].name)
        assertEquals("female", parsed[0].gender)
        assertEquals("british", parsed[0].accent)
        assertEquals("en-GB", parsed[0].languageCode)
        assertEquals("atlas_in", parsed[1].name)
        assertEquals("male", parsed[1].gender)
        assertEquals("en-IN", parsed[1].languageCode)

        assertTrue(GeminiDirectRestClient.parseExtendedVoicesJson("{invalid").isEmpty())
        assertTrue(GeminiDirectRestClient.parseExtendedVoicesJson("{}").isEmpty())
    }

    @Test
    fun `voice command handler parses voice and style switching commands`() {
        assertEquals(LocalDeviceCommand.ChangeVoiceTo("Kore"), VoiceDeviceCommandHandler.parse("Change voice to Kore"))
        assertEquals(LocalDeviceCommand.SwitchToMaleVoice, VoiceDeviceCommandHandler.parse("Switch to a male voice"))
        assertEquals(LocalDeviceCommand.SwitchToFemaleVoice, VoiceDeviceCommandHandler.parse("Switch to a female voice"))
        assertEquals(LocalDeviceCommand.SwitchToRandomVoice, VoiceDeviceCommandHandler.parse("Random voice"))

        assertEquals(
            LocalDeviceCommand.SwitchVoiceStyleTo("british_butler"),
            VoiceDeviceCommandHandler.parse("Switch to JARVIS mode"),
        )
        assertEquals(
            LocalDeviceCommand.SwitchVoiceStyleTo("whisper_mode"),
            VoiceDeviceCommandHandler.parse("Turn on whisper mode"),
        )
        assertEquals(
            LocalDeviceCommand.SwitchVoiceStyleTo("whisper_mode"),
            VoiceDeviceCommandHandler.parse("Whisper to me"),
        )
        assertEquals(
            LocalDeviceCommand.SwitchVoiceStyleTo("excited_hype"),
            VoiceDeviceCommandHandler.parse("Excited mode"),
        )
        assertEquals(
            LocalDeviceCommand.SwitchVoiceStyleTo("british_butler"),
            VoiceDeviceCommandHandler.parse("Use a British accent"),
        )
        assertEquals(
            LocalDeviceCommand.SwitchVoiceStyleTo("indian_english"),
            VoiceDeviceCommandHandler.parse("Use an Indian accent"),
        )
        assertEquals(
            LocalDeviceCommand.ResetVoiceStyle,
            VoiceDeviceCommandHandler.parse("Reset voice style"),
        )
    }

    @Test
    fun `voice style delivery engine presets, prompt injection, and offline mapping are valid`() {
        val presets = VoiceStyleDeliveryEngine.BUILTIN_PRESETS
        assertEquals(15, presets.size)

        val sarcastic = VoiceStyleDeliveryEngine.findPreset("sarcastic_scifi")
        assertNotNull(sarcastic)

        val whisper = VoiceStyleDeliveryEngine.findPreset("whisper_mode")
        assertNotNull(whisper)
        assertEquals(0.35f, whisper!!.volumeScale, 0.001f)
        assertTrue(whisper.muteHudChimes)
        assertEquals(PresetCategory.EMOTION, whisper.category)

        val butler = VoiceStyleDeliveryEngine.findPreset("british_butler")!!
        assertEquals("en-GB", butler.offlineLocale)
        assertEquals(0.95f, butler.offlinePitch, 0.001f)
        assertEquals(1.0f, butler.offlineSpeed, 0.001f)

        val indian = VoiceStyleDeliveryEngine.findPreset("indian_english")!!
        assertEquals("en-IN", indian.offlineLocale)
        assertEquals(PresetCategory.ACCENT, indian.category)

        val offlineParams = VoiceStyleDeliveryEngine.mapToOfflineParams(whisper)
        assertEquals("en-US", offlineParams.localeTag)
        assertEquals(0.94f, offlineParams.pitch, 0.001f)
        assertEquals(0.88f, offlineParams.speed, 0.001f)
        assertEquals(0.35f, offlineParams.volumeScale, 0.001f)
        assertTrue(offlineParams.muteChimes)

        val injected = VoiceStyleDeliveryEngine.injectStyleDirective("You are VYOM.", butler.geminiStyleDirective)
        assertTrue(injected.startsWith("You are VYOM."))
        assertTrue(injected.contains("British RP"))
        assertEquals("You are VYOM.", VoiceStyleDeliveryEngine.injectStyleDirective("You are VYOM.", "   "))

        val customGenerated = VoiceStyleDeliveryEngine.buildCustomDirective("Australian", "Playful", "Expressive", "")
        assertTrue(customGenerated.contains("Australian"))
        assertTrue(customGenerated.contains("lighthearted"))
        assertTrue(customGenerated.contains("expressive"))

        val customFreeform = VoiceStyleDeliveryEngine.buildCustomDirective(
            accent = "British",
            emotion = "Calm",
            intensity = "Subtle",
            freeformPrompt = "Speak like a dramatic movie trailer narrator",
        )
        assertEquals("Speak like a dramatic movie trailer narrator", customFreeform)
    }

    @Test
    fun `auto whisper night window handles overnight and same-day boundaries`() {
        // Overnight 22:00 -> 07:00
        assertFalse(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 21, currentMinute = 59, startHour = 22, endHour = 7))
        assertTrue(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 22, currentMinute = 0, startHour = 22, endHour = 7))
        assertTrue(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 3, currentMinute = 30, startHour = 22, endHour = 7))
        assertTrue(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 6, currentMinute = 59, startHour = 22, endHour = 7))
        assertFalse(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 7, currentMinute = 0, startHour = 22, endHour = 7))
        assertFalse(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 14, currentMinute = 0, startHour = 22, endHour = 7))

        // Same-day window 01:00 -> 05:00
        assertFalse(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 0, currentMinute = 59, startHour = 1, endHour = 5))
        assertTrue(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 1, currentMinute = 0, startHour = 1, endHour = 5))
        assertTrue(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 4, currentMinute = 59, startHour = 1, endHour = 5))
        assertFalse(VoiceStyleDeliveryEngine.isWithinNightWindow(currentHour = 5, currentMinute = 0, startHour = 1, endHour = 5))
    }

    @Test
    fun `hud sound engine synthesizes valid non-clipping 16-bit pcm across all cues and packs`() {
        HudSoundCue.entries.forEach { cue ->
            SoundPack.entries.forEach { pack ->
                val pcm = HudSoundEngine.synthesizePcm(cue, pack)
                assertTrue("PCM should not be empty for $cue/$pack", pcm.isNotEmpty())
                var nonZero = false
                for (sample in pcm) {
                    assertTrue(
                        "Sample out of 16-bit bounds for $cue/$pack",
                        sample in Short.MIN_VALUE..Short.MAX_VALUE,
                    )
                    if (sample.toInt() != 0) nonZero = true
                }
                if (pack == SoundPack.HAPTICS_ONLY) {
                    assertFalse("Haptics-only pack must produce silent buffer for $cue", nonZero)
                } else {
                    assertTrue("Audible pack must produce non-zero waveform for $cue/$pack", nonZero)
                }
            }
        }
    }

    @Test
    fun `hud sound engine enforces whisper mode, silent mode, cue toggles, and call mute rules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val originalRinger = audioManager.ringerMode
        try {
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL

            // Normal mode plays at 100% scale.
            assertEquals(
                Pair(true, 1.0f),
                HudSoundEngine.shouldPlayAudio(
                    cue = HudSoundCue.WAKE_CHIME,
                    globalFxEnabled = true,
                    cueToggleEnabled = true,
                    isWhisperMode = false,
                    whisperBehavior = WhisperSfxBehavior.MUTE_ALL,
                    respectSilentMode = true,
                    audioManager = audioManager,
                    isInCallOrCapturing = false,
                ),
            )

            // Global off, cue off, and active call/capture always mute.
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.WAKE_CHIME, false, true, false, WhisperSfxBehavior.ULTRA_QUIET, true, audioManager, false),
            )
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.WAKE_CHIME, true, false, false, WhisperSfxBehavior.ULTRA_QUIET, true, audioManager, false),
            )
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.WAKE_CHIME, true, true, false, WhisperSfxBehavior.ULTRA_QUIET, true, audioManager, true),
            )

            // Whisper behavior rules.
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.CONFIRM_TONE, true, true, true, WhisperSfxBehavior.MUTE_ALL, true, audioManager, false),
            )
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.CONFIRM_TONE, true, true, true, WhisperSfxBehavior.HAPTICS_ONLY, true, audioManager, false),
            )
            assertEquals(
                Pair(true, 0.15f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.CONFIRM_TONE, true, true, true, WhisperSfxBehavior.ULTRA_QUIET, true, audioManager, false),
            )

            // Silent / Vibrate phone ringer fallback.
            audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.WAKE_CHIME, true, true, false, WhisperSfxBehavior.MUTE_ALL, true, audioManager, false),
            )
            assertEquals(
                Pair(true, 1.0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.WAKE_CHIME, true, true, false, WhisperSfxBehavior.MUTE_ALL, false, audioManager, false),
            )

            audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            assertEquals(
                Pair(false, 0f),
                HudSoundEngine.shouldPlayAudio(HudSoundCue.WAKE_CHIME, true, true, false, WhisperSfxBehavior.MUTE_ALL, true, audioManager, false),
            )
        } finally {
            audioManager.ringerMode = originalRinger
        }
    }

    @Test
    fun `voice studio, preset, and hud sound settings persist across viewmodel recreation`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        try {
            val vm = VoiceEngineViewModel(app)
            vm.setActiveStylePreset("whisper_mode")
            vm.setActiveVoiceName("Sulafat")
            vm.toggleFavoriteVoice("Sulafat")
            vm.toggleFavoriteVoice("Charon")
            vm.setSelectedOfflineVoiceId("en-gb-x-rjs#male_1-local")
            vm.setOfflinePitch(1.22f)
            vm.setOfflineSpeed(0.85f)
            vm.setCustomStyle("Australian", "Playful", "Expressive", "Keep it breezy")
            vm.setAutoWhisperAtNight(enabled = true, startHour = 23, endHour = 6)
            vm.setSoundPack(SoundPack.TACTICAL_HUD)
            vm.setSfxVolume(0.42f)
            vm.setSyncOrbVisualPulses(false)
            vm.setHapticFeedbackEnabled(false)
            vm.setWhisperSfxBehavior(WhisperSfxBehavior.ULTRA_QUIET)
            vm.setRespectPhoneSilentMode(false)
            vm.setIndividualCueToggle(HudSoundCue.PROCESSING_TICK, false)

            val restored = VoiceEngineViewModel(app)
            val s = restored.uiState.value.settings
            assertEquals("whisper_mode", s.activePresetId)
            assertTrue(restored.uiState.value.isWhisperModeActive)
            assertEquals("Sulafat", s.activeVoiceName)
            assertEquals(setOf("Sulafat", "Charon"), s.favoriteVoices)
            assertEquals("en-gb-x-rjs#male_1-local", s.selectedOfflineVoiceId)
            assertEquals(1.22f, s.offlinePitch, 0.001f)
            assertEquals(0.85f, s.offlineSpeed, 0.001f)
            assertEquals("Australian", s.customAccent)
            assertEquals("Playful", s.customEmotion)
            assertEquals("Expressive", s.customIntensity)
            assertEquals("Keep it breezy", s.customFreeformPrompt)
            assertTrue(s.autoWhisperAtNight)
            assertEquals(23, s.autoWhisperStartHour)
            assertEquals(6, s.autoWhisperEndHour)
            assertEquals(SoundPack.TACTICAL_HUD, s.soundPack)
            assertEquals(0.42f, s.sfxVolume, 0.001f)
            assertFalse(s.syncOrbVisualPulses)
            assertFalse(s.hapticFeedbackEnabled)
            assertEquals(WhisperSfxBehavior.ULTRA_QUIET, s.whisperSfxBehavior)
            assertFalse(s.respectPhoneSilentMode)
            assertEquals(false, s.cueToggles[HudSoundCue.PROCESSING_TICK])
            assertEquals(true, s.cueToggles[HudSoundCue.WAKE_CHIME])
        } finally {
            prefs.edit().clear().commit()
        }
    }
}
