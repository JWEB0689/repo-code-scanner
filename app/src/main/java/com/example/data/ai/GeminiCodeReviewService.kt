package com.example.data.ai

import android.util.Log
import com.example.data.model.ChatMessageRecord
import com.example.data.model.GroundingAdvisory
import com.example.data.model.GroundingSource
import com.example.data.model.RefactorCategory
import com.example.data.model.RefactorSuggestion
import com.example.data.model.RiskLevel
import com.example.data.model.SecurityCategory
import com.example.data.model.SecurityFinding
import com.example.data.model.SecuritySeverity
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Collections

data class AiCodeAnalysisResult(
    val tldr: String,
    val summary: String,
    val qualityScore: Int,
    val securityScore: Int,
    val riskLevel: RiskLevel,
    val refactors: List<RefactorSuggestion>,
    val securityFindings: List<SecurityFinding>,
    val performanceTips: List<String>,
    val modelUsed: String = MODEL_STANDARD_FREE,
    val fromCache: Boolean = false
)

private const val TAG = "GeminiCodeReviewService"

// Free-tier Firebase AI Logic models (billing NOT required; App Check attested, no API key needed)
const val MODEL_STANDARD_FREE = "gemini-3.8-flash"
const val MODEL_LITE_FREE = "gemini-3.5-flash-lite"

/**
 * Strips lockfiles, minified bundles, and excess unchanged context lines so Gemini focuses
 * every token on real code changes and stays well within free-tier quotas.
 */
object DiffCompactor {
    private val noisyFileExtensions = listOf(
        "package-lock.json",
        "yarn.lock",
        "pnpm-lock.yaml",
        "composer.lock",
        "Cargo.lock",
        "Gemfile.lock",
        "gradle.lockfile",
        ".min.js",
        ".min.css",
        ".map",
        ".svg",
        ".pbxproj"
    )

    fun compactForAi(rawDiff: String, maxChars: Int = 14_000): String {
        val lines = rawDiff.lines()
        val kept = ArrayList<String>(lines.size.coerceAtMost(400))
        var skippingFile = false
        var skippedCount = 0
        var consecutiveContext = 0

        for (line in lines) {
            val isFileHeader = line.startsWith("### File:") ||
                line.startsWith("diff --git ") ||
                line.startsWith("+++ ") ||
                line.startsWith("--- ")

            if (isFileHeader) {
                val lower = line.lowercase()
                skippingFile = noisyFileExtensions.any { lower.contains(it.lowercase()) }
                if (skippingFile) {
                    skippedCount++
                } else {
                    consecutiveContext = 0
                    kept.add(line)
                }
                continue
            }

            if (skippingFile) continue

            val isChangeOrHunk = line.startsWith("+") || line.startsWith("-") || line.startsWith("@@")
            if (isChangeOrHunk) {
                consecutiveContext = 0
                kept.add(line)
            } else if (line.isNotBlank()) {
                // Keep up to 2 unchanged context lines around edits to preserve semantics while saving tokens
                if (consecutiveContext < 2) {
                    kept.add(line)
                    consecutiveContext++
                }
            }
        }

        val sb = StringBuilder()
        if (skippedCount > 0) {
            sb.appendLine("[DiffCompactor: omitted $skippedCount lockfile/generated file section(s) to save tokens]")
        }
        for (line in kept) {
            if (sb.length + line.length + 1 > maxChars) {
                sb.appendLine("... [truncated for token efficiency]")
                break
            }
            sb.appendLine(line)
        }
        return sb.toString().trim().ifBlank { rawDiff.take(maxChars) }
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

class GeminiCodeReviewService {

    private val analysisCache: MutableMap<String, AiCodeAnalysisResult> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, AiCodeAnalysisResult>(32, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AiCodeAnalysisResult>?): Boolean =
                    size > 25
            }
        )

