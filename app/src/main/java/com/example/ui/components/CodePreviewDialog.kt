package com.example.ui.components

import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.FileEntity
import com.example.deployment.DeploymentEngine
import com.example.model.CodeLanguage
import com.example.model.TerminalLineType
import com.example.runtime.CodeRunResult
import com.example.runtime.CodeRunnerEngine
import com.example.ui.theme.LereonIcons

enum class PreviewTab(val label: String) {
    LIVE_RUN("Live Run"),
    LIVE_BROWSER("Web Browser"),
    FORMATTED("Formatted"),
    SOURCE("Source Code")
}

enum class PreviewViewport(val label: String, val maxWidthDp: Int) {
    MOBILE("Mobile", 360),
    TABLET("Tablet", 720),
    DESKTOP("Desktop", 1200)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodePreviewDialog(
    file: FileEntity?,
    allFiles: List<FileEntity> = emptyList(),
    showConsoleByDefault: Boolean = true,
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    if (file == null) return

    val clipboardManager = LocalClipboardManager.current
    val isWebFile = file.language == CodeLanguage.HTML ||
        file.extension.lowercase() in setOf("jsx", "tsx")
    val isRunnableByDefault = file.language in setOf(
        CodeLanguage.PYTHON,
        CodeLanguage.SQL,
        CodeLanguage.KOTLIN,
        CodeLanguage.JAVA,
        CodeLanguage.JAVASCRIPT,
        CodeLanguage.TYPESCRIPT,
        CodeLanguage.C,
        CodeLanguage.CPP,
        CodeLanguage.GO,
        CodeLanguage.RUST,
        CodeLanguage.RUBY,
        CodeLanguage.PHP,
        CodeLanguage.LUA,
        CodeLanguage.DART,
        CodeLanguage.R,
        CodeLanguage.PERL,
        CodeLanguage.YAML,
        CodeLanguage.TOML,
        CodeLanguage.CSV,
        CodeLanguage.SHELL,
        CodeLanguage.JSON,
        CodeLanguage.XML
    )

    var selectedTab by remember(file.id) {
        mutableStateOf(
            when {
                isWebFile -> PreviewTab.LIVE_BROWSER
                file.language == CodeLanguage.MARKDOWN -> PreviewTab.FORMATTED
                isRunnableByDefault -> PreviewTab.LIVE_RUN
                else -> PreviewTab.SOURCE
            }
        )
    }
    var viewport by remember { mutableStateOf(PreviewViewport.DESKTOP) }
    var consoleOpen by remember { mutableStateOf(showConsoleByDefault && isWebFile) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var stdinInput by remember(file.id) { mutableStateOf("") }
    var runResult by remember(file.id) { mutableStateOf<CodeRunResult?>(null) }
    var isRunningCode by remember(file.id) { mutableStateOf(false) }
    val consoleLogs = remember { mutableStateListOf<Pair<String, String>>() }

    LaunchedEffect(file.id, file.content, reloadNonce, selectedTab) {
        if (selectedTab == PreviewTab.LIVE_RUN) {
            isRunningCode = true
            runResult = CodeRunnerEngine.executeFile(
                filePath = file.path,
                content = file.content,
                language = file.language,
                stdin = stdinInput,
                workspaceFiles = allFiles
            )
            isRunningCode = false
        }
    }

    val renderedHtml = remember(file, allFiles, reloadNonce) {
        when {
            file.language == CodeLanguage.HTML -> {
                DeploymentEngine.buildStandaloneHtmlBundle(allFiles.ifEmpty { listOf(file) }, file.name)
            }
            file.extension.lowercase() in setOf("jsx", "tsx") -> {
                """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <script crossorigin src="https://unpkg.com/react@18/umd/react.development.js"></script>
                  <script crossorigin src="https://unpkg.com/react-dom@18/umd/react-dom.development.js"></script>
                  <script src="https://unpkg.com/@babel/standalone/babel.min.js"></script>
                  <style>body{font-family:system-ui,sans-serif;background:#101018;color:#f0f0ff;padding:16px;margin:0;}</style>
                </head>
                <body>
                  <div id="root">Rendering React component preview...</div>
                  <script type="text/babel">
                    try {
                      ${file.content}
                    } catch (err) {
                      console.error("React Preview Error: " + err.message);
                      document.getElementById('root').innerText = 'Error: ' + err.message;
                    }
                  </script>
                </body>
                </html>
                """.trimIndent()
            }
            file.language == CodeLanguage.JAVASCRIPT -> {
                """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <style>
                        body { font-family: monospace; background: #12121e; color: #00e5ff; padding: 16px; margin: 0; }
                        #console-output { white-space: pre-wrap; font-size: 13px; background: #1a1a2e; padding: 12px; border-radius: 8px; border: 1px solid #333355; }
                    </style>
                </head>
                <body>
                    <h3>JavaScript Live Runner (${file.name})</h3>
                    <div id="console-output"></div>
                    <script>
                        const out = document.getElementById('console-output');
                        const origLog = console.log;
                        console.log = function(...args) {
                            origLog.apply(console, args);
                            out.innerText += args.join(' ') + '\n';
                        };
                        try {
                            ${file.content}
                        } catch(e) {
                            console.error(e.message);
                            out.innerHTML += '<span style="color:#ff5252">Error: ' + e.message + '</span>\n';
                        }
                    </script>
                </body>
                </html>
                """.trimIndent()
            }
            else -> {
                """
                <!DOCTYPE html>
                <html>
                <body style="font-family:sans-serif;background:#181824;color:#eee;padding:16px;">
                    <pre>${file.content.replace("<", "&lt;").replace(">", "&gt;")}</pre>
                </body>
                </html>
                """.trimIndent()
            }
        }
    }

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
                // Top Header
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
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(file.language.color, RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Live Preview: ${file.name}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    consoleLogs.clear()
                                    reloadNonce++
                                },
                                modifier = Modifier.size(32.dp).testTag("preview_reload_button")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.Sync,
                                    contentDescription = "Reload preview",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = { clipboardManager.setText(AnnotatedString(file.content)) },
                                modifier = Modifier.size(32.dp).testTag("preview_copy_button")
                            ) {
                                Icon(
                                    imageVector = LereonIcons.ContentCopy,
                                    contentDescription = "Copy code",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = onShare,
                                modifier = Modifier.size(32.dp).testTag("preview_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(32.dp).testTag("preview_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close preview",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Mode Selector Segmented Tabs
                Surface(color = Color(0xFF1A1A28), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PreviewTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFF242436),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTab = tab }
                                    .testTag("preview_tab_${tab.name.lowercase()}")
                            ) {
                                Text(
                                    text = tab.label,
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.LightGray
                                    ),
                                    modifier = Modifier
                                        .padding(vertical = 6.dp)
                                        .wrapContentWidth(Alignment.CenterHorizontally)
                                )
                            }
                        }
                    }
                }

                // Responsive Viewport Bar when Live Browser selected
                if (selectedTab == PreviewTab.LIVE_BROWSER) {
                    Surface(color = Color(0xFF141422), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PreviewViewport.entries.forEach { vp ->
                                    val chosen = viewport == vp
                                    Surface(
                                        color = if (chosen) MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f) else Color(0xFF202030),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.clickable { viewport = vp }
                                    ) {
                                        Text(
                                            text = vp.label,
                                            fontSize = 10.sp,
                                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                                            color = if (chosen) MaterialTheme.colorScheme.secondary else Color.LightGray,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Surface(
                                color = if (consoleOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color(0xFF202030),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.clickable { consoleOpen = !consoleOpen }
                            ) {
                                Text(
                                    text = "Console (${consoleLogs.size})",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Main Content
                Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        when (selectedTab) {
                            PreviewTab.LIVE_RUN -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = stdinInput,
                                            onValueChange = { stdinInput = it },
                                            placeholder = { Text("Optional stdin for input() / readln()...", fontSize = 11.sp) },
                                            singleLine = true,
                                            textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = { reloadNonce++ },
                                            enabled = !isRunningCode,
                                            modifier = Modifier.testTag("preview_run_btn")
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Run", fontSize = 12.sp)
                                        }
                                    }

                                    val currentRun = runResult
                                    Surface(
                                        color = Color(0xFF0E1019),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            when {
                                                isRunningCode -> MaterialTheme.colorScheme.primary
                                                currentRun?.success == true -> Color(0xFF2E7D32)
                                                currentRun?.success == false -> Color(0xFFD32F2F)
                                                else -> Color(0xFF2A2E44)
                                            }
                                        ),
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = currentRun?.engineLabel ?: "${file.language.displayName} Runtime",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                if (currentRun != null) {
                                                    Text(
                                                        text = "Exit ${currentRun.exitCode} • ${currentRun.durationMs}ms",
                                                        fontSize = 10.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = if (currentRun.success) Color(0xFF69F0AE) else Color(0xFFFF8A80)
                                                    )
                                                }
                                            }
                                            HorizontalDivider(color = Color(0xFF22253A), modifier = Modifier.padding(vertical = 6.dp))
                                            if (isRunningCode) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                    Text("Executing ${file.name}...", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                                }
                                            } else if (currentRun != null) {
                                                LazyColumn(
                                                    modifier = Modifier.fillMaxSize().testTag("preview_run_output"),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    val lines = currentRun.outputLines.ifEmpty {
                                                        listOf(com.example.model.TerminalLine("(Finished with exit code ${currentRun.exitCode})", TerminalLineType.SYSTEM))
                                                    }
                                                    items(lines) { line ->
                                                        Text(
                                                            text = line.text,
                                                            fontSize = 12.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            lineHeight = 18.sp,
                                                            color = when (line.type) {
                                                                TerminalLineType.ERROR -> Color(0xFFFF6E6E)
                                                                TerminalLineType.SUCCESS -> Color(0xFF69F0AE)
                                                                TerminalLineType.SYSTEM -> Color(0xFF00E5FF)
                                                                else -> Color(0xFFECEFF4)
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            PreviewTab.LIVE_BROWSER -> {
                                Surface(
                                    modifier = Modifier
                                        .widthIn(max = viewport.maxWidthDp.dp)
                                        .fillMaxWidth()
                                        .fillMaxHeight(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, Color(0xFF333355))
                                ) {
                                    AndroidView(
                                        factory = { ctx ->
                                            WebView(ctx).apply {
                                                layoutParams = ViewGroup.LayoutParams(
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                    ViewGroup.LayoutParams.MATCH_PARENT
                                                )
                                                settings.javaScriptEnabled = true
                                                settings.domStorageEnabled = true
                                                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                                webChromeClient = object : WebChromeClient() {
                                                    override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                                        if (cm != null) {
                                                            val lvl = cm.messageLevel().name
                                                            consoleLogs.add(lvl to "${cm.message()} (line ${cm.lineNumber()})")
                                                        }
                                                        return true
                                                    }
                                                }
                                                loadDataWithBaseURL(null, renderedHtml, "text/html", "utf-8", null)
                                            }
                                        },
                                        update = { webView ->
                                            webView.loadDataWithBaseURL(null, renderedHtml, "text/html", "utf-8", null)
                                        },
                                        modifier = Modifier.fillMaxSize().testTag("webview_preview")
                                    )
                                }
                            }
                            PreviewTab.FORMATTED -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(8.dp)
                                ) {
                                    if (file.language == CodeLanguage.MARKDOWN) {
                                        MarkdownPreviewContent(markdown = file.content)
                                    } else {
                                        StandardCodePreview(file = file)
                                    }
                                }
                            }
                            PreviewTab.SOURCE -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(8.dp)
                                ) {
                                    StandardCodePreview(file = file)
                                }
                            }
                        }
                    }

                    // Collapsible Live Console Output Drawer
                    if (selectedTab == PreviewTab.LIVE_BROWSER && consoleOpen) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = Color(0xFF0E0E16),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFF282840)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 84.dp, max = 140.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("WEB CONSOLE OUTPUT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(
                                        "Clear",
                                        fontSize = 10.sp,
                                        color = Color.Gray,
                                        modifier = Modifier.clickable { consoleLogs.clear() }
                                    )
                                }
                                HorizontalDivider(color = Color(0xFF222233), modifier = Modifier.padding(vertical = 4.dp))
                                if (consoleLogs.isEmpty()) {
                                    Text("No console.log or runtime errors yet.", fontSize = 10.sp, color = Color.Gray, fontFamily = FontFamily.Monospace)
                                } else {
                                    LazyColumn {
                                        items(consoleLogs) { (level, msg) ->
                                            val logColor = when (level) {
                                                "ERROR" -> Color(0xFFFF5252)
                                                "WARNING" -> Color(0xFFFFB74D)
                                                else -> Color(0xFF69F0AE)
                                            }
                                            Text(
                                                text = "[$level] $msg",
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = logColor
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

@Composable
fun MarkdownPreviewContent(markdown: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        markdown.lines().forEach { line ->
            when {
                line.startsWith("# ") -> {
                    Text(
                        text = line.removePrefix("# "),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
                line.startsWith("## ") -> {
                    Text(
                        text = line.removePrefix("## "),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                line.startsWith("### ") -> {
                    Text(
                        text = line.removePrefix("### "),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
                line.startsWith("- ") -> {
                    Row(modifier = Modifier.padding(vertical = 2.dp, horizontal = 8.dp)) {
                        Text("• ", color = MaterialTheme.colorScheme.primary)
                        Text(line.removePrefix("- "), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                line.startsWith("```") -> {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                line.isNotBlank() -> {
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                else -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
fun StandardCodePreview(file: FileEntity) {
    Surface(
        color = Color(0xFF181824),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            file.content.lines().forEachIndexed { idx, line ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "${idx + 1}".padStart(3, ' '),
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF555577)
                        ),
                        modifier = Modifier.width(36.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = line,
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFEEEEEE),
                            lineHeight = 18.sp
                        )
                    )
                }
            }
        }
    }
}
