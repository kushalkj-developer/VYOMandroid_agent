package com.example.chatspace.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

enum class CodeLanguage(val label: String) {
    KOTLIN("Kotlin"),
    PYTHON("Python"),
    JAVASCRIPT("JS/TS"),
    JSON("JSON"),
    XML("XML/HTML"),
    MARKDOWN("Markdown"),
    SHELL("Shell"),
    PLAIN("Plain Text"),
    ;

    companion object {
        fun fromPath(path: String): CodeLanguage {
            val ext = path.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "kt", "kts", "java" -> KOTLIN
                "py" -> PYTHON
                "js", "jsx", "ts", "tsx", "mjs" -> JAVASCRIPT
                "json", "jsonl" -> JSON
                "xml", "html", "svg" -> XML
                "md", "markdown" -> MARKDOWN
                "sh", "bash", "zsh", "env", "properties", "toml", "yaml", "yml" -> SHELL
                else -> PLAIN
            }
        }
    }
}

/**
 * Pure Kotlin regex-based VS Code Dark+ syntax highlighter returning an [AnnotatedString].
 * Safe on empty or large files (clips coloring above 80k chars to keep scroll at 60 FPS).
 */
object CodeSyntaxHighlighter {
    private val ColorDefault = Color(0xFFD4D4D4)
    private val ColorKeyword = Color(0xFFC586C0)
    private val ColorDeclaration = Color(0xFF569CD6)
    private val ColorType = Color(0xFF4EC9B0)
    private val ColorString = Color(0xFFCE9178)
    private val ColorComment = Color(0xFF6A9955)
    private val ColorNumber = Color(0xFFB5CEA8)
    private val ColorAnnotation = Color(0xFFDCDCAA)
    private val ColorJsonKey = Color(0xFF9CDCFE)

    private val KOTLIN_KEYWORDS = setOf(
        "package", "import", "class", "interface", "object", "enum", "data", "sealed",
        "fun", "val", "var", "const", "lateinit", "private", "public", "internal", "protected",
        "override", "open", "abstract", "suspend", "inline", "return", "if", "else", "when",
        "for", "while", "do", "try", "catch", "finally", "throw", "true", "false", "null",
        "this", "super", "is", "in", "as", "by", "companion", "init", "it",
    )

    private val PYTHON_KEYWORDS = setOf(
        "def", "class", "import", "from", "as", "return", "if", "elif", "else", "for",
        "while", "break", "continue", "try", "except", "finally", "raise", "with", "yield",
        "lambda", "pass", "async", "await", "True", "False", "None", "and", "or", "not", "in", "is",
    )

    private val JS_KEYWORDS = setOf(
        "import", "export", "from", "default", "const", "let", "var", "function", "return",
        "async", "await", "class", "extends", "implements", "interface", "type", "if", "else",
        "switch", "case", "for", "while", "try", "catch", "throw", "new", "true", "false", "null", "undefined",
    )

    private val SHELL_KEYWORDS = setOf(
        "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac",
        "function", "export", "local", "echo", "cd", "ls", "mkdir", "rm", "cp", "mv", "cat",
        "grep", "exit", "return", "true", "false",
    )

    private val TOKEN_REGEX = Regex(
        pattern = """(//[^\n]*|#[^\n]*|/\*[\s\S]*?\*/|<!--[\s\S]*?-->|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|@[A-Za-z_][A-Za-z0-9_]*|\b\d+(?:\.\d+)?[fFLuU]?\b|\b[A-Za-z_][A-Za-z0-9_]*\b)""",
    )

    private val JSON_KEY_REGEX = Regex(""""((?:\\.|[^"\\])*)"\s*:""")

    fun highlight(code: String, language: CodeLanguage): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        if (language == CodeLanguage.PLAIN || code.length > 80_000) {
            return AnnotatedString(code, spanStyle = SpanStyle(color = ColorDefault))
        }
        return buildAnnotatedString {
            append(code)
            addStyle(SpanStyle(color = ColorDefault), 0, code.length)

            val keywords = when (language) {
                CodeLanguage.KOTLIN -> KOTLIN_KEYWORDS
                CodeLanguage.PYTHON -> PYTHON_KEYWORDS
                CodeLanguage.JAVASCRIPT -> JS_KEYWORDS
                CodeLanguage.SHELL -> SHELL_KEYWORDS
                else -> emptySet()
            }

            if (language == CodeLanguage.JSON) {
                TOKEN_REGEX.findAll(code).forEach { m ->
                    val v = m.value
                    val style = when {
                        v.startsWith("\"") -> SpanStyle(color = ColorString)
                        v == "true" || v == "false" || v == "null" -> SpanStyle(color = ColorDeclaration, fontWeight = FontWeight.Medium)
                        v[0].isDigit() -> SpanStyle(color = ColorNumber)
                        else -> null
                    }
                    if (style != null) addStyle(style, m.range.first, m.range.last + 1)
                }
                JSON_KEY_REGEX.findAll(code).forEach { m ->
                    val endQuote = code.indexOf('"', m.range.first + 1)
                    if (endQuote > m.range.first) {
                        addStyle(SpanStyle(color = ColorJsonKey), m.range.first, endQuote + 1)
                    }
                }
                return@buildAnnotatedString
            }

            TOKEN_REGEX.findAll(code).forEach { m ->
                val v = m.value
                val style = when {
                    v.startsWith("//") || v.startsWith("/*") || v.startsWith("<!--") ||
                        (v.startsWith("#") && (language == CodeLanguage.PYTHON || language == CodeLanguage.SHELL)) -> {
                        SpanStyle(color = ColorComment)
                    }
                    v.startsWith("\"") || v.startsWith("'") -> SpanStyle(color = ColorString)
                    v.startsWith("@") -> SpanStyle(color = ColorAnnotation)
                    v[0].isDigit() -> SpanStyle(color = ColorNumber)
                    v in keywords -> {
                        val isDecl = v == "fun" || v == "val" || v == "var" || v == "class" ||
                            v == "interface" || v == "object" || v == "def" || v == "const" || v == "let" || v == "function"
                        SpanStyle(
                            color = if (isDecl) ColorDeclaration else ColorKeyword,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    v[0].isUpperCase() && v.any { it.isLowerCase() } -> SpanStyle(color = ColorType)
                    else -> null
                }
                if (style != null) {
                    addStyle(style, m.range.first, m.range.last + 1)
                }
            }
        }
    }
}
