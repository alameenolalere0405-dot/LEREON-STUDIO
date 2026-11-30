package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.ProjectDependencyItem
import com.example.ai.ProjectIntelligenceReport
import com.example.data.local.GitBranchEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.UserSettings
import com.example.quality.QualityTestReport
import com.example.ui.theme.LereonIcons
import org.json.JSONArray
import org.json.JSONObject
import android.util.Base64
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

object DevToolboxLogic {
    fun formatJson(input: String, indentSpaces: Int = 2): Result<String> {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return Result.failure(IllegalArgumentException("Enter JSON to format."))
        return try {
            val formatted = when {
                trimmed.startsWith("{") -> JSONObject(trimmed).toString(indentSpaces)
                trimmed.startsWith("[") -> JSONArray(trimmed).toString(indentSpaces)
                else -> return Result.failure(IllegalArgumentException("JSON must start with '{' or '['."))
            }
            Result.success(formatted)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun minifyJson(input: String): Result<String> {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return Result.failure(IllegalArgumentException("Enter JSON to minify."))
        return try {
            val minified = when {
                trimmed.startsWith("{") -> JSONObject(trimmed).toString()
                trimmed.startsWith("[") -> JSONArray(trimmed).toString()
                else -> return Result.failure(IllegalArgumentException("JSON must start with '{' or '['."))
            }
            Result.success(minified)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun findRegexMatches(pattern: String, sample: String, ignoreCase: Boolean = false): Result<List<String>> {
        if (pattern.isEmpty()) return Result.success(emptyList())
        return try {
            val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE) else setOf(RegexOption.MULTILINE)
            val regex = Regex(pattern, options)
            val matches = regex.findAll(sample).take(40).mapIndexed { index, m ->
                val groups = if (m.groupValues.size > 1) {
                    " (groups: ${m.groupValues.drop(1).joinToString(", ")})"
                } else ""
                "#${index + 1} [${m.range.first}..${m.range.last}]: ${m.value}$groups"
            }.toList()
            Result.success(matches)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun encodeBase64(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    fun decodeBase64(encoded: String): Result<String> = try {
        Result.success(String(Base64.decode(encoded.trim(), Base64.DEFAULT), Charsets.UTF_8))
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun encodeUrl(text: String): String = URLEncoder.encode(text, "UTF-8")

    fun decodeUrl(text: String): Result<String> = try {
        Result.success(URLDecoder.decode(text, "UTF-8"))
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun shaDigest(text: String, algorithm: String = "SHA-256"): String {
        val digest = MessageDigest.getInstance(algorithm).digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateUuid(): String = UUID.randomUUID().toString()
}

private enum class DevToolTab(val label: String) {
    JSON("JSON"),
    REGEX("Regex"),
    ENCODE("Base64/URL"),
    HASH("Hash/UUID")
}

@Composable
fun DevToolboxDialog(
    initialInput: String = "",
    hasActiveFile: Boolean = false,
    onInsertIntoEditor: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    var currentTab by remember { mutableStateOf(DevToolTab.JSON) }
    val clipboard = LocalClipboardManager.current

    var jsonInput by remember { mutableStateOf(if (initialInput.trimStart().startsWith("{") || initialInput.trimStart().startsWith("[")) initialInput else "{\n  \"app\": \"Lereon Studio\",\n  \"version\": 2\n}") }
    var jsonOutput by remember { mutableStateOf("") }
    var jsonError by remember { mutableStateOf<String?>(null) }

    var regexPattern by remember { mutableStateOf("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""") }
    var regexSample by remember { mutableStateOf("Contact lereontechnologies@gmail.com or dev@lereon.io") }
    var regexIgnoreCase by remember { mutableStateOf(true) }

    var encodeInput by remember { mutableStateOf("Lereon Studio 2.0") }
    var encodeOutput by remember { mutableStateOf("") }
    var encodeError by remember { mutableStateOf<String?>(null) }

    var hashInput by remember { mutableStateOf("lereon_secret_payload") }
    var currentUuid by remember { mutableStateOf(DevToolboxLogic.generateUuid()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
                .testTag("dev_toolbox_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(LereonIcons.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Developer Toolbox", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Offline JSON, Regex, Encoding & Crypto utilities", fontSize = 10.sp, color = Color.Gray)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DevToolTab.entries.forEach { tab ->
                        FilterChip(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            label = { Text(tab.label, fontSize = 11.sp) },
                            modifier = Modifier.height(30.dp).testTag("devtool_tab_${tab.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (currentTab) {
                        DevToolTab.JSON -> {
                            OutlinedTextField(
                                value = jsonInput,
                                onValueChange = { jsonInput = it },
                                label = { Text("JSON Input") },
                                minLines = 5,
                                maxLines = 8,
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth().testTag("devtool_json_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        DevToolboxLogic.formatJson(jsonInput).onSuccess {
                                            jsonOutput = it
                                            jsonError = null
                                        }.onFailure {
                                            jsonError = it.message
                                        }
                                    },
                                    modifier = Modifier.testTag("devtool_json_format_btn")
                                ) {
                                    Text("Pretty Format", fontSize = 11.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        DevToolboxLogic.minifyJson(jsonInput).onSuccess {
                                            jsonOutput = it
                                            jsonError = null
                                        }.onFailure {
                                            jsonError = it.message
                                        }
                                    }
                                ) {
                                    Text("Minify", fontSize = 11.sp)
                                }
                            }
                            if (jsonError != null) {
                                Text("Invalid JSON: $jsonError", fontSize = 11.sp, color = Color(0xFFFF8A80))
                            }
                            if (jsonOutput.isNotBlank()) {
                                Surface(
                                    color = Color(0xFF0E101A),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFF282C42)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Valid JSON Result", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF69F0AE))
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(jsonOutput, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFEEF1FF))
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = { clipboard.setText(AnnotatedString(jsonOutput)) }) {
                                                Text("Copy", fontSize = 11.sp)
                                            }
                                            if (hasActiveFile) {
                                                TextButton(onClick = {
                                                    onInsertIntoEditor(jsonOutput)
                                                    onDismiss()
                                                }) {
                                                    Text("Insert in Editor", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        DevToolTab.REGEX -> {
                            OutlinedTextField(
                                value = regexPattern,
                                onValueChange = { regexPattern = it },
                                label = { Text("Regex Pattern") },
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = regexIgnoreCase, onCheckedChange = { regexIgnoreCase = it })
                                Text("Ignore Case (i) + Multiline (m)", fontSize = 11.sp)
                            }
                            OutlinedTextField(
                                value = regexSample,
                                onValueChange = { regexSample = it },
                                label = { Text("Test String") },
                                minLines = 3,
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            val regexRes = remember(regexPattern, regexSample, regexIgnoreCase) {
                                DevToolboxLogic.findRegexMatches(regexPattern, regexSample, regexIgnoreCase)
                            }
                            regexRes.onSuccess { matches ->
                                Text(
                                    text = "${matches.size} match(es) found",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (matches.isNotEmpty()) Color(0xFF69F0AE) else Color.Gray
                                )
                                matches.forEach { m ->
                                    Surface(
                                        color = Color(0xFF141726),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = m,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }
                            }.onFailure { err ->
                                Text("Regex error: ${err.message}", fontSize = 11.sp, color = Color(0xFFFF8A80))
                            }
                        }

                        DevToolTab.ENCODE -> {
                            OutlinedTextField(
                                value = encodeInput,
                                onValueChange = { encodeInput = it },
                                label = { Text("Input Text") },
                                minLines = 3,
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(onClick = {
                                    encodeError = null
                                    encodeOutput = DevToolboxLogic.encodeBase64(encodeInput)
                                }) { Text("B64 Encode", fontSize = 10.sp) }
                                OutlinedButton(onClick = {
                                    DevToolboxLogic.decodeBase64(encodeInput).onSuccess {
                                        encodeError = null
                                        encodeOutput = it
                                    }.onFailure { encodeError = "Invalid Base64: ${it.message}" }
                                }) { Text("B64 Decode", fontSize = 10.sp) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = {
                                    encodeError = null
                                    encodeOutput = DevToolboxLogic.encodeUrl(encodeInput)
                                }) { Text("URL Encode", fontSize = 10.sp) }
                                OutlinedButton(onClick = {
                                    DevToolboxLogic.decodeUrl(encodeInput).onSuccess {
                                        encodeError = null
                                        encodeOutput = it
                                    }.onFailure { encodeError = "Invalid URL string: ${it.message}" }
                                }) { Text("URL Decode", fontSize = 10.sp) }
                            }
                            if (encodeError != null) {
                                Text(encodeError!!, fontSize = 11.sp, color = Color(0xFFFF8A80))
                            }
                            if (encodeOutput.isNotBlank()) {
                                Surface(
                                    color = Color(0xFF0E101A),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(encodeOutput, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFEEF1FF))
                                        TextButton(onClick = { clipboard.setText(AnnotatedString(encodeOutput)) }) {
                                            Text("Copy Result", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }

                        DevToolTab.HASH -> {
                            Surface(
                                color = Color(0xFF141726),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("UUID v4 Generator", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(currentUuid, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { currentUuid = DevToolboxLogic.generateUuid() },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(30.dp)
                                        ) { Text("Regenerate", fontSize = 10.sp) }
                                        OutlinedButton(
                                            onClick = { clipboard.setText(AnnotatedString(currentUuid)) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(30.dp)
                                        ) { Text("Copy", fontSize = 10.sp) }
                                        if (hasActiveFile) {
                                            TextButton(
                                                onClick = {
                                                    onInsertIntoEditor("\"$currentUuid\"")
                                                    onDismiss()
                                                },
                                                modifier = Modifier.height(30.dp)
                                            ) { Text("Insert", fontSize = 10.sp) }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = hashInput,
                                onValueChange = { hashInput = it },
                                label = { Text("Text to Digest") },
                                minLines = 2,
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            val sha256 = remember(hashInput) { DevToolboxLogic.shaDigest(hashInput, "SHA-256") }
                            Surface(
                                color = Color(0xFF0E101A),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("SHA-256", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                    Text(sha256, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFF69F0AE))
                                    TextButton(onClick = { clipboard.setText(AnnotatedString(sha256)) }) {
                                        Text("Copy SHA-256", fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class ProjectSettingsTab(val label: String) {
    GENERAL("General"),
    BUILD("Build & Health"),
    DEPENDENCIES("Dependencies")
}

@Composable
fun ProjectSettingsDialog(
    project: ProjectEntity?,
    intelligence: ProjectIntelligenceReport,
    dependencies: List<ProjectDependencyItem>,
    qualityReport: QualityTestReport?,
    branches: List<GitBranchEntity>,
    settings: UserSettings,
    onSaveMetadata: (projectId: Long, name: String, description: String) -> Unit,
    onSwitchBranch: (String) -> Unit,
    onRunQualitySuite: () -> Unit,
    onOpenDeployment: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(ProjectSettingsTab.GENERAL) }
    var nameInput by remember(project?.id) { mutableStateOf(project?.name ?: "") }
    var descInput by remember(project?.id) { mutableStateOf(project?.description ?: "") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.84f)
                .testTag("project_settings_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Project Settings", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            text = project?.name ?: "No active project selected",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProjectSettingsTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label, fontSize = 11.sp) },
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                if (project == null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Create or open a project first to inspect its settings.", fontSize = 12.sp, color = Color.Gray)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (selectedTab) {
                            ProjectSettingsTab.GENERAL -> {
                                OutlinedTextField(
                                    value = nameInput,
                                    onValueChange = { nameInput = it },
                                    label = { Text("Project Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("project_settings_name_input")
                                )
                                OutlinedTextField(
                                    value = descInput,
                                    onValueChange = { descInput = it },
                                    label = { Text("Description") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Text("Active Git Branch", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    branches.forEach { b ->
                                        FilterChip(
                                            selected = b.isCurrent,
                                            onClick = { onSwitchBranch(b.name) },
                                            label = { Text(b.name, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                Surface(
                                    color = Color(0xFF141726),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Workspace Storage Path", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Text(project.rootPath, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.LightGray)
                                        Text(
                                            text = "Auto-Save: ${if (settings.autoSaveEnabled) "Enabled (${settings.autoSaveDebounceMs}ms)" else "Manual"} • Cloud: ${if (settings.cloudAutoSync) settings.cloudProvider else "Local Only"}",
                                            fontSize = 10.sp,
                                            color = Color(0xFF9EA4BA)
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onSaveMetadata(project.id, nameInput.trim(), descInput.trim())
                                        onDismiss()
                                    },
                                    enabled = nameInput.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().testTag("save_project_settings_btn")
                                ) {
                                    Text("Save Project Settings")
                                }
                            }

                            ProjectSettingsTab.BUILD -> {
                                Surface(
                                    color = Color(0xFF141726),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Detected Tech Stack", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Text(
                                            text = intelligence.detectedStack.joinToString(" • ").ifBlank { "General Source Files" },
                                            fontSize = 12.sp,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "${intelligence.totalFiles} source files • ${intelligence.totalBytes} bytes",
                                            fontSize = 11.sp,
                                            color = Color(0xFF9EA4BA)
                                        )
                                        val health = qualityReport?.healthScore ?: 100
                                        Text(
                                            text = "Workspace Health Score: $health/100",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (health >= 80) Color(0xFF69F0AE) else Color(0xFFFFB74D)
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onDismiss()
                                        onRunQualitySuite()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Open Problems & Quality Suite")
                                }

                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onOpenDeployment()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Open Deployment & Export Center")
                                }
                            }

                            ProjectSettingsTab.DEPENDENCIES -> {
                                if (dependencies.isEmpty()) {
                                    Text(
                                        text = "No package.json, build.gradle, requirements.txt, or external imports found in this workspace yet.",
                                        fontSize = 12.sp,
                                        color = Color.Gray
                                    )
                                } else {
                                    dependencies.forEach { dep ->
                                        Surface(
                                            color = Color(0xFF141726),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(dep.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                                                    Text("${dep.ecosystem} • ${dep.sourceFile}", fontSize = 10.sp, color = Color.Gray)
                                                }
                                                if (dep.version.isNotBlank()) {
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = dep.version,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontFamily = FontFamily.Monospace,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
