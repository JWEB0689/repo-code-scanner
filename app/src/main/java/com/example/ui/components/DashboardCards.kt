package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CodeReviewRecord
import com.example.data.model.GroundingAdvisory
import com.example.data.model.RefactorCategory
import com.example.data.model.RiskLevel
import com.example.data.model.SecurityFinding
import com.example.data.model.SecuritySeverity
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber900
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Cyan900
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald900
import com.example.ui.theme.Rose400
import com.example.ui.theme.Rose900
import com.example.ui.theme.Violet400

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardHeroScoreCard(
    review: CodeReviewRecord,
    isVerifyingSearch: Boolean,
    isGeneratingFix: Boolean,
    onFixReview: () -> Unit,
    onVerifyWithSearch: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenAnalyzer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val risk = review.riskLevelEnum()
    val glowColor = when (risk) {
        RiskLevel.CRITICAL -> Rose400
        RiskLevel.HIGH -> Color(0xFFFB923C)
        RiskLevel.MEDIUM -> Amber400
        RiskLevel.LOW -> Emerald400
    }
    val qualityAccent = if (review.qualityScore >= 75) Emerald400 else if (review.qualityScore >= 50) Amber400 else Rose400
    val securityAccent = if (review.securityScore >= 75) Cyan400 else if (review.securityScore >= 50) Amber400 else Rose400

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_hero_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, glowColor.copy(alpha = 0.35f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.88f, size.height * 0.14f),
                            radius = size.width * 0.75f
                        )
                    )
                }
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (review.prNumber > 0L) {
                            "${review.repoFullName}  #${review.prNumber}"
                        } else {
                            review.repoFullName.ifBlank { "Custom Diff Audit" }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = review.title.ifBlank { "Pull Request Code Audit" },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                RiskLevelBadge(risk = risk)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Diff Churn Pill Row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricPill(
                    text = "+${review.additions} added",
                    accent = Emerald400,
                    background = Emerald900.copy(alpha = 0.4f)
                )
                MetricPill(
                    text = "-${review.deletions} removed",
                    accent = Rose400,
                    background = Rose900.copy(alpha = 0.38f)
                )
                MetricPill(
                    text = "${review.filesChanged.coerceAtLeast(1)} file(s)",
                    accent = Cyan400,
                    background = Cyan900.copy(alpha = 0.42f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Dual Score Rings + Category Tally Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScoreGaugeRing(
                    score = review.qualityScore.toInt(),
                    label = "Code Quality",
                    accentColor = qualityAccent
                )
                ScoreGaugeRing(
                    score = review.securityScore.toInt(),
                    label = "Security",
                    accentColor = securityAccent
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    CompactCountRow(
                        label = "Security Alerts",
                        count = review.findings.size,
                        accent = if (review.findings.isNotEmpty()) Rose400 else Emerald400
                    )
                    CompactCountRow(
                        label = "Perf Tips",
                        count = review.performanceTips.size,
                        accent = Amber400
                    )
                    CompactCountRow(
                        label = "Refactors",
                        count = review.refactors.size,
                        accent = Violet400
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onFixReview,
                enabled = !isGeneratingFix,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("dashboard_fix_review_button"),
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
                    Text("Generating Fixes & Diff...")
                } else {
                    Icon(
                        imageVector = Icons.Filled.AutoFixHigh,
                        contentDescription = "Generate fix and preview commit changes",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Fix Review & Preview Commit")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onVerifyWithSearch,
                    enabled = !isVerifyingSearch,
                    modifier = Modifier.testTag("dashboard_verify_search_button")
                ) {
                    if (isVerifyingSearch) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.TravelExplore,
                            contentDescription = "Verify with Google Search",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Verify Search")
                }

                OutlinedButton(
                    onClick = onOpenChat,
                    modifier = Modifier.testTag("dashboard_open_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "Discuss in AI Chat",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ask AI")
                }

                OutlinedButton(
                    onClick = onOpenAnalyzer,
                    modifier = Modifier.testTag("dashboard_inspect_diff_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = "Inspect full diff and refactors",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Inspect Diff")
                }
            }
        }
    }
}

@Composable
fun GeminiDiffSummaryCard(
    review: CodeReviewRecord,
    quickTldr: String?,
    groundingAdvisory: GroundingAdvisory?,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var expanded by remember(review.id, review.summary) { mutableStateOf(true) }
    val summaryText = review.summary.ifBlank {
        "No Gemini diff summary available yet. Run an analysis to generate a structured review."
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_gemini_summary_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Cyan400.copy(alpha = 0.32f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = Cyan900.copy(alpha = 0.55f),
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Gemini summary",
                                tint = Cyan400,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Gemini Diff Summary",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Deep architectural & behavioral synthesis",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(summaryText))
                            onCopied("Diff summary copied to clipboard")
                        },
                        modifier = Modifier.testTag("dashboard_copy_summary_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy Gemini diff summary",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.testTag("dashboard_toggle_summary_button")
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (expanded) "Collapse summary" else "Expand summary",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!quickTldr.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "INSTANT TL;DR",
                            style = MaterialTheme.typography.labelSmall,
                            color = Cyan400,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = quickTldr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.94f)
                    )

                    val effectiveAdvisory = groundingAdvisory ?: review.groundingSummary
                        .takeIf { it.isNotBlank() }
                        ?.let { GroundingAdvisory(it, emptyList()) }

                    if (effectiveAdvisory != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        GroundingAdvisoryCard(advisory = effectiveAdvisory)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardSecurityFindingsCard(
    findings: List<SecurityFinding>,
    onOpenSecurityLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSeverity by remember(findings) { mutableStateOf<SecuritySeverity?>(null) }

    val counts = remember(findings) {
        mapOf(
            SecuritySeverity.CRITICAL to findings.count { it.severityEnum() == SecuritySeverity.CRITICAL },
            SecuritySeverity.HIGH to findings.count { it.severityEnum() == SecuritySeverity.HIGH },
            SecuritySeverity.MEDIUM to findings.count { it.severityEnum() == SecuritySeverity.MEDIUM },
            SecuritySeverity.LOW to findings.count { it.severityEnum() == SecuritySeverity.LOW }
        )
    }

    val filteredFindings = remember(findings, selectedSeverity) {
        val sorted = findings.sortedByDescending { it.severityEnum().rank }
        if (selectedSeverity == null) sorted
        else sorted.filter { it.severityEnum() == selectedSeverity }
    }

    val borderTint = when {
        (counts[SecuritySeverity.CRITICAL] ?: 0) > 0 -> Rose400.copy(alpha = 0.45f)
        (counts[SecuritySeverity.HIGH] ?: 0) > 0 -> Color(0xFFFB923C).copy(alpha = 0.42f)
        findings.isNotEmpty() -> Amber400.copy(alpha = 0.35f)
        else -> Emerald400.copy(alpha = 0.38f)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_security_findings_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderTint)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = if (findings.isEmpty()) Emerald900.copy(alpha = 0.55f) else Rose900.copy(alpha = 0.55f),
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (findings.isEmpty()) Icons.Filled.VerifiedUser else Icons.Filled.Security,
                                contentDescription = "Security scan findings",
                                tint = if (findings.isEmpty()) Emerald400 else Rose400,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Security Scan Findings",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (findings.isEmpty()) {
                                "Static + Gemini audit passed cleanly"
                            } else {
                                "${findings.size} vulnerability signal(s) detected"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                TextButton(
                    onClick = onOpenSecurityLab,
                    modifier = Modifier.testTag("dashboard_open_security_lab_button")
                ) {
                    Text("Lab")
                }
            }

            if (findings.isEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    color = Emerald900.copy(alpha = 0.35f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "No vulnerabilities",
                            tint = Emerald400,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "All Clear",
                                style = MaterialTheme.typography.titleSmall,
                                color = Emerald400
                            )
                            Text(
                                text = "No hardcoded secrets, SQL injection, insecure storage, or weak crypto patterns were detected in this diff.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(14.dp))

                // Proportional Severity Breakdown Bar
                SeverityDistributionBar(
                    critical = counts[SecuritySeverity.CRITICAL] ?: 0,
                    high = counts[SecuritySeverity.HIGH] ?: 0,
                    medium = counts[SecuritySeverity.MEDIUM] ?: 0,
                    low = counts[SecuritySeverity.LOW] ?: 0
                )

                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedSeverity == null,
                        onClick = { selectedSeverity = null },
                        label = { Text("All (${findings.size})") },
                        modifier = Modifier.testTag("dashboard_sec_filter_all")
                    )
                    SecuritySeverity.entries.forEach { severity ->
                        val count = counts[severity] ?: 0
                        if (count > 0) {
                            FilterChip(
                                selected = selectedSeverity == severity,
                                onClick = {
                                    selectedSeverity = if (selectedSeverity == severity) null else severity
                                },
                                label = { Text("${severity.label} ($count)") },
                                modifier = Modifier.testTag("dashboard_sec_filter_${severity.name.lowercase()}")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filteredFindings.forEach { finding ->
                        SecurityFindingCard(finding = finding)
                    }
                }
            }
        }
    }
}

@Composable
private fun SeverityDistributionBar(
    critical: Int,
    high: Int,
    medium: Int,
    low: Int
) {
    val total = (critical + high + medium + low).coerceAtLeast(1)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
    ) {
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
        )
        val segments = listOf(
            critical to Rose400,
            high to Color(0xFFFB923C),
            medium to Amber400,
            low to Cyan400
        ).filter { it.first > 0 }

        var cursorX = 0f
        segments.forEachIndexed { idx, (count, color) ->
            val segWidth = if (idx == segments.lastIndex) {
                (size.width - cursorX).coerceAtLeast(0f)
            } else {
                (count.toFloat() / total.toFloat()) * size.width
            }
            drawRect(
                color = color,
                topLeft = Offset(cursorX, 0f),
                size = Size(segWidth, size.height)
            )
            cursorX += segWidth
        }
    }
}

