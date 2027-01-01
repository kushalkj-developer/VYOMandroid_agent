package com.example.dualstorage

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.launch

private val CloudVerifiedGreen = Color(0xFF4ADE80)

@Composable
fun UserFirebaseSetupScreen(
    initialConfig: UserFirebaseConfig?,
    isCurrentlyActive: Boolean,
    onBack: () -> Unit,
    onVerifiedAndActivated: suspend (UserFirebaseConfig) -> Unit,
    onDisconnect: suspend () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val palette = LocalOrbPalette.current

    var guideExpanded by remember { mutableStateOf(initialConfig == null) }
    var useStrictUserRules by remember { mutableStateOf(true) }
    var copiedBanner by remember { mutableStateOf(false) }

    var projectId by remember { mutableStateOf(initialConfig?.projectId.orEmpty()) }
    var appId by remember { mutableStateOf(initialConfig?.appId.orEmpty()) }
    var apiKey by remember { mutableStateOf(initialConfig?.apiKey.orEmpty()) }
    var showApiKey by remember { mutableStateOf(false) }

    var authEmail by remember { mutableStateOf(initialConfig?.userEmail.orEmpty()) }
    var authPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var createAccountMode by remember { mutableStateOf(true) }

    var signedInEmail by remember {
        mutableStateOf(UserFirebaseManager.getSecondaryAuth(context)?.currentUser?.email)
    }

    var isBusy by remember { mutableStateOf(false) }
    var statusSuccess by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }

    val activeRules = if (useStrictUserRules) {
        UserFirebaseManager.COPYABLE_ISOLATED_RULES
    } else {
        UserFirebaseManager.COPYABLE_SPARK_RULES
    }

    fun buildConfig(): UserFirebaseConfig = UserFirebaseConfig(
        projectId = projectId.trim(),
        appId = appId.trim(),
        apiKey = apiKey.trim(),
        userEmail = signedInEmail ?: authEmail.trim(),
    )

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("user_fb_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Connect Your Firebase",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Text(
                            text = "Free Spark plan cloud sync (text & metadata only)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }

                // Inline 3-Step Spark Setup Guide
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardDark.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { guideExpanded = !guideExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "3-Step Free Spark Setup Guide",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.accent,
                            )
                            Icon(
                                imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (guideExpanded) "Collapse guide" else "Expand guide",
                                tint = palette.accent,
                            )
                        }

                        AnimatedVisibility(visible = guideExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                GuideStepRow(
                                    step = "1",
                                    text = "Create a free Spark project in Firebase Console, enable Firestore Database, and turn on Email/Password under Authentication > Sign-in method.",
                                )
                                GuideStepRow(
                                    step = "2",
                                    text = "Open Firestore Database > Rules, paste the snippet below, and click Publish:",
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { useStrictUserRules = false },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = "Simple Auth Rule",
                                            color = if (!useStrictUserRules) palette.accent else TextMuted,
                                            fontWeight = if (!useStrictUserRules) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                    TextButton(
                                        onClick = { useStrictUserRules = true },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = "Strict Per-User Rule",
                                            color = if (useStrictUserRules) palette.accent else TextMuted,
                                            fontWeight = if (useStrictUserRules) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = VoidBlack.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = activeRules,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                            ),
                                            color = Color(0xFFE2E8F0),
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(activeRules))
                                                copiedBanner = true
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("copy_firestore_rules_btn"),
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(if (copiedBanner) "Copied Firestore Rules!" else "Copy Firestore Rules")
                                        }
                                    }
                                }

                                GuideStepRow(
                                    step = "3",
                                    text = "Copy Project ID, App ID, and API Key from Project Settings > Your Apps (Web or Android config) and paste them below.",
                                )
                            }
                        }
                    }
                }

                // 3-Field Config Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardDark.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Your Firebase Config (Stored Encrypted)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        OutlinedTextField(
                            value = projectId,
                            onValueChange = { projectId = it; statusError = null },
                            label = { Text("Project ID") },
                            placeholder = { Text("my-vyom-spark-12345") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("user_fb_project_id_input"),
                        )
                        OutlinedTextField(
                            value = appId,
                            onValueChange = { appId = it; statusError = null },
                            label = { Text("App ID") },
                            placeholder = { Text("1:123456:android:... or web appId") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("user_fb_app_id_input"),
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it; statusError = null },
                            label = { Text("API Key") },
                            placeholder = { Text("AIzaSy...") },
                            singleLine = true,
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.accent) },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("user_fb_api_key_input"),
                        )
                    }
                }

                // Secondary Firebase Email/Password Auth Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardDark.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, if (signedInEmail != null) CloudVerifiedGreen.copy(alpha = 0.5f) else BorderSubtle),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "One-Time Login (Your Firebase)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                            if (signedInEmail != null) {
                                Text(
                                    text = "SIGNED IN",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = CloudVerifiedGreen,
                                )
                            }
                        }

                        if (signedInEmail != null) {
                            Text(
                                text = "Authenticated as $signedInEmail on secondary app \"user_firebase\". Your session persists automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CloudVerifiedGreen,
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = { createAccountMode = true; statusError = null },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = "Create Account",
                                        color = if (createAccountMode) palette.accent else TextMuted,
                                        fontWeight = if (createAccountMode) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                                TextButton(
                                    onClick = { createAccountMode = false; statusError = null },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = "Sign In",
                                        color = if (!createAccountMode) palette.accent else TextMuted,
                                        fontWeight = if (!createAccountMode) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = authEmail,
                                onValueChange = { authEmail = it; statusError = null },
                                label = { Text("Email") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth().testTag("user_fb_email_input"),
                            )
                            OutlinedTextField(
                                value = authPassword,
                                onValueChange = { authPassword = it; statusError = null },
                                label = { Text("Password (6+ chars)") },
                                singleLine = true,
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPassword) "Hide password" else "Show password",
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("user_fb_password_input"),
                            )

                            OutlinedButton(
                                onClick = {
                                    val cfg = buildConfig()
                                    if (!cfg.isComplete) {
                                        statusError = "Fill in Project ID, App ID, and API Key above first."
                                        return@OutlinedButton
                                    }
                                    scope.launch {
                                        isBusy = true
                                        statusError = null
                                        statusSuccess = null
                                        when (
                                            val res = UserFirebaseManager.signInOrCreateAccount(
                                                context = context,
                                                config = cfg,
                                                email = authEmail,
                                                password = authPassword,
                                                createAccount = createAccountMode,
                                            )
                                        ) {
                                            is UserFirebaseAuthResult.Success -> {
                                                signedInEmail = res.email
                                                authPassword = ""
                                                statusSuccess = "Signed in to your Firebase as ${res.email}. Now tap Test & Verify!"
                                            }
                                            is UserFirebaseAuthResult.Failure -> {
                                                statusError = res.message
                                            }
                                        }
                                        isBusy = false
                                    }
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("user_fb_auth_btn"),
                            ) {
                                Text(if (createAccountMode) "Create Account on Your Firebase" else "Sign In to Your Firebase")
                            }
                        }
                    }
                }

                // Feedback banners
                statusSuccess?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CloudVerifiedGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CloudVerifiedGreen.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CloudVerifiedGreen, modifier = Modifier.size(18.dp))
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = CloudVerifiedGreen)
                        }
                    }
                }
                statusError?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DestructiveRed.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = DestructiveRed, modifier = Modifier.size(18.dp))
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = DestructiveRed)
                        }
                    }
                }

                // Primary Test & Verify button (activates Cloud Mode ONLY on success)
                Button(
                    onClick = {
                        val cfg = buildConfig()
                        if (!cfg.isComplete) {
                            statusError = "Enter Project ID, App ID, and API Key first."
                            return@Button
                        }
                        scope.launch {
                            isBusy = true
                            statusError = null
                            statusSuccess = null
                            when (val res = UserFirebaseManager.verifyHealthCheck(context, cfg)) {
                                is HealthCheckResult.Passed -> {
                                    val verified = cfg.copy(
                                        userEmail = signedInEmail ?: authEmail.trim(),
                                        lastVerifiedMs = res.verifiedAtMs,
                                    )
                                    onVerifiedAndActivated(verified)
                                    statusSuccess = "Verified (${res.latencyMs}ms)! Cloud Mode is now active."
                                }
                                is HealthCheckResult.Failed -> {
                                    statusError = res.message
                                }
                            }
                            isBusy = false
                        }
                    },
                    enabled = !isBusy && signedInEmail != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .heightIn(min = 52.dp)
                        .testTag("user_fb_test_verify_btn"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VoidBlack)
                        Spacer(Modifier.width(8.dp))
                        Text("Verifying…", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Test & Verify → Activate Cloud Mode", fontWeight = FontWeight.Bold)
                    }
                }

                // Safe disconnect button
                if (isCurrentlyActive || signedInEmail != null) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isBusy = true
                                statusError = null
                                statusSuccess = null
                                onDisconnect()
                                signedInEmail = null
                                isBusy = false
                                statusSuccess = "Disconnected your Firebase safely. Switched to Local Device Database."
                            }
                        },
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DestructiveRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .heightIn(min = 48.dp)
                            .testTag("user_fb_disconnect_btn"),
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Disconnect & Switch to Local DB")
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideStepRow(step: String, text: String) {
    val palette = LocalOrbPalette.current
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = palette.primary.copy(alpha = 0.2f),
        ) {
            Text(
                text = step,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = palette.accent,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = TextBody,
            modifier = Modifier.weight(1f),
        )
    }
}
