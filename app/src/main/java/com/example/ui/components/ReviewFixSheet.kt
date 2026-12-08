package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ReviewFixFilePatch
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber900
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Cyan900
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald900
import com.example.ui.theme.Rose400
import com.example.ui.theme.Rose900
import com.example.viewmodel.ReviewFixUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReviewFixSheet(
    state: ReviewFixUiState,
    onDismiss: () -> Unit,
    onRegenerate: () -> Unit,
    onToggleFileSelected: (String) -> Unit,
    onCommitMessageChange: (String) -> Unit,
    onCommitToGitHub: () -> Unit,
    onOpenGitHubConnect: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .testTag("review_fix_sheet")
        ) {
            // Header Row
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
                        color = Emerald900.copy(alpha = 0.55f),
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.AutoFixHigh,
                                contentDescription = "Automated review fix",
                                tint = Emerald400,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Fix & Commit Preview",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val subtitle = state.fixPlan?.let { plan ->
                            if (plan.prNumber > 0L) {
                                "${plan.repoFullName} #${plan.prNumber}"
                            } else {
                                plan.reviewTitle
                            }
                        } ?: "Generating code fixes from review"
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRegenerate,
                        enabled = !state.isGenerating && !state.isCommitting,
                        modifier = Modifier.testTag("fix_sheet_regenerate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Regenerate fixes",
                            tint = Cyan400
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("fix_sheet_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close fix preview"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Generating / Committing Progress Banner
            if (state.isGenerating || state.isCommitting) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, Cyan400.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Cyan400
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = state.progressMessage ?: if (state.isCommitting) "Committing changes..." else "Generating fixes...",
                                style = MaterialTheme.typography.titleSmall,
                                color = Cyan400
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // Error Banner
            if (!state.errorMessage.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    border = BorderStroke(1.dp, Rose400.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Fix error",
                            tint = Rose400,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Success Banner
            if (!state.successMessage.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Emerald900.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Committed",
                            tint = Emerald400,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.successMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            val plan = state.fixPlan
            if (plan == null && !state.isGenerating) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No fix patch generated yet.",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(onClick = onRegenerate) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate Fixes")
                        }
                    }
                }
            } else if (plan != null) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Summary + Branch + Diff Stats Card
                    item(key = "fix_summary_header") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (plan.targetBranch.isNotBlank()) {
                                        FixStatPill(
                                            text = "branch: ${plan.targetBranch}",
                                            fg = Cyan400,
                                            bg = Cyan900.copy(alpha = 0.5f)
                                        )
                                    }
                                    FixStatPill(
                                        text = "+${plan.totalAdditions}",
                                        fg = Emerald400,
                                        bg = Emerald900.copy(alpha = 0.45f)
                                    )
                                    FixStatPill(
                                        text = "-${plan.totalDeletions}",
                                        fg = Rose400,
                                        bg = Rose900.copy(alpha = 0.45f)
                                    )
                                    FixStatPill(
                                        text = "${plan.files.size} file(s)",
                                        fg = Amber400,
                                        bg = Amber900.copy(alpha = 0.45f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "CHANGES TO COMMIT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Emerald400,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = plan.fixSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (plan.modelUsed.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Generated by ${plan.modelUsed}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Individual File Diff Cards
                    items(plan.files, key = { it.filePath }) { filePatch ->
                        FileFixDiffCard(
                            patch = filePatch,
                            allowSelection = plan.canCommitToGitHub && !state.isCommitting,
                            onToggleSelected = { onToggleFileSelected(filePatch.filePath) },
                            onCopyDiff = {
                                clipboard.setText(AnnotatedString(filePatch.unifiedDiff))
                                onCopiedNotice("Unified diff copied for ${filePatch.filePath.substringAfterLast('/')}")
                            },
                            onCopyFixedFile = {
                                clipboard.setText(AnnotatedString(filePatch.fixedContent))
                                onCopiedNotice("Fixed file copied for ${filePatch.filePath.substringAfterLast('/')}")
                            },
                            onOpenCommitUrl = { url -> openExternalUrl(url) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(12.dp))

                // Commit Section Footer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (plan.canCommitToGitHub) {
                        OutlinedTextField(
                            value = state.commitMessage,
                            onValueChange = onCommitMessageChange,
                            label = { Text("Commit message") },
                            placeholder = { Text("fix: resolve security and refactor findings") },
                            singleLine = true,
                            enabled = !state.isCommitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("fix_commit_message_input")
                        )

                        val readyCount = plan.selectedFileCount
                        val allCommitted = plan.files.any { it.isCommitted } && readyCount == 0
                        Button(
                            onClick = onCommitToGitHub,
                            enabled = !state.isCommitting && !state.isGenerating && readyCount > 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("commit_fixes_to_github_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Emerald400,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            if (state.isCommitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Committing to ${plan.targetBranch}...")
                            } else if (allCommitted) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("All Selected Fixes Committed")
                            } else {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Commit $readyCount File(s) to ${plan.targetBranch}")
                            }
                        }
                    } else {
                        if (!plan.commitBlockerReason.isNullOrBlank()) {
                            Surface(
                                color = Amber900.copy(alpha = 0.35f),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, Amber400.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = plan.commitBlockerReason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (plan.prNumber > 0L) {
                                Button(
                                    onClick = onOpenGitHubConnect,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("fix_connect_github_button")
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Connect GitHub", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val combinedPatch = plan.files.joinToString("\n\n") { it.unifiedDiff }
                                    clipboard.setText(AnnotatedString(combinedPatch))
                                    onCopiedNotice("Full unified patch copied to clipboard")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("fix_copy_full_patch_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Patch", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileFixDiffCard(
    patch: ReviewFixFilePatch,
    allowSelection: Boolean,
    onToggleSelected: () -> Unit,
    onCopyDiff: () -> Unit,
    onCopyFixedFile: () -> Unit,
    onOpenCommitUrl: (String) -> Unit
) {
    var viewTab by remember(patch.filePath) { mutableIntStateOf(0) } // 0 = Unified Diff, 1 = Full Fixed File

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            when {
                patch.isCommitted -> Emerald400.copy(alpha = 0.6f)
                !patch.commitError.isNullOrBlank() -> Rose400.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            }
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fix_file_card_${patch.filePath.substringAfterLast('/')}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (allowSelection && patch.hasChanges && !patch.isCommitted) {
                    Checkbox(
                        checked = patch.selectedForCommit,
                        onCheckedChange = { onToggleSelected() },
                        modifier = Modifier.testTag("fix_select_${patch.filePath.substringAfterLast('/')}")
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = patch.filePath,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FixStatPill(
                            text = "+${patch.additions}",
                            fg = Emerald400,
                            bg = Emerald900.copy(alpha = 0.45f)
                        )
                        FixStatPill(
                            text = "-${patch.deletions}",
                            fg = Rose400,
                            bg = Rose900.copy(alpha = 0.45f)
                        )
                        if (patch.isCommitted) {
                            FixStatPill(
                                text = "COMMITTED ${patch.committedSha.orEmpty().take(7)}",
                                fg = Emerald400,
                                bg = Emerald900.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
                IconButton(onClick = if (viewTab == 0) onCopyDiff else onCopyFixedFile) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = if (viewTab == 0) "Copy unified diff" else "Copy fixed file",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (patch.summary.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = patch.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (patch.addressedIssues.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    patch.addressedIssues.take(5).forEach { issue ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = issue,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (!patch.committedHtmlUrl.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onOpenCommitUrl(patch.committedHtmlUrl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View Commit on GitHub (${patch.committedSha.orEmpty().take(7)})")
                }
            }

            if (!patch.commitError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = patch.commitError,
                    style = MaterialTheme.typography.bodySmall,
                    color = Rose400
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Toggle between Unified Diff (Changes to Commit) and Full Fixed File
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = viewTab == 0,
                    onClick = { viewTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Difference,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                ) {
                    Text("Diff to Commit", style = MaterialTheme.typography.labelMedium)
                }
                SegmentedButton(
                    selected = viewTab == 1,
                    onClick = { viewTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                ) {
                    Text("Fixed File", style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (viewTab == 0) {
                DiffPatchViewer(diffText = patch.unifiedDiff)
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Box(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = patch.fixedContent.lines().take(240).joinToString("\n"),
                            style = CodeTextStyle,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FixStatPill(
    text: String,
    fg: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}
