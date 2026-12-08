package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.github.GitHubUserRepoSummary
import com.example.data.model.CodeReviewRecord
import com.example.data.model.GitHubPrSummaryItem
import com.example.data.model.RefactorCategory
import com.example.data.model.TrackedRepo
import com.example.ui.components.DiffPatchViewer
import com.example.ui.components.GroundingAdvisoryCard
import com.example.ui.components.RefactorSuggestionCard
import com.example.ui.components.RiskLevelBadge
import com.example.ui.components.ScoreGaugeRing
import com.example.ui.components.SecurityFindingCard
import com.example.ui.theme.Amber400
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Rose400
import com.example.viewmodel.AnalyzerUiState
import com.example.viewmodel.GitHubAuthUiState

private enum class InputMode(val label: String) {
    GITHUB_PR("GitHub PR"),
    PASTE_DIFF("Paste Diff / Code")
}

private enum class ResultTab(val label: String) {
    OVERVIEW("Overview"),
    REFACTORS("Refactors"),
    SECURITY("Security"),
    PERF("Perf"),
    DIFF("Diff")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzeScreen(
    state: AnalyzerUiState,
    gitHubAuthState: GitHubAuthUiState,
    trackedRepos: List<TrackedRepo>,
    onOpenGitHubOAuth: () -> Unit,
    onRefreshMyGitHub: () -> Unit,
    onGitHubInputChange: (String) -> Unit,
    onInspectGitHub: (String) -> Unit,
    onSelectOpenPr: (GitHubPrSummaryItem) -> Unit,
    onTrackCurrentRepo: () -> Unit,
    onCustomTitleChange: (String) -> Unit,
    onCustomDiffChange: (String) -> Unit,
    onAnalyzeCustomDiff: () -> Unit,
    onStaticScanOnly: () -> Unit,
    onLoadSampleDiff: () -> Unit,
    isGeneratingFix: Boolean,
    onFixReview: () -> Unit,
    onVerifyWithSearch: () -> Unit,
    onOpenInChat: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    var inputModeIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedResultTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedRefactorFilter by remember { mutableStateOf<RefactorCategory?>(null) }

    val inputMode = InputMode.entries[inputModeIndex]

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Mode Switcher
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    InputMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = inputModeIndex == idx,
                            onClick = { inputModeIndex = idx },
                            shape = SegmentedButtonDefaults.itemShape(idx, InputMode.entries.size),
                            modifier = Modifier.testTag("mode_${mode.name.lowercase()}"),
                            icon = {
                                Icon(
                                    imageVector = if (mode == InputMode.GITHUB_PR) Icons.Filled.Link else Icons.Filled.Code,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        ) {
                            Text(mode.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // GitHub OAuth2 Connection Banner (in GitHub PR Mode)
            if (inputMode == InputMode.GITHUB_PR) {
                item {
                    GitHubOAuthStatusCard(
                        authState = gitHubAuthState,
                        onOpenOAuth = onOpenGitHubOAuth,
                        onRefresh = onRefreshMyGitHub
                    )
                }

                // Connected User's Own Repositories Strip
                if (gitHubAuthState.session != null && gitHubAuthState.myRepos.isNotEmpty()) {
                    item {
                        MyRepositoriesStrip(
                            repos = gitHubAuthState.myRepos,
                            onSelectRepo = { repo -> onInspectGitHub(repo.fullName) }
                        )
                    }
                }
            }

            // Input Card
            item {
                if (inputMode == InputMode.GITHUB_PR) {
                    GitHubInputCard(
                        input = state.gitHubInput,
                        isLoading = state.isFetchingGitHub || state.isAnalyzingAi,
                        trackedRepos = trackedRepos,
                        onInputChange = onGitHubInputChange,
                        onInspect = onInspectGitHub
                    )
                } else {
                    CustomDiffInputCard(
                        title = state.customDiffTitle,
                        diffText = state.customDiffText,
                        isAnalyzing = state.isAnalyzingAi,
                        onTitleChange = onCustomTitleChange,
                        onDiffChange = onCustomDiffChange,
                        onAnalyze = onAnalyzeCustomDiff,
                        onStaticScan = onStaticScanOnly,
                        onLoadSample = onLoadSampleDiff
                    )
                }
            }

            // Error Banner
            if (!state.errorMessage.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        border = BorderStroke(1.dp, Rose400.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = "Error",
                                tint = Rose400,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            // Status / Active Progress Banner
            if (state.isFetchingGitHub || state.isAnalyzingAi || !state.statusBanner.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Psychology,
                                    contentDescription = "AI Engine status",
                                    tint = Cyan400,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        state.isFetchingGitHub -> "Fetching live Pull Request & diffs from GitHub..."
                                        state.isAnalyzingAi -> "Firebase AI (Gemini Free Tier) reviewing diff, security & performance..."
                                        else -> state.statusBanner.orEmpty()
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (state.isFetchingGitHub || state.isAnalyzingAi) {
                                Spacer(modifier = Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (!state.quickTldr.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = "FAST DIFF TL;DR",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Cyan400
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = state.quickTldr,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Open PR Picker when browsing a GitHub repo
            if (inputMode == InputMode.GITHUB_PR && state.openPrs.isNotEmpty() && state.activeReview == null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Open PRs • ${state.browsedRepoFullName.orEmpty()}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        AssistChip(
                            onClick = onTrackCurrentRepo,
                            label = { Text("Track Repo", style = MaterialTheme.typography.labelSmall) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkAdd,
                                    contentDescription = "Track repository",
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("track_repo_button")
                        )
                    }
                }

                items(state.openPrs, key = { "browsed_${it.owner}/${it.repo}#${it.number}" }) { pr ->
                    OpenPrRowCard(pr = pr, showRepoBadge = false, onClick = { onSelectOpenPr(pr) })
                }
            } else if (inputMode == InputMode.GITHUB_PR && gitHubAuthState.session != null && gitHubAuthState.myOpenPrs.isNotEmpty() && state.activeReview == null) {
                // Authenticated User's Open PRs Across All Their Repositories
                item {
                    Text(
                        text = "Your Open Pull Requests (${gitHubAuthState.myOpenPrs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                items(gitHubAuthState.myOpenPrs, key = { "mypr_${it.owner}/${it.repo}#${it.number}" }) { pr ->
                    OpenPrRowCard(pr = pr, showRepoBadge = true, onClick = { onSelectOpenPr(pr) })
                }
            }

            // Instant Static Findings Preview while Deep AI is still running
            if (state.activeReview == null && state.staticFindings.isNotEmpty()) {
                item {
                    Text(
                        text = "Instant Static Security Alerts (${state.staticFindings.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = Rose400
                    )
                }
                items(state.staticFindings) { finding ->
                    SecurityFindingCard(finding = finding)
                }
            }

            // Completed Full Review Workspace
            val review = state.activeReview
            if (review != null) {
                item {
                    ReviewHeaderScoreCard(
                        review = review,
                        isVerifyingSearch = state.isVerifyingSearch,
                        isGeneratingFix = isGeneratingFix,
                        onFixReview = onFixReview,
                        onVerifyWithSearch = onVerifyWithSearch,
                        onOpenInChat = onOpenInChat
                    )
                }

                item {
                    ScrollableTabRow(
                        selectedTabIndex = selectedResultTab,
                        edgePadding = 0.dp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        ResultTab.entries.forEachIndexed { index, tab ->
                            val badge = when (tab) {
                                ResultTab.REFACTORS -> " (${review.refactors.size})"
                                ResultTab.SECURITY -> " (${review.findings.size})"
                                ResultTab.PERF -> " (${review.performanceTips.size})"
                                else -> ""
                            }
                            Tab(
                                selected = selectedResultTab == index,
                                onClick = { selectedResultTab = index },
                                modifier = Modifier.testTag("result_tab_${tab.name.lowercase()}"),
                                text = {
                                    Text(
                                        text = "${tab.label}$badge",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            )
                        }
                    }
                }

                when (ResultTab.entries[selectedResultTab]) {
                    ResultTab.OVERVIEW -> {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "EXECUTIVE DIFF SUMMARY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = review.summary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        if (state.groundingAdvisory != null) {
                            item {
                                GroundingAdvisoryCard(advisory = state.groundingAdvisory)
                            }
                        }
                    }

                    ResultTab.REFACTORS -> {
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedRefactorFilter == null,
                                    onClick = { selectedRefactorFilter = null },
                                    label = { Text("All (${review.refactors.size})") }
                                )
                                RefactorCategory.entries.forEach { cat ->
                                    val count = review.refactors.count { it.categoryEnum() == cat }
                                    if (count > 0) {
                                        FilterChip(
                                            selected = selectedRefactorFilter == cat,
                                            onClick = {
                                                selectedRefactorFilter = if (selectedRefactorFilter == cat) null else cat
                                            },
                                            label = { Text("${cat.label} ($count)") }
                                        )
                                    }
                                }
                            }
                        }

                        val filteredRefactors = review.refactors.filter {
                            selectedRefactorFilter == null || it.categoryEnum() == selectedRefactorFilter
                        }
                        if (filteredRefactors.isEmpty()) {
                            item {
                                EmptyResultCard(
                                    icon = Icons.Filled.AutoAwesome,
                                    title = "No refactoring suggestions in this category",
                                    subtitle = "The submitted diff already adheres well to this category."
                                )
                            }
                        } else {
                            items(filteredRefactors) { refactor ->
                                RefactorSuggestionCard(
                                    refactor = refactor,
                                    onCopied = { onCopiedNotice("Refactored snippet copied to clipboard") }
                                )
                            }
                        }
                    }

                    ResultTab.SECURITY -> {
                        if (review.findings.isEmpty()) {
                            item {
                                EmptyResultCard(
                                    icon = Icons.Filled.Security,
                                    title = "No security vulnerabilities detected",
                                    subtitle = "Both static scanning and Gemini auditing found no exposed secrets, SQL injection risks, or insecure storage patterns."
                                )
                            }
                        } else {
                            items(review.findings) { finding ->
                                SecurityFindingCard(finding = finding)
                            }
                        }
                    }

                    ResultTab.PERF -> {
                        if (review.performanceTips.isEmpty()) {
                            item {
                                EmptyResultCard(
                                    icon = Icons.Filled.Speed,
                                    title = "No performance bottlenecks flagged",
                                    subtitle = "Computation and allocation profiles look healthy for this diff."
                                )
                            }
                        } else {
                            items(review.performanceTips) { tip ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, Amber400.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Speed,
                                            contentDescription = "Performance optimization",
                                            tint = Amber400,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = tip,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ResultTab.DIFF -> {
                        item {
                            val diff = state.activeRawDiff.ifBlank { review.diffSnippet }
                            if (diff.isBlank()) {
                                EmptyResultCard(
                                    icon = Icons.Filled.Code,
                                    title = "No diff preview available",
                                    subtitle = "GitHub may omit patch text for binary or oversized files."
                                )
                            } else {
                                DiffPatchViewer(diffText = diff)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GitHubOAuthStatusCard(
    authState: GitHubAuthUiState,
    onOpenOAuth: () -> Unit,
    onRefresh: () -> Unit
) {
    val session = authState.session
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (session != null) Emerald400.copy(alpha = 0.45f) else Cyan400.copy(alpha = 0.35f)
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenOAuth)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (session != null && session.avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = session.avatarUrl,
                    contentDescription = "Connected GitHub avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.AccountCircle,
                    contentDescription = "GitHub OAuth2",
                    tint = if (session != null) Emerald400 else Cyan400,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (session != null) "@${session.login}" else "Connect GitHub (OAuth2)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (session != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Connected",
                            tint = Emerald400,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = if (session != null) {
                        "${authState.myRepos.size} repos • ${authState.myOpenPrs.size} open PRs"
                    } else {
                        "Sign in via OAuth2 to fetch PRs directly from your repos"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (session != null) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !authState.isLoadingMyRepos
                ) {
                    if (authState.isLoadingMyRepos) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh my repositories",
                            tint = Cyan400
                        )
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onOpenOAuth,
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("connect_github_oauth_banner_button")
                ) {
                    Text("Connect", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun MyRepositoriesStrip(
    repos: List<GitHubUserRepoSummary>,
    onSelectRepo: (GitHubUserRepoSummary) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "MY GITHUB REPOSITORIES (${repos.size})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(repos, key = { it.fullName }) { repo ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .clickable { onSelectRepo(repo) }
                        .testTag("my_repo_chip_${repo.name}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (repo.privateRepo) Icons.Filled.Lock else Icons.Filled.Public,
                            contentDescription = if (repo.privateRepo) "Private repo" else "Public repo",
                            tint = if (repo.privateRepo) Amber400 else Cyan400,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = repo.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = repo.owner,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitHubInputCard(
    input: String,
    isLoading: Boolean,
    trackedRepos: List<TrackedRepo>,
    onInputChange: (String) -> Unit,
    onInspect: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Inspect GitHub Pull Request or Repository",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Paste a PR URL (github.com/owner/repo/pull/123) or enter owner/repo to browse live open PRs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                placeholder = { Text("e.g. square/okhttp or github.com/owner/repo/pull/42") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_target_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = { onInspect(input) },
                enabled = !isLoading && input.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("inspect_github_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Inspecting...")
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Fetch & Analyze PR")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (trackedRepos.isNotEmpty()) "TRACKED & POPULAR REPOS (LIVE GITHUB)" else "BROWSE LIVE PUBLIC REPOS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            val quickRepos = remember(trackedRepos) {
                (trackedRepos.map { it.fullName } + listOf(
                    "square/okhttp",
                    "coil-kt/coil",
                    "Kotlin/kotlinx.coroutines"
                )).distinct().take(5)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickRepos.forEach { repoName ->
                    AssistChip(
                        onClick = { onInspect(repoName) },
                        label = { Text(repoName, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomDiffInputCard(
    title: String,
    diffText: String,
    isAnalyzing: Boolean,
    onTitleChange: (String) -> Unit,
    onDiffChange: (String) -> Unit,
    onAnalyze: () -> Unit,
    onStaticScan: () -> Unit,
    onLoadSample: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Submit Code Diff for Refactoring & Scan",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))

            AssistChip(
                onClick = onLoadSample,
                label = { Text("Load Sample Vulnerable Kotlin Diff", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.BugReport,
                        contentDescription = null,
                        tint = Amber400,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("load_sample_diff_chip")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = title,
                onValueChange = onTitleChange,
                label = { Text("PR / Diff Title") },
                placeholder = { Text("e.g. Refactor UserAuthRepository caching") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_diff_title_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = diffText,
                onValueChange = onDiffChange,
                label = { Text("Git Diff or Kotlin/Java Code") },
                placeholder = { Text("Paste unified git diff (+ / -) or Kotlin code here...") },
                textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                minLines = 6,
                maxLines = 12,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_diff_code_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onStaticScan,
                    enabled = !isAnalyzing && diffText.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("static_scan_only_button")
                ) {
                    Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Static Scan")
                }

                Button(
                    onClick = onAnalyze,
                    enabled = !isAnalyzing && diffText.isNotBlank(),
                    modifier = Modifier
                        .weight(1.35f)
                        .height(48.dp)
                        .testTag("run_deep_ai_review_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isAnalyzing) "Thinking..." else "AI Refactor & Audit")
                }
            }
        }
    }
}

@Composable
private fun OpenPrRowCard(
    pr: GitHubPrSummaryItem,
    showRepoBadge: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("open_pr_${pr.number}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pr.authorAvatarUrl.isNotBlank()) {
                AsyncImage(
                    model = pr.authorAvatarUrl,
                    contentDescription = "Author ${pr.authorLogin}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showRepoBadge) {
                        Text(
                            text = "${pr.owner}/${pr.repo}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Cyan400
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "#${pr.number}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "@${pr.authorLogin}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (pr.draft) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "DRAFT",
                            style = MaterialTheme.typography.labelSmall,
                            color = Amber400
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pr.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ReviewHeaderScoreCard(
    review: CodeReviewRecord,
    isVerifyingSearch: Boolean,
    isGeneratingFix: Boolean,
    onFixReview: () -> Unit,
    onVerifyWithSearch: () -> Unit,
    onOpenInChat: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (review.prNumber > 0) "${review.repoFullName} #${review.prNumber}" else review.repoFullName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                RiskLevelBadge(risk = review.riskLevelEnum())
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = review.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "+${review.additions}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Emerald400
                )
                Text(
                    text = "-${review.deletions}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Rose400
                )
                Text(
                    text = "${review.filesChanged} file(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ScoreGaugeRing(
                    score = review.qualityScore.toInt(),
                    label = "CODE QUALITY",
                    accentColor = Emerald400
                )
                ScoreGaugeRing(
                    score = review.securityScore.toInt(),
                    label = "SECURITY",
                    accentColor = if (review.securityScore >= 80) Cyan400 else if (review.securityScore >= 55) Amber400 else Rose400
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onFixReview,
                enabled = !isGeneratingFix,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("analyze_fix_review_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Emerald400,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (isGeneratingFix) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Generating Fix & Diff...")
                } else {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Fix Review & Preview Commit")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onVerifyWithSearch,
                    enabled = !isVerifyingSearch,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("verify_google_search_button")
                ) {
                    if (isVerifyingSearch) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Searching...", maxLines = 1)
                    } else {
                        Icon(Icons.Filled.TravelExplore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Search CVEs", maxLines = 1)
                    }
                }

                Button(
                    onClick = onOpenInChat,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ask_ai_about_pr_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ask Reviewer", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EmptyResultCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
