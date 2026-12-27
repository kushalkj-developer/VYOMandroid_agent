package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.R
import com.example.firebase.GoogleSignInButton
import com.example.firebase.attemptAutoSignIn
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

import com.example.firebase.DeveloperSession

@Composable
fun CloudAuthScreen(
    onAuthSuccess: () -> Unit,
    firebaseReady: Boolean = true,
    defaultHubBaseUrl: String = "",
    onDeveloperAuthSuccess: (DeveloperSession) -> Unit = {},
    onContinueOffline: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalOrbPalette.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var showDeveloperDialog by remember { mutableStateOf(false) }
    var checkingSession by remember { mutableStateOf(firebaseReady) }
    var errorMessage by remember {
        mutableStateOf<String?>(
            if (firebaseReady) null else context.getString(R.string.auth_firebase_unavailable),
        )
    }

    LaunchedEffect(firebaseReady) {
        if (!firebaseReady) {
            checkingSession = false
            errorMessage = context.getString(R.string.auth_firebase_unavailable)
        } else {
            errorMessage = null
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    checkingSession = false
                    onAuthSuccess()
                },
                onUnauthenticated = {
                    checkingSession = false
                },
                scope = scope,
            )
        }
    }

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top dual sign-in bar: Developer Login right next to Google Sign-In
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .testTag("auth_top_button_bar"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            errorMessage = null
                            showDeveloperDialog = true
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.2.dp, palette.primary.copy(alpha = 0.72f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardDark.copy(alpha = 0.9f),
                            contentColor = palette.accent,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("developer_login_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.dev_login_button).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    GoogleSignInButton(
                        onAuthSuccess = {
                            errorMessage = null
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            errorMessage = msg
                        },
                        enabled = firebaseReady,
                        modifier = Modifier.weight(1f),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(CardDark.copy(alpha = 0.92f))
                            .border(1.dp, palette.primary.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(palette.primary.copy(alpha = 0.16f))
                            .border(1.dp, palette.primary.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(30.dp),
                        )
                    }

                    Text(
                        text = stringResource(R.string.auth_title),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )

                    Text(
                        text = stringResource(R.string.auth_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                    )

                    Text(
                        text = stringResource(R.string.auth_method_badge).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.1.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = palette.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.primary.copy(alpha = 0.14f))
                            .border(1.dp, palette.accentBorderSoft, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )

                    if (checkingSession) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = palette.primary,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(R.string.auth_checking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.accent,
                            )
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(DestructiveRed.copy(alpha = 0.12f))
                                .border(1.dp, DestructiveRed.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = DestructiveRed,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("auth_error_text"),
                            )
                            if (!firebaseReady) {
                                OutlinedButton(
                                    onClick = onContinueOffline,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = VoidBlack.copy(alpha = 0.55f),
                                        contentColor = palette.accent,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auth_continue_offline_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.auth_continue_offline_btn).uppercase(Locale.US),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.2.sp,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VoidBlack.copy(alpha = 0.55f))
                            .border(1.dp, BorderSubtle.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.cloud_privacy_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody.copy(alpha = 0.8f),
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = stringResource(
                            R.string.app_version_footer,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        ),
                        color = palette.accent.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_version_footer"),
                    )
                }
            }
            }
        }
    }

    if (showDeveloperDialog) {
        DeveloperLoginDialog(
            firebaseReady = firebaseReady,
            defaultHubBaseUrl = defaultHubBaseUrl,
            onDeveloperVerified = { session ->
                showDeveloperDialog = false
                errorMessage = null
                onDeveloperAuthSuccess(session)
            },
            onDismiss = { showDeveloperDialog = false },
        )
    }
}
