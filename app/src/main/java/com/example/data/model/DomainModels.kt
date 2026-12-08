package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SecuritySeverity(val label: String, val rank: Int) {
    CRITICAL("CRITICAL", 4),
    HIGH("HIGH", 3),
    MEDIUM("MEDIUM", 2),
    LOW("LOW", 1);

    companion object {
        fun fromRaw(raw: String?): SecuritySeverity =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LOW
    }
}

enum class SecurityCategory(val label: String) {
    SECRETS("Hardcoded Secrets"),
    SQL_INJECTION("SQL Injection"),
    INSECURE_STORAGE("Insecure Storage"),
    NETWORK_WEBVIEW("Network & WebView"),
    CRYPTO("Weak Cryptography"),
    AUTH_LOGIC("Auth & Logic");

    companion object {
        fun fromRaw(raw: String?): SecurityCategory =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: AUTH_LOGIC
    }
}

enum class RefactorCategory(val label: String) {
    VARIABLE_NAMING("Clarity & Naming"),
    KOTLIN_IDIOM("Kotlin Idioms"),
    COMPUTATION_OPTIMIZATION("Heavy Computation"),
    ARCHITECTURE("Code Structure");

    companion object {
        fun fromRaw(raw: String?): RefactorCategory =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ARCHITECTURE
    }
}

enum class RiskLevel(val label: String) {
    LOW("LOW"),
    MEDIUM("MEDIUM"),
    HIGH("HIGH"),
    CRITICAL("CRITICAL");

    companion object {
        fun fromRaw(raw: String?): RiskLevel =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MEDIUM
    }
}

@Keep
@IgnoreExtraProperties
data class SecurityFinding(
    val title: String = "",
    val severity: String = SecuritySeverity.MEDIUM.name,
    val category: String = SecurityCategory.AUTH_LOGIC.name,
    val filePath: String = "",
    val lineHint: String = "",
    val description: String = "",
    val remediation: String = "",
    val source: String = "STATIC_SCANNER"
) {
    fun severityEnum(): SecuritySeverity = SecuritySeverity.fromRaw(severity)
    fun categoryEnum(): SecurityCategory = SecurityCategory.fromRaw(category)

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "title" to title.take(180),
        "severity" to severityEnum().name,
        "category" to categoryEnum().name,
        "filePath" to filePath.take(200),
        "lineHint" to lineHint.take(40),
        "description" to description.take(600),
        "remediation" to remediation.take(800),
        "source" to source.take(40)
    )
}

@Keep
@IgnoreExtraProperties
data class RefactorSuggestion(
    val title: String = "",
    val category: String = RefactorCategory.KOTLIN_IDIOM.name,
    val impact: String = "MEDIUM",
    val filePath: String = "",
    val explanation: String = "",
    val beforeCode: String = "",
    val afterCode: String = ""
) {
    fun categoryEnum(): RefactorCategory = RefactorCategory.fromRaw(category)

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "title" to title.take(180),
        "category" to categoryEnum().name,
        "impact" to impact.uppercase().take(20),
        "filePath" to filePath.take(200),
        "explanation" to explanation.take(600),
        "beforeCode" to beforeCode.take(1200),
        "afterCode" to afterCode.take(1200)
    )
}

