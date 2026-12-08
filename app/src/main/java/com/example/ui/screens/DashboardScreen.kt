package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CodeReviewRecord
import com.example.data.model.RiskLevel
import com.example.data.model.SecuritySeverity
import com.example.ui.components.DashboardHeroScoreCard
import com.example.ui.components.DashboardPerformanceTipsCard
import com.example.ui.components.DashboardSecurityFindingsCard
import com.example.ui.components.GeminiDiffSummaryCard
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Rose400
import com.example.viewmodel.AnalyzerUiState
import com.example.viewmodel.GeminiKeyUiState
import com.example.viewmodel.GitHubAuthUiState

@Composable
fun DashboardScreen(
    analyzerState: AnalyzerUiState,
    gitHubAuthState: GitHubAuthUiState,
    geminiKeyState: GeminiKeyUiState,
    reviews: List<CodeReviewRecord>,
    onSelectReview: (CodeReviewRecord) -> Unit,
    onOpenAnalyzer: () -> Unit,
    onRunSampleAudit: () -> Unit,
    onFixReview: (CodeReviewRecord) -> Unit,
    isGeneratingFix: Boolean,
    onVerifyWithSearch: () -> Unit,
    onOpenSecurityLab: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenGitHubConnect: () -> Unit,
    onOpenGeminiKeySetup: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    val activeReview = analyzerState.activeReview ?: reviews.firstOrNull()
    val isActiveReviewSameAsAnalyzer = activeReview != null &&
        analyzerState.activeReview?.id == activeReview.id &&
        analyzerState.activeReview?.title == activeReview.title

    val portfolioMetrics = remember(reviews, activeReview) {
        val all = if (reviews.isNotEmpty()) reviews else listOfNotNull(activeReview)
        val total = all.size
        val avgQuality = if (total > 0) all.map { it.qualityScore }.average().toInt() else 0
        val avgSecurity = if (total > 0) all.map { it.securityScore }.average().toInt() else 0
        val criticalCount = all.sumOf { rec ->
            rec.findings.count { it.severityEnum() == SecuritySeverity.CRITICAL }
        }
        PortfolioSnapshot(total, avgQuality, avgSecurity, criticalCount)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        val useTwoColumnBento = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header + Quick Action Bar
            item(key = "dashboard_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Review Dashboard",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = gitHubAuthState.session?.let {
                                "Connected to @${it.login} • ${gitHubAuthState.myRepos.size} repo(s) synced"
                            } ?: "Gemini diff summaries, security scans & performance tips",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = onOpenAnalyzer,
                        modifier = Modifier.testTag("dashboard_new_audit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "New PR audit",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Audit")
                    }
                }
            }

            // Direct Service Connection Controls (GitHub + Gemini API Key)
            item(key = "dashboard_quick_connections") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val gitHubConnected = gitHubAuthState.session != null
                    OutlinedButton(
                        onClick = onOpenGitHubConnect,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_connect_github_button"),
                        border = BorderStroke(
                            1.dp,
                            if (gitHubConnected) Emerald400.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Icon(
                            imageVector = if (gitHubConnected) Icons.Filled.CheckCircle else Icons.Filled.Code,
                            contentDescription = "Connect GitHub",
                            tint = if (gitHubConnected) Emerald400 else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = gitHubAuthState.session?.let { "@${it.login}" } ?: "Connect GitHub",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    val geminiConnected = geminiKeyState.hasCustomApiKey
                    OutlinedButton(
                        onClick = onOpenGeminiKeySetup,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_gemini_key_button"),
                        border = BorderStroke(
                            1.dp,
                            if (geminiConnected) Emerald400.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Icon(
                            imageVector = if (geminiConnected) Icons.Filled.CheckCircle else Icons.Filled.Key,
                            contentDescription = "Configure Gemini API Key",
                            tint = if (geminiConnected) Emerald400 else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (geminiConnected) "Gemini Key Set" else "Gemini API Key",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Live Streaming Progress Card while Gemini / GitHub is actively running
            if (analyzerState.isFetchingGitHub || analyzerState.isAnalyzingAi) {
                item(key = "dashboard_live_progress") {
                    LiveAnalysisStatusCard(analyzerState = analyzerState)
                }
            }

            // Aggregate Workspace Metrics Strip when at least 1 review exists
            if (portfolioMetrics.totalReviews > 0) {
                item(key = "dashboard_portfolio_strip") {
                    PortfolioKpiStrip(snapshot = portfolioMetrics)
                }
            }

            // Review Selector Ribbon when multiple saved reviews exist
            if (reviews.size > 1) {
                item(key = "dashboard_review_switcher") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "RECENT AUDITED PULL REQUESTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("dashboard_review_selector_row")
                        ) {
                            items(reviews.take(12), key = { it.id.ifBlank { "${it.repoFullName}_${it.prNumber}_${it.title}" } }) { rec ->
                                val isSelected = activeReview?.id == rec.id && activeReview.title == rec.title
                                ReviewSelectorChipCard(
                                    review = rec,
                                    selected = isSelected,
                                    onClick = { onSelectReview(rec) }
                                )
                            }
                        }
                    }
                }
            }

            if (activeReview == null) {
                item(key = "dashboard_empty_state") {
                    DashboardEmptyStateCard(
                        isAnalyzing = analyzerState.isAnalyzingAi,
                        onRunSampleAudit = onRunSampleAudit,
                        onOpenAnalyzer = onOpenAnalyzer
                    )
                }
            } else {
                // Hero Telemetry & Dual Score Gauge Card
                item(key = "dashboard_hero_score") {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + slideInVertically { it / 6 }
                    ) {
                        DashboardHeroScoreCard(
                            review = activeReview,
                            isVerifyingSearch = analyzerState.isVerifyingSearch,
                            isGeneratingFix = isGeneratingFix,
                            onFixReview = { onFixReview(activeReview) },
                            onVerifyWithSearch = {
                                if (!isActiveReviewSameAsAnalyzer) {
                                    onSelectReview(activeReview)
                                }
                                onVerifyWithSearch()
                            },
                            onOpenChat = {
                                if (!isActiveReviewSameAsAnalyzer) {
                                    onSelectReview(activeReview)
                                }
                                onOpenChat()
                            },
                            onOpenAnalyzer = {
                                if (!isActiveReviewSameAsAnalyzer) {
                                    onSelectReview(activeReview)
                                }
                                onOpenAnalyzer()
                            }
                        )
                    }
                }

                // Card 1: Gemini-Powered Diff Summary Card
                item(key = "dashboard_gemini_summary") {
                    GeminiDiffSummaryCard(
                        review = activeReview,
                        quickTldr = if (isActiveReviewSameAsAnalyzer) analyzerState.quickTldr else null,
                        groundingAdvisory = if (isActiveReviewSameAsAnalyzer) analyzerState.groundingAdvisory else null,
                        onCopied = onCopiedNotice
                    )
                }

                // Cards 2 & 3: Security Scan Findings + Performance Optimization Tips
                // Rendered side-by-side on tablets/foldables, stacked on phones
                if (useTwoColumnBento) {
                    item(key = "dashboard_bento_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            DashboardSecurityFindingsCard(
                                findings = activeReview.findings,
                                onOpenSecurityLab = onOpenSecurityLab,
                                modifier = Modifier.weight(1f)
                            )
                            DashboardPerformanceTipsCard(
                                review = activeReview,
                                onCopied = onCopiedNotice,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    item(key = "dashboard_security_card") {
                        DashboardSecurityFindingsCard(
                            findings = activeReview.findings,
                            onOpenSecurityLab = onOpenSecurityLab
                        )
                    }
                    item(key = "dashboard_perf_card") {
                        DashboardPerformanceTipsCard(
                            review = activeReview,
                            onCopied = onCopiedNotice
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

private data class PortfolioSnapshot(
    val totalReviews: Int,
    val avgQuality: Int,
    val avgSecurity: Int,
    val criticalFindings: Int
)

@Composable
private fun PortfolioKpiStrip(snapshot: PortfolioSnapshot) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_kpi_strip"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        KpiTile(
            label = "Audits",
            value = "${snapshot.totalReviews}",
            accent = Cyan400,
            modifier = Modifier.weight(1f)
        )
        KpiTile(
            label = "Avg Quality",
            value = "${snapshot.avgQuality}",
            accent = Emerald400,
            modifier = Modifier.weight(1f)
        )
        KpiTile(
            label = "Avg Security",
            value = "${snapshot.avgSecurity}",
            accent = Amber400,
            modifier = Modifier.weight(1f)
        )
        KpiTile(
            label = "Critical",
            value = "${snapshot.criticalFindings}",
            accent = if (snapshot.criticalFindings > 0) Rose400 else Emerald400,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReviewSelectorChipCard(
    review: CodeReviewRecord,
    selected: Boolean,
    onClick: () -> Unit
) {
    val dotColor = when (review.riskLevelEnum()) {
        RiskLevel.CRITICAL -> Rose400
        RiskLevel.HIGH -> Color(0xFFFB923C)
        RiskLevel.MEDIUM -> Amber400
        RiskLevel.LOW -> Emerald400
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .widthIn(min = 160.dp, max = 230.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = dotColor,
                    shape = CircleShape,
                    modifier = Modifier.size(8.dp)
                ) {}
                Text(
                    text = if (review.prNumber > 0L) "${review.repoFullName} #${review.prNumber}" else review.repoFullName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = review.title.ifBlank { "Untitled Review" },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LiveAnalysisStatusCard(analyzerState: AnalyzerUiState) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_live_status_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Cyan400.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "Gemini analysis running",
                    tint = Cyan400,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (analyzerState.isFetchingGitHub) {
                        "Fetching Pull Request diff from GitHub..."
                    } else {
                        "Firebase AI (Gemini Free Tier) analyzing diff..."
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = Cyan400
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (!analyzerState.quickTldr.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = analyzerState.quickTldr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (analyzerState.staticFindings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Static scanner already flagged ${analyzerState.staticFindings.size} security finding(s) while deep analysis completes.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Rose400
                )
            }
        }
    }
}

@Composable
private fun DashboardEmptyStateCard(
    isAnalyzing: Boolean,
    onRunSampleAudit: () -> Unit,
    onOpenAnalyzer: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_empty_state_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_reviews_1795902285769),
                contentDescription = "DiffCraft review dashboard preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Dashboard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Your Code Quality Dashboard Awaits",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Run a Gemini pull request review to populate your diff summary, severity-ranked security scan findings, and actionable performance optimization cards here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 3 Preview Feature Chips showing what the Dashboard surfaces
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EmptyPreviewPill(
                    icon = Icons.Filled.AutoAwesome,
                    label = "Diff Summary",
                    accent = Cyan400,
                    modifier = Modifier.weight(1f)
                )
                EmptyPreviewPill(
                    icon = Icons.Filled.Security,
                    label = "Security Scan",
                    accent = Rose400,
                    modifier = Modifier.weight(1f)
                )
                EmptyPreviewPill(
                    icon = Icons.Filled.Speed,
                    label = "Perf Tips",
                    accent = Amber400,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRunSampleAudit,
                    enabled = !isAnalyzing,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_run_sample_audit_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Run sample PR audit",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Audit Sample PR")
                }
                OutlinedButton(
                    onClick = onOpenAnalyzer,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dashboard_go_to_analyzer_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = "Open PR analyzer",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Analyzer")
                }
            }
        }
    }
}

@Composable
private fun EmptyPreviewPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