    private val reviewResponseSchema = Schema.obj(
        properties = mapOf(
            "tldr" to Schema.string(description = "Two crisp sentences capturing PR intent and primary merge risk."),
            "summary" to Schema.string(description = "Executive summary of what the diff changes, architectural impact, and merge readiness."),
            "qualityScore" to Schema.integer(description = "Overall code quality score from 0 to 100."),
            "securityScore" to Schema.integer(description = "Security posture score from 0 to 100."),
            "riskLevel" to Schema.enumeration(
                values = listOf("LOW", "MEDIUM", "HIGH", "CRITICAL"),
                description = "Overall risk level of merging this diff."
            ),
            "refactors" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Concise refactoring recommendation title."),
                        "category" to Schema.enumeration(
                            values = listOf(
                                "VARIABLE_NAMING",
                                "KOTLIN_IDIOM",
                                "COMPUTATION_OPTIMIZATION",
                                "ARCHITECTURE"
                            ),
                            description = "Refactoring focus area."
                        ),
                        "impact" to Schema.enumeration(
                            values = listOf("HIGH", "MEDIUM", "LOW"),
                            description = "Impact of applying the refactoring."
                        ),
                        "filePath" to Schema.string(description = "File path or symbol context."),
                        "explanation" to Schema.string(description = "Why this change improves clarity, idiomatic Kotlin style, or computational efficiency."),
                        "beforeCode" to Schema.string(description = "Short excerpt of the original code pattern."),
                        "afterCode" to Schema.string(description = "Concrete refactored Kotlin/code replacement.")
                    )
                ),
                description = "Actionable refactoring suggestions covering variable renaming, Kotlin idioms, heavy computation optimizations, and structure."
            ),
            "securityFindings" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Security vulnerability title."),
                        "severity" to Schema.enumeration(
                            values = listOf("CRITICAL", "HIGH", "MEDIUM", "LOW"),
                            description = "Severity level."
                        ),
                        "category" to Schema.enumeration(
                            values = listOf(
                                "SECRETS",
                                "SQL_INJECTION",
                                "INSECURE_STORAGE",
                                "NETWORK_WEBVIEW",
                                "CRYPTO",
                                "AUTH_LOGIC"
                            ),
                            description = "Security category."
                        ),
                        "filePath" to Schema.string(description = "Affected file name."),
                        "lineHint" to Schema.string(description = "Line number or hunk hint, e.g. L42."),
                        "description" to Schema.string(description = "Concrete risk description."),
                        "remediation" to Schema.string(description = "Actionable secure code fix.")
                    )
                ),
                description = "Security vulnerabilities detected in the diff beyond basic static regex checks."
            ),
            "performanceTips" to Schema.array(
                items = Schema.string(),
                description = "Specific performance optimizations covering algorithm complexity, allocations, Compose recompositions, or threading."
            )
        )
    )

    private val reviewSystemInstruction = content {
        text(
            """
            You are DiffCraft's Principal Android & Security Code Reviewer and Refactoring Engine.
            Analyze submitted GitHub Pull Request diffs with precision and conciseness:
            1. Provide a crisp 2-sentence TL;DR and a clear executive diff summary.
            2. Refactoring Engine: Suggest actionable before/after refactorings covering:
               - Renaming ambiguous variables/functions for clarity (VARIABLE_NAMING)
               - Kotlin-idiomatic patterns (KOTLIN_IDIOM)
               - Optimizing heavy computations, O(n^2) loops, allocations, main-thread blocking, or recomposition churn (COMPUTATION_OPTIMIZATION)
               - Clean architecture & modularity (ARCHITECTURE)
            3. Security Audit: Detect hardcoded API keys/secrets, SQL injection risks, insecure storage, unsafe WebView/TLS, weak cryptography, and auth flaws.
            4. Performance Improvements: Give concrete, measurable performance optimization tips.
            Keep code snippets short, direct, and ready to apply.
            """.trimIndent()
        )
    }

    // 1. Primary Free-Tier Structured Reviewer (gemini-3.8-flash — billing not required)
    private val standardReviewModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_STANDARD_FREE,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = reviewResponseSchema
            },
            systemInstruction = reviewSystemInstruction
        )
    }

    // 2. Ultra-Fast Free-Tier Lite Reviewer for compact diffs (gemini-3.5-flash-lite — billing not required)
    private val liteReviewModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_LITE_FREE,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = reviewResponseSchema
            },
            systemInstruction = reviewSystemInstruction
        )
    }

    // 3. Free-Tier Google Search Grounded Security & Docs Verifier (gemini-3.8-flash + googleSearch)
    private val searchGroundedModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_STANDARD_FREE,
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content {
                text(
                    """
                    You are an Android Security & Modern Engineering Standards Advisor.
                    Use Google Search to verify up-to-date OWASP Mobile (MASVS), Android Jetpack security guidance,
                    Kotlin performance recommendations, and known library CVEs relevant to the submitted code diff or findings.
                    Provide a concise, well-structured advisory referencing official documentation.
                    """.trimIndent()
                )
            }
        )
    }

    // 4. Free-Tier Interactive Multi-Turn Streaming Code Review Chat (gemini-3.8-flash)
    private val chatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_STANDARD_FREE,
            systemInstruction = content {
                text(
                    """
                    You are DiffCraft AI, a Principal Android, Kotlin, and Application Security Code Reviewer.
                    Help the engineer inspect pull requests, fix security vulnerabilities, apply Kotlin-idiomatic refactorings,
                    optimize heavy computations, and write clean unit tests. Be concise and include practical Kotlin snippets.
                    """.trimIndent()
                )
            }
        )
    }

    /**
     * Single-call consolidated PR diff analysis via Firebase AI Logic (free tier).
     * Automatically compacts the diff, checks an in-memory SHA-256 cache, and routes
     * compact low-risk diffs to gemini-3.5-flash-lite and larger/complex diffs to gemini-3.8-flash.
     */
    suspend fun analyzeDiffDeeply(
        repoFullName: String,
        prTitle: String,
        prDescription: String,
        diffText: String,
        staticFindings: List<SecurityFinding>
    ): AiCodeAnalysisResult {
        val compactedDiff = DiffCompactor.compactForAi(diffText, maxChars = 14_000)
        val cacheKey = DiffCompactor.sha256Hex("$repoFullName|$prTitle|$compactedDiff|${staticFindings.size}")

        analysisCache[cacheKey]?.let { cached ->
            return cached.copy(fromCache = true)
        }

        val hasCriticalOrHighStatic = staticFindings.any {
            it.severityEnum() == SecuritySeverity.CRITICAL || it.severityEnum() == SecuritySeverity.HIGH
        }
        val useLiteTier = compactedDiff.length <= 1_500 && !hasCriticalOrHighStatic
        val chosenModelName = if (useLiteTier) MODEL_LITE_FREE else MODEL_STANDARD_FREE
        val chosenModel = if (useLiteTier) liteReviewModel else standardReviewModel

        val staticContext = if (staticFindings.isEmpty()) {
            "None detected by static scanner."
        } else {
            staticFindings.take(10).joinToString("\n") {
                "- [${it.severity}] ${it.title} in ${it.filePath} (${it.lineHint})"
            }
        }

        val prompt = buildString {
            appendLine("Repo: $repoFullName")
            appendLine("PR Title: $prTitle")
            if (prDescription.isNotBlank()) {
                appendLine("Description: ${prDescription.take(800)}")
            }
            appendLine("Static Security Pre-Scan:")
            appendLine(staticContext)
            appendLine("Compacted Diff:")
            appendLine(compactedDiff)
        }

        try {
            val response = withTimeout(60_000L) {
                chosenModel.generateContent(prompt)
            }
            val rawJson = response.text?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty analysis response.")
            val parsed = parseAnalysisJson(rawJson, modelUsed = chosenModelName)
            analysisCache[cacheKey] = parsed
            return parsed
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI diff analysis timed out ($chosenModelName)", e)
            throw IllegalStateException(
                "AI analysis timed out after 60 seconds. Try analyzing a smaller diff slice or retry.",
                e
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI diff analysis failed ($chosenModelName)", e)
            throw e
        }
    }

    suspend fun verifyWithGoogleSearch(
        repoFullName: String,
        prTitle: String,
        diffExcerpt: String,
        findings: List<SecurityFinding>
    ): GroundingAdvisory {
        val compactedExcerpt = DiffCompactor.compactForAi(diffExcerpt, maxChars = 4_000)
        val findingSummary = findings.take(5).joinToString("; ") { "${it.severity}: ${it.title}" }
        val prompt = buildString {
            appendLine("Verify current Android/Kotlin security best practices, OWASP MASVS standards, and relevant CVEs for this PR:")
            appendLine("Repo: $repoFullName | Title: $prTitle")
            if (findingSummary.isNotBlank()) {
                appendLine("Flagged issues: $findingSummary")
            }
            appendLine("Code excerpt:\n$compactedExcerpt")
            appendLine("Provide concise remediation guidance grounded in official docs.")
        }

        try {
            val response = withTimeout(45_000L) {
                searchGroundedModel.generateContent(prompt)
            }
            val text = response.text?.trim()
                ?: throw IllegalStateException("Search-grounded advisory returned an empty response.")

            val sources = response.candidates.firstOrNull()
                ?.groundingMetadata
                ?.groundingChunks
                ?.mapNotNull { chunk ->
                    val web = chunk.web
                    val uri = web?.uri
                    val title = web?.title
                    if (!uri.isNullOrBlank()) {
                        GroundingSource(
                            title = title?.takeIf { it.isNotBlank() } ?: uri,
                            url = uri
                        )
                    } else null
                }
                ?.distinctBy { it.url }
                .orEmpty()

            return GroundingAdvisory(summaryText = text, sources = sources)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Search grounding timed out", e)
            throw IllegalStateException("Google Search verification timed out after 45 seconds.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Search grounding failed", e)
            throw e
        }
    }

    fun streamChatReply(
        historyRecords: List<ChatMessageRecord>,
        userMessage: String,
        activeContextHeader: String?,
        activeDiffExcerpt: String?
    ): Flow<String> {
        val history = buildList {
            if (!activeContextHeader.isNullOrBlank() && !activeDiffExcerpt.isNullOrBlank()) {
                val compactContext = DiffCompactor.compactForAi(activeDiffExcerpt, maxChars = 6_000)
                add(
                    content("user") {
                        text("Active Pull Request Context ($activeContextHeader):\n$compactContext")
                    }
                )
                add(
                    content("model") {
                        text("Loaded diff context for $activeContextHeader. Ask about security, refactoring, or performance.")
                    }
                )
            }
            historyRecords.takeLast(10).forEach { record ->
                val role = if (record.role == "model") "model" else "user"
                add(content(role) { text(record.text) })
            }
        }

        val chat = chatModel.startChat(history = history)
        return chat.sendMessageStream(userMessage).mapNotNull { chunk -> chunk.text }
    }

    private fun parseAnalysisJson(jsonString: String, modelUsed: String): AiCodeAnalysisResult {
        val json = JSONObject(jsonString)
        val tldr = json.optString("tldr", "").trim()
        val summary = json.optString("summary", "Analysis completed.")
        val qualityScore = json.optInt("qualityScore", 75).coerceIn(0, 100)
        val securityScore = json.optInt("securityScore", 80).coerceIn(0, 100)
        val riskLevel = RiskLevel.fromRaw(json.optString("riskLevel", "MEDIUM"))

        val refactors = mutableListOf<RefactorSuggestion>()
        val refactorArray = json.optJSONArray("refactors")
        if (refactorArray != null) {
            for (i in 0 until refactorArray.length()) {
                val obj = refactorArray.optJSONObject(i) ?: continue
                refactors.add(
                    RefactorSuggestion(
                        title = obj.optString("title", "Refactor Suggestion"),
                        category = RefactorCategory.fromRaw(obj.optString("category")).name,
                        impact = obj.optString("impact", "MEDIUM").uppercase(),
                        filePath = obj.optString("filePath", "Diff"),
                        explanation = obj.optString("explanation", ""),
                        beforeCode = obj.optString("beforeCode", ""),
                        afterCode = obj.optString("afterCode", "")
                    )
                )
            }
        }

        val findings = mutableListOf<SecurityFinding>()
        val findingsArray = json.optJSONArray("securityFindings")
        if (findingsArray != null) {
            for (i in 0 until findingsArray.length()) {
                val obj = findingsArray.optJSONObject(i) ?: continue
                findings.add(
                    SecurityFinding(
                        title = obj.optString("title", "Security Advisory"),
                        severity = SecuritySeverity.fromRaw(obj.optString("severity")).name,
                        category = SecurityCategory.fromRaw(obj.optString("category")).name,
                        filePath = obj.optString("filePath", "Diff"),
                        lineHint = obj.optString("lineHint", ""),
                        description = obj.optString("description", ""),
                        remediation = obj.optString("remediation", ""),
                        source = "GEMINI_AUDIT"
                    )
                )
            }
        }

        val perfTips = mutableListOf<String>()
        val perfArray = json.optJSONArray("performanceTips")
        if (perfArray != null) {
            for (i in 0 until perfArray.length()) {
                val tip = perfArray.optString(i).trim()
                if (tip.isNotEmpty()) perfTips.add(tip)
            }
        }

        return AiCodeAnalysisResult(
            tldr = tldr,
            summary = summary,
            qualityScore = qualityScore,
            securityScore = securityScore,
            riskLevel = riskLevel,
            refactors = refactors,
            securityFindings = findings,
            performanceTips = perfTips,
            modelUsed = modelUsed
        )
    }
}
