package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.github.GitHubOAuthManager
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Rose400
import com.example.viewmodel.GeminiKeyUiState
import com.example.viewmodel.GitHubAuthUiState

@Composable
fun GitHubOAuthDialog(
    authState: GitHubAuthUiState,
    geminiKeyState: GeminiKeyUiState,
    savedCustomGitHubClientId: String,
    initialTab: Int = 0,
    onConnectGitHubToken: (String) -> Unit,
    onSaveCustomGitHubClientId: (String) -> Unit,
    onStartBrowserOAuth: () -> Unit,
    onStartDeviceFlow: () -> Unit,
    onCancelDeviceFlow: () -> Unit,
    onRefreshRepos: () -> Unit,
    onDisconnect: () -> Unit,
    onSaveAndTestGeminiKey: (String) -> Unit,
    onClearGeminiKey: () -> Unit,
    onDismiss: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var patInput by remember { mutableStateOf("") }
    var showPat by remember { mutableStateOf(false) }
    var clientIdInput by remember(savedCustomGitHubClientId) { mutableStateOf(savedCustomGitHubClientId) }

    var geminiKeyInput by remember { mutableStateOf("") }
    var showGeminiKey by remember { mutableStateOf(false) }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (authState.deviceChallenge != null) {
                onCancelDeviceFlow()
            }
            onDismiss()
        },
        title = {
            Text(
                text = "Connections & API Keys",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("connections_dialog_tabs")
                ) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("connections_tab_github")
                    ) {
                        Text(if (authState.session != null) "GitHub • On" else "GitHub")
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("connections_tab_gemini")
                    ) {
                        Text(if (geminiKeyState.hasCustomApiKey) "Gemini • Key" else "Gemini AI")
                    }
                }

                if (selectedTab == 0) {
                    // ==================== GITHUB CONNECTION TAB ====================
                    val session = authState.session
                    if (session != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (session.avatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = session.avatarUrl,
                                        contentDescription = "GitHub avatar for ${session.login}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = session.displayName,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Connected",
                                            tint = Emerald400,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = "@${session.login} • Encrypted in Android Keystore",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Synced ${authState.myRepos.size} repositories and ${authState.recentPullRequests.size} recent pull requests.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRefreshRepos,
                                enabled = !authState.isLoadingMyRepos,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync")
                            }
                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("disconnect_github_button")
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, tint = Rose400, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Disconnect", color = Rose400)
                            }
                        }
                    } else {
                        // Direct GitHub Personal Access Token (fastest & works in every APK)
                        Text(
                            text = "Quick Connect with GitHub Token",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Create a GitHub token with repo & read:user scopes to immediately fetch your repositories and pull requests. Stored encrypted in Android Keystore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = {
                                openExternalUrl("https://github.com/settings/tokens/new?scopes=repo,read:user&description=DiffCraft+Android")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_create_github_token_button")
                        ) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create Token on GitHub")
                        }

                        OutlinedTextField(
                            value = patInput,
                            onValueChange = { patInput = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_pat_input"),
                            singleLine = true,
                            label = { Text("GitHub Personal Access Token") },
                            placeholder = { Text("ghp_... or github_pat_...") },
                            visualTransformation = if (showPat) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPat = !showPat }) {
                                    Icon(
                                        imageVector = if (showPat) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showPat) "Hide token" else "Show token"
                                    )
                                }
                            }
                        )

                        Button(
                            onClick = { onConnectGitHubToken(patInput) },
                            enabled = !authState.isConnecting && patInput.trim().length >= 10,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("connect_github_pat_button")
                        ) {
                            if (authState.isConnecting && authState.deviceChallenge == null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Verifying Token...")
                            } else {
                                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connect GitHub Token")
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                        // GitHub OAuth2 Section (Device Flow & Browser PKCE)
                        Text(
                            text = "Or Connect via GitHub OAuth2",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        val challenge = authState.deviceChallenge
                        if (challenge != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "ENTER THIS CODE ON GITHUB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Emerald400
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = challenge.userCode,
                                            style = MaterialTheme.typography.headlineSmall.merge(CodeTextStyle),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(challenge.userCode))
                                                onCopiedNotice("Device code ${challenge.userCode} copied")
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copy device code",
                                                tint = Cyan400
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(challenge.userCode))
                                            openExternalUrl(challenge.verificationUri)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("open_github_device_verification_button")
                                    ) {
                                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Copy & Open GitHub")
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Waiting for GitHub approval...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            if (!authState.oauthConfigured) {
                                OutlinedTextField(
                                    value = clientIdInput,
                                    onValueChange = { clientIdInput = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("github_oauth_client_id_input"),
                                    singleLine = true,
                                    label = { Text("GitHub OAuth Client ID (optional)") },
                                    placeholder = { Text("Ov23li... (Callback: ${GitHubOAuthManager.REDIRECT_URI})") }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { openExternalUrl("https://github.com/settings/developers") },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("GitHub Apps")
                                    }
                                    Button(
                                        onClick = {
                                            onSaveCustomGitHubClientId(clientIdInput)
                                            onCopiedNotice("Saved GitHub OAuth Client ID")
                                        },
                                        enabled = clientIdInput.trim().length >= 8,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Save ID")
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    if (clientIdInput.isNotBlank() && !authState.oauthConfigured) {
                                        onSaveCustomGitHubClientId(clientIdInput)
                                    }
                                    onStartDeviceFlow()
                                },
                                enabled = !authState.isConnecting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("github_oauth_device_button")
                            ) {
                                Icon(Icons.Filled.Devices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connect via OAuth Device Flow")
                            }

                            OutlinedButton(
                                onClick = {
                                    if (clientIdInput.isNotBlank() && !authState.oauthConfigured) {
                                        onSaveCustomGitHubClientId(clientIdInput)
                                    }
                                    onStartBrowserOAuth()
                                },
                                enabled = !authState.isConnecting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("github_oauth_browser_button")
                            ) {
                                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sign in via Browser (PKCE)")
                            }
                        }
                    }

                    if (!authState.authError.isNullOrBlank()) {
                        ErrorCalloutCard(message = authState.authError)
                    }
                } else {
                    // ==================== GEMINI AI KEY TAB ====================
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(
                            1.dp,
                            if (geminiKeyState.hasCustomApiKey) Emerald400.copy(alpha = 0.5f)
                            else Cyan400.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (geminiKeyState.hasCustomApiKey) Emerald400 else Cyan400,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (geminiKeyState.hasCustomApiKey) {
                                        "Personal Gemini Key Active (${geminiKeyState.maskedKeyPreview})"
                                    } else {
                                        "Built-in Firebase AI Logic (Free Tier)"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (geminiKeyState.hasCustomApiKey) {
                                    "Your API key is encrypted with Android Keystore and sent directly to Gemini for PR summaries, security audits, and performance tips."
                                } else {
                                    "Works automatically in AI Studio builds. If running a standalone APK from GitHub Actions, enter your own free Gemini API key below."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { openExternalUrl("https://aistudio.google.com/apikey") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_get_gemini_key_button")
                    ) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Get Free Gemini API Key")
                    }

                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input"),
                        singleLine = true,
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIzaSy...") },
                        visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                Icon(
                                    imageVector = if (showGeminiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showGeminiKey) "Hide API key" else "Show API key"
                                )
                            }
                        }
                    )

                    Button(
                        onClick = { onSaveAndTestGeminiKey(geminiKeyInput) },
                        enabled = !geminiKeyState.isTesting && geminiKeyInput.trim().length >= 12,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_test_gemini_key_button")
                    ) {
                        if (geminiKeyState.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing Gemini Key...")
                        } else {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save & Test Gemini Key")
                        }
                    }

                    if (geminiKeyState.hasCustomApiKey) {
                        OutlinedButton(
                            onClick = {
                                geminiKeyInput = ""
                                onClearGeminiKey()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_gemini_key_button")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = Rose400, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Remove Key (Use Built-in Firebase AI)", color = Rose400)
                        }
                    }

                    if (!geminiKeyState.statusMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = geminiKeyState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = Emerald400,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (!geminiKeyState.errorMessage.isNullOrBlank()) {
                        ErrorCalloutCard(message = geminiKeyState.errorMessage)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (authState.deviceChallenge != null) onCancelDeviceFlow()
                    onDismiss()
                }
            ) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun ErrorCalloutCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        border = BorderStroke(1.dp, Rose400.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = "Connection error",
                tint = Rose400,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
