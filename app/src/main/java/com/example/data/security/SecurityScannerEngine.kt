package com.example.data.security

import com.example.data.model.SecurityCategory
import com.example.data.model.SecurityFinding
import com.example.data.model.SecuritySeverity

/**
 * Deterministic static security scanner that inspects git diffs and source snippets
 * for hardcoded secrets, SQL injection risks, insecure Android data storage,
 * unsafe networking/WebView settings, and weak cryptography.
 */
object SecurityScannerEngine {

    private data class SecurityRule(
        val id: String,
        val title: String,
        val severity: SecuritySeverity,
        val category: SecurityCategory,
        val cwe: String,
        val pattern: Regex,
        val description: String,
        val remediation: String,
        val redactMatch: Boolean = false
    )

    private val rules: List<SecurityRule> = listOf(
        // 1. Hardcoded API Keys & Secrets
        SecurityRule(
            id = "SEC-KEY-001",
            title = "Hardcoded AWS Access Key ID",
            severity = SecuritySeverity.CRITICAL,
            category = SecurityCategory.SECRETS,
            cwe = "CWE-798",
            pattern = Regex("""\b(AKIA|ASIA)[0-9A-Z]{16}\b"""),
            description = "Detected an AWS access key literal in source code. Exposed cloud credentials can be harvested from APKs or git history.",
            remediation = "Revoke and rotate the key immediately. Use IAM roles or inject via BuildConfig from secure CI secrets.",
            redactMatch = true
        ),
        SecurityRule(
            id = "SEC-KEY-002",
            title = "Hardcoded Google / Firebase API Key",
            severity = SecuritySeverity.CRITICAL,
            category = SecurityCategory.SECRETS,
            cwe = "CWE-798",
            pattern = Regex("""\bAIza[0-9A-Za-z\-_]{35}\b"""),
            description = "Hardcoded Google API key detected in diff. Embedding unrestricted keys in source exposes quotas and billing.",
            remediation = "Remove the literal key, restrict API keys by Android package + SHA-1, or route through Firebase App Check.",
            redactMatch = true
        ),
        SecurityRule(
            id = "SEC-KEY-003",
            title = "Hardcoded GitHub / Stripe / Private Token",
            severity = SecuritySeverity.CRITICAL,
            category = SecurityCategory.SECRETS,
            cwe = "CWE-798",
            pattern = Regex("""\b(ghp_[A-Za-z0-9]{20,}|gho_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|sk_live_[A-Za-z0-9]{16,}|-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----)\b"""),
            description = "Detected a live personal access token, payment secret, or private cryptographic key committed in code.",
            remediation = "Purge the secret from version control, rotate it immediately, and load credentials securely at runtime.",
            redactMatch = true
        ),
        SecurityRule(
            id = "SEC-KEY-004",
            title = "Hardcoded Credential or Secret Assignment",
            severity = SecuritySeverity.HIGH,
            category = SecurityCategory.SECRETS,
            cwe = "CWE-798",
            pattern = Regex("""(?i)\b(api[_-]?key|secret[_-]?key|access[_-]?token|auth[_-]?token|password|passwd|client[_-]?secret)\b\s*[:=]\s*["'][A-Za-z0-9_\-./+=]{8,}["']"""),
            description = "Sensitive credential appears hardcoded as a string literal in source code.",
            remediation = "Inject via BuildConfig / Secrets Gradle Plugin or Android Keystore rather than committing literals.",
            redactMatch = true
        ),

        // 2. SQL Injection Risks
        SecurityRule(
            id = "SEC-SQL-001",
            title = "SQL Injection via Dynamic rawQuery / execSQL",
            severity = SecuritySeverity.CRITICAL,
            category = SecurityCategory.SQL_INJECTION,
            cwe = "CWE-89",
            pattern = Regex("""(?i)\b(rawQuery|execSQL|executeQuery|executeUpdate)\s*\([^)]*(\+|\$\{?|\bString\.format\b)"""),
            description = "SQL statement appears constructed using string concatenation or Kotlin template interpolation, enabling SQL injection.",
            remediation = "Use parameterized bind arguments (e.g. rawQuery(\"SELECT * FROM users WHERE id = ?\", arrayOf(userId)) or Room @Query with :param).",
            redactMatch = false
        ),
        SecurityRule(
            id = "SEC-SQL-002",
            title = "Interpolated SQL Clause in String Literal",
            severity = SecuritySeverity.HIGH,
            category = SecurityCategory.SQL_INJECTION,
            cwe = "CWE-89",
            pattern = Regex("""(?i)["'](SELECT|INSERT\s+INTO|UPDATE|DELETE\s+FROM)\b[^"']*(\$\{?[A-Za-z_][A-Za-z0-9_.]*\}?|"\s*\+\s*[A-Za-z_])"""),
            description = "SQL query literal interpolates a variable directly into the query text without parameterization.",
            remediation = "Replace inline variable interpolation with '?' placeholders or Room DAO @Query parameters.",
            redactMatch = false
        ),

        // 3. Insecure Data Storage Practices
        SecurityRule(
            id = "SEC-STO-001",
            title = "World-Readable / World-Writable File Mode",
            severity = SecuritySeverity.CRITICAL,
            category = SecurityCategory.INSECURE_STORAGE,
            cwe = "CWE-732",
            pattern = Regex("""\bMODE_WORLD_(READABLE|WRITEABLE)\b"""),
            description = "Opening files or SharedPreferences with MODE_WORLD_READABLE/WRITEABLE exposes app data to any installed app and throws SecurityException on modern Android.",
            remediation = "Always use Context.MODE_PRIVATE and encrypt sensitive preferences using Android Keystore / EncryptedSharedPreferences.",
            redactMatch = false
        ),
        SecurityRule(
            id = "SEC-STO-002",
            title = "Sensitive Secret Stored in Plaintext SharedPreferences",
            severity = SecuritySeverity.HIGH,
            category = SecurityCategory.INSECURE_STORAGE,
            cwe = "CWE-312",
            pattern = Regex("""(?i)\.putString\s*\(\s*["'][^"']*(token|password|secret|pin|jwt|session|credit|ssn)[^"']*["']"""),
            description = "Storing tokens, passwords, or secrets in unencrypted SharedPreferences leaves plaintext XML readable on rooted devices or backups.",
            remediation = "Encrypt secrets with Android Keystore (AES-GCM) or EncryptedSharedPreferences / Tink DataStore.",
            redactMatch = false
        ),
        SecurityRule(
            id = "SEC-STO-003",
            title = "Sensitive Data Written to External Storage",
            severity = SecuritySeverity.MEDIUM,
            category = SecurityCategory.INSECURE_STORAGE,
            cwe = "CWE-922",
            pattern = Regex("""\b(getExternalStorageDirectory|getExternalStoragePublicDirectory)\s*\("""),
            description = "Legacy shared external storage is readable across apps and deprecated under Scoped Storage.",
            remediation = "Store private files in context.filesDir / context.noBackupFilesDir, or use MediaStore / Photo Picker for user media.",
            redactMatch = false
        ),
        SecurityRule(
            id = "SEC-STO-004",
            title = "Potential Credential Leakage in Android Logs",
            severity = SecuritySeverity.MEDIUM,
            category = SecurityCategory.INSECURE_STORAGE,
            cwe = "CWE-532",
            pattern = Regex("""(?i)\bLog\.(d|v|i|w|e)\s*\([^)]*\b(password|token|secret|apiKey|authorization|bearer)\b"""),
            description = "Logging sensitive tokens or credentials exposes them to logcat buffers and diagnostic dumps.",
            remediation = "Redact sensitive values before logging and strip debug logs in release builds.",
            redactMatch = false
        ),

        // 4. Insecure Networking & WebView
        SecurityRule(
            id = "SEC-NET-001",
            title = "Trust-All TLS / Disabled Hostname Verification",
            severity = SecuritySeverity.CRITICAL,
            category = SecurityCategory.NETWORK_WEBVIEW,
            cwe = "CWE-295",
            pattern = Regex("""(?i)(AllowAllHostnameVerifier|ALLOW_ALL_HOSTNAME_VERIFIER|HostnameVerifier\s*\{[^}]*true|onReceivedSslError[^}]*proceed\s*\()"""),
            description = "Bypassing TLS certificate or hostname verification enables trivial man-in-the-middle (MitM) interception.",
            remediation = "Remove custom trust-all verifiers and rely on Android Network Security Configuration with strict TLS validation.",
            redactMatch = false
        ),
        SecurityRule(
            id = "SEC-NET-002",
            title = "Cleartext HTTP Endpoint in Code",
            severity = SecuritySeverity.MEDIUM,
            category = SecurityCategory.NETWORK_WEBVIEW,
            cwe = "CWE-319",
            pattern = Regex("""http://(?!localhost\b|127\.0\.0\.1\b|10\.0\.2\.2\b|schemas\.android\.com)[a-zA-Z0-9.\-]+"""),
            description = "Unencrypted HTTP URL detected; traffic can be sniffed or altered in transit.",
            remediation = "Upgrade the endpoint to HTTPS and set cleartextTrafficPermitted=\"false\" in network_security_config.xml.",
            redactMatch = false
        ),
        SecurityRule(
            id = "SEC-NET-003",
            title = "Unsafe WebView JavaScript / File Access Configuration",
            severity = SecuritySeverity.HIGH,
            category = SecurityCategory.NETWORK_WEBVIEW,
            cwe = "CWE-749",
            pattern = Regex("""\b(setAllowUniversalAccessFromFileURLs|setAllowFileAccessFromFileURLs)\s*\(\s*true\s*\)|addJavascriptInterface\s*\("""),
            description = "Permissive WebView bridges or file-URL universal access can allow malicious web content to read local files or invoke native methods.",
            remediation = "Disable file URL universal access, restrict loaded origins to trusted HTTPS domains, and minimize @JavascriptInterface surface.",
            redactMatch = false
        ),

        // 5. Weak Cryptography
        SecurityRule(
            id = "SEC-CRY-001",
            title = "Weak Cryptographic Cipher or Hash Algorithm",
            severity = SecuritySeverity.HIGH,
            category = SecurityCategory.CRYPTO,
            cwe = "CWE-327",
            pattern = Regex("""(?i)(Cipher\.getInstance\s*\(\s*["'](AES|AES/ECB|DES|DESede|RC4)["']|MessageDigest\.getInstance\s*\(\s*["'](MD5|SHA-?1)["']\s*\))"""),
            description = "Detected broken or non-authenticated cryptographic primitive (ECB mode, DES, MD5, or SHA-1).",
            remediation = "Use AES/GCM/NoPadding for symmetric encryption and SHA-256 or Argon2/PBKDF2 for hashing.",
            redactMatch = false
        )
    )

