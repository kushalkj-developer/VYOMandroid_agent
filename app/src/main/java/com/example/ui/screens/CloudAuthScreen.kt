package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.R
import com.example.firebase.GoogleSignInButton
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.authenticateWithEmail
import com.example.firebase.sendPasswordReset
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

@Composable
fun CloudAuthScreen(
    onAuthSuccess: () -> Unit,
    firebaseReady: Boolean = true,
    onContinueOffline: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalOrbPalette.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var checkingSession by remember { mutableStateOf(firebaseReady) }
    var errorMessage by remember {
        mutableStateOf<String?>(
            if (firebaseReady) null else context.getString(R.string.auth_firebase_unavailable),
        )
    }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var isCreateAccount by rememberSaveable { mutableStateOf(false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var isEmailLoading by remember { mutableStateOf(false) }
    var isResetLoading by remember { mutableStateOf(false) }
    var resetStatusMessage by remember { mutableStateOf<String?>(null) }
    var showCreateAccountHint by remember { mutableStateOf(false) }

    val submitEmailAuth: () -> Unit = {
        if (!isEmailLoading && !isResetLoading) {
            isEmailLoading = true
            errorMessage = null
            resetStatusMessage = null
            showCreateAccountHint = false
            authenticateWithEmail(
                context = context,
                email = email,
                password = password,
                isCreateAccount = isCreateAccount,
                onAuthSuccess = {
                    isEmailLoading = false
                    errorMessage = null
                    showCreateAccountHint = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isEmailLoading = false
                    errorMessage = msg
                },
                scope = scope,
                onInvalidCredential = {
                    showCreateAccountHint = true
                },
            )
        }
    }

    val submitPasswordReset: () -> Unit = {
        if (!isEmailLoading && !isResetLoading) {
            isResetLoading = true
            errorMessage = null
            resetStatusMessage = null
            showCreateAccountHint = false
            sendPasswordReset(
                context = context,
                email = email,
                onSuccess = { sentEmail ->
                    isResetLoading = false
                    resetStatusMessage = context.getString(R.string.auth_reset_sent, sentEmail)
                },
                onError = { msg ->
                    isResetLoading = false
                    errorMessage = msg
                },
                scope = scope,
            )
        }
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

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.primary,
        unfocusedBorderColor = BorderSubtle,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = TextMuted,
        focusedTextColor = Color.White,
        unfocusedTextColor = TextBody,
        cursorColor = palette.accent,
        focusedContainerColor = VoidBlack.copy(alpha = 0.6f),
        unfocusedContainerColor = VoidBlack.copy(alpha = 0.45f),
    )

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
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
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(palette.primary.copy(alpha = 0.16f))
                            .border(1.dp, palette.primary.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(28.dp),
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                isCreateAccount = false
                                errorMessage = if (firebaseReady) null else errorMessage
                                resetStatusMessage = null
                                showCreateAccountHint = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (!isCreateAccount) palette.primary else BorderSubtle,
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (!isCreateAccount) palette.primary.copy(alpha = 0.16f) else MutedDark,
                                contentColor = if (!isCreateAccount) palette.accent else TextMuted,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("auth_mode_sign_in_chip"),
                        ) {
                            Text(
                                text = stringResource(R.string.auth_tab_sign_in),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                isCreateAccount = true
                                errorMessage = if (firebaseReady) null else errorMessage
                                resetStatusMessage = null
                                showCreateAccountHint = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isCreateAccount) palette.primary else BorderSubtle,
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isCreateAccount) palette.primary.copy(alpha = 0.16f) else MutedDark,
                                contentColor = if (isCreateAccount) palette.accent else TextMuted,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("auth_mode_create_chip"),
                        ) {
                            Text(
                                text = stringResource(R.string.auth_tab_create_account),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text(stringResource(R.string.auth_email_label)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Email,
                                contentDescription = null,
                                tint = palette.accent,
                            )
                        },
                        singleLine = true,
                        enabled = firebaseReady && !isEmailLoading && !isResetLoading,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_email_input"),
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.auth_password_label)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = palette.accent,
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.testTag("auth_password_visibility_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (passwordVisible) R.string.auth_cd_hide_password
                                        else R.string.auth_cd_show_password,
                                    ),
                                    tint = TextMuted,
                                )
                            }
                        },
                        singleLine = true,
                        enabled = firebaseReady && !isEmailLoading && !isResetLoading,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (firebaseReady) submitEmailAuth()
                            },
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_password_input"),
                    )

                    if (!isCreateAccount) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                onClick = submitPasswordReset,
                                enabled = firebaseReady && !isEmailLoading && !isResetLoading,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("auth_forgot_password_button"),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isResetLoading) R.string.auth_sending_reset
                                        else R.string.auth_forgot_password,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.accent,
                                )
                            }
                        }
                    }

                    Button(
                        onClick = submitEmailAuth,
                        enabled = firebaseReady && !isEmailLoading && !isResetLoading,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = VoidBlack,
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("email_auth_submit_button"),
                    ) {
                        if (isEmailLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = VoidBlack,
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.auth_signing_in).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.4.sp,
                                ),
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    if (isCreateAccount) R.string.auth_email_submit_create
                                    else R.string.auth_email_submit_sign_in,
                                ).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.4.sp,
                                ),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = BorderSubtle.copy(alpha = 0.7f),
                        )
                        Text(
                            text = stringResource(R.string.auth_or_divider),
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = TextMuted,
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = BorderSubtle.copy(alpha = 0.7f),
                        )
                    }

                    GoogleSignInButton(
                        onAuthSuccess = {
                            errorMessage = null
                            resetStatusMessage = null
                            showCreateAccountHint = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            errorMessage = msg
                        },
                        enabled = firebaseReady && !isEmailLoading && !isResetLoading,
                    )

                    if (!resetStatusMessage.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.primary.copy(alpha = 0.14f))
                                .border(1.dp, palette.accentBorderSoft, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = resetStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("auth_reset_status_text"),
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
                            if (!isCreateAccount && showCreateAccountHint && firebaseReady) {
                                OutlinedButton(
                                    onClick = {
                                        isCreateAccount = true
                                        errorMessage = null
                                        resetStatusMessage = null
                                        showCreateAccountHint = false
                                    },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = palette.primary.copy(alpha = 0.14f),
                                        contentColor = palette.accent,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auth_switch_to_create_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.auth_switch_to_create_hint).uppercase(Locale.US),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.2.sp,
                                        ),
                                    )
                                }
                            }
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
