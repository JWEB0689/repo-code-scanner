package com.example.data.diff

import kotlin.math.max
import kotlin.math.min

data class ComputedUnifiedDiff(
    val unifiedDiff: String,
    val additions: Int,
    val deletions: Int,
    val hasChanges: Boolean
)

/**
 * Pure Kotlin LCS line-based unified diff builder so users can inspect exact before/after
 * changes (with hunk headers, context lines, and +/- counts) before committing a fix.
 */
object UnifiedDiffBuilder {

    private sealed interface EditOp {
        data class Equal(val line: String, val oldLineNum: Int, val newLineNum: Int) : EditOp
        data class Delete(val line: String, val oldLineNum: Int) : EditOp
        data class Insert(val line: String, val newLineNum: Int) : EditOp
    }

    fun build(
        filePath: String,
        originalText: String,
        updatedText: String,
        contextLines: Int = 3
    ): ComputedUnifiedDiff {
        val normOriginal = normalizeNewlines(originalText)
        val normUpdated = normalizeNewlines(updatedText)

        if (normOriginal == normUpdated) {
            return ComputedUnifiedDiff(
                unifiedDiff = "--- a/$filePath\n+++ b/$filePath\n@@ -0,0 +0,0 @@\n (No textual changes)",
                additions = 0,
                deletions = 0,
                hasChanges = false
            )
        }

        val oldLines = if (normOriginal.isEmpty()) emptyList() else normOriginal.split("\n")
        val newLines = if (normUpdated.isEmpty()) emptyList() else normUpdated.split("\n")

        val ops = computeEditOps(oldLines, newLines)
        var additions = 0
        var deletions = 0
        ops.forEach { op ->
            when (op) {
                is EditOp.Insert -> additions++
                is EditOp.Delete -> deletions++
                is EditOp.Equal -> Unit
            }
        }

        val sb = StringBuilder()
        sb.appendLine("--- a/$filePath")
        sb.appendLine("+++ b/$filePath")

        // Group changed indices into hunks with surrounding contextLines
        val changeIndices = ops.indices.filter { ops[it] !is EditOp.Equal }
        if (changeIndices.isEmpty()) {
            return ComputedUnifiedDiff(
                unifiedDiff = sb.toString().trimEnd(),
                additions = 0,
                deletions = 0,
                hasChanges = false
            )
        }

        val hunks = mutableListOf<IntRange>()
        var hunkStart = max(0, changeIndices.first() - contextLines)
        var hunkEnd = min(ops.lastIndex, changeIndices.first() + contextLines)

        for (i in 1 until changeIndices.size) {
            val idx = changeIndices[i]
            val candidateStart = max(0, idx - contextLines)
            val candidateEnd = min(ops.lastIndex, idx + contextLines)
            if (candidateStart <= hunkEnd + 1) {
                hunkEnd = max(hunkEnd, candidateEnd)
            } else {
                hunks.add(hunkStart..hunkEnd)
                hunkStart = candidateStart
                hunkEnd = candidateEnd
            }
        }
        hunks.add(hunkStart..hunkEnd)

        for (range in hunks) {
            val slice = ops.subList(range.first, range.last + 1)
            val oldCount = slice.count { it is EditOp.Equal || it is EditOp.Delete }
            val newCount = slice.count { it is EditOp.Equal || it is EditOp.Insert }
            val firstOld = slice.firstNotNullOfOrNull {
                when (it) {
                    is EditOp.Equal -> it.oldLineNum
                    is EditOp.Delete -> it.oldLineNum
                    is EditOp.Insert -> null
                }
            } ?: 1
            val firstNew = slice.firstNotNullOfOrNull {
                when (it) {
                    is EditOp.Equal -> it.newLineNum
                    is EditOp.Insert -> it.newLineNum
                    is EditOp.Delete -> null
                }
            } ?: 1

            sb.appendLine("@@ -$firstOld,$oldCount +$firstNew,$newCount @@")
            for (op in slice) {
                when (op) {
                    is EditOp.Equal -> sb.appendLine(" ${op.line}")
                    is EditOp.Delete -> sb.appendLine("-${op.line}")
                    is EditOp.Insert -> sb.appendLine("+${op.line}")
                }
            }
        }

        return ComputedUnifiedDiff(
            unifiedDiff = sb.toString().trimEnd(),
            additions = additions,
            deletions = deletions,
            hasChanges = additions > 0 || deletions > 0
        )
    }