    fun scanDiff(diffText: String, defaultFileName: String = "submitted_diff.kt"): List<SecurityFinding> {
        if (diffText.isBlank()) return emptyList()
        val findings = mutableListOf<SecurityFinding>()
        val seenKeys = mutableSetOf<String>()
        var currentFile = defaultFileName
        var currentLine = 0

        diffText.lines().forEachIndexed { idx, rawLine ->
            // Track unified diff file headers
            when {
                rawLine.startsWith("### File: ") -> {
                    currentFile = rawLine.removePrefix("### File: ").substringBefore(" (").trim()
                    currentLine = 0
                    return@forEachIndexed
                }
                rawLine.startsWith("+++ b/") -> {
                    currentFile = rawLine.removePrefix("+++ b/").trim()
                    return@forEachIndexed
                }
                rawLine.startsWith("@@") -> {
                    val hunkMatch = Regex("""\+(\d+)""").find(rawLine)
                    currentLine = hunkMatch?.groupValues?.get(1)?.toIntOrNull()?.minus(1) ?: currentLine
                    return@forEachIndexed
                }
                rawLine.startsWith("-") && !rawLine.startsWith("---") -> {
                    // Deleted lines are not newly introduced risks
                    return@forEachIndexed
                }
            }

            currentLine++
            val inspectLine = if (rawLine.startsWith("+")) rawLine.drop(1) else rawLine
            val trimmed = inspectLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*")) {
                return@forEachIndexed
            }

            for (rule in rules) {
                if (rule.pattern.containsMatchIn(inspectLine)) {
                    val dedupKey = "${rule.id}|$currentFile|${trimmed.take(40)}"
                    if (seenKeys.add(dedupKey)) {
                        val lineNum = if (currentLine > 0) "L$currentLine" else "L${idx + 1}"
                        val snippet = if (rule.redactMatch) {
                            rule.pattern.replace(trimmed) { match ->
                                val value = match.value
                                if (value.length > 8) "${value.take(4)}••••${value.takeLast(3)}" else "••••••"
                            }
                        } else {
                            trimmed.take(120)
                        }
                        findings.add(
                            SecurityFinding(
                                title = "${rule.title} (${rule.cwe})",
                                severity = rule.severity.name,
                                category = rule.category.name,
                                filePath = currentFile,
                                lineHint = lineNum,
                                description = "${rule.description}\nDetected: `$snippet`",
                                remediation = rule.remediation,
                                source = "STATIC_SCANNER"
                            )
                        )
                    }
                }
            }
        }

        return findings.sortedByDescending { it.severityEnum().rank }
    }

    fun calculateSecurityScore(findings: List<SecurityFinding>): Int {
        var score = 100
        for (f in findings) {
            score -= when (f.severityEnum()) {
                SecuritySeverity.CRITICAL -> 28
                SecuritySeverity.HIGH -> 16
                SecuritySeverity.MEDIUM -> 8
                SecuritySeverity.LOW -> 3
            }
        }
        return score.coerceIn(0, 100)
    }
}
