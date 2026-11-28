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
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class AiCodeAnalysisResult(
    val summary: String,
    val qualityScore: Int,
    val securityScore: Int,
    val riskLevel: RiskLevel,
    val refactors: List<RefactorSuggestion>,
    val securityFindings: List<SecurityFinding>,
    val performanceTips: List<String>
)

private const val TAG = "GeminiCodeReviewService"

class GeminiCodeReviewService {

    private val reviewResponseSchema = Schema.obj(
        properties = mapOf(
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
                description = "Actionable refactoring suggestions covering variable renaming for clarity, Kotlin-idiomatic patterns, heavy computation optimizations, and structure."
            ),
            "securityFindings" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Security vulnerability title with CWE or OWASP reference if applicable."),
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

    // 1. High-Thinking Deep Reasoning Engine (gemini-4-carbon + ThinkingLevel.HIGH, no maxOutputTokens)
    private val deepReasoningModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = reviewResponseSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = content {
                text(
                    """
                    You are DiffCraft's Principal Android & Security Code Reviewer and Refactoring Engine.
                    Analyze submitted GitHub Pull Request diffs and code snippets with deep rigor:
                    1. Summarize the diff accurately and concisely.
                    2. Refactoring Engine: Provide concrete, actionable before/after refactorings explicitly covering:
                       - Renaming ambiguous variables/functions for clarity (VARIABLE_NAMING)
                       - Kotlin-idiomatic patterns such as sealed classes, scope functions, data classes, null-safety, coroutines/Flow, immutable collections (KOTLIN_IDIOM)
                       - Optimizing heavy computations, O(n^2) loops, unnecessary allocations, blocking main-thread calls, or Compose recomposition churn (COMPUTATION_OPTIMIZATION)
                       - Clean architecture & modularity (ARCHITECTURE)
                    3. Security Audit: Identify hardcoded API keys/secrets, SQL injection risks, insecure storage, unsafe WebView/TLS, weak cryptography, and authorization flaws.
                    4. Performance Optimizations: Give measurable, actionable performance tips.
                    Keep code snippets concise and directly usable.
                    """.trimIndent()
                )
            }
        )
    }

    // 2. Fast Diff TL;DR Summarizer (gemini-3.1-flash-lite)
    private val fastSummaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.1-flash-lite",
            systemInstruction = content {
                text("Summarize code diffs in 2 crisp bullet sentences focusing on intent and risk. Plain text only.")
            }
        )
    }

    // 3. Google Search Grounded Security & Docs Verifier (gemini-4-hydrogen + googleSearch tool)
    private val searchGroundedModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content {
                text(
                    """
                    You are an Android Security & Modern Engineering Standards Advisor.
                    Use Google Search to verify up-to-date OWASP Mobile (MASVS), Android Jetpack security guidance,
                    Kotlin performance recommendations, and known library CVEs relevant to the submitted code diff or findings.
                    Provide a concise, well-structured advisory referencing the latest official documentation.
                    """.trimIndent()
                )
            }
        )
    }

    // 4. Interactive Multi-Turn Code Review Chatbot (gemini-4-neon)
    private val chatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-neon",
            systemInstruction = content {
                text(
                    """
                    You are DiffCraft AI, a Principal Android, Kotlin, and Application Security Code Reviewer.
                    Help the engineer interactively inspect pull requests, understand security vulnerabilities (SQLi, secrets, insecure storage, OWASP MASVS),
                    apply Kotlin-idiomatic refactorings, rename unclear symbols, optimize heavy computations, and write unit tests.
                    Be direct, practical, and include clean Kotlin code snippets when helpful.
                    """.trimIndent()
                )
            }
        )
    }

    suspend fun generateQuickTldr(title: String, diffText: String): String? {
        return try {
            withTimeout(25_000L) {
                val prompt = "PR Title: $title\n\nDiff excerpt:\n${diffText.take(6000)}"
                fastSummaryModel.generateContent(prompt).text?.trim()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Fast TL;DR failed cleanly: ${e.localizedMessage}")
            null
        }
    }

    suspend fun analyzeDiffDeeply(
        repoFullName: String,
        prTitle: String,
        prDescription: String,
        diffText: String,
        staticFindings: List<SecurityFinding>
    ): AiCodeAnalysisResult {
        val staticContext = if (staticFindings.isEmpty()) {
            "None detected by static regex scanner."
        } else {
            staticFindings.joinToString("\n") {
                "- [${it.severity}] ${it.title} in ${it.filePath} (${it.lineHint})"
            }
        }

        val prompt = buildString {
            appendLine("Repository: $repoFullName")
            appendLine("Pull Request / Diff Title: $prTitle")
            if (prDescription.isNotBlank()) {
                appendLine("Author Notes: ${prDescription.take(1500)}")
            }
            appendLine("\nPre-detected On-Device Static Security Findings:")
            appendLine(staticContext)
            appendLine("\nCode Diff / Snippet to Analyze:")
            appendLine(diffText.take(22000))
        }

        try {
            val response = withTimeout(60_000L) {
                deepReasoningModel.generateContent(prompt)
            }
            val rawJson = response.text?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty analysis response.")
            return parseAnalysisJson(rawJson)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Deep diff analysis timed out", e)
            throw IllegalStateException(
                "Deep analysis timed out after 60 seconds. Try analyzing a smaller diff slice or retry.",
                e
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Deep diff analysis failed", e)
            throw e
        }
    }

    suspend fun verifyWithGoogleSearch(
        repoFullName: String,
        prTitle: String,
        diffExcerpt: String,
        findings: List<SecurityFinding>
    ): GroundingAdvisory {
        val findingSummary = findings.take(6).joinToString("; ") { "${it.severity}: ${it.title}" }
        val prompt = buildString {
            appendLine("Verify current Android/Kotlin security best practices, OWASP MASVS standards, and any relevant library CVEs for this pull request:")
            appendLine("Repo: $repoFullName | Title: $prTitle")
            if (findingSummary.isNotBlank()) {
                appendLine("Flagged issues: $findingSummary")
            }
            appendLine("\nCode excerpt:\n${diffExcerpt.take(5000)}")
            appendLine("\nProvide up-to-date remediation guidance grounded in official docs.")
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
                add(
                    content("user") {
                        text(
                            "Active Pull Request Context ($activeContextHeader):\n${activeDiffExcerpt.take(8000)}"
                        )
                    }
                )
                add(
                    content("model") {
                        text("I have loaded the diff context for $activeContextHeader. Ask me about refactoring, security vulnerabilities, Kotlin idioms, or performance.")
                    }
                )
            }
            historyRecords.takeLast(14).forEach { record ->
                val role = if (record.role == "model") "model" else "user"
                add(content(role) { text(record.text) })
            }
        }

        val chat = chatModel.startChat(history = history)
        return chat.sendMessageStream(userMessage).mapNotNull { chunk -> chunk.text }
    }

    private fun parseAnalysisJson(jsonString: String): AiCodeAnalysisResult {
        val json = JSONObject(jsonString)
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
            summary = summary,
            qualityScore = qualityScore,
            securityScore = securityScore,
            riskLevel = riskLevel,
            refactors = refactors,
            securityFindings = findings,
            performanceTips = perfTips
        )
    }
}
