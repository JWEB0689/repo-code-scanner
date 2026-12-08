package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.github.GitHubOAuthManager
import com.example.data.github.GitHubRepository
import com.example.data.github.SecureTokenStore
import com.example.data.repository.FirestoreRepository
import com.example.ui.components.GitHubOAuthDialog
import com.example.ui.components.ReviewFixSheet
import com.example.ui.screens.AnalyzeScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PullRequestsScreen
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
    DASHBOARD("Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    PULL_REQUESTS("PRs", Icons.Filled.CallMerge, Icons.Outlined.CallMerge),
    ANALYZE("Analyze", Icons.Filled.Code, Icons.Outlined.Code),
    SECURITY("Security", Icons.Filled.Security, Icons.Outlined.Security),
    CHAT("AI Chat", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(
    currentUser: FirebaseUser?,
    pendingOAuthCallbackUri: Uri?,
    onOAuthCallbackConsumed: () -> Unit,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onSignedOut: () -> Unit
) {
    val uid = currentUser?.uid ?: "local_device_user"
    val viewModel: DiffCraftViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val secureTokenStore = SecureTokenStore(app)
                // Zero-trust rule: only access Firestore when authenticated via Google Sign-In
                val firestoreRepo = if (currentUser != null) {
                    runCatching {
                        val databaseId = app.getString(R.string.firestore_database_id)
                        FirestoreRepository(FirebaseFirestore.getInstance(databaseId))
                    }.getOrNull()
                } else {
                    null
                }
                DiffCraftViewModel(
                    firestoreRepository = firestoreRepo,
                    gitHubRepository = GitHubRepository(),
                    gitHubOAuthManager = GitHubOAuthManager(
                        customClientIdProvider = { secureTokenStore.loadCustomGitHubClientId(uid) }
                    ),
                    secureTokenStore = secureTokenStore,
                    geminiService = GeminiCodeReviewService(
                        userGeminiApiKeyProvider = { secureTokenStore.loadGeminiApiKey(uid) }
                    ),
                    currentUserId = uid
                )
            }
        }
    )

    val analyzerState by viewModel.analyzerState.collectAsStateWithLifecycle()
    val gitHubAuthState by viewModel.gitHubAuthState.collectAsStateWithLifecycle()
    val geminiKeyState by viewModel.geminiKeyState.collectAsStateWithLifecycle()
    val reviewFixState by viewModel.reviewFixState.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val reviewsState by viewModel.reviewsState.collectAsStateWithLifecycle()
    val trackedReposState by viewModel.trackedReposState.collectAsStateWithLifecycle()
    val chatMessagesState by viewModel.chatMessagesState.collectAsStateWithLifecycle()

    val reviews = (reviewsState as? UiState.Success)?.data.orEmpty()
    val trackedRepos = (trackedReposState as? UiState.Success)?.data.orEmpty()
    val chatMessages = (chatMessagesState as? UiState.Success)?.data.orEmpty()

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showHistoryScreen by rememberSaveable { mutableStateOf(false) }
    var showGitHubOAuthDialog by remember { mutableStateOf(false) }
    var connectionsDialogInitialTab by remember { mutableIntStateOf(0) }

    fun openConnectionsDialog(tab: Int = 0) {
        connectionsDialogInitialTab = tab
        showGitHubOAuthDialog = true
    }

    BackHandler(enabled = showHistoryScreen) {
        showHistoryScreen = false
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Forward deep-link GitHub OAuth2 callback URI (diffcraft://oauth/github) to ViewModel
    LaunchedEffect(pendingOAuthCallbackUri) {
        if (pendingOAuthCallbackUri != null) {
            viewModel.handleGitHubOAuthCallback(pendingOAuthCallbackUri)
            onOAuthCallbackConsumed()
        }
    }

    if (showGitHubOAuthDialog) {
        GitHubOAuthDialog(
            authState = gitHubAuthState,
            geminiKeyState = geminiKeyState,
            savedCustomGitHubClientId = viewModel.getSavedCustomGitHubClientId(),
            initialTab = connectionsDialogInitialTab,
            onConnectGitHubToken = viewModel::connectGitHubWithPersonalToken,
            onSaveCustomGitHubClientId = viewModel::saveCustomGitHubClientId,
            onStartBrowserOAuth = {
                viewModel.buildBrowserOAuthUri().onSuccess { authUri ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, authUri))
                    }.onFailure { e ->
                        scope.launch {
                            snackbarHostState.showSnackbar("Unable to open browser: ${e.localizedMessage}")
                        }
                    }
                }
            },
            onStartDeviceFlow = viewModel::startGitHubDeviceFlow,
            onCancelDeviceFlow = viewModel::cancelDeviceFlow,
            onRefreshRepos = viewModel::refreshAuthenticatedGitHubWorkspace,
            onDisconnect = {
                viewModel.disconnectGitHub()
                scope.launch { snackbarHostState.showSnackbar("GitHub account disconnected") }
            },
            onSaveAndTestGeminiKey = viewModel::saveAndTestGeminiApiKey,
            onClearGeminiKey = {
                viewModel.clearGeminiApiKey()
                scope.launch { snackbarHostState.showSnackbar("Custom Gemini API key removed") }
            },
            onDismiss = { showGitHubOAuthDialog = false },
            onCopiedNotice = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    if (reviewFixState.isSheetVisible) {
        ReviewFixSheet(
            state = reviewFixState,
            onDismiss = viewModel::dismissFixSheet,
            onRegenerate = viewModel::regenerateFixForActiveReview,
            onToggleFileSelected = viewModel::toggleFixFileSelection,
            onCommitMessageChange = viewModel::updateFixCommitMessage,
            onCommitToGitHub = viewModel::commitSelectedFixesToGitHub,
            onOpenGitHubConnect = {
                viewModel.dismissFixSheet()
                openConnectionsDialog(0)
            },
            onCopiedNotice = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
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
                            val workspaceSubtitle = buildString {
                                append(
                                    gitHubAuthState.session?.let { "GitHub @${it.login}" }
                                        ?: currentUser?.email
                                        ?: currentUser?.displayName
                                        ?: "Local Mode · API Keys"
                                )
                                if (geminiKeyState.hasCustomApiKey) {
                                    append(" · Gemini Key")
                                }
                            }
                            Text(
                                text = workspaceSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showHistoryScreen = !showHistoryScreen },
                            modifier = Modifier.testTag("top_bar_history_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "Review history",
                                tint = if (showHistoryScreen) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { openConnectionsDialog(0) },
                            modifier = Modifier.testTag("connections_keys_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VpnKey,
                                contentDescription = "Connections and API keys",
                                tint = if (gitHubAuthState.session != null || geminiKeyState.hasCustomApiKey) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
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
                                if (currentUser != null) {
                                    viewModel.disconnectGitHub()
                                    signOut(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onSignOutComplete = onSignedOut
                                    )
                                } else {
                                    onSignedOut()
                                }
                            },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = if (currentUser != null) {
                                    Icons.AutoMirrored.Filled.Logout
                                } else {
                                    Icons.AutoMirrored.Filled.Login
                                },
                                contentDescription = if (currentUser != null) "Sign out" else "Sign in with Google"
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
                            val selected = !showHistoryScreen && selectedTabIndex == idx
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    showHistoryScreen = false
                                    selectedTabIndex = idx
                                },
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
                            val selected = !showHistoryScreen && selectedTabIndex == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    showHistoryScreen = false
                                    selectedTabIndex = idx
                                },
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
                    if (showHistoryScreen) {
                        HistoryScreen(
                            reviews = reviews,
                            trackedRepos = trackedRepos,
                            onToggleBookmark = viewModel::toggleBookmark,
                            onUpdateNotes = viewModel::updateReviewNotes,
                            onDeleteReview = viewModel::deleteReview,
                            onOpenInAnalyzer = { record ->
                                viewModel.loadReviewIntoWorkspace(record)
                                showHistoryScreen = false
                                selectedTabIndex = MainTab.DASHBOARD.ordinal
                            },
                            onBrowseTrackedRepo = { fullName ->
                                viewModel.inspectGitHubTarget(fullName)
                                showHistoryScreen = false
                                selectedTabIndex = MainTab.ANALYZE.ordinal
                            },
                            onDeleteTrackedRepo = viewModel::deleteTrackedRepo
                        )
                    } else when (MainTab.entries[selectedTabIndex.coerceIn(0, MainTab.entries.lastIndex)]) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            analyzerState = analyzerState,
                            gitHubAuthState = gitHubAuthState,
                            geminiKeyState = geminiKeyState,
                            reviews = reviews,
                            onSelectReview = viewModel::loadReviewIntoWorkspace,
                            onOpenAnalyzer = { selectedTabIndex = MainTab.ANALYZE.ordinal },
                            onRunSampleAudit = {
                                viewModel.loadVulnerableSampleDiff()
                                viewModel.analyzeCustomDiff()
                            },
                            onFixReview = { rec -> viewModel.openFixSheetForActiveReview(rec) },
                            isGeneratingFix = reviewFixState.isGenerating,
                            onVerifyWithSearch = viewModel::verifyActiveReviewWithGoogleSearch,
                            onOpenSecurityLab = { selectedTabIndex = MainTab.SECURITY.ordinal },
                            onOpenChat = { selectedTabIndex = MainTab.CHAT.ordinal },
                            onOpenGitHubConnect = { openConnectionsDialog(0) },
                            onOpenGeminiKeySetup = { openConnectionsDialog(1) },
                            onCopiedNotice = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )

                        MainTab.PULL_REQUESTS -> PullRequestsScreen(
                            gitHubAuthState = gitHubAuthState,
                            isAnalyzingPr = analyzerState.isFetchingGitHub || analyzerState.isAnalyzingAi,
                            onOpenGitHubOAuth = { openConnectionsDialog(0) },
                            onRefreshWorkspace = viewModel::refreshAuthenticatedGitHubWorkspace,
                            onRefreshRecentPrs = viewModel::refreshRecentPullRequests,
                            onSelectStateFilter = viewModel::setPrStateFilter,
                            onSelectRepoFilter = viewModel::setPrRepoFilter,
                            onSearchQueryChange = viewModel::updatePrSearchQuery,
                            onReviewPullRequest = { pr ->
                                viewModel.selectOpenPr(pr)
                                selectedTabIndex = MainTab.DASHBOARD.ordinal
                            },
                            onOpenManualAnalyzer = { selectedTabIndex = MainTab.ANALYZE.ordinal }
                        )

                        MainTab.ANALYZE -> AnalyzeScreen(
                            state = analyzerState,
                            gitHubAuthState = gitHubAuthState,
                            trackedRepos = trackedRepos,
                            onOpenGitHubOAuth = { openConnectionsDialog(0) },
                            onRefreshMyGitHub = viewModel::refreshAuthenticatedGitHubWorkspace,
                            onGitHubInputChange = viewModel::updateGitHubInput,
                            onInspectGitHub = viewModel::inspectGitHubTarget,
                            onSelectOpenPr = viewModel::selectOpenPr,
                            onTrackCurrentRepo = viewModel::trackBrowsedRepository,
                            onCustomTitleChange = viewModel::updateCustomDiffTitle,
                            onCustomDiffChange = viewModel::updateCustomDiffText,
                            onAnalyzeCustomDiff = viewModel::analyzeCustomDiff,
                            onStaticScanOnly = viewModel::runStaticScanOnlyOnCustomDiff,
                            onLoadSampleDiff = viewModel::loadVulnerableSampleDiff,
                            isGeneratingFix = reviewFixState.isGenerating,
                            onFixReview = { viewModel.openFixSheetForActiveReview() },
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
                    }
                }
            }
        }
    }
}