@Keep
@IgnoreExtraProperties
data class CodeReviewRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val repoFullName: String = "",
    val prNumber: Long = 0L,
    val title: String = "",
    val sourceUrl: String = "",
    val summary: String = "",
    val qualityScore: Long = 0L,
    val securityScore: Long = 0L,
    val riskLevel: String = RiskLevel.MEDIUM.name,
    val additions: Long = 0L,
    val deletions: Long = 0L,
    val filesChanged: Long = 0L,
    val diffSnippet: String = "",
    val securityCount: Long = 0L,
    val refactorCount: Long = 0L,
    val perfCount: Long = 0L,
    val bookmarked: Boolean = false,
    val notes: String = "",
    val findings: List<SecurityFinding> = emptyList(),
    val refactors: List<RefactorSuggestion> = emptyList(),
    val performanceTips: List<String> = emptyList(),
    val groundingSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun riskLevelEnum(): RiskLevel = RiskLevel.fromRaw(riskLevel)

    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val boundedFindings = findings.take(30).map { it.toFirestoreMap() }
        val boundedRefactors = refactors.take(30).map { it.toFirestoreMap() }
        val boundedPerf = performanceTips.take(20).map { it.take(500) }
        val raw = mutableMapOf<String, Any?>(
            "userId" to ownerUid,
            "repoFullName" to repoFullName.ifBlank { "Custom Diff" }.take(150),
            "prNumber" to prNumber.coerceIn(0L, 9_999_999L),
            "title" to title.ifBlank { "Untitled Code Review" }.take(200),
            "sourceUrl" to sourceUrl.take(500).ifBlank { null },
            "summary" to summary.ifBlank { "Review generated by DiffCraft." }.take(4000),
            "qualityScore" to qualityScore.coerceIn(0L, 100L),
            "securityScore" to securityScore.coerceIn(0L, 100L),
            "riskLevel" to riskLevelEnum().name,
            "additions" to additions.coerceIn(0L, 10_000_000L),
            "deletions" to deletions.coerceIn(0L, 10_000_000L),
            "filesChanged" to filesChanged.coerceIn(0L, 100_000L),
            "diffSnippet" to diffSnippet.take(12000).ifBlank { null },
            "securityCount" to boundedFindings.size.toLong(),
            "refactorCount" to boundedRefactors.size.toLong(),
            "perfCount" to boundedPerf.size.toLong(),
            "bookmarked" to bookmarked,
            "notes" to notes.take(2000).ifBlank { null },
            "findings" to boundedFindings,
            "refactors" to boundedRefactors,
            "performanceTips" to boundedPerf,
            "groundingSummary" to groundingSummary.take(4000).ifBlank { null },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class TrackedRepo(
    @DocumentId val id: String = "",
    val userId: String = "",
    val owner: String = "",
    val name: String = "",
    val fullName: String = "",
    val defaultBranch: String = "main",
    val description: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to ownerUid,
            "owner" to owner.trim().take(100),
            "name" to name.trim().take(100),
            "fullName" to fullName.trim().take(205),
            "defaultBranch" to defaultBranch.ifBlank { "main" }.take(100),
            "description" to description.take(400).ifBlank { null },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val text: String = "",
    val contextTitle: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val safeRole = if (role == "model") "model" else "user"
        val raw = mutableMapOf<String, Any?>(
            "userId" to ownerUid,
            "role" to safeRole,
            "text" to text.ifBlank { "..." }.take(12000),
            "contextTitle" to contextTitle.take(200).ifBlank { null },
            "createdAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

data class GroundingSource(
    val title: String,
    val url: String
)

data class GroundingAdvisory(
    val summaryText: String,
    val sources: List<GroundingSource>
)

data class PrFileChange(
    val filename: String,
    val status: String,
    val additions: Int,
    val deletions: Int,
    val patch: String
)

data class GitHubPrPayload(
    val owner: String,
    val repo: String,
    val number: Int,
    val title: String,
    val body: String,
    val authorLogin: String,
    val authorAvatarUrl: String,
    val htmlUrl: String,
    val headBranch: String,
    val baseBranch: String,
    val additions: Int,
    val deletions: Int,
    val changedFiles: Int,
    val state: String,
    val files: List<PrFileChange>,
    val headRepoOwner: String = owner,
    val headRepoName: String = repo
) {
    val fullRepoName: String get() = "$owner/$repo"
    val targetHeadRepoFullName: String get() = "$headRepoOwner/$headRepoName"

    fun buildCombinedDiff(maxChars: Int = 24000): String {
        val sb = StringBuilder()
        for (file in files) {
            if (sb.length >= maxChars) break
            sb.append("### File: ${file.filename} (${file.status}, +${file.additions}/-${file.deletions})\n")
            if (file.patch.isNotBlank()) {
                val remaining = maxChars - sb.length
                sb.append(file.patch.take(remaining)).append("\n\n")
            }
        }
        return sb.toString().trim()
    }
}

data class GitHubPrSummaryItem(
    val owner: String,
    val repo: String,
    val number: Int,
    val title: String,
    val authorLogin: String,
    val authorAvatarUrl: String,
    val updatedAt: String,
    val state: String,
    val draft: Boolean,
    val headBranch: String = "",
    val baseBranch: String = "",
    val htmlUrl: String = "",
    val merged: Boolean = false
)

data class ReviewFixFilePatch(
    val filePath: String,
    val originalContent: String,
    val fixedContent: String,
    val unifiedDiff: String,
    val summary: String,
    val additions: Int,
    val deletions: Int,
    val addressedIssues: List<String> = emptyList(),
    val originalBlobSha: String? = null,
    val selectedForCommit: Boolean = true,
    val committedSha: String? = null,
    val committedHtmlUrl: String? = null,
    val commitError: String? = null
) {
    val hasChanges: Boolean get() = additions > 0 || deletions > 0
    val isCommitted: Boolean get() = !committedSha.isNullOrBlank()
}

data class ReviewFixPlan(
    val reviewId: String,
    val reviewTitle: String,
    val repoOwner: String,
    val repoName: String,
    val prNumber: Long,
    val targetBranch: String,
    val fixSummary: String,
    val suggestedCommitMessage: String,
    val files: List<ReviewFixFilePatch>,
    val canCommitToGitHub: Boolean,
    val commitBlockerReason: String? = null,
    val modelUsed: String = ""
) {
    val repoFullName: String
        get() = if (repoOwner.isNotBlank() && repoName.isNotBlank()) "$repoOwner/$repoName" else "Custom Diff"
    val totalAdditions: Int get() = files.filter { it.selectedForCommit }.sumOf { it.additions }
    val totalDeletions: Int get() = files.filter { it.selectedForCommit }.sumOf { it.deletions }
    val selectedFileCount: Int get() = files.count { it.selectedForCommit && it.hasChanges && !it.isCommitted }
}
