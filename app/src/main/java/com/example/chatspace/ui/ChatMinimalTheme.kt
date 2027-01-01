package com.example.chatspace.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.MonoFontFamily

val ChatEditorialSerif = FontFamily(
    Font(R.font.lora, FontWeight.Normal),
    Font(R.font.lora, FontWeight.Medium),
    Font(R.font.lora, FontWeight.SemiBold),
    Font(R.font.lora, FontWeight.Bold),
)

val ChatUiSans = BodyFontFamily
val ChatCodeMono = MonoFontFamily

object ChatMinimalColors {
    val Canvas = Color(0xFF141413)
    val Drawer = Color(0xFF181817)
    val SurfaceElevated = Color(0xFF1E1E1C)
    val PillSurface = Color(0xFF222220)
    val PillIconBg = Color(0xFF2F2F2C)
    val Hairline = Color(0xFF2B2B28)
    val TextPrimary = Color(0xFFF3F2EE)
    val TextSecondary = Color(0xFFB7B5AE)
    val TextMuted = Color(0xFF8C8A82)
    val WhiteActionBg = Color(0xFFFFFFFF)
    val WhiteActionFg = Color(0xFF141413)

    // VS Code Dark+ inspired tokens for Code IDE
    val IdeCanvas = Color(0xFF121316)
    val IdePanel = Color(0xFF18191D)
    val IdeTabActive = Color(0xFF1F222A)
    val IdeGutter = Color(0xFF5A6372)
    val IdeSelection = Color(0xFF264F78)
}

private val ChatCleanTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = ChatEditorialSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = ChatEditorialSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = ChatEditorialSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = ChatUiSans,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.sp,
    ),
)

@Composable
fun ChatSpaceMinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            background = ChatMinimalColors.Canvas,
            surface = ChatMinimalColors.Drawer,
            surfaceVariant = ChatMinimalColors.PillSurface,
            onBackground = ChatMinimalColors.TextPrimary,
            onSurface = ChatMinimalColors.TextPrimary,
            onSurfaceVariant = ChatMinimalColors.TextSecondary,
            outline = ChatMinimalColors.Hairline,
        ),
        typography = ChatCleanTypography,
        content = content,
    )
}
