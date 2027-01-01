package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.chatspace.ChatSpaceViewModel
import com.example.chatspace.editor.CodeLanguage
import com.example.chatspace.editor.CodeSyntaxHighlighter
import com.example.chatspace.editor.CodeWorkspaceManager
import com.example.chatspace.media.ComposerMediaMode
import com.example.chatspace.model.ChatSpaceSection
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VsCodeEditorAndSpacesTest {

    @Test
    fun syntaxHighlighter_preservesLengthAndEmitsTokenSpans() {
        val kotlinCode = """
            package demo
            // greeting
            @Composable
            fun hello(name: String): Int {
                val msg = "Hi"
                return 42
            }
        """.trimIndent()
        val highlightedKt = CodeSyntaxHighlighter.highlight(kotlinCode, CodeLanguage.KOTLIN)
        assertEquals(kotlinCode.length, highlightedKt.text.length)
        assertTrue(highlightedKt.spanStyles.size >= 5)

        val jsonCode = """{"model":"test","enabled":true,"count":3}"""
        val highlightedJson = CodeSyntaxHighlighter.highlight(jsonCode, CodeLanguage.JSON)
        assertEquals(jsonCode.length, highlightedJson.text.length)
        assertTrue(highlightedJson.spanStyles.size >= 4)
    }

    @Test
    fun workspaceManager_crudAndTraversalProtection() {
        val root = createTempDirectory("vyom_ide_test").toFile()
        try {
            val created = CodeWorkspaceManager.createFile(root, "src/App.kt", "fun main() {}")
            assertTrue(created.isSuccess)
            val tab = created.getOrThrow()
            assertEquals("src/App.kt", tab.relativePath)
            assertEquals(CodeLanguage.KOTLIN, tab.language)
            assertFalse(tab.isDirty)

            val tree = CodeWorkspaceManager.loadTree(root)
            assertTrue(tree.any { it.isDirectory && it.relativePath == "src" })
            assertTrue(tree.any { !it.isDirectory && it.relativePath == "src/App.kt" })

            val saved = CodeWorkspaceManager.saveFile(root, "src/App.kt", "fun main() { println(1) }")
            assertTrue(saved.isSuccess)
            assertEquals("fun main() { println(1) }", File(root, "src/App.kt").readText())

            // Traversal escape must fail cleanly
            val escaped = CodeWorkspaceManager.readFile(root, "../../etc/passwd")
            assertTrue(escaped.isFailure)

            val deleted = CodeWorkspaceManager.deleteFile(root, "src/App.kt")
            assertTrue(deleted.isSuccess)
            assertFalse(File(root, "src/App.kt").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun viewModel_switchesSpacesAndManagesEditorTabs() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = ChatSpaceViewModel(app)
        delay(250)

        assertEquals(ChatSpaceSection.CHATS, vm.uiState.value.activeSection)

        vm.selectChatSpaceSection(ChatSpaceSection.IMAGE_STUDIO)
        assertEquals(ChatSpaceSection.IMAGE_STUDIO, vm.uiState.value.activeSection)
        assertEquals(ComposerMediaMode.IMAGE, vm.uiState.value.composerMediaMode)

        vm.selectChatSpaceSection(ChatSpaceSection.VIDEO_STUDIO)
        assertEquals(ChatSpaceSection.VIDEO_STUDIO, vm.uiState.value.activeSection)
        assertEquals(ComposerMediaMode.VIDEO, vm.uiState.value.composerMediaMode)

        vm.selectChatSpaceSection(ChatSpaceSection.CODE)
        assertEquals(ChatSpaceSection.CODE, vm.uiState.value.activeSection)
        assertEquals(ComposerMediaMode.TEXT, vm.uiState.value.composerMediaMode)

        vm.createWorkspaceFile("hello.py", "print('hi')")
        delay(200)
        val tab = vm.uiState.value.codeEditorState.activeTab
        assertEquals("hello.py", tab?.relativePath)
        assertEquals(CodeLanguage.PYTHON, tab?.language)
        assertFalse(tab?.isDirty ?: true)

        vm.updateActiveEditorDraft("print('updated')")
        assertTrue(vm.uiState.value.codeEditorState.activeTab?.isDirty == true)

        vm.saveActiveEditorFile()
        delay(200)
        assertFalse(vm.uiState.value.codeEditorState.activeTab?.isDirty ?: true)
        assertEquals("print('updated')", vm.uiState.value.codeEditorState.activeTab?.savedContent)

        vm.updateActiveEditorDraft("print('discard')")
        vm.revertActiveEditorFile()
        assertEquals("print('updated')", vm.uiState.value.codeEditorState.activeTab?.draftContent)
        assertFalse(vm.uiState.value.codeEditorState.activeTab?.isDirty ?: true)

        vm.closeEditorTab("hello.py")
        assertNull(vm.uiState.value.codeEditorState.activeTab)

        vm.deleteWorkspaceFile("hello.py")
        delay(200)
        assertFalse(vm.uiState.value.codeEditorState.treeNodes.any { it.relativePath == "hello.py" })
    }
}
