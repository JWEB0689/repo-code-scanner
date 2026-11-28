package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.signOut
import com.example.data.ai.GeminiCodeReviewService
import com.example.data.github.GitHubRepository
import com.example.data.repository.FirestoreRepository
import com.example.ui.screens.AnalyzeScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SecurityLabScreen
import com.example.viewmodel.DiffCraftViewModel
import com.example.viewmodel.UiState
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    ANALYZE("Analyze", Icons.Filled.Code, Icons.Outlined.Code),
    SECURITY("Security", Icons.Filled.Security, Icons.Outlined.Security),
    CHAT("AI Chat", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat),
    HISTORY("History", Icons.Filled.History, Icons.Outlined.History)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(
    currentUser: FirebaseUser,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onSignedOut: () -> Unit
) {
    val uid = currentUser.uid
    val viewModel: DiffCraftViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                DiffCraftViewModel(
                    firestoreRepository = FirestoreRepository(db),
                    gitHubRepository = GitHubRepository(),
                    geminiService = GeminiCodeReviewService(),
                    currentUserId = uid
                )
            }
        }
    )

    val analyzerState by viewModel.analyzerState.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val reviewsState by viewModel.reviewsState.collectAsStateWithLifecycle()
    val trackedReposState by viewModel.trackedReposState.collectAsStateWithLifecycle()
    val chatMessagesState by viewModel.chatMessagesState.collectAsStateWithLifecycle()
    val gitHubToken by viewModel.gitHubToken.collectAsStateWithLifecycle()

    val reviews = (reviewsState as? UiState.Success)?.data.orEmpty()
    val trackedRepos = (trackedReposState as? UiState.Success)?.data.orEmpty()
    val chatMessages = (chatMessagesState as? UiState.Success)?.data.orEmpty()

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showTokenDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    if (showTokenDialog) {
        GitHubTokenDialog(
            currentToken = gitHubToken,
            onDismiss = { showTokenDialog = false },
            onSave = { token ->
                viewModel.updateGitHubToken(token)
                showTokenDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (token.isBlank()) "GitHub token cleared (using public API)"
                        else "Session GitHub token saved in memory"
                    )
                }
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "DiffCraft",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = currentUser.email ?: currentUser.displayName ?: "Authenticated Workspace",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showTokenDialog = true },
                            modifier = Modifier.testTag("github_token_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = "Configure GitHub Personal Access Token",
                                tint = if (gitHubToken.isNotBlank()) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("toggle_theme_button")
                        ) {
                            Icon(
                                imageVector = if (isDarkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = "Switch color theme"
                            )
                        }
                        IconButton(
                            onClick = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onSignedOut
                                )
                            },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        MainTab.entries.forEachIndexed { idx, tab ->
                            val selected = selectedTabIndex == idx
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTabIndex = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        Spacer(modifier = Modifier.height(12.dp))
                        MainTab.entries.forEachIndexed { idx, tab ->
                            val selected = selectedTabIndex == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTabIndex = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (MainTab.entries[selectedTabIndex]) {
                        MainTab.ANALYZE -> AnalyzeScreen(
                            state = analyzerState,
                            trackedRepos = trackedRepos,
                            onGitHubInputChange = viewModel::updateGitHubInput,
                            onInspectGitHub = viewModel::inspectGitHubTarget,
                            onSelectOpenPr = viewModel::selectOpenPr,
                            onTrackCurrentRepo = viewModel::trackBrowsedRepository,
                            onCustomTitleChange = viewModel::updateCustomDiffTitle,
                            onCustomDiffChange = viewModel::updateCustomDiffText,
                            onAnalyzeCustomDiff = viewModel::analyzeCustomDiff,
                            onStaticScanOnly = viewModel::runStaticScanOnlyOnCustomDiff,
                            onLoadSampleDiff = viewModel::loadVulnerableSampleDiff,
                            onVerifyWithSearch = viewModel::verifyActiveReviewWithGoogleSearch,
                            onOpenInChat = { selectedTabIndex = MainTab.CHAT.ordinal },
                            onCopiedNotice = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )

                        MainTab.SECURITY -> SecurityLabScreen(
                            reviews = reviews,
                            onQuickScanNavigate = { selectedTabIndex = MainTab.ANALYZE.ordinal }
                        )

                        MainTab.CHAT -> {
                            val activeTitle = analyzerState.activeReview?.let {
                                if (it.prNumber > 0) "${it.repoFullName} #${it.prNumber}" else it.title
                            }
                            ChatScreen(
                                messages = chatMessages,
                                chatState = chatState,
                                activeContextTitle = activeTitle,
                                onSendMessage = viewModel::sendChatMessage,
                                onClearHistory = viewModel::clearChatHistory
                            )
                        }

                        MainTab.HISTORY -> HistoryScreen(
                            reviews = reviews,
                            trackedRepos = trackedRepos,
                            onToggleBookmark = viewModel::toggleBookmark,
                            onUpdateNotes = viewModel::updateReviewNotes,
                            onDeleteReview = viewModel::deleteReview,
                            onOpenInAnalyzer = { record ->
                                viewModel.loadReviewIntoWorkspace(record)
                                selectedTabIndex = MainTab.ANALYZE.ordinal
                            },
                            onBrowseTrackedRepo = { fullName ->
                                viewModel.inspectGitHubTarget(fullName)
                                selectedTabIndex = MainTab.ANALYZE.ordinal
                            },
                            onDeleteTrackedRepo = viewModel::deleteTrackedRepo
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GitHubTokenDialog(
    currentToken: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var draft by remember(currentToken) { mutableStateOf(currentToken) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GitHub Personal Access Token") },
        text = {
            Column {
                Text(
                    text = "Optional: Provide a read-only GitHub token to raise API rate limits (5,000 req/hr) or inspect private repositories. Kept strictly in memory for this session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("GitHub PAT (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
