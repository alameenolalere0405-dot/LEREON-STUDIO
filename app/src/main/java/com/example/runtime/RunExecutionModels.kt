package com.example.runtime

import com.example.model.CodeLanguage
import com.example.model.TerminalLine

enum class ExecutionEngineKind(val label: String) {
    PYTHON3("Python 3.12 (On-Device)"),
    SQLITE("SQLite 3 Engine"),
    KOTLIN_SCRIPT("Kotlin Sandbox"),
    JAVA_SCRIPT("Java Sandbox"),
    JAVASCRIPT_SANDBOX("JavaScript / TS Engine"),
    C_RUNNER("C (On-Device Runner)"),
    CPP_RUNNER("C++ (On-Device Runner)"),
    GO_RUNNER("Go (On-Device Runner)"),
    RUST_RUNNER("Rust (On-Device Runner)"),
    RUBY_RUNNER("Ruby (On-Device Runner)"),
    PHP_RUNNER("PHP (On-Device Runner)"),
    LUA_RUNNER("Lua (On-Device Runner)"),
    DART_RUNNER("Dart (On-Device Runner)"),
    R_RUNNER("R (On-Device Runner)"),
    PERL_RUNNER("Perl (On-Device Runner)"),
    YAML_VALIDATOR("YAML Validator"),
    TOML_VALIDATOR("TOML Validator"),
    CSV_INSPECTOR("CSV Table Inspector"),
    CLOUD_SANDBOX("Cloud Multi-Lang Sandbox"),
    WEB_BUNDLE("HTML / Web Engine"),
    SHELL_SH("Android Shell (/system/bin/sh)"),
    JSON_VALIDATOR("JSON Formatter & Validator"),
    XML_VALIDATOR("XML Validator"),
    MARKDOWN_RENDER("Markdown Preview"),
    PLAIN_TEXT("Plain Text")
}

data class CodeRunResult(
    val success: Boolean,
    val engineKind: ExecutionEngineKind,
    val engineLabel: String,
    val filePath: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val durationMs: Long,
    val outputLines: List<TerminalLine> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
) {
    val combinedOutput: String
        get() = buildString {
            if (stdout.isNotBlank()) append(stdout.trimEnd())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(stderr.trimEnd())
            }
        }
}

data class RunConsoleState(
    val isOpen: Boolean = false,
    val isRunning: Boolean = false,
    val activeFilePath: String = "",
    val activeLanguage: CodeLanguage = CodeLanguage.TEXT,
    val stdinInput: String = "",
    val lastResult: CodeRunResult? = null,
    val runHistory: List<CodeRunResult> = emptyList()
)
