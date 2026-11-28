package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.github.GitHubOAuthSession
import com.example.data.github.GitHubUserRepoSummary
import com.example.data.model.GitHubPrSummaryItem
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber900
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Cyan900
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald900
import com.example.ui.theme.Rose400
import com.example.ui.theme.Rose900
import com.example.ui.theme.Violet400
import com.example.ui.theme.Violet900
import com.example.viewmodel.GitHubAuthUiState
import com.example.viewmodel.PrStateFilter
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullRequestsScreen(
    gitHubAuthState: GitHubAuthUiState,
    isAnalyzingPr: Boolean,
    onOpenGitHubOAuth: () -> Unit,
    onRefreshWorkspace: () -> Unit,
    onRefreshRecentPrs: () -> Unit,
    onSelectStateFilter: (PrStateFilter) -> Unit,
    onSelectRepoFilter: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onReviewPullRequest: (GitHubPrSummaryItem) -> Unit,
    onOpenManualAnalyzer: () -> Unit
) {
    val session = gitHubAuthState.session
    val query = gitHubAuthState.prSearchQuery.trim()

    val visiblePrs = remember(gitHubAuthState.recentPullRequests, query) {
        if (query.isEmpty()) {
            gitHubAuthState.recentPullRequests
        } else {
            gitHubAuthState.recentPullRequests.filter { pr ->
                pr.title.contains(query, ignoreCase = true) ||
                    "${pr.owner}/${pr.repo}".contains(query, ignoreCase = true) ||
                    "#${pr.number}".contains(query, ignoreCase = true) ||
                    pr.authorLogin.contains(query, ignoreCase = true) ||
                    pr.headBranch.contains(query, ignoreCase = true) ||
                    pr.baseBranch.contains(query, ignoreCase = true)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("pull_requests_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "pr_screen_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recent Pull Requests",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (session != null) {
                                "Live feed from @${session.login}'s GitHub repositories"
                            } else {
                                "Connect GitHub via OAuth2 to browse your repositories & PRs"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (session != null) {
                        IconButton(
                            onClick = onRefreshWorkspace,
                            enabled = !gitHubAuthState.isLoadingRecentPrs && !gitHubAuthState.isLoadingMyRepos,
                            modifier = Modifier.testTag("pr_feed_refresh_button")
                        ) {
                            if (gitHubAuthState.isLoadingRecentPrs || gitHubAuthState.isLoadingMyRepos) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh pull requests from GitHub"
                                )
                            }
                        }
                    }
                }
            }

            if (session == null) {
                item(key = "pr_connect_github_card") {
                    ConnectGitHubPrEmptyCard(
                        oauthConfigured = gitHubAuthState.oauthConfigured,
                        onOpenGitHubOAuth = onOpenGitHubOAuth,
                        onOpenManualAnalyzer = onOpenManualAnalyzer
                    )
                }
            } else {
                // Authenticated GitHub Account Summary Banner
                item(key = "pr_account_banner") {
                    AuthenticatedGitHubBanner(
                        session = session,
                        repoCount = gitHubAuthState.myRepos.size,
                        prCount = gitHubAuthState.recentPullRequests.size,
                        onManageAccount = onOpenGitHubOAuth
                    )
                }

                // Search input
                item(key = "pr_search_field") {
                    OutlinedTextField(
                        value = gitHubAuthState.prSearchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pr_feed_search_input"),
                        singleLine = true,
                        placeholder = { Text("Filter by title, #number, repo, author, or branch...") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search pull requests"
                            )
                        },
                        trailingIcon = {
                            if (gitHubAuthState.prSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear search"
                                    )
                                }
                            }
                        }
                    )
                }

                // State filter (All / Open / Closed) -> queries live GitHub API
                item(key = "pr_state_segmented_filter") {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pr_state_filter_row")
                    ) {
                        PrStateFilter.entries.forEachIndexed { idx, filter ->
                            SegmentedButton(
                                selected = gitHubAuthState.selectedPrStateFilter == filter,
                                onClick = { onSelectStateFilter(filter) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = PrStateFilter.entries.size
                                ),
                                modifier = Modifier.testTag("pr_state_filter_${filter.apiValue}")
                            ) {
                                Text(filter.label)
                            }
                        }
                    }
                }

                // Repository Filter Ribbon
                if (gitHubAuthState.myRepos.isNotEmpty()) {
                    item(key = "pr_repo_filter_chips") {
                        RepoFilterRow(
                            repos = gitHubAuthState.myRepos,
                            selectedRepoFullName = gitHubAuthState.selectedRepoFilter,
                            onSelectRepo = onSelectRepoFilter
                        )
                    }
                }

                // Loading indicator while fetching from GitHub API
                if (gitHubAuthState.isLoadingRecentPrs || gitHubAuthState.isLoadingMyRepos) {
                    item(key = "pr_loading_bar") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = gitHubAuthState.selectedRepoFilter?.let {
                                    "Fetching ${gitHubAuthState.selectedPrStateFilter.label.lowercase()} PRs from $it..."
                                } ?: "Fetching recent pull requests across your repositories...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Error Card if GitHub API returned an error
                val errText = gitHubAuthState.prFeedError ?: gitHubAuthState.authError
                if (!errText.isNullOrBlank()) {
                    item(key = "pr_error_card") {
                        PrFeedErrorBanner(
                            message = errText,
                            onRetry = onRefreshRecentPrs,
                            onReconnect = onOpenGitHubOAuth
                        )
                    }
                }

                // PR Feed Results
                if (!gitHubAuthState.isLoadingRecentPrs && visiblePrs.isEmpty() && errText.isNullOrBlank()) {
                    item(key = "pr_empty_results") {
                        NoPullRequestsMatchCard(
                            hasActiveFilters = query.isNotEmpty() ||
                                gitHubAuthState.selectedRepoFilter != null ||
                                gitHubAuthState.selectedPrStateFilter != PrStateFilter.ALL,
                            onResetFilters = {
                                onSearchQueryChange("")
                                onSelectRepoFilter(null)
                                onSelectStateFilter(PrStateFilter.ALL)
                            },
                            onRefresh = onRefreshWorkspace
                        )
                    }
                } else {
                    items(
                        items = visiblePrs,
                        key = { "${it.owner}/${it.repo}#${it.number}" }
                    ) { pr ->
                        RecentPullRequestCard(
                            pr = pr,
                            isAnalyzingPr = isAnalyzingPr,
                            onReviewClick = { onReviewPullRequest(pr) }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun ConnectGitHubPrEmptyCard(
    oauthConfigured: Boolean,
    onOpenGitHubOAuth: () -> Unit,
    onOpenManualAnalyzer: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pr_connect_github_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Cyan400.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Cyan400.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.9f, size.height * 0.15f),
                            radius = size.width * 0.7f
                        )
                    )
                }
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = Cyan900.copy(alpha = 0.6f),
                shape = CircleShape,
                modifier = Modifier.size(60.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.CallMerge,
                        contentDescription = "GitHub Pull Requests",
                        tint = Cyan400,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Sync Your GitHub Pull Requests",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Sign in with GitHub OAuth2 to fetch recent open, merged, and closed pull requests across your public and private repositories, then launch instant Gemini code & security reviews with one tap.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!oauthConfigured) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = Amber900.copy(alpha = 0.35f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, Amber400.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tip: Configure GITHUB_CLIENT_ID in AI Studio Secrets to enable OAuth2 sign-in.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Amber400,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenGitHubOAuth,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pr_screen_connect_oauth_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.VpnKey,
                        contentDescription = "Connect GitHub via OAuth2",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Connect GitHub")
                }
                OutlinedButton(
                    onClick = onOpenManualAnalyzer,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pr_screen_manual_analyzer_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = "Analyze PR URL",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Paste PR URL")
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedGitHubBanner(
    session: GitHubOAuthSession,
    repoCount: Int,
    prCount: Int,
    onManageAccount: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pr_authenticated_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (session.avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = session.avatarUrl,
                    contentDescription = "GitHub avatar for ${session.login}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.AccountCircle,
                    contentDescription = "GitHub profile",
                    tint = Emerald400,
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "@${session.login}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$repoCount repo(s) synced • $prCount recent PR(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Emerald400
                )
            }
            TextButton(
                onClick = onManageAccount,
                modifier = Modifier.testTag("pr_manage_github_account_button")
            ) {
                Text("Account")
            }
        }
    }
}