@Composable
fun DashboardPerformanceTipsCard(
    review: CodeReviewRecord,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var completedIndices by remember(review.id) { mutableStateOf(setOf<Int>()) }
    var showComputationPatches by remember(review.id) { mutableStateOf(false) }

    val tips = review.performanceTips
    val computeRefactors = remember(review.refactors) {
        review.refactors.filter { it.categoryEnum() == RefactorCategory.COMPUTATION_OPTIMIZATION }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_performance_tips_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Amber400.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = Amber900.copy(alpha = 0.55f),
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = "Performance optimization tips",
                                tint = Amber400,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Performance Optimization Tips",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (tips.isEmpty()) {
                                "Runtime, memory & recomposition insights"
                            } else {
                                "${completedIndices.size}/${tips.size} action item(s) checked"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (tips.isNotEmpty()) {
                    Surface(
                        color = Amber900.copy(alpha = 0.45f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, Amber400.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "${tips.size} TIPS",
                            style = MaterialTheme.typography.labelSmall,
                            color = Amber400,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (tips.isEmpty() && computeRefactors.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = Amber400,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "No performance bottlenecks flagged for this diff. Run a full Gemini AI review on complex diffs to surface allocation and threading tips.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tips.forEachIndexed { idx, tip ->
                        val isDone = idx in completedIndices
                        Surface(
                            color = if (isDone) {
                                Emerald900.copy(alpha = 0.25f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                1.dp,
                                if (isDone) Emerald400.copy(alpha = 0.35f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    completedIndices = if (isDone) completedIndices - idx else completedIndices + idx
                                }
                                .testTag("dashboard_perf_tip_$idx")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = if (isDone) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = if (isDone) "Tip completed" else "Mark tip completed",
                                    tint = if (isDone) Emerald400 else Amber400,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "OPTIMIZATION #${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isDone) Emerald400 else Amber400,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = tip,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isDone) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(tip))
                                        onCopied("Performance tip copied")
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy performance tip",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (computeRefactors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { showComputationPatches = !showComputationPatches }
                        .padding(vertical = 8.dp)
                        .testTag("dashboard_toggle_compute_refactors"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = Amber400,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Heavy Computation Refactors (${computeRefactors.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = if (showComputationPatches) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showComputationPatches) "Hide computation refactors" else "Show computation refactors",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(
                    visible = showComputationPatches,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        computeRefactors.forEach { refactor ->
                            RefactorSuggestionCard(
                                refactor = refactor,
                                onCopied = { onCopied("Refactored code copied") }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    text: String,
    accent: Color,
    background: Color
) {
    Surface(
        color = background,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CompactCountRow(
    label: String,
    count: Int,
    accent: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            color = accent.copy(alpha = 0.16f),
            shape = CircleShape,
            modifier = Modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
