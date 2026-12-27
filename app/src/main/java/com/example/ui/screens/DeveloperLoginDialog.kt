package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.credentials.CredentialManager
import com.example.R
import com.example.firebase.DeveloperAuthClient
import com.example.firebase.DeveloperLoginResult
import com.example.firebase.DeveloperSession
import com.example.firebase.DeveloperSessionStore
import com.example.firebase.EndpointValidation
import com.example.firebase.onGoogleSignInClicked
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun DeveloperLoginDialog(
    firebaseReady: Boolean,
    defaultHubBaseUrl: String,
    onDeveloperVerified: (DeveloperSession) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalOrbPalette.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Google (Firebase), 1 = Backend Login
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var endpointUrl by remember {
        mutableStateOf(DeveloperSessionStore.loadSavedEndpoint(context, defaultHubBaseUrl))
    }
    var showEndpointField by remember { mutableStateOf(endpointUrl.isBlank()) }
    var isVerifying by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.primary,
        unfocusedBorderColor = BorderSubtle,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = TextMuted,
        cursorColor = palette.primary,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = VoidBlack.copy(alpha = 0.65f),
        unfocusedContainerColor = VoidBlack.copy(alpha = 0.55f),
    )

    Dialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .border(1.dp, palette.primary.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            color = CardDark.copy(alpha = 0.98f),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.dev_login_modal_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                            ),
                            color = Color.White,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isVerifying,
                        modifier = Modifier.testTag("dev_login_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dev_login_close),
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.dev_login_modal_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )

                // Segmented mode selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(VoidBlack.copy(alpha = 0.7f))
                        .border(1.dp, BorderSubtle.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val tabs = listOf(
                        stringResource(R.string.dev_login_tab_google),
                        stringResource(R.string.dev_login_tab_backend),
                    )
                    tabs.forEachIndexed { index, label ->
                        val active = selectedTab == index
                        Surface(
                            onClick = {
                                if (!isVerifying) {
                                    selectedTab = index
                                    errorMessage = null
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) palette.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(if (index == 0) "dev_login_tab_google" else "dev_login_tab_backend"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = label.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    color = if (active) VoidBlack else TextBody,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = selectedTab == 0,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.dev_login_google_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                        Button(
                            onClick = {
                                errorMessage = null
                                isVerifying = true
                                val existingUser = if (firebaseReady) {
                                    try {
                                        Firebase.auth.currentUser
                                    } catch (_: Exception) {
                                        null
                                    }
                                } else {
                                    null
                                }
                                if (existingUser != null) {
                                    scope.launch {
                                        val res = DeveloperAuthClient.checkFirestoreDeveloperRole(
                                            context = context,
                                            uid = existingUser.uid,
                                            email = existingUser.email,
                                        )
                                        isVerifying = false
                                        when (res) {
                                            is DeveloperLoginResult.Success -> {
                                                DeveloperSessionStore.setSession(res.session)
                                                onDeveloperVerified(res.session)
                                            }
                                            is DeveloperLoginResult.UnauthorizedRole -> errorMessage = res.message
                                            is DeveloperLoginResult.NetworkError -> errorMessage = res.message
                                            else -> errorMessage = "Unable to verify developer role."
                                        }
                                    }
                                } else {
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            val signedIn = try {
                                                Firebase.auth.currentUser
                                            } catch (_: Exception) {
                                                null
                                            }
                                            if (signedIn == null) {
                                                isVerifying = false
                                                errorMessage = "Google Sign-In did not return a user session."
                                                return@onGoogleSignInClicked
                                            }
                                            scope.launch {
                                                val res = DeveloperAuthClient.checkFirestoreDeveloperRole(
                                                    context = context,
                                                    uid = signedIn.uid,
                                                    email = signedIn.email,
                                                )
                                                isVerifying = false
                                                when (res) {
                                                    is DeveloperLoginResult.Success -> {
                                                        DeveloperSessionStore.setSession(res.session)
                                                        onDeveloperVerified(res.session)
                                                    }
                                                    is DeveloperLoginResult.UnauthorizedRole -> errorMessage = res.message
                                                    is DeveloperLoginResult.NetworkError -> errorMessage = res.message
                                                    else -> errorMessage = "Unable to verify developer role."
                                                }
                                            }
                                        },
                                        onAuthError = { msg ->
                                            isVerifying = false
                                            errorMessage = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = { isVerifying = false },
                                    )
                                }
                            },
                            enabled = firebaseReady && !isVerifying,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = VoidBlack,
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("dev_login_google_verify_button"),
                        ) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = VoidBlack,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.dev_login_verifying).uppercase(Locale.US))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.dev_login_verify_google_btn).uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                    ),
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = selectedTab == 1,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text(stringResource(R.string.dev_login_username_label)) },
                            singleLine = true,
                            enabled = !isVerifying,
                            colors = textFieldColors,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_login_username_input"),
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.dev_login_password_label)) },
                            singleLine = true,
                            enabled = !isVerifying,
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.testTag("dev_login_password_toggle"),
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = stringResource(
                                            if (passwordVisible) R.string.dev_login_hide_password
                                            else R.string.dev_login_show_password,
                                        ),
                                        tint = TextMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            colors = textFieldColors,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_login_password_input"),
                        )

                        TextButton(
                            onClick = { showEndpointField = !showEndpointField },
                            modifier = Modifier
                                .align(Alignment.Start)
                                .heightIn(min = 48.dp)
                                .testTag("dev_login_endpoint_toggle"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.dev_login_endpoint_toggle),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = palette.accent,
                            )
                        }

                        AnimatedVisibility(visible = showEndpointField) {
                            OutlinedTextField(
                                value = endpointUrl,
                                onValueChange = { endpointUrl = it },
                                label = { Text(stringResource(R.string.dev_login_endpoint_label)) },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.dev_login_endpoint_hint),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    )
                                },
                                singleLine = true,
                                enabled = !isVerifying,
                                colors = textFieldColors,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dev_login_endpoint_input"),
                            )
                        }

                        Button(
                            onClick = {
                                errorMessage = null
                                val submittedUser = username
                                val submittedPassword = password
                                // Wipe password from Compose state immediately before network round-trip.
                                password = ""
                                val validation = DeveloperAuthClient.validateEndpointUrl(endpointUrl)
                                if (validation is EndpointValidation.Invalid) {
                                    showEndpointField = true
                                    errorMessage = validation.reason
                                    return@Button
                                }
                                val validUrl = (validation as EndpointValidation.Valid).normalizedUrl
                                DeveloperSessionStore.saveEndpoint(context, validUrl)
                                isVerifying = true
                                scope.launch {
                                    val result = DeveloperAuthClient.verifyWithBackend(
                                        endpointUrl = validUrl,
                                        username = submittedUser,
                                        password = submittedPassword,
                                    )
                                    isVerifying = false
                                    when (result) {
                                        is DeveloperLoginResult.Success -> {
                                            DeveloperSessionStore.setSession(result.session)
                                            onDeveloperVerified(result.session)
                                        }
                                        is DeveloperLoginResult.InvalidCredentials -> errorMessage = result.message
                                        is DeveloperLoginResult.RateLimited -> errorMessage = result.message
                                        is DeveloperLoginResult.NotConfigured -> {
                                            showEndpointField = true
                                            errorMessage = result.message
                                        }
                                        is DeveloperLoginResult.UnauthorizedRole -> errorMessage = result.message
                                        is DeveloperLoginResult.NetworkError -> errorMessage = result.message
                                    }
                                }
                            },
                            enabled = !isVerifying && username.isNotBlank() && password.isNotEmpty(),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = VoidBlack,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("dev_login_submit_button"),
                        ) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = VoidBlack,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.dev_login_verifying).uppercase(Locale.US))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.dev_login_submit_btn).uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DestructiveRed.copy(alpha = 0.12f))
                            .border(1.dp, DestructiveRed.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = DestructiveRed,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("dev_login_error_text"),
                        )
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isVerifying,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = TextBody,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dev_login_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.dev_login_close).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                        ),
                    )
                }
            }
        }
    }
}