@Composable
private fun RepoFilterRow(
    repos: List<GitHubUserRepoSummary>,
    selectedRepoFullName: String?,
    onSelectRepo: (String?) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("pr_repo_filter_row")
    ) {
        item(key = "repo_all") {
            FilterChip(
                selected = selectedRepoFullName == null,
                onClick = { onSelectRepo(null) },
                label = { Text("All Repos (${repos.size})") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("pr_repo_chip_all")
            )
        }
        items(repos, key = { it.fullName }) { repo ->
            val selected = selectedRepoFullName.equals(repo.fullName, ignoreCase = true)
            FilterChip(
                selected = selected,
                onClick = { onSelectRepo(if (selected) null else repo.fullName) },
                label = {
                    Text(
                        text = repo.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (repo.privateRepo) Icons.Filled.Lock else Icons.Filled.Public,
                        contentDescription = if (repo.privateRepo) "Private repository" else "Public repository",
                        modifier = Modifier.size(15.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun RecentPullRequestCard(
    pr: GitHubPrSummaryItem,
    isAnalyzingPr: Boolean,
    onReviewClick: () -> Unit
) {
    val context = LocalContext.current
    val (statusLabel, statusBg, statusFg) = when {
        pr.merged -> Triple("MERGED", Violet900.copy(alpha = 0.6f), Violet400)
        pr.draft -> Triple("DRAFT", Amber900.copy(alpha = 0.55f), Amber400)
        pr.state.equals("open", ignoreCase = true) -> Triple("OPEN", Emerald900.copy(alpha = 0.55f), Emerald400)
        else -> Triple("CLOSED", Rose900.copy(alpha = 0.55f), Rose400)
    }
    val relativeUpdated = remember(pr.updatedAt) { formatRelativeGitHubTimestamp(pr.updatedAt) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pr_card_${pr.owner}_${pr.repo}_${pr.number}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Top Row: Status pill, repo/number, relative updated time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = statusBg,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, statusFg.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${pr.owner}/${pr.repo}  #${pr.number}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (relativeUpdated.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = "Last updated",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = relativeUpdated,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // PR Title
            Text(
                text = pr.title.ifBlank { "Pull Request #${pr.number}" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Branch info (head -> base) when returned by /pulls endpoint
            if (pr.headBranch.isNotBlank() && pr.baseBranch.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "${pr.headBranch}  ->  ${pr.baseBranch}",
                        style = CodeTextStyle,
                        color = Cyan400,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom Row: Author + Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (pr.authorAvatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = pr.authorAvatarUrl,
                            contentDescription = "Author @${pr.authorLogin}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = "Author @${pr.authorLogin}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "@${pr.authorLogin}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (pr.htmlUrl.startsWith("https://github.com/")) {
                        IconButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pr.htmlUrl)))
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInNew,
                                contentDescription = "Open pull request on GitHub",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onReviewClick,
                        enabled = !isAnalyzingPr,
                        modifier = Modifier.testTag("pr_review_button_${pr.number}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "Analyze pull request with Gemini",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Review")
                    }
                }
            }
        }
    }
}

@Composable
private fun PrFeedErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onReconnect: () -> Unit
) {
    Surface(
        color = Rose900.copy(alpha = 0.42f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, Rose400.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pr_feed_error_banner")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = "GitHub API error",
                    tint = Rose400,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRetry) { Text("Retry") }
                TextButton(onClick = onReconnect) { Text("Reconnect GitHub") }
            }
        }
    }
}

@Composable
private fun NoPullRequestsMatchCard(
    hasActiveFilters: Boolean,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pr_feed_empty_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.CallMerge,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (hasActiveFilters) "No Matching Pull Requests" else "No Recent Pull Requests Found",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (hasActiveFilters) {
                    "Try clearing your search query or switching to All repositories and states."
                } else {
                    "We checked your synced repositories and recent activity on GitHub, but no pull requests were returned."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasActiveFilters) {
                    Button(onClick = onResetFilters) { Text("Reset Filters") }
                }
                OutlinedButton(onClick = onRefresh) { Text("Refresh") }
            }
        }
    }
}

private fun formatRelativeGitHubTimestamp(isoTimestamp: String): String {
    if (isoTimestamp.isBlank()) return ""
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val parsed = parser.parse(isoTimestamp) ?: return ""
        val diffMs = (System.currentTimeMillis() - parsed.time).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        when {
            minutes < 2L -> "Just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days < 30L -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.US).format(parsed)
        }
    }.getOrDefault("")
}
