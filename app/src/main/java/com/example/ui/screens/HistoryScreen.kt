package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CodeReviewRecord
import com.example.data.model.RiskLevel
import com.example.data.model.TrackedRepo
import com.example.ui.components.RefactorSuggestionCard
import com.example.ui.components.RiskLevelBadge
import com.example.ui.components.SecurityFindingCard
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Rose400

private enum class HistoryFilter(val label: String) {
    ALL("All Reviews"),
    BOOKMARKED("Bookmarked"),
    HIGH_RISK("High / Critical Risk")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    reviews: List<CodeReviewRecord>,
    trackedRepos: List<TrackedRepo>,
    onToggleBookmark: (CodeReviewRecord) -> Unit,
    onUpdateNotes: (String, String) -> Unit,
    onDeleteReview: (String) -> Unit,
    onOpenInAnalyzer: (CodeReviewRecord) -> Unit,
    onBrowseTrackedRepo: (String) -> Unit,
    onDeleteTrackedRepo: (String) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var inspectedReviewId by remember { mutableStateOf<String?>(null) }

    val inspectedReview = remember(reviews, inspectedReviewId) {
        reviews.firstOrNull { it.id == inspectedReviewId }
    }

    if (inspectedReview != null) {
        BackHandler { inspectedReviewId = null }
        ReviewDetailSubScreen(
            review = inspectedReview,
            onBack = { inspectedReviewId = null },
            onToggleBookmark = { onToggleBookmark(inspectedReview) },
            onSaveNotes = { notes -> onUpdateNotes(inspectedReview.id, notes) },
            onOpenInAnalyzer = {
                onOpenInAnalyzer(inspectedReview)
                inspectedReviewId = null
            }
        )
        return
    }

    val filtered = remember(reviews, selectedFilter) {
        when (selectedFilter) {
            HistoryFilter.ALL -> reviews
            HistoryFilter.BOOKMARKED -> reviews.filter { it.bookmarked }
            HistoryFilter.HIGH_RISK -> reviews.filter {
                it.riskLevelEnum() == RiskLevel.HIGH || it.riskLevelEnum() == RiskLevel.CRITICAL
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (trackedRepos.isNotEmpty()) {
                item {
                    Text(
                        text = "Tracked Repositories (${trackedRepos.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        trackedRepos.forEach { repo ->
                            InputChip(
                                selected = false,
                                onClick = { onBrowseTrackedRepo(repo.fullName) },
                                label = { Text(repo.fullName, style = MaterialTheme.typography.labelMedium) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove tracked repository",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onDeleteTrackedRepo(repo.id) }
                                    )
                                }
                            )
                        }
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HistoryFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_reviews_1795902285769),
                                contentDescription = "No saved code reviews yet",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "No Saved PR Reviews Yet",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Analyze any GitHub pull request or pasted diff to automatically sync quality scores, refactoring patches, and security findings here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id.ifBlank { it.title } }) { review ->
                    SavedReviewCard(
                        review = review,
                        onClick = { inspectedReviewId = review.id },
                        onToggleBookmark = { onToggleBookmark(review) },
                        onDelete = { onDeleteReview(review.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedReviewCard(
    review: CodeReviewRecord,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("saved_review_card_${review.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (review.prNumber > 0) "${review.repoFullName} #${review.prNumber}" else review.repoFullName,
                    style = MaterialTheme.typography.labelMedium,
                    color = Cyan400
                )
                RiskLevelBadge(risk = review.riskLevelEnum())
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = review.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = review.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Q:${review.qualityScore}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Emerald400
                    )
                    Text(
                        text = "S:${review.securityScore}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (review.securityScore >= 75) Cyan400 else Rose400
                    )
                    Text(
                        text = "${review.refactorCount} refactors",
                        style = MaterialTheme.typography.labelMedium,
                        color = Amber400
                    )
                }

                Row {
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            imageVector = if (review.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = "Toggle bookmark",
                            tint = if (review.bookmarked) Amber400 else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete review",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewDetailSubScreen(
    review: CodeReviewRecord,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSaveNotes: (String) -> Unit,
    onOpenInAnalyzer: () -> Unit
) {
    var notesDraft by remember(review.id, review.notes) { mutableStateOf(review.notes) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Back")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(onClick = onToggleBookmark) {
                            Icon(
                                imageVector = if (review.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = "Bookmark",
                                tint = if (review.bookmarked) Amber400 else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Button(onClick = onOpenInAnalyzer) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Workspace")
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (review.prNumber > 0) "${review.repoFullName} #${review.prNumber}" else review.repoFullName,
                            style = MaterialTheme.typography.labelMedium,
                            color = Cyan400
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(review.title, style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(review.summary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("REVIEWER NOTES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = notesDraft,
                            onValueChange = { notesDraft = it },
                            placeholder = { Text("Add merge approval notes or action items...") },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onSaveNotes(notesDraft) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("save_review_notes_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Notes")
                        }
                    }
                }
            }

            if (review.findings.isNotEmpty()) {
                item {
                    Text(
                        text = "Security Findings (${review.findings.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(review.findings) { finding ->
                    SecurityFindingCard(finding = finding)
                }
            }

            if (review.refactors.isNotEmpty()) {
                item {
                    Text(
                        text = "Refactoring Suggestions (${review.refactors.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(review.refactors) { refactor ->
                    RefactorSuggestionCard(refactor = refactor)
                }
            }
        }
    }
}
