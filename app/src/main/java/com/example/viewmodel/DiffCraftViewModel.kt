package com.example.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.GeminiCodeReviewService
import com.example.data.ai.ReviewFixInputFile
import com.example.data.diff.UnifiedDiffBuilder
import com.example.data.github.DeviceAuthorizationChallenge
import com.example.data.github.GitHubOAuthManager
import com.example.data.github.GitHubOAuthSession
import com.example.data.github.GitHubRepoFileSnapshot
import com.example.data.github.GitHubRepository
import com.example.data.github.GitHubTargetParser
import com.example.data.github.GitHubUserRepoSummary
import com.example.data.github.ParsedGitHubTarget
import com.example.data.github.SecureTokenStore
import com.example.data.model.ChatMessageRecord
import com.example.data.model.CodeReviewRecord
import com.example.data.model.GitHubPrPayload
import com.example.data.model.GitHubPrSummaryItem
import com.example.data.model.GroundingAdvisory
import com.example.data.model.ReviewFixFilePatch
import com.example.data.model.ReviewFixPlan
import com.example.data.model.RiskLevel
import com.example.data.model.SecurityFinding
import com.example.data.model.SecuritySeverity
import com.example.data.model.TrackedRepo
import com.example.data.repository.FirestoreRepository
import com.example.data.security.SecurityScannerEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class PrStateFilter(val apiValue: String, val label: String) {
    ALL("all", "All"),
    OPEN("open", "Open"),
    CLOSED("closed", "Closed")
}

data class GitHubAuthUiState(
    val oauthConfigured: Boolean = false,
    val session: GitHubOAuthSession? = null,
    val isConnecting: Boolean = false,
    val deviceChallenge: DeviceAuthorizationChallenge? = null,
    val isLoadingMyRepos: Boolean = false,
    val myRepos: List<GitHubUserRepoSummary> = emptyList(),
    val myOpenPrs: List<GitHubPrSummaryItem> = emptyList(),
    val recentPullRequests: List<GitHubPrSummaryItem> = emptyList(),
    val isLoadingRecentPrs: Boolean = false,
    val selectedPrStateFilter: PrStateFilter = PrStateFilter.ALL,
    val selectedRepoFilter: String? = null,
    val prSearchQuery: String = "",
    val prFeedError: String? = null,
    val authError: String? = null
)

data class AnalyzerUiState(
    val gitHubInput: String = "",
    val customDiffTitle: String = "",
    val customDiffText: String = "",
    val isFetchingGitHub: Boolean = false,
    val isAnalyzingAi: Boolean = false,
    val isVerifyingSearch: Boolean = false,
    val browsedRepoFullName: String? = null,
    val browsedRepoBranch: String = "main",
    val browsedRepoDescription: String = "",
    val openPrs: List<GitHubPrSummaryItem> = emptyList(),
    val activePrPayload: GitHubPrPayload? = null,
    val activeRawDiff: String = "",
    val quickTldr: String? = null,
    val staticFindings: List<SecurityFinding> = emptyList(),
    val activeReview: CodeReviewRecord? = null,
    val savedReviewId: String? = null,
    val groundingAdvisory: GroundingAdvisory? = null,
    val errorMessage: String? = null,
    val statusBanner: String? = null
)

