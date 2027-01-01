package com.example.chatspace.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.chatspace.media.MediaModelOption
import com.example.chatspace.media.VideoJobProgress
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatThread
import com.example.ui.theme.LocalOrbPalette

@Composable
fun ImageStudioScreen(
    options: List<MediaModelOption>,
    selectedOption: MediaModelOption?,
    threads: List<ChatThread>,
    isGenerating: Boolean,
    onSelectOption: (String) -> Unit,
    onGenerateImage: (String) -> Unit,
    onOpenModelsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val context = LocalContext.current
    var promptDraft by remember { mutableStateOf("") }
    val generatedImages = remember(threads) {
        threads.flatMap { it.messages }
            .flatMap { msg ->
                msg.attachments
                    .filter { it.kind == AttachmentKind.IMAGE }
                    .map { att -> att to msg.text }
            }
            .reversed()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ChatMinimalColors.Canvas)
            .testTag("image_studio_screen"),
    ) {
        MediaGenerationOptionsBar(
            isVideoMode = false,
            options = options,
            selectedOption = selectedOption,
            aspectRatio = "1:1",
            durationSeconds = 0,
            onSelectOption = onSelectOption,
            onSelectAspectRatio = {},
            onSelectDuration = {},
            onOpenModelsSettings = onOpenModelsSettings,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        if (generatedImages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, tint = palette.accent, modifier = Modifier.size(44.dp))
                    Text("Image Studio", style = MaterialTheme.typography.headlineSmall, color = ChatMinimalColors.TextPrimary)
                    Text(
                        text = "Generate images directly to Pictures/VYOM using your dedicated Image API profile or image-enabled provider.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatMinimalColors.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(generatedImages, key = { it.first.id }) { (att, caption) ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ChatMinimalColors.SurfaceElevated,
                        border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!LocalInspectionMode.current) {
                                AsyncImage(
                                    model = Uri.parse(att.uriString),
                                    contentDescription = att.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(Uri.parse(att.uriString), att.mimeType.ifBlank { "image/*" })
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(intent)
                                            }
                                        },
                                )
                            }
                            Text(att.displayName, style = MaterialTheme.typography.labelLarge, color = ChatMinimalColors.TextPrimary)
                            if (caption.isNotBlank()) {
                                Text(caption, style = MaterialTheme.typography.bodySmall, color = ChatMinimalColors.TextMuted)
                            }
                        }
                    }
                }
            }
        }

        StudioPromptPillBar(
            placeholder = "Describe the image to create…",
            draft = promptDraft,
            busy = isGenerating,
            testTagPrefix = "image_studio",
            onDraftChange = { promptDraft = it },
            onSubmit = {
                val p = promptDraft.trim()
                if (p.isNotEmpty()) {
                    onGenerateImage(p)
                    promptDraft = ""
                }
            },
        )
    }
}

@Composable
fun VideoStudioScreen(
    options: List<MediaModelOption>,
    selectedOption: MediaModelOption?,
    aspectRatio: String,
    durationSeconds: Int,
    videoJobProgress: VideoJobProgress,
    threads: List<ChatThread>,
    onSelectOption: (String) -> Unit,
    onSelectAspectRatio: (String) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onGenerateVideo: (String) -> Unit,
    onCancelVideo: () -> Unit,
    onOpenModelsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    var promptDraft by remember { mutableStateOf("") }
    val generatedVideos = remember(threads) {
        threads.flatMap { it.messages }
            .flatMap { msg ->
                msg.attachments.filter { it.kind == AttachmentKind.VIDEO }
            }
            .reversed()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ChatMinimalColors.Canvas)
            .testTag("video_studio_screen"),
    ) {
        MediaGenerationOptionsBar(
            isVideoMode = true,
            options = options,
            selectedOption = selectedOption,
            aspectRatio = aspectRatio,
            durationSeconds = durationSeconds,
            onSelectOption = onSelectOption,
            onSelectAspectRatio = onSelectAspectRatio,
            onSelectDuration = onSelectDuration,
            onOpenModelsSettings = onOpenModelsSettings,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        VideoJobProgressBanner(
            progress = videoJobProgress,
            onCancel = onCancelVideo,
        )

        if (generatedVideos.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, tint = palette.accent, modifier = Modifier.size(44.dp))
                    Text("Video Studio", style = MaterialTheme.typography.headlineSmall, color = ChatMinimalColors.TextPrimary)
                    Text(
                        text = "Generate Veo / Gemini REST videos saved directly to Movies/VYOM without interrupting your text chats.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatMinimalColors.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(generatedVideos, key = { it.id }) { att ->
                    VideoAttachmentCard(attachment = att)
                }
            }
        }

        StudioPromptPillBar(
            placeholder = "Describe the video scene…",
            draft = promptDraft,
            busy = videoJobProgress.isRunning,
            testTagPrefix = "video_studio",
            onDraftChange = { promptDraft = it },
            onSubmit = {
                val p = promptDraft.trim()
                if (p.isNotEmpty()) {
                    onGenerateVideo(p)
                    promptDraft = ""
                }
            },
        )
    }
}

@Composable
private fun StudioPromptPillBar(
    placeholder: String,
    draft: String,
    busy: Boolean,
    testTagPrefix: String,
    onDraftChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val canSend = draft.isNotBlank() && !busy
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = ChatMinimalColors.PillSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = ChatMinimalColors.TextMuted)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ChatMinimalColors.TextPrimary),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${testTagPrefix}_prompt_input"),
                )
            }
            IconButton(
                onClick = onSubmit,
                enabled = canSend,
                modifier = Modifier.testTag("${testTagPrefix}_generate_btn"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (canSend) ChatMinimalColors.WhiteActionBg else ChatMinimalColors.PillIconBg,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Generate",
                                tint = if (canSend) ChatMinimalColors.WhiteActionFg else ChatMinimalColors.TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
