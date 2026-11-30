package com.example.ui.components

import androidx.compose.foundation.background
import com.example.ui.theme.LereonIcons
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.FileEntity
import com.example.model.FileSearchResult
import com.example.model.ProjectSearchMatch
import com.example.util.ProjectSearchEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSearchDialog(
    files: List<FileEntity>,
    onDismiss: () -> Unit,
    onNavigateToMatch: (ProjectSearchMatch) -> Unit,
    onReplaceInFile: (Long, String, String, Boolean, Boolean) -> Unit,
    onReplaceAll: (String, String, Boolean, Boolean, String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var isReplaceVisible by remember { mutableStateOf(false) }

    var matchCase by remember { mutableStateOf(false) }
    var wholeWord by remember { mutableStateOf(false) }
    var selectedFileFilter by remember { mutableStateOf("") }

    var showConfirmReplaceAll by remember { mutableStateOf(false) }

    // Compute search results dynamically from all files in Room
    val searchResults = remember(files, searchQuery, matchCase, wholeWord, selectedFileFilter) {
        if (searchQuery.trim().length >= 2) {
            ProjectSearchEngine.searchInFiles(
                files = files,
                query = searchQuery,
                matchCase = matchCase,
                wholeWord = wholeWord,
                fileFilter = selectedFileFilter
            )
        } else {
            emptyList()
        }
    }

    val totalMatches = remember(searchResults) {
        searchResults.sumOf { it.matches.size }
    }

    val fileFilters = listOf(
        "" to "All Files",
        ".kt" to "Kotlin (*.kt)",
        ".js" to "JavaScript (*.js)",
        ".py" to "Python (*.py)",
        ".html" to "HTML (*.html)",
        ".css" to "CSS (*.css)",
        ".json" to "JSON (*.json)",
        ".md" to "Markdown (*.md)"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = LereonIcons.FindInPage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Search & Replace in Project",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp).testTag("close_project_search")) {
                            Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Input Bar (Search & Replace)
                Surface(
                    color = Color(0xFF181824),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        // Search Field Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search text across all files...", fontSize = 12.sp, color = Color.Gray) },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("project_search_query_input")
                            )

                            Spacer(modifier = Modifier.width(6.dp))

                            // Replace Toggle Button
                            IconButton(
                                onClick = { isReplaceVisible = !isReplaceVisible },
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        if (isReplaceVisible) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .testTag("toggle_replace_bar")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.FindReplace,
                                    contentDescription = "Toggle Replace",
                                    tint = if (isReplaceVisible) MaterialTheme.colorScheme.primary else Color.LightGray,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Replace Field Row (if expanded)
                        if (isReplaceVisible) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = replaceQuery,
                                    onValueChange = { replaceQuery = it },
                                    placeholder = { Text("Replace with...", fontSize = 12.sp, color = Color.Gray) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("project_replace_query_input")
                                )

                                Spacer(modifier = Modifier.width(6.dp))

                                Button(
                                    onClick = { showConfirmReplaceAll = true },
                                    enabled = searchResults.isNotEmpty() && searchQuery.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(38.dp).testTag("button_replace_all_project")
                                ) {
                                    Text("Replace All", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Match Options (Match Case, Whole Word) + Filter chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = matchCase,
                                    onClick = { matchCase = !matchCase },
                                    label = { Text("Match Case (Aa)", fontSize = 10.sp) },
                                    modifier = Modifier.testTag("filter_match_case")
                                )

                                FilterChip(
                                    selected = wholeWord,
                                    onClick = { wholeWord = !wholeWord },
                                    label = { Text("Whole Word (\\b)", fontSize = 10.sp) },
                                    modifier = Modifier.testTag("filter_whole_word")
                                )
                            }

                            if (searchQuery.isNotBlank()) {
                                Text(
                                    text = if (searchResults.isEmpty()) "No matches" else "$totalMatches matches in ${searchResults.size} files",
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (searchResults.isEmpty()) Color.Gray else MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }

                        // File Extension Filter Chips
                        Spacer(modifier = Modifier.height(4.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(fileFilters) { (filterExt, label) ->
                                val isSelected = selectedFileFilter == filterExt
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFF26263A),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.clickable { selectedFileFilter = filterExt }
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.LightGray,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color(0xFF232334))

                // Results List
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (searchQuery.trim().length < 2) {
                        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(LereonIcons.ManageSearch, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(48.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Project-Wide Search", style = MaterialTheme.typography.titleSmall, color = Color.LightGray)
                                Text("Type at least 2 characters to search across all Room files.", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                    } else if (searchResults.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No occurrences of '$searchQuery' found in project.", fontSize = 12.sp, color = Color.Gray)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            items(searchResults, key = { it.fileId }) { fileResult ->
                                FileSearchResultCard(
                                    fileResult = fileResult,
                                    searchQuery = searchQuery,
                                    isReplaceVisible = isReplaceVisible,
                                    replaceQuery = replaceQuery,
                                    onNavigateToMatch = onNavigateToMatch,
                                    onReplaceInFile = {
                                        onReplaceInFile(fileResult.fileId, searchQuery, replaceQuery, matchCase, wholeWord)
                                    }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Confirmation Dialog for Bulk Project-Wide Replacement
    if (showConfirmReplaceAll) {
        AlertDialog(
            onDismissRequest = { showConfirmReplaceAll = false },
            title = { Text("Replace in All Files?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Are you sure you want to replace '$searchQuery' with '$replaceQuery' across all $totalMatches occurrences in ${searchResults.size} files?\n\nThis will update all matching files in the Room database."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReplaceAll(searchQuery, replaceQuery, matchCase, wholeWord, selectedFileFilter)
                        showConfirmReplaceAll = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text("Confirm Replace All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmReplaceAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun FileSearchResultCard(
    fileResult: FileSearchResult,
    searchQuery: String,
    isReplaceVisible: Boolean,
    replaceQuery: String,
    onNavigateToMatch: (ProjectSearchMatch) -> Unit,
    onReplaceInFile: () -> Unit
) {
    Surface(
        color = Color(0xFF1E1E2C),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF2E2E44), RoundedCornerShape(8.dp))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            // File header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(fileResult.language.color, RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = fileResult.fileName,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = fileResult.filePath,
                        style = TextStyle(fontSize = 10.sp, color = Color.Gray, fontFamily = FontFamily.Monospace)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "${fileResult.matches.size} matches",
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (isReplaceVisible) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Replace in file",
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier
                                .clickable { onReplaceInFile() }
                                .padding(4.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = Color(0xFF28283C), modifier = Modifier.padding(vertical = 6.dp))

            // Match rows
            fileResult.matches.forEach { match ->
                Surface(
                    color = Color(0xFF161622),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clickable { onNavigateToMatch(match) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Line number pill
                        Surface(
                            color = Color(0xFF26263A),
                            shape = RoundedCornerShape(3.dp),
                            modifier = Modifier.width(36.dp)
                        ) {
                            Text(
                                text = "L${match.lineNumber}",
                                style = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .padding(vertical = 2.dp)
                                    .wrapContentWidth(Alignment.CenterHorizontally)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Highlighted line preview
                        val annotatedText = remember(match.lineContent, match.matchStartInLine, match.matchEndInLine) {
                            buildAnnotatedString {
                                val text = match.lineContent
                                val start = match.matchStartInLine.coerceIn(0, text.length)
                                val end = match.matchEndInLine.coerceIn(start, text.length)

                                if (start > 0) {
                                    append(text.substring(0, start))
                                }
                                pushStyle(SpanStyle(background = Color(0xFFFF9100), color = Color.Black, fontWeight = FontWeight.Bold))
                                append(text.substring(start, end))
                                pop()
                                if (end < text.length) {
                                    append(text.substring(end))
                                }
                            }
                        }

                        Text(
                            text = annotatedText,
                            style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFFDDDDDD)),
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )

                        Icon(
                            imageVector = LereonIcons.ChevronRight,
                            contentDescription = "Navigate to line",
                            tint = Color.Gray,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