data class GeminiKeyUiState(
    val hasCustomApiKey: Boolean = false,
    val maskedKeyPreview: String = "",
    val isTesting: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class ChatUiState(
    val isStreaming: Boolean = false,
    val streamingReply: String = "",
    val errorMessage: String? = null
)

data class ReviewFixUiState(
    val isSheetVisible: Boolean = false,
    val isGenerating: Boolean = false,
    val isCommitting: Boolean = false,
    val progressMessage: String? = null,
    val fixPlan: ReviewFixPlan? = null,
    val commitMessage: String = "",
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class DiffCraftViewModel(
    private val firestoreRepository: FirestoreRepository?,
    private val gitHubRepository: GitHubRepository,
    private val gitHubOAuthManager: GitHubOAuthManager,
    private val secureTokenStore: SecureTokenStore,
    private val geminiService: GeminiCodeReviewService,
    private val currentUserId: String
) : ViewModel() {

    private val isCloudSyncEnabled: Boolean = firestoreRepository != null

    private val _localReviews = MutableStateFlow<List<CodeReviewRecord>>(emptyList())
    private val _localTrackedRepos = MutableStateFlow<List<TrackedRepo>>(emptyList())
    private val _localChatMessages = MutableStateFlow<List<ChatMessageRecord>>(emptyList())

    val reviewsState: StateFlow<UiState<List<CodeReviewRecord>>> =
        if (firestoreRepository != null) {
            firestoreRepository.observeReviews(currentUserId)
                .map<List<CodeReviewRecord>, UiState<List<CodeReviewRecord>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing reviews", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to load review history."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        } else {
            _localReviews
                .map<List<CodeReviewRecord>, UiState<List<CodeReviewRecord>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        }

    val trackedReposState: StateFlow<UiState<List<TrackedRepo>>> =
        if (firestoreRepository != null) {
            firestoreRepository.observeTrackedRepos(currentUserId)
                .map<List<TrackedRepo>, UiState<List<TrackedRepo>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing tracked repos", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to load tracked repos."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        } else {
            _localTrackedRepos
                .map<List<TrackedRepo>, UiState<List<TrackedRepo>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        }

    val chatMessagesState: StateFlow<UiState<List<ChatMessageRecord>>> =
        if (firestoreRepository != null) {
            firestoreRepository.observeChatMessages(currentUserId)
                .map<List<ChatMessageRecord>, UiState<List<ChatMessageRecord>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing chat messages", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to load chat history."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        } else {
            _localChatMessages
                .map<List<ChatMessageRecord>, UiState<List<ChatMessageRecord>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        }

    private val _gitHubAuthState = MutableStateFlow(
        GitHubAuthUiState(oauthConfigured = gitHubOAuthManager.isOAuthConfigured())
    )
    val gitHubAuthState: StateFlow<GitHubAuthUiState> = _gitHubAuthState.asStateFlow()

    private val _geminiKeyState = MutableStateFlow(loadInitialGeminiKeyState())
    val geminiKeyState: StateFlow<GeminiKeyUiState> = _geminiKeyState.asStateFlow()

    private val _analyzerState = MutableStateFlow(AnalyzerUiState())
    val analyzerState: StateFlow<AnalyzerUiState> = _analyzerState.asStateFlow()

    private val _chatState = MutableStateFlow(ChatUiState())
    val chatState: StateFlow<ChatUiState> = _chatState.asStateFlow()

    private val _reviewFixState = MutableStateFlow(ReviewFixUiState())
    val reviewFixState: StateFlow<ReviewFixUiState> = _reviewFixState.asStateFlow()

    private var devicePollingJob: Job? = null

    private fun loadInitialGeminiKeyState(): GeminiKeyUiState {
        val saved = secureTokenStore.loadGeminiApiKey(currentUserId)
        return if (!saved.isNullOrBlank()) {
            GeminiKeyUiState(
                hasCustomApiKey = true,
                maskedKeyPreview = maskSecret(saved),
                statusMessage = "Using your encrypted Gemini API key"
            )
        } else {
            GeminiKeyUiState(hasCustomApiKey = false)
        }
    }

    private fun maskSecret(secret: String): String {
        val trimmed = secret.trim()
        if (trimmed.length <= 8) return "••••••••"
        return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
    }

    fun getSavedCustomGitHubClientId(): String =
        secureTokenStore.loadCustomGitHubClientId(currentUserId).orEmpty()

    fun saveCustomGitHubClientId(rawClientId: String) {
        val cleaned = rawClientId.trim()
        secureTokenStore.saveCustomGitHubClientId(currentUserId, cleaned)
        _gitHubAuthState.update {
            it.copy(
                oauthConfigured = gitHubOAuthManager.isOAuthConfigured(),
                authError = null
            )
        }
    }

    fun connectGitHubWithPersonalToken(rawToken: String) {
        val token = rawToken.trim()
        if (token.length < 10) {
            _gitHubAuthState.update {
                it.copy(authError = "Paste a valid GitHub Personal Access Token (ghp_... or github_pat_...).")
            }
            return
        }
        cancelDeviceFlow()
        _gitHubAuthState.update { it.copy(isConnecting = true, authError = null) }
        viewModelScope.launch {
            finalizeGitHubOAuthSession(accessToken = token, scope = "personal_access_token")
        }
    }

    fun saveAndTestGeminiApiKey(rawApiKey: String) {
        val key = rawApiKey.trim()
        if (key.length < 12) {
            _geminiKeyState.update {
                it.copy(errorMessage = "Please paste a valid Gemini API key from Google AI Studio.", statusMessage = null)
            }
            return
        }
        _geminiKeyState.update { it.copy(isTesting = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch {
            val testResult = geminiService.testUserApiKey(key)
            testResult.fold(
                onSuccess = { msg ->
                    secureTokenStore.saveGeminiApiKey(currentUserId, key)
                    _geminiKeyState.update {
                        it.copy(
                            hasCustomApiKey = true,
                            maskedKeyPreview = maskSecret(key),
                            isTesting = false,
                            statusMessage = msg,
                            errorMessage = null
                        )
                    }
                    _analyzerState.update {
                        it.copy(statusBanner = "Gemini API key verified & encrypted on-device.", errorMessage = null)
                    }
                },
                onFailure = { e ->
                    _geminiKeyState.update {
                        it.copy(
                            isTesting = false,
                            errorMessage = e.localizedMessage ?: "API key test failed.",
                            statusMessage = null
                        )
                    }
                }
            )
        }
    }

    fun clearGeminiApiKey() {
        secureTokenStore.clearGeminiApiKey(currentUserId)
        _geminiKeyState.value = GeminiKeyUiState(
            hasCustomApiKey = false,
            statusMessage = "Switched back to built-in Firebase AI (free tier)."
        )
    }

    init {
        restoreSavedGitHubSession()
    }

    private fun currentGitHubAccessToken(): String? =
        _gitHubAuthState.value.session?.accessToken?.takeIf { it.isNotBlank() }

    private fun restoreSavedGitHubSession() {
        val restored = secureTokenStore.loadSession(currentUserId)
        if (restored != null) {
            _gitHubAuthState.update { it.copy(session = restored, authError = null) }
            refreshAuthenticatedGitHubWorkspace()
        }
    }

    fun buildBrowserOAuthUri(): Result<Uri> {
        cancelDeviceFlow()
        _gitHubAuthState.update { it.copy(authError = null) }
        val result = gitHubOAuthManager.createBrowserAuthUri()
        result.onFailure { e ->
            _gitHubAuthState.update { it.copy(authError = e.localizedMessage) }
        }
        return result
    }

    fun handleGitHubOAuthCallback(callbackUri: Uri) {
        _gitHubAuthState.update { it.copy(isConnecting = true, authError = null) }
        viewModelScope.launch {
            val tokenResult = gitHubOAuthManager.completeBrowserAuthCallback(callbackUri)
            tokenResult.fold(
                onSuccess = { (accessToken, scope) ->
                    finalizeGitHubOAuthSession(accessToken, scope)
                },
                onFailure = { e ->
                    _gitHubAuthState.update {
                        it.copy(
                            isConnecting = false,
                            authError = e.localizedMessage ?: "GitHub OAuth callback failed."
                        )
                    }
                }
            )
        }
    }

    fun startGitHubDeviceFlow() {
        cancelDeviceFlow()
        _gitHubAuthState.update {
            it.copy(isConnecting = true, deviceChallenge = null, authError = null)
        }
        devicePollingJob = viewModelScope.launch {
            val challengeResult = gitHubOAuthManager.startDeviceAuthorization()
            challengeResult.fold(
                onSuccess = { challenge ->
                    _gitHubAuthState.update {
                        it.copy(isConnecting = true, deviceChallenge = challenge, authError = null)
                    }
                    val pollResult = gitHubOAuthManager.pollDeviceAuthorization(challenge)
                    pollResult.fold(
                        onSuccess = { (accessToken, scope) ->
                            finalizeGitHubOAuthSession(accessToken, scope)
                        },
                        onFailure = { e ->
                            _gitHubAuthState.update {
                                it.copy(
                                    isConnecting = false,
                                    deviceChallenge = null,
                                    authError = e.localizedMessage ?: "GitHub authorization did not complete."
                                )
                            }
                        }
                    )
                },
                onFailure = { e ->
                    _gitHubAuthState.update {
                        it.copy(
                            isConnecting = false,
                            deviceChallenge = null,
                            authError = e.localizedMessage ?: "Failed to start GitHub Device Flow."
                        )
                    }
                }
            )
        }
    }

    fun cancelDeviceFlow() {
        devicePollingJob?.cancel()
        devicePollingJob = null
        _gitHubAuthState.update { it.copy(isConnecting = false, deviceChallenge = null) }
    }

    private suspend fun finalizeGitHubOAuthSession(accessToken: String, scope: String) {
        val userResult = gitHubRepository.fetchAuthenticatedUser(accessToken)
        userResult.fold(
            onSuccess = { user ->
                val session = GitHubOAuthSession(
                    accessToken = accessToken,
                    login = user.login,
                    displayName = user.name?.takeIf { it.isNotBlank() } ?: user.login,
                    avatarUrl = user.avatarUrl,
                    scope = scope
                )
                secureTokenStore.saveSession(currentUserId, session)
                _gitHubAuthState.update {
                    it.copy(
                        session = session,
                        isConnecting = false,
                        deviceChallenge = null,
                        authError = null
                    )
                }
                _analyzerState.update {
                    it.copy(statusBanner = "Connected to GitHub as @${session.login} via OAuth2.")
                }
                refreshAuthenticatedGitHubWorkspace()
            },
            onFailure = { e ->
                _gitHubAuthState.update {
                    it.copy(
                        isConnecting = false,
                        deviceChallenge = null,
                        authError = e.localizedMessage ?: "Failed to fetch GitHub profile."
                    )
                }
            }
        )
    }

    fun refreshAuthenticatedGitHubWorkspace() {
        val session = _gitHubAuthState.value.session ?: return
        val stateFilter = _gitHubAuthState.value.selectedPrStateFilter
        val repoFilter = _gitHubAuthState.value.selectedRepoFilter
        _gitHubAuthState.update {
            it.copy(
                isLoadingMyRepos = true,
                isLoadingRecentPrs = true,
                authError = null,
                prFeedError = null
            )
        }
        viewModelScope.launch {
            val reposDeferred = async {
                gitHubRepository.listAuthenticatedUserRepositories(session.accessToken)
            }
            val openPrsDeferred = async {
                gitHubRepository.listAuthenticatedUserOpenPullRequests(session.accessToken, session.login)
            }
            val reposResult = reposDeferred.await()
            val openPrsResult = openPrsDeferred.await()

            val repos = reposResult.getOrElse { emptyList() }
            val openPrs = openPrsResult.getOrElse { emptyList() }
            val workspaceErr = reposResult.exceptionOrNull() ?: openPrsResult.exceptionOrNull()

            // Clear repo filter if the previously selected repo is no longer in the synced list
            val effectiveRepoFilter = repoFilter?.takeIf { selected ->
                repos.any { it.fullName.equals(selected, ignoreCase = true) }
            }

            _gitHubAuthState.update {
                it.copy(
                    isLoadingMyRepos = false,
                    myRepos = repos,
                    myOpenPrs = openPrs,
                    selectedRepoFilter = effectiveRepoFilter,
                    authError = workspaceErr?.localizedMessage
                )
            }

            val recentResult = fetchRecentPrsInternal(
                accessToken = session.accessToken,
                login = session.login,
                repos = repos,
                stateFilter = stateFilter,
                repoFilter = effectiveRepoFilter
            )
            recentResult.fold(
                onSuccess = { recentPrs ->
                    _gitHubAuthState.update {
                        it.copy(
                            isLoadingRecentPrs = false,
                            recentPullRequests = recentPrs,
                            prFeedError = null
                        )
                    }
                },
                onFailure = { e ->
                    _gitHubAuthState.update {
                        it.copy(
                            isLoadingRecentPrs = false,
                            prFeedError = e.localizedMessage ?: "Failed to load recent pull requests."
                        )
                    }
                }
            )
        }
    }

    fun refreshRecentPullRequests() {
        val current = _gitHubAuthState.value
        val session = current.session ?: return
        if (current.myRepos.isEmpty()) {
            refreshAuthenticatedGitHubWorkspace()
            return
        }
        _gitHubAuthState.update { it.copy(isLoadingRecentPrs = true, prFeedError = null) }
        viewModelScope.launch {
            val result = fetchRecentPrsInternal(
                accessToken = session.accessToken,
                login = session.login,
                repos = current.myRepos,
                stateFilter = current.selectedPrStateFilter,
                repoFilter = current.selectedRepoFilter
            )
            result.fold(
                onSuccess = { prs ->
                    _gitHubAuthState.update {
                        it.copy(
                            isLoadingRecentPrs = false,
                            recentPullRequests = prs,
                            prFeedError = null
                        )
                    }
                },
                onFailure = { e ->
                    _gitHubAuthState.update {
                        it.copy(
                            isLoadingRecentPrs = false,
                            prFeedError = e.localizedMessage ?: "Unable to fetch recent pull requests."
                        )
                    }
                }
            )
        }
    }

    fun setPrStateFilter(filter: PrStateFilter) {
        if (_gitHubAuthState.value.selectedPrStateFilter == filter) return
        _gitHubAuthState.update { it.copy(selectedPrStateFilter = filter) }
        refreshRecentPullRequests()
    }

    fun setPrRepoFilter(repoFullName: String?) {
        if (_gitHubAuthState.value.selectedRepoFilter == repoFullName) return
        _gitHubAuthState.update { it.copy(selectedRepoFilter = repoFullName) }
        refreshRecentPullRequests()
    }

    fun updatePrSearchQuery(query: String) {
        _gitHubAuthState.update { it.copy(prSearchQuery = query) }
    }

    private suspend fun fetchRecentPrsInternal(
        accessToken: String,
        login: String,
        repos: List<GitHubUserRepoSummary>,
        stateFilter: PrStateFilter,
        repoFilter: String?
    ): Result<List<GitHubPrSummaryItem>> {
        if (!repoFilter.isNullOrBlank()) {
            val parts = repoFilter.split("/")
            if (parts.size == 2) {
                return gitHubRepository.listRecentPullRequestsForRepo(
                    owner = parts[0],
                    repo = parts[1],
                    state = stateFilter.apiValue,
                    accessToken = accessToken
                )
            }
        }
        return gitHubRepository.listRecentPullRequestsFromUserRepos(
            accessToken = accessToken,
            login = login,
            repos = repos,
            state = stateFilter.apiValue
        )
    }

    fun disconnectGitHub() {
        cancelDeviceFlow()
        gitHubOAuthManager.clearPendingAuth()
        secureTokenStore.clearSession(currentUserId)
        _gitHubAuthState.update {
            it.copy(
                session = null,
                isConnecting = false,
                deviceChallenge = null,
                myRepos = emptyList(),
                myOpenPrs = emptyList(),
                recentPullRequests = emptyList(),
                isLoadingRecentPrs = false,
                selectedPrStateFilter = PrStateFilter.ALL,
                selectedRepoFilter = null,
                prSearchQuery = "",
                prFeedError = null,
                authError = null
            )
        }
        _analyzerState.update { it.copy(statusBanner = "Disconnected GitHub OAuth2 account.") }
    }

    fun updateGitHubInput(value: String) {
        _analyzerState.update { it.copy(gitHubInput = value, errorMessage = null) }
    }

    fun updateCustomDiffTitle(value: String) {
        _analyzerState.update { it.copy(customDiffTitle = value, errorMessage = null) }
    }

    fun updateCustomDiffText(value: String) {
        _analyzerState.update { it.copy(customDiffText = value, errorMessage = null) }
    }

    fun inspectGitHubTarget(rawInput: String = _analyzerState.value.gitHubInput) {
        val parsed = GitHubTargetParser.parse(rawInput)
        if (parsed == null) {
            _analyzerState.update {
                it.copy(
                    errorMessage = "Enter a valid GitHub PR URL (github.com/owner/repo/pull/123), shorthand (owner/repo#123), or repository (owner/repo)."
                )
            }
            return
        }

        _analyzerState.update {
            it.copy(
                gitHubInput = rawInput,
                isFetchingGitHub = true,
                errorMessage = null,
                statusBanner = null,
                activeReview = null
            )
        }

        viewModelScope.launch {
            val token = currentGitHubAccessToken()
            when (parsed) {
                is ParsedGitHubTarget.Repository -> {
                    val repoDeferred = async {
                        gitHubRepository.fetchRepositoryInfo(parsed.owner, parsed.repo, token)
                    }
                    val prsDeferred = async {
                        gitHubRepository.listOpenPullRequests(parsed.owner, parsed.repo, token)
                    }
                    val repoResult = repoDeferred.await()
                    val prsResult = prsDeferred.await()

                    prsResult.fold(
                        onSuccess = { prs ->
                            val repoDto = repoResult.getOrNull()
                            _analyzerState.update {
                                it.copy(
                                    isFetchingGitHub = false,
                                    browsedRepoFullName = "${parsed.owner}/${parsed.repo}",
                                    browsedRepoBranch = repoDto?.defaultBranch ?: "main",
                                    browsedRepoDescription = repoDto?.description.orEmpty(),
                                    openPrs = prs,
                                    statusBanner = if (prs.isEmpty()) {
                                        "No open pull requests found in ${parsed.owner}/${parsed.repo}."
                                    } else {
                                        "Loaded ${prs.size} open PRs from ${parsed.owner}/${parsed.repo}. Select one to analyze."
                                    }
                                )
                            }
                        },
                        onFailure = { e ->
                            _analyzerState.update {
                                it.copy(
                                    isFetchingGitHub = false,
                                    errorMessage = e.localizedMessage ?: "Failed to fetch pull requests."
                                )
                            }
                        }
                    )
                }

                is ParsedGitHubTarget.PullRequest -> {
                    fetchAndLoadPr(parsed.owner, parsed.repo, parsed.number, token)
                }
            }
        }
    }

    fun selectOpenPr(item: GitHubPrSummaryItem) {
        _analyzerState.update {
            it.copy(
                gitHubInput = "${item.owner}/${item.repo}#${item.number}",
                isFetchingGitHub = true,
                errorMessage = null,
                statusBanner = null
            )
        }
        viewModelScope.launch {
            fetchAndLoadPr(item.owner, item.repo, item.number, currentGitHubAccessToken())
        }
    }

    private suspend fun fetchAndLoadPr(owner: String, repo: String, prNumber: Int, token: String?) {
        val result = gitHubRepository.fetchPullRequestWithFiles(owner, repo, prNumber, token)
        result.fold(
            onSuccess = { payload ->
                val diff = payload.buildCombinedDiff()
                val staticFindings = SecurityScannerEngine.scanDiff(diff, "${payload.repo}_pr_${payload.number}.diff")
                _analyzerState.update {
                    it.copy(
                        isFetchingGitHub = false,
                        browsedRepoFullName = payload.fullRepoName,
                        activePrPayload = payload,
                        activeRawDiff = diff,
                        staticFindings = staticFindings,
                        activeReview = null,
                        savedReviewId = null,
                        quickTldr = null,
                        groundingAdvisory = null,
                        statusBanner = "PR #${payload.number} fetched (${payload.files.size} files). Static scanner found ${staticFindings.size} pattern(s). Running Gemini review..."
                    )
                }
                runAiAnalysisInternal(
                    repoFullName = payload.fullRepoName,
                    prNumber = payload.number.toLong(),
                    title = payload.title,
                    description = payload.body,
                    sourceUrl = payload.htmlUrl,
                    diffText = diff,
                    additions = payload.additions.toLong(),
                    deletions = payload.deletions.toLong(),
                    filesChanged = payload.changedFiles.toLong(),
                    staticFindings = staticFindings
                )
            },
            onFailure = { e ->
                _analyzerState.update {
                    it.copy(
                        isFetchingGitHub = false,
                        errorMessage = e.localizedMessage ?: "Failed to load Pull Request #$prNumber."
                    )
                }
            }
        )
    }

    fun analyzeCustomDiff() {
        val state = _analyzerState.value
        val diffText = state.customDiffText.trim()
        if (diffText.length < 10) {
            _analyzerState.update {
                it.copy(errorMessage = "Paste a code diff or Kotlin/Java snippet (at least 10 characters) to analyze.")
            }
            return
        }
        val title = state.customDiffTitle.trim().ifBlank { "Custom Code Diff Review" }
        val addedLines = diffText.lines().count { it.startsWith("+") && !it.startsWith("+++") }
            .let { if (it == 0) diffText.lines().size else it }
        val deletedLines = diffText.lines().count { it.startsWith("-") && !it.startsWith("---") }
        val staticFindings = SecurityScannerEngine.scanDiff(diffText, "SubmittedDiff.kt")

        _analyzerState.update {
            it.copy(
                activePrPayload = null,
                activeRawDiff = diffText,
                staticFindings = staticFindings,
                activeReview = null,
                savedReviewId = null,
                quickTldr = null,
                groundingAdvisory = null,
                errorMessage = null,
                statusBanner = "Static scanner found ${staticFindings.size} pattern(s). Deep Thinking Refactoring Engine running..."
            )
        }

        viewModelScope.launch {
            runAiAnalysisInternal(
                repoFullName = "Custom Diff",
                prNumber = 0L,
                title = title,
                description = "Submitted directly in DiffCraft analyzer",
                sourceUrl = "",
                diffText = diffText,
                additions = addedLines.toLong(),
                deletions = deletedLines.toLong(),
                filesChanged = 1L,
                staticFindings = staticFindings
            )
        }
    }

    fun runStaticScanOnlyOnCustomDiff() {
        val diffText = _analyzerState.value.customDiffText.trim()
        if (diffText.isBlank()) {
            _analyzerState.update { it.copy(errorMessage = "Paste code or a git diff first to run the security scanner.") }
            return
        }
        val findings = SecurityScannerEngine.scanDiff(diffText, "SubmittedDiff.kt")
        val secScore = SecurityScannerEngine.calculateSecurityScore(findings)
        val risk = when {
            findings.any { it.severityEnum() == SecuritySeverity.CRITICAL } -> RiskLevel.CRITICAL
            findings.any { it.severityEnum() == SecuritySeverity.HIGH } -> RiskLevel.HIGH
            findings.any { it.severityEnum() == SecuritySeverity.MEDIUM } -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        val title = _analyzerState.value.customDiffTitle.trim().ifBlank { "Static Security Scan" }
        val record = CodeReviewRecord(
            userId = currentUserId,
            repoFullName = "Static Scan",
            prNumber = 0L,
            title = title,
            summary = if (findings.isEmpty()) {
                "Static security scan completed with 0 high-risk coding patterns detected. Run Deep AI Review for logic-level refactoring and semantic security checks."
            } else {
                "Static security scanner detected ${findings.size} insecure coding pattern(s) across the submitted diff. Review each finding's remediation below or run Deep AI Review for full refactoring suggestions."
            },
            qualityScore = 80L,
            securityScore = secScore.toLong(),
            riskLevel = risk.name,
            additions = diffText.lines().size.toLong(),
            deletions = 0L,
            filesChanged = 1L,
            diffSnippet = diffText.take(12000),
            securityCount = findings.size.toLong(),
            refactorCount = 0L,
            perfCount = 0L,
            findings = findings
        )
        _analyzerState.update {
            it.copy(
                activeRawDiff = diffText,
                staticFindings = findings,
                activeReview = record,
                savedReviewId = null,
                statusBanner = "Instant static scan complete: ${findings.size} finding(s), Security Score $secScore/100."
            )
        }
    }

    private suspend fun runAiAnalysisInternal(
        repoFullName: String,
        prNumber: Long,
        title: String,
        description: String,
        sourceUrl: String,
        diffText: String,
        additions: Long,
        deletions: Long,
        filesChanged: Long,
        staticFindings: List<SecurityFinding>
    ) {
        _analyzerState.update { it.copy(isAnalyzingAi = true, errorMessage = null) }
        try {
            val aiResult = geminiService.analyzeDiffDeeply(
                repoFullName = repoFullName,
                prTitle = title,
                prDescription = description,
                diffText = diffText,
                staticFindings = staticFindings
            )

            val mergedFindings = mergeFindings(staticFindings, aiResult.securityFindings)
            val staticScore = SecurityScannerEngine.calculateSecurityScore(mergedFindings)
            val finalSecurityScore = minOf(aiResult.securityScore, staticScore)
            val computedRisk = deriveRiskLevel(aiResult.riskLevel, mergedFindings)

            val reviewRecord = CodeReviewRecord(
                userId = currentUserId,
                repoFullName = repoFullName,
                prNumber = prNumber,
                title = title,
                sourceUrl = sourceUrl,
                summary = aiResult.summary,
                qualityScore = aiResult.qualityScore.toLong(),
                securityScore = finalSecurityScore.toLong(),
                riskLevel = computedRisk.name,
                additions = additions,
                deletions = deletions,
                filesChanged = filesChanged,
                diffSnippet = diffText.take(12000),
                securityCount = mergedFindings.size.toLong(),
                refactorCount = aiResult.refactors.size.toLong(),
                perfCount = aiResult.performanceTips.size.toLong(),
                bookmarked = false,
                notes = "",
                findings = mergedFindings,
                refactors = aiResult.refactors,
                performanceTips = aiResult.performanceTips
            )

            val engineTag = if (aiResult.fromCache) {
                "${aiResult.modelUsed} • cached"
            } else {
                aiResult.modelUsed
            }

            if (firestoreRepository != null) {
                val saveResult = firestoreRepository.saveReview(reviewRecord)
                val savedId = saveResult.getOrNull()
                _analyzerState.update {
                    it.copy(
                        isAnalyzingAi = false,
                        quickTldr = aiResult.tldr.ifBlank { null },
                        activeReview = reviewRecord.copy(id = savedId.orEmpty()),
                        savedReviewId = savedId,
                        statusBanner = if (savedId != null) {
                            "Review complete ($engineTag) & synced (${aiResult.refactors.size} refactors, ${mergedFindings.size} security, ${aiResult.performanceTips.size} perf tips)."
                        } else {
                            "Review complete ($engineTag; cloud sync warning: ${saveResult.exceptionOrNull()?.localizedMessage ?: "retry later"})."
                        }
                    )
                }
            } else {
                val localId = "local_${System.currentTimeMillis()}"
                val stored = reviewRecord.copy(id = localId)
                _localReviews.update { listOf(stored) + it }
                _analyzerState.update {
                    it.copy(
                        isAnalyzingAi = false,
                        quickTldr = aiResult.tldr.ifBlank { null },
                        activeReview = stored,
                        savedReviewId = localId,
                        statusBanner = "Review complete ($engineTag • local session: ${aiResult.refactors.size} refactors, ${mergedFindings.size} security, ${aiResult.performanceTips.size} perf tips)."
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI analysis failed", e)
            _analyzerState.update {
                it.copy(
                    isAnalyzingAi = false,
                    errorMessage = e.localizedMessage ?: "AI analysis failed. Check connectivity and try again."
                )
            }
        }
    }

    fun verifyActiveReviewWithGoogleSearch() {
        val review = _analyzerState.value.activeReview ?: return
        _analyzerState.update { it.copy(isVerifyingSearch = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                val advisory = geminiService.verifyWithGoogleSearch(
                    repoFullName = review.repoFullName,
                    prTitle = review.title,
                    diffExcerpt = _analyzerState.value.activeRawDiff.ifBlank { review.diffSnippet },
                    findings = review.findings
                )
                val savedId = _analyzerState.value.savedReviewId ?: review.id.ifBlank { null }
                if (!savedId.isNullOrBlank()) {
                    if (firestoreRepository != null) {
                        firestoreRepository.attachGroundingSummary(savedId, advisory.summaryText)
                    } else {
                        _localReviews.update { list ->
                            list.map { if (it.id == savedId) it.copy(groundingSummary = advisory.summaryText) else it }
                        }
                    }
                }
                _analyzerState.update {
                    it.copy(
                        isVerifyingSearch = false,
                        groundingAdvisory = advisory,
                        activeReview = it.activeReview?.copy(groundingSummary = advisory.summaryText),
                        statusBanner = "Google Search verification complete (${advisory.sources.size} source(s) cited)."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Search grounding failed", e)
                _analyzerState.update {
                    it.copy(
                        isVerifyingSearch = false,
                        errorMessage = e.localizedMessage ?: "Google Search verification failed."
                    )
                }
            }
        }
    }

    fun loadReviewIntoWorkspace(record: CodeReviewRecord) {
        _analyzerState.update {
            it.copy(
                activeReview = record,
                savedReviewId = record.id.ifBlank { null },
                activeRawDiff = record.diffSnippet,
                staticFindings = record.findings.filter { f -> f.source == "STATIC_SCANNER" },
                quickTldr = null,
                groundingAdvisory = if (record.groundingSummary.isNotBlank()) {
                    GroundingAdvisory(record.groundingSummary, emptyList())
                } else null,
                statusBanner = "Loaded saved review: ${record.title}"
            )
        }
    }

    fun openFixSheetForActiveReview(reviewOverride: CodeReviewRecord? = null) {
        val review = reviewOverride ?: _analyzerState.value.activeReview ?: return
        if (reviewOverride != null && _analyzerState.value.activeReview?.id != reviewOverride.id) {
            loadReviewIntoWorkspace(reviewOverride)
        }
        val existingPlan = _reviewFixState.value.fixPlan
        val reviewKey = review.id.ifBlank { "${review.repoFullName}#${review.prNumber}:${review.title}" }
        if (existingPlan != null && existingPlan.reviewId == reviewKey && !_reviewFixState.value.isGenerating) {
            // Re-open ready fix plan and refresh whether GitHub token is now connected
            val tokenConnected = !currentGitHubAccessToken().isNullOrBlank()
            val refreshedPlan = if (existingPlan.prNumber > 0L && existingPlan.targetBranch.isNotBlank() && existingPlan.files.any { !it.originalBlobSha.isNullOrBlank() }) {
                existingPlan.copy(
                    canCommitToGitHub = tokenConnected,
                    commitBlockerReason = if (tokenConnected) null else "Connect GitHub (with repo write access) to commit directly to '${existingPlan.targetBranch}'."
                )
            } else {
                existingPlan
            }
            _reviewFixState.update {
                it.copy(isSheetVisible = true, fixPlan = refreshedPlan, errorMessage = null)
            }
            return
        }
        generateFixForReview(review, reviewKey)
    }

    fun regenerateFixForActiveReview() {
        val review = _analyzerState.value.activeReview ?: return
        val reviewKey = review.id.ifBlank { "${review.repoFullName}#${review.prNumber}:${review.title}" }
        generateFixForReview(review, reviewKey)
    }

    fun dismissFixSheet() {
        _reviewFixState.update { it.copy(isSheetVisible = false) }
    }

    fun updateFixCommitMessage(message: String) {
        _reviewFixState.update { it.copy(commitMessage = message) }
    }

    fun toggleFixFileSelection(filePath: String) {
        _reviewFixState.update { state ->
            val plan = state.fixPlan ?: return@update state
            val updatedFiles = plan.files.map { file ->
                if (file.filePath == filePath && !file.isCommitted) {
                    file.copy(selectedForCommit = !file.selectedForCommit)
                } else {
                    file
                }
            }
            state.copy(fixPlan = plan.copy(files = updatedFiles))
        }
    }

    private fun generateFixForReview(review: CodeReviewRecord, reviewKey: String) {
        _reviewFixState.value = ReviewFixUiState(
            isSheetVisible = true,
            isGenerating = true,
            progressMessage = "Preparing source files from review..."
        )

        viewModelScope.launch {
            try {
                val token = currentGitHubAccessToken()
                val isGitHubPr = review.prNumber > 0L && review.repoFullName.contains("/")
                var targetOwner = ""
                var targetRepo = ""
                var targetBranch = ""
                val fetchedSnapshots = LinkedHashMap<String, GitHubRepoFileSnapshot>()

                if (isGitHubPr) {
                    val parts = review.repoFullName.split("/")
                    val baseOwner = parts.getOrNull(0)?.trim().orEmpty()
                    val baseRepo = parts.getOrNull(1)?.trim().orEmpty()

                    val cachedPayload = _analyzerState.value.activePrPayload
                    val prPayload = if (
                        cachedPayload != null &&
                        cachedPayload.fullRepoName.equals(review.repoFullName, ignoreCase = true) &&
                        cachedPayload.number.toLong() == review.prNumber
                    ) {
                        cachedPayload
                    } else {
                        _reviewFixState.update { it.copy(progressMessage = "Fetching PR #${review.prNumber} metadata from GitHub...") }
                        gitHubRepository.fetchPullRequestWithFiles(baseOwner, baseRepo, review.prNumber.toInt(), token)
                            .getOrNull()
                    }

                    if (prPayload != null) {
                        targetOwner = prPayload.headRepoOwner.ifBlank { baseOwner }
                        targetRepo = prPayload.headRepoName.ifBlank { baseRepo }
                        targetBranch = prPayload.headBranch

                        val mentionedPaths = buildSet {
                            review.findings.forEach { if (it.filePath.isNotBlank()) add(it.filePath.lowercase()) }
                            review.refactors.forEach { if (it.filePath.isNotBlank()) add(it.filePath.lowercase()) }
                        }
                        val candidateFiles = prPayload.files
                            .filter { f ->
                                f.status != "removed" &&
                                    !f.filename.endsWith(".lock") &&
                                    !f.filename.endsWith(".png") &&
                                    !f.filename.endsWith(".jpg") &&
                                    !f.filename.endsWith(".webp") &&
                                    !f.filename.endsWith(".jar")
                            }
                            .sortedByDescending { f ->
                                val lower = f.filename.lowercase()
                                val mentioned = mentionedPaths.any { m -> lower.endsWith(m) || m.endsWith(lower) || lower.contains(m) }
                                (if (mentioned) 10_000 else 0) + f.additions + f.deletions
                            }
                            .take(4)

                        if (targetBranch.isNotBlank() && candidateFiles.isNotEmpty()) {
                            _reviewFixState.update {
                                it.copy(progressMessage = "Fetching ${candidateFiles.size} file(s) from branch '$targetBranch'...")
                            }
                            for (file in candidateFiles) {
                                val snapshot = gitHubRepository.fetchFileContent(
                                    owner = targetOwner,
                                    repo = targetRepo,
                                    filePath = file.filename,
                                    ref = targetBranch,
                                    token = token
                                ).getOrNull()
                                if (snapshot != null && snapshot.content.length <= 28_000) {
                                    fetchedSnapshots[snapshot.path] = snapshot
                                }
                            }
                        }
                    }
                }

                val inputFiles: List<ReviewFixInputFile>
                val isBackedByGitHubFiles: Boolean

                if (fetchedSnapshots.isNotEmpty()) {
                    isBackedByGitHubFiles = true
                    inputFiles = fetchedSnapshots.values.map { snap ->
                        ReviewFixInputFile(filePath = snap.path, content = snap.content)
                    }
                } else {
                    isBackedByGitHubFiles = false
                    val rawSnippet = _analyzerState.value.activeRawDiff.ifBlank { review.diffSnippet }
                    if (rawSnippet.isBlank()) {
                        throw IllegalStateException("No source code or diff text is available for this review.")
                    }
                    val inferredPath = Regex("""### File:\s*([^\s(]+)""")
                        .find(rawSnippet)?.groupValues?.getOrNull(1)
                        ?: review.findings.firstOrNull { it.filePath.isNotBlank() }?.filePath
                        ?: review.refactors.firstOrNull { it.filePath.isNotBlank() }?.filePath
                        ?: "ReviewedCode.kt"
                    val cleanOriginal = UnifiedDiffBuilder.extractTargetCodeFromSnippet(rawSnippet)
                    inputFiles = listOf(ReviewFixInputFile(filePath = inferredPath, content = cleanOriginal))
                }

                _reviewFixState.update {
                    it.copy(progressMessage = "Gemini is generating fixes for ${inputFiles.size} file(s)...")
                }

                val aiFix = geminiService.generateFixForReview(
                    repoFullName = review.repoFullName.ifBlank { "Custom Diff" },
                    prTitle = review.title.ifBlank { "Code Review Fix" },
                    reviewSummary = review.summary,
                    securityFindings = review.findings,
                    refactors = review.refactors,
                    performanceTips = review.performanceTips,
                    inputFiles = inputFiles
                )

                val originalLookup = inputFiles.associateBy { it.filePath }
                val patches = aiFix.files.map { generated ->
                    val matchedInput = originalLookup[generated.filePath]
                        ?: inputFiles.firstOrNull {
                            it.filePath.equals(generated.filePath, ignoreCase = true) ||
                                it.filePath.endsWith("/${generated.filePath}", ignoreCase = true) ||
                                generated.filePath.endsWith("/${it.filePath}", ignoreCase = true)
                        }
                        ?: if (inputFiles.size == 1) inputFiles.first() else null

                    val canonicalPath = matchedInput?.filePath ?: generated.filePath
                    val originalText = matchedInput?.content.orEmpty()
                    val snapshot = fetchedSnapshots[canonicalPath]
                    val diffResult = UnifiedDiffBuilder.build(
                        filePath = canonicalPath,
                        originalText = originalText,
                        updatedText = generated.fixedContent
                    )

                    ReviewFixFilePatch(
                        filePath = canonicalPath,
                        originalContent = originalText,
                        fixedContent = generated.fixedContent,
                        unifiedDiff = diffResult.unifiedDiff,
                        summary = generated.summary,
                        additions = diffResult.additions,
                        deletions = diffResult.deletions,
                        addressedIssues = generated.addressedIssues,
                        originalBlobSha = snapshot?.sha,
                        selectedForCommit = diffResult.hasChanges
                    )
                }

                val hasCommittableFiles = isBackedByGitHubFiles &&
                    targetOwner.isNotBlank() &&
                    targetRepo.isNotBlank() &&
                    targetBranch.isNotBlank() &&
                    patches.any { !it.originalBlobSha.isNullOrBlank() && it.hasChanges }

                val canCommit = hasCommittableFiles && !token.isNullOrBlank()
                val blockerReason = when {
                    !isGitHubPr -> "Custom pasted diff review — inspect the exact diff below and copy the patch or fixed file."
                    !hasCommittableFiles -> "Could not load full live file content from branch '$targetBranch'. Review the generated diff below or reconnect GitHub."
                    token.isNullOrBlank() -> "Connect GitHub (Personal Access Token with 'repo' scope) to commit directly to '$targetBranch'."
                    else -> null
                }

                val plan = ReviewFixPlan(
                    reviewId = reviewKey,
                    reviewTitle = review.title.ifBlank { "Code Review Fix" },
                    repoOwner = targetOwner,
                    repoName = targetRepo,
                    prNumber = review.prNumber,
                    targetBranch = targetBranch,
                    fixSummary = aiFix.fixSummary,
                    suggestedCommitMessage = aiFix.commitMessage,
                    files = patches,
                    canCommitToGitHub = canCommit,
                    commitBlockerReason = blockerReason,
                    modelUsed = aiFix.modelUsed
                )

                _reviewFixState.update {
                    it.copy(
                        isGenerating = false,
                        progressMessage = null,
                        fixPlan = plan,
                        commitMessage = aiFix.commitMessage,
                        errorMessage = null,
                        successMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate automated review fix", e)
                _reviewFixState.update {
                    it.copy(
                        isGenerating = false,
                        progressMessage = null,
                        errorMessage = e.localizedMessage ?: "Failed to generate fixes for this review."
                    )
                }
            }
        }
    }

    fun commitSelectedFixesToGitHub() {
        val state = _reviewFixState.value
        val plan = state.fixPlan ?: return
        val token = currentGitHubAccessToken()
        if (token.isNullOrBlank()) {
            _reviewFixState.update {
                it.copy(errorMessage = "Connect GitHub with a Personal Access Token (repo scope) to push commits.")
            }
            return
        }
        val toCommit = plan.files.filter {
            it.selectedForCommit && it.hasChanges && !it.isCommitted && !it.originalBlobSha.isNullOrBlank()
        }
        if (toCommit.isEmpty()) {
            _reviewFixState.update {
                it.copy(errorMessage = "Select at least one modified file to commit.")
            }
            return
        }
        val commitMsg = state.commitMessage.trim().ifBlank { plan.suggestedCommitMessage }

        _reviewFixState.update {
            it.copy(
                isCommitting = true,
                progressMessage = "Committing ${toCommit.size} file(s) to ${plan.targetBranch}...",
                errorMessage = null,
                successMessage = null
            )
        }

        viewModelScope.launch {
            var currentPlan = plan
            var committedCount = 0
            var firstError: String? = null

            for ((idx, filePatch) in toCommit.withIndex()) {
                _reviewFixState.update {
                    it.copy(progressMessage = "Pushing (${idx + 1}/${toCommit.size}): ${filePatch.filePath}...")
                }
                val messageForFile = if (toCommit.size > 1) {
                    "$commitMsg (${filePatch.filePath.substringAfterLast('/')})"
                } else {
                    commitMsg
                }
                val result = gitHubRepository.commitFileContent(
                    owner = currentPlan.repoOwner,
                    repo = currentPlan.repoName,
                    filePath = filePatch.filePath,
                    branch = currentPlan.targetBranch,
                    commitMessage = messageForFile,
                    updatedContent = filePatch.fixedContent,
                    originalBlobSha = filePatch.originalBlobSha,
                    accessToken = token
                )
                result.fold(
                    onSuccess = { commitRes ->
                        committedCount++
                        currentPlan = currentPlan.copy(
                            files = currentPlan.files.map { f ->
                                if (f.filePath == filePatch.filePath) {
                                    f.copy(
                                        committedSha = commitRes.commitSha,
                                        committedHtmlUrl = commitRes.htmlUrl,
                                        commitError = null
                                    )
                                } else f
                            }
                        )
                        _reviewFixState.update { it.copy(fixPlan = currentPlan) }
                    },
                    onFailure = { e ->
                        val msg = e.localizedMessage ?: "Failed to commit ${filePatch.filePath}"
                        if (firstError == null) firstError = msg
                        currentPlan = currentPlan.copy(
                            files = currentPlan.files.map { f ->
                                if (f.filePath == filePatch.filePath) f.copy(commitError = msg) else f
                            }
                        )
                        _reviewFixState.update { it.copy(fixPlan = currentPlan) }
                    }
                )
            }

            _reviewFixState.update {
                it.copy(
                    isCommitting = false,
                    progressMessage = null,
                    fixPlan = currentPlan,
                    errorMessage = firstError,
                    successMessage = if (committedCount > 0) {
                        "Committed $committedCount file(s) directly to '${currentPlan.targetBranch}' on GitHub."
                    } else null
                )
            }
            if (committedCount > 0) {
                _analyzerState.update {
                    it.copy(statusBanner = "Committed $committedCount fix file(s) to ${currentPlan.repoFullName} (${currentPlan.targetBranch}).")
                }
            }
        }
    }

    fun trackBrowsedRepository() {
        val fullName = _analyzerState.value.browsedRepoFullName ?: return
        val parts = fullName.split("/")
        if (parts.size != 2) return
        val repo = TrackedRepo(
            userId = currentUserId,
            owner = parts[0],
            name = parts[1],
            fullName = fullName,
            defaultBranch = _analyzerState.value.browsedRepoBranch,
            description = _analyzerState.value.browsedRepoDescription
        )
        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.saveTrackedRepo(repo).fold(
                    onSuccess = {
                        _analyzerState.update { it.copy(statusBanner = "Tracked $fullName in your cloud workspace.") }
                    },
                    onFailure = { e ->
                        _analyzerState.update { it.copy(errorMessage = e.localizedMessage ?: "Could not save repository.") }
                    }
                )
            } else {
                val localRepo = repo.copy(id = "repo_${fullName.lowercase()}")
                _localTrackedRepos.update { list ->
                    if (list.any { it.fullName.equals(fullName, ignoreCase = true) }) list else listOf(localRepo) + list
                }
                _analyzerState.update { it.copy(statusBanner = "Tracked $fullName in local workspace.") }
            }
        }
    }

    fun deleteTrackedRepo(repoId: String) {
        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.deleteTrackedRepo(repoId)
            } else {
                _localTrackedRepos.update { list -> list.filterNot { it.id == repoId } }
            }
        }
    }

    fun toggleBookmark(record: CodeReviewRecord) {
        if (record.id.isBlank()) return
        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.toggleBookmark(record.id, !record.bookmarked).onFailure { e ->
                    _analyzerState.update { it.copy(errorMessage = e.localizedMessage ?: "Failed to update bookmark.") }
                }
            } else {
                _localReviews.update { list ->
                    list.map { if (it.id == record.id) it.copy(bookmarked = !it.bookmarked) else it }
                }
            }
        }
    }

    fun updateReviewNotes(reviewId: String, notes: String) {
        if (reviewId.isBlank()) return
        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.updateNotes(reviewId, notes).fold(
                    onSuccess = {
                        _analyzerState.update { state ->
                            val updatedActive = if (state.activeReview?.id == reviewId) {
                                state.activeReview.copy(notes = notes)
                            } else state.activeReview
                            state.copy(activeReview = updatedActive, statusBanner = "Review notes saved.")
                        }
                    },
                    onFailure = { e ->
                        _analyzerState.update { it.copy(errorMessage = e.localizedMessage ?: "Failed to save notes.") }
                    }
                )
            } else {
                _localReviews.update { list ->
                    list.map { if (it.id == reviewId) it.copy(notes = notes) else it }
                }
                _analyzerState.update { state ->
                    val updatedActive = if (state.activeReview?.id == reviewId) {
                        state.activeReview.copy(notes = notes)
                    } else state.activeReview
                    state.copy(activeReview = updatedActive, statusBanner = "Review notes saved locally.")
                }
            }
        }
    }

    fun deleteReview(reviewId: String) {
        if (reviewId.isBlank()) return
        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.deleteReview(reviewId).onFailure { e ->
                    _analyzerState.update { it.copy(errorMessage = e.localizedMessage ?: "Failed to delete review.") }
                }
            } else {
                _localReviews.update { list -> list.filterNot { it.id == reviewId } }
            }
        }
    }

    fun sendChatMessage(rawPrompt: String) {
        val message = rawPrompt.trim()
        if (message.isEmpty() || _chatState.value.isStreaming) return

        val activeReview = _analyzerState.value.activeReview
        val contextTitle = activeReview?.let {
            if (it.prNumber > 0) "${it.repoFullName} #${it.prNumber}" else it.title
        }.orEmpty()
        val activeDiff = _analyzerState.value.activeRawDiff.ifBlank { activeReview?.diffSnippet.orEmpty() }

        val historySnapshot = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()

        _chatState.update { it.copy(isStreaming = true, streamingReply = "", errorMessage = null) }

        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.saveChatMessage(
                    role = "user",
                    text = message,
                    contextTitle = contextTitle
                )
            } else {
                _localChatMessages.update {
                    it + ChatMessageRecord(
                        id = "u_${System.currentTimeMillis()}",
                        userId = currentUserId,
                        role = "user",
                        text = message,
                        contextTitle = contextTitle
                    )
                }
            }

            val accumulator = StringBuilder()
            try {
                withTimeout(60_000L) {
                    geminiService.streamChatReply(
                        historyRecords = historySnapshot,
                        userMessage = message,
                        activeContextHeader = contextTitle.ifBlank { null },
                        activeDiffExcerpt = activeDiff.ifBlank { null }
                    ).collect { chunk ->
                        accumulator.append(chunk)
                        _chatState.update { it.copy(streamingReply = accumulator.toString()) }
                    }
                }
                val finalReply = accumulator.toString().trim()
                if (finalReply.isNotBlank()) {
                    if (firestoreRepository != null) {
                        firestoreRepository.saveChatMessage(
                            role = "model",
                            text = finalReply,
                            contextTitle = contextTitle
                        )
                    } else {
                        _localChatMessages.update {
                            it + ChatMessageRecord(
                                id = "m_${System.currentTimeMillis()}",
                                userId = currentUserId,
                                role = "model",
                                text = finalReply,
                                contextTitle = contextTitle
                            )
                        }
                    }
                    _chatState.update { it.copy(isStreaming = false, streamingReply = "") }
                } else {
                    _chatState.update {
                        it.copy(
                            isStreaming = false,
                            streamingReply = "",
                            errorMessage = "Gemini returned an empty response."
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat stream timed out", e)
                _chatState.update {
                    it.copy(
                        isStreaming = false,
                        streamingReply = "",
                        errorMessage = "Response timed out after 60 seconds. Please try again."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat stream failed", e)
                _chatState.update {
                    it.copy(
                        isStreaming = false,
                        streamingReply = "",
                        errorMessage = e.localizedMessage ?: "Failed to generate chat response."
                    )
                }
            }
        }
    }

    fun clearChatHistory() {
        val currentMessages = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()
        if (currentMessages.isEmpty()) return
        viewModelScope.launch {
            if (firestoreRepository != null) {
                firestoreRepository.clearChatHistory(currentMessages.map { it.id })
            } else {
                _localChatMessages.value = emptyList()
            }
        }
    }

    fun loadVulnerableSampleDiff() {
        _analyzerState.update {
            it.copy(
                customDiffTitle = "UserAuthRepository & SyncService PR #412",
                customDiffText = SAMPLE_VULNERABLE_KOTLIN_DIFF,
                errorMessage = null,
                statusBanner = "Loaded sample Kotlin diff containing secrets, SQLi, insecure storage, and heavy loop patterns for testing."
            )
        }
    }

    private fun mergeFindings(
        staticFindings: List<SecurityFinding>,
        aiFindings: List<SecurityFinding>
    ): List<SecurityFinding> {
        val result = mutableListOf<SecurityFinding>()
        val seen = mutableSetOf<String>()
        for (f in staticFindings + aiFindings) {
            val key = "${f.category}|${f.title.lowercase().take(28)}|${f.filePath.lowercase()}"
            if (seen.add(key)) {
                result.add(f)
            }
        }
        return result.sortedByDescending { it.severityEnum().rank }.take(30)
    }

    private fun deriveRiskLevel(aiRisk: RiskLevel, findings: List<SecurityFinding>): RiskLevel {
        val maxFinding = findings.maxOfOrNull { it.severityEnum().rank } ?: 0
        val findingRisk = when (maxFinding) {
            4 -> RiskLevel.CRITICAL
            3 -> RiskLevel.HIGH
            2 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        return if (findingRisk.ordinal > aiRisk.ordinal) findingRisk else aiRisk
    }

    private companion object {
        const val TAG = "DiffCraftVM"
        const val STOP_TIMEOUT_MILLIS = 5000L

        val SAMPLE_VULNERABLE_KOTLIN_DIFF = """
            ### File: app/src/main/java/com/acme/auth/UserAuthRepository.kt (modified, +34/-6)
            @@ -14,6 +14,38 @@ class UserAuthRepository(private val db: SQLiteDatabase, private val ctx: Context) {
            +    private val apiKey = "AIzaSyD9f8g7H6j5K4l3M2n1O0p9Q8r7S6t5U4v"
            +    private val endpoint = "http://api.acme-internal.example.com/v1/login"
            +
            +    fun findUser(u: String, p: String): Boolean {
            +        val q = "SELECT * FROM users WHERE username = '" + u + "' AND pass = '${'$'}p'"
            +        val c = db.rawQuery(q, null)
            +        val ok = c.count > 0
            +        c.close()
            +        if (ok) {
            +            val prefs = ctx.getSharedPreferences("auth_prefs", Context.MODE_WORLD_READABLE)
            +            prefs.edit().putString("auth_token", "Bearer_${'$'}p").apply()
            +            Log.d("AuthRepo", "Logged in with password=" + p)
            +        }
            +        return ok
            +    }
            +
            +    fun deduplicateAndRank(list: List<String>, all: List<String>): List<String> {
            +        var res = mutableListOf<String>()
            +        for (x in list) {
            +            for (y in all) {
            +                if (x == y) {
            +                    if (!res.contains(x)) {
            +                        res.add(x)
            +                    }
            +                }
            +            }
            +        }
            +        var out = ""
            +        for (i in 0 until res.size) {
            +            out = out + res[i] + ","
            +        }
            +        return res
            +    }
            }
        """.trimIndent()
    }
}
