package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.system.ConsoleArchiveCodec
import com.example.system.ConsoleArchiveStore
import com.example.system.ConsoleCategory
import com.example.system.ConsoleEntryKind
import com.example.system.ConsoleTextMetrics
import com.example.voice.PipelineIntent
import com.example.voice.ZioRequestPipeline
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConsoleUnlimitedVaultTest {

    @Test
    fun `file backed vault saves 450kb blob without truncation and keeps index tiny`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ConsoleArchiveStore(context)
        store.clearAllBlobs()

        val hugeContent = buildString {
            repeat(5_000) { idx ->
                append("Line $idx: Z.I.O Unlimited Text Vault verifies lossless streaming storage without 1MB IPC crashes.\n")
            }
        }
        assertTrue("Expected > 400KB test payload", hugeContent.toByteArray(Charsets.UTF_8).size > 400_000)

        val entryId = store.saveUnlimitedText(
            branchId = null,
            title = "Massive 450KB Spec",
            category = ConsoleCategory.NOTE,
            content = hugeContent,
            sourceLabel = "Manual Paste",
        )

        val blobFile = store.getBlobFile(entryId)
        assertTrue(blobFile.exists())
        assertTrue(blobFile.length() > 400_000L)

        // Index JSON must stay tiny (preview only, no full 450KB body inline)
        val indexFile = File(context.filesDir, "jarvis_console_archive.json")
        assertTrue(indexFile.exists())
        assertTrue("Index JSON should stay lightweight (<10KB)", indexFile.length() < 10_000L)

        // Metadata flag for Firestore size guard
        val branches = store.load()
        val entry = branches.flatMap { it.entries }.first { it.id == entryId }
        assertTrue(entry.localOnlyLargeBlob)
        assertEquals(ConsoleCategory.NOTE, entry.category)
        assertEquals(ConsoleEntryKind.NOTE, entry.kind)
        assertEquals(hugeContent.length, entry.charCount)
        assertTrue(entry.previewSnippet.length <= ConsoleTextMetrics.PREVIEW_MAX_CHARS + 2)

        // Chunked reader reassembles exact content without truncation
        val chunks = store.readEntryChunks(entryId, chunkSizeChars = 4_000)
        assertTrue("Expected many chunks for 450KB doc", chunks.size > 50)
        assertEquals(hugeContent, chunks.joinToString(""))

        // Append streams directly to the blob file
        val appendix = "APPENDIX_MARKER_OMEGA_999"
        val updated = store.appendUnlimitedText(entryId, appendix, separator = "\n\n")
        assertNotNull(updated)
        assertTrue(store.readFullText(entryId).endsWith(appendix))

        // Streaming full-text search finds needle at the very end of the 450KB blob
        val matches = store.searchBranchesStreaming(store.load(), "APPENDIX_MARKER_OMEGA_999", ConsoleEntryKind.NOTE)
        assertEquals(1, matches.size)
        assertEquals(entryId, matches.first().entries.first().id)

        val wrongFilter = store.searchBranchesStreaming(store.load(), "APPENDIX_MARKER_OMEGA_999", ConsoleEntryKind.VOICE_INPUT)
        assertTrue(wrongFilter.isEmpty())

        // Safe copy chunks stay under Gboard/WhatsApp limits (~18,000 chars)
        val safeParts = ConsoleTextMetrics.splitIntoChunks(store.readFullText(entryId), ConsoleTextMetrics.SAFE_COPY_CHUNK_CHARS)
        assertTrue(safeParts.size > 10)
        assertTrue(safeParts.all { it.length <= ConsoleTextMetrics.SAFE_COPY_CHUNK_CHARS + 2 })

        // Export writes valid .txt and .md files
        val txtExport = store.writeEntryExportFile("Massive Spec", entryId, "txt")
        val mdExport = store.writeEntryExportFile("Massive Spec", entryId, "md")
        assertTrue(txtExport.exists() && txtExport.length() == blobFile.length())
        assertTrue(mdExport.exists() && mdExport.readText().startsWith("# Massive Spec"))

        // Deleting entry cleans up blob file
        store.deleteEntryBlob(entryId)
        assertFalse(blobFile.exists())
        store.clearAllBlobs()
    }

    @Test
    fun `stream import handles code files and find in text locates matches across chunks`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ConsoleArchiveStore(context)
        store.clearAllBlobs()

        val code = (1..200).joinToString("\n\n") { i ->
            "fun helperFunction$i(): String = \"value_$i\""
        }
        val entryId = store.saveUnlimitedStream(
            title = "Helpers.kt",
            category = ConsoleCategory.NOTE,
            inputStream = ByteArrayInputStream(code.toByteArray(Charsets.UTF_8)),
            sourceLabel = "File Import",
        )
        val chunks = store.readEntryChunks(entryId, chunkSizeChars = 1_500)
        val positions = ConsoleTextMetrics.findMatchesInChunks(chunks, "helperFunction199")
        assertEquals(1, positions.size)

        store.deleteEntryBlob(entryId)
        store.clearAllBlobs()
    }

    @Test
    fun `voice shortcuts route save clipboard to console ahead of save clipboard to notes`() {
        assertEquals(
            LocalDeviceCommand.SaveClipboardToConsole,
            VoiceDeviceCommandHandler.parse("save clipboard to console"),
        )
        assertEquals(
            LocalDeviceCommand.SaveClipboardToConsole,
            VoiceDeviceCommandHandler.parse("paste to console"),
        )
        assertEquals(
            LocalDeviceCommand.SaveClipboardToNotes,
            VoiceDeviceCommandHandler.parse("save clipboard to notes"),
        )
        val intent = ZioRequestPipeline.parseInputIntent("save clipboard to console", emptyList())
        assertTrue(intent is PipelineIntent.FastLocalCommand)
        assertEquals(
            LocalDeviceCommand.SaveClipboardToConsole,
            (intent as PipelineIntent.FastLocalCommand).command,
        )
    }

    @Test
    fun `index json encoding omits massive inline body when blobFileName is present`() {
        val hugeText = "A".repeat(500_000)
        val entry = com.example.system.ConsoleEntry(
            id = "big_1",
            kind = ConsoleEntryKind.NOTE,
            text = hugeText,
            blobFileName = "big_1.txt",
        )
        val branch = com.example.system.ConsoleBranch(title = "Huge Doc", entries = listOf(entry))
        val indexJson = ConsoleArchiveCodec.encodeIndexJson(listOf(branch))
        assertTrue("Index JSON must be tiny", indexJson.length < 1_000)
        val decoded = ConsoleArchiveCodec.decodeJson(indexJson).first().entries.first()
        assertEquals("big_1.txt", decoded.blobFileName)
        assertEquals(500_000, decoded.charCount)
        assertTrue(decoded.localOnlyLargeBlob)
    }
}
