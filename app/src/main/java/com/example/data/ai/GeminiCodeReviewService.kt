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
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.TimeUnit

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

data class ReviewFixInputFile(
    val filePath: String,
    val content: String
)

data class AiGeneratedFileFix(
    val filePath: String,
    val summary: String,
    val addressedIssues: List<String>,
    val fixedContent: String
)

data class AiReviewFixResult(
    val fixSummary: String,
    val commitMessage: String,
    val files: List<AiGeneratedFileFix>,
    val modelUsed: String
)

private const val TAG = "GeminiCodeReviewService"

// Free-tier Gemini models (billing NOT required)
const val MODEL_PRIMARY_FIREBASE = "gemini-4-hydrogen"
const val MODEL_STANDARD_FREE = "gemini-3.8-flash"
const val MODEL_LITE_FREE = "gemini-3.5-flash-lite"

private const val FIX_PRIMARY_TIMEOUT_MS = 25_000L
private const val FIX_FALLBACK_TIMEOUT_MS = 35_000L
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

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

class GeminiCodeReviewService(
    private val userGeminiApiKeyProvider: () -> String? = { null }
) {

    private val analysisCache: MutableMap<String, AiCodeAnalysisResult> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, AiCodeAnalysisResult>(32, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AiCodeAnalysisResult>?): Boolean =
                    size > 25
            }
        )

    private val directHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(55, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private val reviewSystemText = """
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

    private val reviewSystemInstruction = content { text(reviewSystemText) }

    // Firebase AI Logic models (default when no user-entered Gemini API key is configured)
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

    private val fixSystemText = """
        You are DiffCraft's Automated Code Fix Engine.
        Given source file(s) and code review findings (security vulnerabilities, refactoring suggestions, and performance tips):
        1. Apply clean, minimal, production-ready fixes directly to the provided source file(s).
        2. Preserve all existing imports, package declarations, unrelated logic, and formatting outside the lines you fix.
        3. Return the COMPLETE updated file content for each modified file in `fixedContent` (never omit unchanged sections with ellipses like `// ...`).
        4. Never hardcode secrets or placeholders that break compilation; use safe patterns (e.g., BuildConfig / encrypted storage / parameterized queries / secure defaults).
        5. Provide a clear conventional commit message (e.g., "fix: resolve SQL injection and harden token storage").
    """.trimIndent()

    private val reviewFixResponseSchema = Schema.obj(
        properties = mapOf(
            "fixSummary" to Schema.string(description = "Concise summary of all fixes applied across the files."),
            "commitMessage" to Schema.string(description = "Conventional git commit message (max 72 chars) describing the fixes."),
            "files" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "filePath" to Schema.string(description = "Exact path of the file being fixed."),
                        "summary" to Schema.string(description = "Short explanation of changes made in this file."),
                        "addressedIssues" to Schema.array(
                            items = Schema.string(),
                            description = "Titles of security findings, refactors, or perf tips resolved in this file."
                        ),
                        "fixedContent" to Schema.string(description = "Complete updated source file text ready to commit, with no markdown fences.")
                    )
                ),
                description = "List of fixed files with complete updated content."
            )
        )
    )

    private fun createFixModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = reviewFixResponseSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(fixSystemText) }
        )

    private val primaryFixModel by lazy {
        createFixModel(MODEL_PRIMARY_FIREBASE, ThinkingLevel.LOW)
    }

    private val fallbackFixModel by lazy {
        createFixModel(MODEL_LITE_FREE, ThinkingLevel.MINIMAL)
    }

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

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private fun activeUserApiKey(): String? =
        userGeminiApiKeyProvider()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Live validation of a user-entered Gemini API key against the Gemini API.
     */
    suspend fun testUserApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val cleaned = apiKey.trim()
        if (cleaned.length < 12) {
            return@withContext Result.failure(IllegalArgumentException("API key looks too short. Paste a valid Gemini API key from AI Studio."))
        }
        try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models"
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", cleaned)
                .get()
                .build()
            directHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message")
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Gemini API returned HTTP ${response.code}"
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                val modelsCount = runCatching {
                    JSONObject(bodyStr).optJSONArray("models")?.length() ?: 0
                }.getOrDefault(0)
                Result.success("Connected to Gemini API ($modelsCount models available).")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini API key test failed", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "Unable to reach Gemini API.", e))
        }
    }

    /**
     * Single-call consolidated PR diff analysis.
     * Uses the user's own Gemini API key if saved in-app (works in any standalone APK);
     * otherwise uses Firebase AI Logic (free tier via App Check).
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

        val userKey = activeUserApiKey()
        if (userKey != null) {
            val parsed = analyzeViaDirectApiKey(
                apiKey = userKey,
                preferredModel = chosenModelName,
                prompt = prompt
            )
            analysisCache[cacheKey] = parsed
            return parsed
        }

        val chosenModel = if (useLiteTier) liteReviewModel else standardReviewModel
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
            throw IllegalStateException(
                "${e.localizedMessage ?: "Firebase AI call failed."} Tap the Key icon at top to enter your free Gemini API key if running a standalone APK.",
                e
            )
        }
    }

    /**
     * Generates concrete, complete fixed file contents addressing the review's security findings,
     * refactorings, and performance tips so the user can preview exact line diffs and commit.
     */
    suspend fun generateFixForReview(
        repoFullName: String,
        prTitle: String,
        reviewSummary: String,
        securityFindings: List<SecurityFinding>,
        refactors: List<RefactorSuggestion>,
        performanceTips: List<String>,
        inputFiles: List<ReviewFixInputFile>
    ): AiReviewFixResult {
        require(inputFiles.isNotEmpty()) { "No source files available to fix." }

        val prompt = buildString {
            appendLine("Repository: $repoFullName")
            appendLine("Review Title: $prTitle")
            if (reviewSummary.isNotBlank()) {
                appendLine("Review Summary: ${reviewSummary.take(1000)}")
            }
            if (securityFindings.isNotEmpty()) {
                appendLine("\nSecurity Findings to Fix:")
                securityFindings.take(10).forEachIndexed { idx, f ->
                    appendLine("${idx + 1}. [${f.severity}] ${f.title} (${f.filePath} ${f.lineHint}): ${f.description} | Remediation: ${f.remediation}")
                }
            }
            if (refactors.isNotEmpty()) {
                appendLine("\nRefactoring Suggestions to Apply:")
                refactors.take(8).forEachIndexed { idx, r ->
                    appendLine("${idx + 1}. [${r.impact}] ${r.title} (${r.filePath}): ${r.explanation}")
                    if (r.afterCode.isNotBlank()) {
                        appendLine("   Suggested snippet:\n${r.afterCode.take(500)}")
                    }
                }
            }
            if (performanceTips.isNotEmpty()) {
                appendLine("\nPerformance Tips to Apply:")
                performanceTips.take(6).forEachIndexed { idx, tip ->
                    appendLine("${idx + 1}. $tip")
                }
            }
            appendLine("\nSource Files to Update (return the FULL fixed content for every modified file):")
            inputFiles.forEach { file ->
                appendLine("===== FILE: ${file.filePath} =====")
                appendLine(file.content.take(18_000))
                appendLine("===== END FILE: ${file.filePath} =====\n")
            }
        }

        val userKey = activeUserApiKey()
        if (userKey != null) {
            return generateFixViaDirectApiKey(userKey, prompt)
        }

        val (rawJson, usedModel) = try {
            val primaryJson = withTimeout(FIX_PRIMARY_TIMEOUT_MS) {
                val sb = StringBuilder()
                primaryFixModel.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            primaryJson to MODEL_PRIMARY_FIREBASE
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary fix model timed out; falling back to $MODEL_LITE_FREE", e)
            streamFixWithFallback(prompt) to MODEL_LITE_FREE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Firebase AI fix generation failed", e)
                throw IllegalStateException(
                    "${e.localizedMessage ?: "Failed to generate fix."} Tap the Key icon to use your free Gemini API key if running a standalone APK.",
                    e
                )
            }
            Log.w(TAG, "Primary fix model hit transient error; falling back to $MODEL_LITE_FREE", e)
            streamFixWithFallback(prompt) to MODEL_LITE_FREE
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini returned an empty fix response. Please retry.")
        }
        return parseReviewFixJson(rawJson, modelUsed = usedModel)
    }

    private suspend fun streamFixWithFallback(prompt: String): String = try {
        withTimeout(FIX_FALLBACK_TIMEOUT_MS) {
            val sb = StringBuilder()
            fallbackFixModel.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
    } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Fallback fix model timed out", e)
        throw IllegalStateException("Fix generation timed out. Try again on a smaller PR or fewer files.", e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Fallback fix model failed", e)
        throw IllegalStateException(
            "${e.localizedMessage ?: "Failed to generate review fix."}",
            e
        )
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

        val userKey = activeUserApiKey()
        if (userKey != null) {
            return verifySearchViaDirectApiKey(userKey, prompt)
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
        val userKey = activeUserApiKey()
        if (userKey != null) {
            return flow {
                val reply = chatViaDirectApiKey(
                    apiKey = userKey,
                    historyRecords = historyRecords,
                    userMessage = userMessage,
                    activeContextHeader = activeContextHeader,
                    activeDiffExcerpt = activeDiffExcerpt
                )
                emit(reply)
            }
        }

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

    private suspend fun analyzeViaDirectApiKey(
        apiKey: String,
        preferredModel: String,
        prompt: String
    ): AiCodeAnalysisResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", reviewSystemText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", buildRestReviewSchema())
            )
        }

        val responseJson = executeDirectGenerateContent(
            apiKey = apiKey,
            modelName = preferredModel,
            requestBodyJson = payload
        )
        val rawText = extractFirstCandidateText(responseJson)
            ?: throw IllegalStateException("Gemini API returned an empty analysis response.")
        parseAnalysisJson(rawText, modelUsed = "$preferredModel (API key)")
    }

    private suspend fun generateFixViaDirectApiKey(
        apiKey: String,
        prompt: String
    ): AiReviewFixResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", fixSystemText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", buildRestReviewFixSchema())
                    .put("maxOutputTokens", 8192)
            )
        }

        val responseJson = executeDirectGenerateContent(
            apiKey = apiKey,
            modelName = MODEL_STANDARD_FREE,
            requestBodyJson = payload
        )
        val rawText = extractFirstCandidateText(responseJson)
            ?: throw IllegalStateException("Gemini API returned an empty fix response.")
        parseReviewFixJson(rawText, modelUsed = "$MODEL_STANDARD_FREE (API key)")
    }

    private suspend fun verifySearchViaDirectApiKey(
        apiKey: String,
        prompt: String
    ): GroundingAdvisory = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        }
        val responseJson = executeDirectGenerateContent(
            apiKey = apiKey,
            modelName = MODEL_STANDARD_FREE,
            requestBodyJson = payload
        )
        val text = extractFirstCandidateText(responseJson)
            ?: throw IllegalStateException("Search-grounded advisory returned an empty response.")
        val sources = extractGroundingSources(responseJson)
        GroundingAdvisory(summaryText = text, sources = sources)
    }

    private suspend fun chatViaDirectApiKey(
        apiKey: String,
        historyRecords: List<ChatMessageRecord>,
        userMessage: String,
        activeContextHeader: String?,
        activeDiffExcerpt: String?
    ): String = withContext(Dispatchers.IO) {
        val contents = JSONArray()
        if (!activeContextHeader.isNullOrBlank() && !activeDiffExcerpt.isNullOrBlank()) {
            val compactContext = DiffCompactor.compactForAi(activeDiffExcerpt, maxChars = 6_000)
            contents.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", "Active Pull Request Context ($activeContextHeader):\n$compactContext")))
            )
            contents.put(
                JSONObject()
                    .put("role", "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", "Loaded diff context for $activeContextHeader. Ask about security, refactoring, or performance.")))
            )
        }
        historyRecords.takeLast(10).forEach { record ->
            val role = if (record.role == "model") "model" else "user"
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", record.text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            "You are DiffCraft AI, a Principal Android, Kotlin, and Application Security Code Reviewer. Help the engineer inspect pull requests, fix vulnerabilities, apply Kotlin idioms, and optimize performance."
                        )
                    )
                )
            )
            put("contents", contents)
        }

        val responseJson = executeDirectGenerateContent(
            apiKey = apiKey,
            modelName = MODEL_STANDARD_FREE,
            requestBodyJson = payload
        )
        extractFirstCandidateText(responseJson)
            ?: throw IllegalStateException("Gemini API returned an empty chat response.")
    }

    private fun executeDirectGenerateContent(
        apiKey: String,
        modelName: String,
        requestBodyJson: JSONObject
    ): JSONObject {
        val candidateModels = listOf(modelName, MODEL_STANDARD_FREE, MODEL_LITE_FREE).distinct()
        var lastError: Exception? = null

        for (candidate in candidateModels) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$candidate:generateContent"
            val body = requestBodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .post(body)
                .build()

            try {
                directHttpClient.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return JSONObject(responseBody)
                    }
                    val apiMessage = runCatching {
                        JSONObject(responseBody).optJSONObject("error")?.optString("message")
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Gemini API error (HTTP ${response.code})"
                    val apiError = IllegalStateException(apiMessage)
                    lastError = apiError
                    // Only try fallback model on 404 model-not-found
                    if (response.code != 404) {
                        throw apiError
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (e is IllegalStateException && !e.message.orEmpty().contains("not found", ignoreCase = true)) {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini API request failed.")
    }

    private fun extractFirstCandidateText(responseJson: JSONObject): String? {
        val candidates = responseJson.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
            if (partText.isNotEmpty()) sb.append(partText)
        }
        return sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    private fun extractGroundingSources(responseJson: JSONObject): List<GroundingSource> {
        val chunks = responseJson.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("groundingMetadata")
            ?.optJSONArray("groundingChunks") ?: return emptyList()
        val list = mutableListOf<GroundingSource>()
        for (i in 0 until chunks.length()) {
            val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
            val uri = web.optString("uri").trim()
            val title = web.optString("title").trim()
            if (uri.isNotEmpty()) {
                list.add(GroundingSource(title = title.ifBlank { uri }, url = uri))
            }
        }
        return list.distinctBy { it.url }
    }

    private fun buildRestReviewSchema(): JSONObject {
        val refactorProps = JSONObject()
            .put("title", JSONObject().put("type", "STRING"))
            .put(
                "category",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", JSONArray(listOf("VARIABLE_NAMING", "KOTLIN_IDIOM", "COMPUTATION_OPTIMIZATION", "ARCHITECTURE")))
            )
            .put(
                "impact",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", JSONArray(listOf("HIGH", "MEDIUM", "LOW")))
            )
            .put("filePath", JSONObject().put("type", "STRING"))
            .put("explanation", JSONObject().put("type", "STRING"))
            .put("beforeCode", JSONObject().put("type", "STRING"))
            .put("afterCode", JSONObject().put("type", "STRING"))

        val findingProps = JSONObject()
            .put("title", JSONObject().put("type", "STRING"))
            .put(
                "severity",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", JSONArray(listOf("CRITICAL", "HIGH", "MEDIUM", "LOW")))
            )
            .put(
                "category",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", JSONArray(listOf("SECRETS", "SQL_INJECTION", "INSECURE_STORAGE", "NETWORK_WEBVIEW", "CRYPTO", "AUTH_LOGIC")))
            )
            .put("filePath", JSONObject().put("type", "STRING"))
            .put("lineHint", JSONObject().put("type", "STRING"))
            .put("description", JSONObject().put("type", "STRING"))
            .put("remediation", JSONObject().put("type", "STRING"))

        val rootProps = JSONObject()
            .put("tldr", JSONObject().put("type", "STRING"))
            .put("summary", JSONObject().put("type", "STRING"))
            .put("qualityScore", JSONObject().put("type", "INTEGER"))
            .put("securityScore", JSONObject().put("type", "INTEGER"))
            .put(
                "riskLevel",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", JSONArray(listOf("LOW", "MEDIUM", "HIGH", "CRITICAL")))
            )
            .put(
                "refactors",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", JSONObject().put("type", "OBJECT").put("properties", refactorProps))
            )
            .put(
                "securityFindings",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", JSONObject().put("type", "OBJECT").put("properties", findingProps))
            )
            .put(
                "performanceTips",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", JSONObject().put("type", "STRING"))
            )

        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", rootProps)
            .put(
                "required",
                JSONArray(listOf("tldr", "summary", "qualityScore", "securityScore", "riskLevel", "refactors", "securityFindings", "performanceTips"))
            )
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

    private fun buildRestReviewFixSchema(): JSONObject {
        val fileProps = JSONObject()
            .put("filePath", JSONObject().put("type", "STRING"))
            .put("summary", JSONObject().put("type", "STRING"))
            .put(
                "addressedIssues",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", JSONObject().put("type", "STRING"))
            )
            .put("fixedContent", JSONObject().put("type", "STRING"))

        val fileItemSchema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", fileProps)
            .put("required", JSONArray(listOf("filePath", "summary", "addressedIssues", "fixedContent")))

        val rootProps = JSONObject()
            .put("fixSummary", JSONObject().put("type", "STRING"))
            .put("commitMessage", JSONObject().put("type", "STRING"))
            .put(
                "files",
                JSONObject()
                    .put("type", "ARRAY")
                    .put("items", fileItemSchema)
            )

        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", rootProps)
            .put("required", JSONArray(listOf("fixSummary", "commitMessage", "files")))
    }

    private fun parseReviewFixJson(jsonString: String, modelUsed: String): AiReviewFixResult {
        val json = JSONObject(jsonString)
        val fixSummary = json.optString("fixSummary", "Applied review fixes.").trim()
        val commitMessage = json.optString("commitMessage", "fix: apply DiffCraft code review fixes")
            .trim()
            .ifBlank { "fix: apply DiffCraft code review fixes" }

        val files = mutableListOf<AiGeneratedFileFix>()
        val filesArray = json.optJSONArray("files")
        if (filesArray != null) {
            for (i in 0 until filesArray.length()) {
                val obj = filesArray.optJSONObject(i) ?: continue
                val filePath = obj.optString("filePath", "").trim()
                val fixedContent = obj.optString("fixedContent", "")
                if (filePath.isBlank() || fixedContent.isBlank()) continue
                val addressed = mutableListOf<String>()
                val issuesArr = obj.optJSONArray("addressedIssues")
                if (issuesArr != null) {
                    for (j in 0 until issuesArr.length()) {
                        val issue = issuesArr.optString(j).trim()
                        if (issue.isNotEmpty()) addressed.add(issue)
                    }
                }
                files.add(
                    AiGeneratedFileFix(
                        filePath = filePath,
                        summary = obj.optString("summary", "Updated code based on review findings.").trim(),
                        addressedIssues = addressed,
                        fixedContent = fixedContent
                    )
                )
            }
        }

        if (files.isEmpty()) {
            throw IllegalStateException("Gemini did not produce any modified file contents. Try regenerating the fix.")
        }

        return AiReviewFixResult(
            fixSummary = fixSummary,
            commitMessage = commitMessage,
            files = files,
            modelUsed = modelUsed
        )
    }
}
