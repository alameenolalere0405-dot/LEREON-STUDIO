package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.LereonIcons

enum class DiffLineKind {
    UNCHANGED,
    ADDED,
    REMOVED
}

data class DiffLineEntry(
    val kind: DiffLineKind,
    val originalLineNumber: Int?,
    val modifiedLineNumber: Int?,
    val text: String
)

object CodeDiffCalculator {
    fun computeLineDiff(original: String, modified: String): List<DiffLineEntry> {
        if (original == modified) {
            return original.lines().mapIndexed { idx, line ->
                DiffLineEntry(DiffLineKind.UNCHANGED, idx + 1, idx + 1, line)
            }
        }
        val a = original.lines()
        val b = modified.lines()
        val n = a.size
        val m = b.size

        // Guard memory on very large files
        if (n * m > 250_000) {
            val result = mutableListOf<DiffLineEntry>()
            val maxLines = maxOf(n, m)
            for (i in 0 until maxLines) {
                val oldLine = a.getOrNull(i)
                val newLine = b.getOrNull(i)
                if (oldLine == newLine && oldLine != null) {
                    result.add(DiffLineEntry(DiffLineKind.UNCHANGED, i + 1, i + 1, oldLine))
                } else {
                    if (oldLine != null) result.add(DiffLineEntry(DiffLineKind.REMOVED, i + 1, null, oldLine))
                    if (newLine != null) result.add(DiffLineEntry(DiffLineKind.ADDED, null, i + 1, newLine))
                }
            }
            return result
        }

        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) {
                    1 + dp[i + 1][j + 1]
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val result = mutableListOf<DiffLineEntry>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (a[i] == b[j]) {
                result.add(DiffLineEntry(DiffLineKind.UNCHANGED, i + 1, j + 1, a[i]))
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                result.add(DiffLineEntry(DiffLineKind.REMOVED, i + 1, null, a[i]))
                i++
            } else {
                result.add(DiffLineEntry(DiffLineKind.ADDED, null, j + 1, b[j]))
                j++
            }
        }
        while (i < n) {
            result.add(DiffLineEntry(DiffLineKind.REMOVED, i + 1, null, a[i]))
            i++
        }
        while (j < m) {
            result.add(DiffLineEntry(DiffLineKind.ADDED, null, j + 1, b[j]))
            j++
        }
        return result
    }
}

@Composable
fun CodeDiffDialog(
    filePath: String,
    baselineText: String,
    currentText: String,
    onRevertToBaseline: () -> Unit,
    onDismiss: () -> Unit
) {
    val diffLines = remember(baselineText, currentText) {
        CodeDiffCalculator.computeLineDiff(baselineText, currentText)
    }
    val addedCount = remember(diffLines) { diffLines.count { it.kind == DiffLineKind.ADDED } }
    val removedCount = remember(diffLines) { diffLines.count { it.kind == DiffLineKind.REMOVED } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = LereonIcons.Difference,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Working Tree Diff",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "$filePath • +$addedCount / -$removedCount lines",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (addedCount > 0 || removedCount > 0) {
                                OutlinedButton(
                                    onClick = {
                                        onRevertToBaseline()
                                        onDismiss()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .testTag("diff_revert_btn")
                                ) {
                                    Text("Revert", fontSize = 11.sp)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("close_diff_dialog_btn")
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close Diff Viewer",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                if (addedCount == 0 && removedCount == 0) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = LereonIcons.Difference,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Working copy matches the saved baseline.",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Edit lines in the editor to inspect inline additions and deletions here.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        itemsIndexed(diffLines, key = { index, _ -> index }) { _, entry ->
                            val rowBg = when (entry.kind) {
                                DiffLineKind.ADDED -> Color(0xFF10B981).copy(alpha = 0.16f)
                                DiffLineKind.REMOVED -> Color(0xFFEF4444).copy(alpha = 0.16f)
                                DiffLineKind.UNCHANGED -> Color.Transparent
                            }
                            val prefix = when (entry.kind) {
                                DiffLineKind.ADDED -> "+"
                                DiffLineKind.REMOVED -> "-"
                                DiffLineKind.UNCHANGED -> " "
                            }
                            val prefixColor = when (entry.kind) {
                                DiffLineKind.ADDED -> Color(0xFF10B981)
                                DiffLineKind.REMOVED -> Color(0xFFEF4444)
                                DiffLineKind.UNCHANGED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .padding(horizontal = 10.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = entry.originalLineNumber?.toString()?.padStart(3) ?: "   ",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = entry.modifiedLineNumber?.toString()?.padStart(3) ?: "   ",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = prefix,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = prefixColor
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = entry.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