    /**
     * Reconstructs clean "current/after-PR" source text from a pasted unified diff
     * (used when fixing custom pasted diffs that aren't backed by a live GitHub file).
     */
    fun extractTargetCodeFromSnippet(snippet: String): String {
        val lines = normalizeNewlines(snippet).split("\n")
        val looksLikeUnifiedDiff = lines.any {
            it.startsWith("@@") || it.startsWith("+++") || it.startsWith("---")
        }
        if (!looksLikeUnifiedDiff) return snippet.trim()

        val result = mutableListOf<String>()
        for (line in lines) {
            when {
                line.startsWith("### File:") ||
                    line.startsWith("diff --git ") ||
                    line.startsWith("--- ") ||
                    line.startsWith("+++ ") ||
                    line.startsWith("@@") -> continue
                line.startsWith("-") -> continue
                line.startsWith("+") -> result.add(line.drop(1))
                line.startsWith(" ") -> result.add(line.drop(1))
                else -> result.add(line)
            }
        }
        return result.joinToString("\n").trim().ifBlank { snippet.trim() }
    }

    private fun computeEditOps(oldLines: List<String>, newLines: List<String>): List<EditOp> {
        // Trim common prefix and suffix first to keep DP matrix tiny and fast
        var prefix = 0
        val minLen = min(oldLines.size, newLines.size)
        while (prefix < minLen && oldLines[prefix] == newLines[prefix]) {
            prefix++
        }

        var suffix = 0
        while (
            suffix < (oldLines.size - prefix) &&
            suffix < (newLines.size - prefix) &&
            oldLines[oldLines.size - 1 - suffix] == newLines[newLines.size - 1 - suffix]
        ) {
            suffix++
        }

        val midOld = oldLines.subList(prefix, oldLines.size - suffix)
        val midNew = newLines.subList(prefix, newLines.size - suffix)

        val ops = ArrayList<EditOp>(oldLines.size + newLines.size)
        for (i in 0 until prefix) {
            ops.add(EditOp.Equal(oldLines[i], i + 1, i + 1))
        }

        // Guard memory for extremely huge files (> 700 changed middle lines each)
        if (midOld.size * midNew.size > 500_000) {
            midOld.forEachIndexed { idx, line ->
                ops.add(EditOp.Delete(line, prefix + idx + 1))
            }
            midNew.forEachIndexed { idx, line ->
                ops.add(EditOp.Insert(line, prefix + idx + 1))
            }
        } else {
            val n = midOld.size
            val m = midNew.size
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) {
                for (j in m - 1 downTo 0) {
                    dp[i][j] = if (midOld[i] == midNew[j]) {
                        dp[i + 1][j + 1] + 1
                    } else {
                        max(dp[i + 1][j], dp[i][j + 1])
                    }
                }
            }
            var i = 0
            var j = 0
            while (i < n && j < m) {
                when {
                    midOld[i] == midNew[j] -> {
                        ops.add(EditOp.Equal(midOld[i], prefix + i + 1, prefix + j + 1))
                        i++
                        j++
                    }
                    dp[i + 1][j] >= dp[i][j + 1] -> {
                        ops.add(EditOp.Delete(midOld[i], prefix + i + 1))
                        i++
                    }
                    else -> {
                        ops.add(EditOp.Insert(midNew[j], prefix + j + 1))
                        j++
                    }
                }
            }
            while (i < n) {
                ops.add(EditOp.Delete(midOld[i], prefix + i + 1))
                i++
            }
            while (j < m) {
                ops.add(EditOp.Insert(midNew[j], prefix + j + 1))
                j++
            }
        }

        val oldSuffixStart = oldLines.size - suffix
        val newSuffixStart = newLines.size - suffix
        for (k in 0 until suffix) {
            ops.add(
                EditOp.Equal(
                    line = oldLines[oldSuffixStart + k],
                    oldLineNum = oldSuffixStart + k + 1,
                    newLineNum = newSuffixStart + k + 1
                )
            )
        }
        return ops
    }

    private fun normalizeNewlines(text: String): String =
        text.replace("\r\n", "\n").replace("\r", "\n")
}
