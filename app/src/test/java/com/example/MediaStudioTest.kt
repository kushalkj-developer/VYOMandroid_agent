package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.chatspace.data.ChatSpaceCodec
import com.example.chatspace.media.MediaApiFormat
import com.example.chatspace.media.MediaGenerationProfile
import com.example.chatspace.media.MediaModelResolver
import com.example.chatspace.media.MediaProfileCodec
import com.example.chatspace.media.MediaProfileKind
import com.example.chatspace.media.MediaProfilesStore
import com.example.chatspace.media.VeoOperationState
import com.example.chatspace.media.VideoGenerationClient
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatAttachment
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ProviderApiType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaStudioTest {

    @Test
    fun videoClient_buildsRequestAndParsesAllLroStates() {
        val client = VideoGenerationClient()
        val reqJson = JSONObject(client.buildPredictRequestJson("Ocean waves at sunset", "9:16", 5, "720p"))
        assertEquals(
            "Ocean waves at sunset",
            reqJson.getJSONArray("instances").getJSONObject(0).getString("prompt"),
        )
        val params = reqJson.getJSONObject("parameters")
        assertEquals("9:16", params.getString("aspectRatio"))
        assertEquals(5, params.getInt("durationSeconds"))

        val opName = client.parseOperationName("""{"name":"models/custom-video/operations/abc123","done":false}""")
        assertEquals("models/custom-video/operations/abc123", opName)

        val pending = client.parseOperationStatus("""{"name":"op1","done":false}""")
        assertTrue(pending is VeoOperationState.Pending)

        val doneJson = """
            {
              "name":"op1",
              "done":true,
              "response":{
                "generateVideoResponse":{
                  "generatedSamples":[
                    {"video":{"uri":"https://example.com/video.mp4"}}
                  ]
                }
              }
            }
        """.trimIndent()
        val completed = client.parseOperationStatus(doneJson)
        assertTrue(completed is VeoOperationState.Completed)
        assertEquals("https://example.com/video.mp4", (completed as VeoOperationState.Completed).videoUri)

        val errJson = """{"name":"op1","done":true,"error":{"message":"Quota exceeded"}}"""
        val failed = client.parseOperationStatus(errJson)
        assertTrue(failed is VeoOperationState.Failed)
        assertEquals("Quota exceeded", (failed as VeoOperationState.Failed).message)
    }

    @Test
    fun mediaProfileCodec_andResolver_mergeDedicatedAndFlaggedChatProviders() {
        val imgProfile = MediaGenerationProfile(
            id = "mp_img",
            kind = MediaProfileKind.IMAGE,
            name = "My Image Studio",
            apiFormat = MediaApiFormat.OPENAI_IMAGES,
            baseUrl = "https://img.example/v1",
            modelId = "custom-img-model",
            enabled = true,
        )
        val vidProfile = MediaGenerationProfile(
            id = "mp_vid",
            kind = MediaProfileKind.VIDEO,
            name = "My Veo Studio",
            apiFormat = MediaApiFormat.GEMINI_REST,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "custom-video-model",
            enabled = true,
        )
        val disabledVid = vidProfile.copy(id = "mp_vid_off", enabled = false)

        val decoded = MediaProfileCodec.decode(MediaProfileCodec.encode(listOf(imgProfile, vidProfile, disabledVid)))
        assertEquals(3, decoded.size)
        assertEquals("My Image Studio", decoded[0].displayLabel)
        assertEquals(MediaApiFormat.GEMINI_REST, decoded[1].apiFormat)

        val chatDual = ModelProviderConfig(
            id = "chat_dual",
            name = "Dual Gemini",
            apiType = ProviderApiType.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "chat-model-1",
            capabilities = ModelCapabilities(imageGen = true, videoGen = true),
            enabled = true,
        )
        val chatTextOnly = ModelProviderConfig(
            id = "chat_text",
            name = "Text Only",
            apiType = ProviderApiType.OPENROUTER,
            baseUrl = "https://openrouter.ai/api/v1",
            modelId = "text-model-1",
            capabilities = ModelCapabilities(tools = true),
            enabled = true,
        )

        val imgOpts = MediaModelResolver.buildImageOptions(decoded, listOf(chatDual, chatTextOnly))
        assertEquals(2, imgOpts.size)
        assertEquals("profile:mp_img", imgOpts[0].selectionKey)
        assertEquals("chat:chat_dual", imgOpts[1].selectionKey)

        val vidOpts = MediaModelResolver.buildVideoOptions(decoded, listOf(chatDual, chatTextOnly))
        assertEquals(2, vidOpts.size)
        assertEquals("profile:mp_vid", vidOpts[0].selectionKey)
        assertEquals("chat:chat_dual", vidOpts[1].selectionKey)
    }

    @Test
    fun codec_roundTripsVideoCapabilityAndVideoAttachment() {
        val provider = ModelProviderConfig(
            id = "p_vid",
            name = "Vid Provider",
            apiType = ProviderApiType.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "vid-model",
            capabilities = ModelCapabilities(videoGen = true),
        )
        val decodedProvider = ChatSpaceCodec.decodeProviders(ChatSpaceCodec.encodeProviders(listOf(provider))).first()
        assertTrue(decodedProvider.capabilities.videoGen)
        assertFalse(decodedProvider.capabilities.imageGen)

        val thread = ChatThread(
            id = "t_vid",
            workspaceId = "ws_1",
            title = "Video Thread",
            messages = listOf(
                ChatMessage(
                    id = "m_vid",
                    role = ChatRole.ASSISTANT,
                    text = "Video saved.",
                    attachments = listOf(
                        ChatAttachment(
                            id = "a_vid",
                            kind = AttachmentKind.VIDEO,
                            displayName = "vyom_video_1.mp4",
                            mimeType = "video/mp4",
                            uriString = "content://media/external/video/media/42",
                        ),
                    ),
                ),
            ),
        )
        val decodedThread = ChatSpaceCodec.decodeThreads(ChatSpaceCodec.encodeThreads(listOf(thread))).first()
        assertEquals(AttachmentKind.VIDEO, decodedThread.messages.first().attachments.first().kind)
        assertEquals("video/mp4", decodedThread.messages.first().attachments.first().mimeType)
    }

    @Test
    fun mediaProfilesStore_encryptsKeysAndPersistsSelections() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = MediaProfilesStore(ctx)
        val profile = MediaGenerationProfile(
            id = "store_test_vid",
            kind = MediaProfileKind.VIDEO,
            name = "Stored Veo",
            apiFormat = MediaApiFormat.GEMINI_REST,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "my-vid-id",
            keyPreview = "AIza…9999",
        )
        store.saveProfiles(listOf(profile))
        store.saveApiKey(profile.id, "secret_video_key_9999")
        store.setSelectedImageKey("profile:img_1")
        store.setSelectedVideoKey("profile:store_test_vid")
        store.setVideoAspectRatio("9:16")
        store.setVideoDurationSeconds(5)

        assertEquals(1, store.loadProfiles().size)
        assertEquals("secret_video_key_9999", store.loadApiKey(profile.id))
        assertEquals("profile:img_1", store.getSelectedImageKey())
        assertEquals("profile:store_test_vid", store.getSelectedVideoKey())
        assertEquals("9:16", store.getVideoAspectRatio())
        assertEquals(5, store.getVideoDurationSeconds())

        store.deleteApiKey(profile.id)
        assertEquals("", store.loadApiKey(profile.id))
    }
}
