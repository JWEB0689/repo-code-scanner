package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.CodeReviewRecord
import com.example.data.model.SecuritySeverity
import com.example.ui.components.ScoreGaugeRing
import com.example.ui.components.SecurityFindingCard
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Rose400

private data class ScannerModuleInfo(
    val title: String,
    val cwe: String,
    val description: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun SecurityLabScreen(
    reviews: List<CodeReviewRecord>,
    onQuickScanNavigate: () -> Unit
) {
    val allFindings = reviews.flatMap { it.findings }
    val avgSecurity = if (reviews.isEmpty()) 100 else reviews.map { it.securityScore }.average().toInt()
    val avgQuality = if (reviews.isEmpty()) 100 else reviews.map { it.qualityScore }.average().toInt()
    val criticalCount = allFindings.count { it.severityEnum() == SecuritySeverity.CRITICAL }
    val highCount = allFindings.count { it.severityEnum() == SecuritySeverity.HIGH }
    val mediumCount = allFindings.count { it.severityEnum() == SecuritySeverity.MEDIUM }
    val lowCount = allFindings.count { it.severityEnum() == SecuritySeverity.LOW }
    val maxBucket = maxOf(criticalCount, highCount, mediumCount, lowCount, 1)

    val modules = listOf(
        ScannerModuleInfo(
            title = "Hardcoded API Keys & Secrets",
            cwe = "CWE-798",
            description = "Detects AWS, Google/Firebase, GitHub PATs, Stripe keys, PEM private keys, and literal password assignments.",
            icon = Icons.Filled.Key,
            accent = Rose400
        ),
        ScannerModuleInfo(
            title = "SQL Injection & Query Concatenation",
            cwe = "CWE-89",
            description = "Flags dynamic rawQuery, execSQL, and Kotlin string-interpolated SELECT/UPDATE/DELETE statements.",
            icon = Icons.Filled.Security,
            accent = Color(0xFFFB923C)
        ),
        ScannerModuleInfo(
            title = "Insecure Android Data Storage",
            cwe = "CWE-312 / CWE-732",
            description = "Catches MODE_WORLD_READABLE/WRITEABLE, plaintext SharedPreferences tokens, legacy external storage, and secret logging.",
            icon = Icons.Filled.Storage,
            accent = Amber400
        ),
        ScannerModuleInfo(
            title = "TLS & WebView Hardening",
            cwe = "CWE-295 / CWE-749",
            description = "Detects Trust-All hostname verifiers, cleartext HTTP endpoints, and unsafe WebView file/JS bridges.",
            icon = Icons.Filled.Public,
            accent = Cyan400
        ),
        ScannerModuleInfo(
            title = "Weak Cryptographic Primitives",
            cwe = "CWE-327",
            description = "Identifies AES/ECB, DES, RC4, MD5, and SHA-1 usage, recommending AES/GCM and SHA-256.",
            icon = Icons.Filled.Lock,
            accent = Emerald400
        )
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "SECURITY POSTURE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${reviews.size} Analyzed PRs • ${allFindings.size} Alerts",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = "Security Shield",
                                tint = Emerald400,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            ScoreGaugeRing(
                                score = avgSecurity,
                                label = "AVG SECURITY",
                                accentColor = if (avgSecurity >= 80) Emerald400 else if (avgSecurity >= 60) Amber400 else Rose400
                            )
                            ScoreGaugeRing(
                                score = avgQuality,
                                label = "AVG QUALITY",
                                accentColor = Cyan400
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        SeverityBarRow("CRITICAL", criticalCount, maxBucket, Rose400)
                        Spacer(modifier = Modifier.height(8.dp))
                        SeverityBarRow("HIGH", highCount, maxBucket, Color(0xFFFB923C))
                        Spacer(modifier = Modifier.height(8.dp))
                        SeverityBarRow("MEDIUM", mediumCount, maxBucket, Amber400)
                        Spacer(modifier = Modifier.height(8.dp))
                        SeverityBarRow("LOW", lowCount, maxBucket, Cyan400)

                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onQuickScanNavigate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("launch_scanner_from_lab_button")
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scan a New PR or Code Diff")
                        }
                    }
                }
            }

            if (allFindings.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent High-Priority Findings",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                items(
                    allFindings
                        .sortedByDescending { it.severityEnum().rank }
                        .take(5)
                ) { finding ->
                    SecurityFindingCard(finding = finding)
                }
            }

            item {
                Text(
                    text = "Active Security Scanner Modules",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            items(modules) { module ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(module.accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = module.icon,
                                contentDescription = module.title,
                                tint = module.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = module.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = module.cwe,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = module.accent
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = module.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeverityBarRow(
    label: String,
    count: Int,
    maxCount: Int,
    color: Color
) {
    val fraction = (count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.width(72.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceAtLeast(0.06f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(color)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(28.dp)
        )
    }
}
