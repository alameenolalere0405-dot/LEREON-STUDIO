package com.example.model

import androidx.compose.ui.graphics.Color

enum class CodeLanguage(
    val id: String,
    val displayName: String,
    val extension: String,
    val color: Color,
    val defaultTemplate: String = ""
) {
    KOTLIN("kotlin", "Kotlin", "kt", Color(0xFF7F52FF),
        "package com.example\n\nfun main() {\n    println(\"Hello from Lereon Studio!\")\n}\n"),
    JAVA("java", "Java", "java", Color(0xFFF89820),
        "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello Lereon!\");\n    }\n}\n"),
    JAVASCRIPT("javascript", "JavaScript", "js", Color(0xFFF7DF1E),
        "// Lereon Studio - JavaScript\nconsole.log(\"Running JS engine...\");\n"),
    TYPESCRIPT("typescript", "TypeScript", "ts", Color(0xFF3178C6),
        "// Lereon Studio - TypeScript\ninterface AppConfig {\n    name: string;\n    version: number;\n}\nconsole.log(\"TypeScript ready!\");\n"),
    PYTHON("python", "Python", "py", Color(0xFF3776AB),
        "# Lereon Studio - Python\ndef main():\n    print(\"Hello from Python!\")\n\nif __name__ == '__main__':\n    main()\n"),
    C("c", "C", "c", Color(0xFF5C6BC0),
        "#include <stdio.h>\n\nint main() {\n    printf(\"Hello from C on Lereon!\\n\");\n    return 0;\n}\n"),
    CPP("cpp", "C++", "cpp", Color(0xFF00599C),
        "#include <iostream>\nusing namespace std;\n\nint main() {\n    cout << \"Hello from C++ on Lereon!\" << endl;\n    return 0;\n}\n"),
    GO("go", "Go", "go", Color(0xFF00ADD8),
        "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello from Go on Lereon!\")\n}\n"),
    RUST("rust", "Rust", "rs", Color(0xFFDEA584),
        "fn main() {\n    println!(\"Hello from Rust on Lereon!\");\n}\n"),
    RUBY("ruby", "Ruby", "rb", Color(0xFFCC342D),
        "# Lereon Studio - Ruby\ndef greet(name)\n  \"Hello from Ruby, #{name}!\"\nend\n\nputs greet(\"Lereon\")\n"),
    PHP("php", "PHP", "php", Color(0xFF777BB4),
        "<?php\nfunction greet(\$name) {\n    return \"Hello from PHP, \$name!\";\n}\necho greet(\"Lereon\") . \"\\n\";\n?>\n"),
    LUA("lua", "Lua", "lua", Color(0xFF000080),
        "-- Lereon Studio - Lua\nlocal function greet(name)\n    return \"Hello from Lua, \" .. name .. \"!\"\nend\nprint(greet(\"Lereon\"))\n"),
    DART("dart", "Dart", "dart", Color(0xFF0175C2),
        "void main() {\n  print('Hello from Dart on Lereon!');\n}\n"),
    R("r", "R", "r", Color(0xFF276DC3),
        "# Lereon Studio - R\nvalues <- c(10, 20, 30, 40)\ncat(\"Mean:\", mean(values), \"\\n\")\n"),
    PERL("perl", "Perl", "pl", Color(0xFF39457E),
        "# Lereon Studio - Perl\nmy \$name = \"Lereon\";\nprint \"Hello from Perl, \$name!\\n\";\n"),
    HTML("html", "HTML", "html", Color(0xFFE34F26),
        "<!DOCTYPE html>\n<html>\n<head>\n    <title>Lereon App</title>\n</head>\n<body>\n    <h1>Welcome to Lereon Studio</h1>\n</body>\n</html>\n"),
    CSS("css", "CSS", "css", Color(0xFF1572B6),
        "/* Lereon Studio Styles */\nbody {\n    background-color: #12121e;\n    color: #ffffff;\n    font-family: monospace;\n}\n"),
    JSON("json", "JSON", "json", Color(0xFF4CAF50),
        "{\n    \"name\": \"lereon-project\",\n    \"version\": \"1.0.0\"\n}\n"),
    YAML("yaml", "YAML", "yaml", Color(0xFFCB171E),
        "name: lereon-service\nversion: 1.0.0\nruntime:\n  engine: polyglot\n  offline: true\n"),
    TOML("toml", "TOML", "toml", Color(0xFF9C4221),
        "[package]\nname = \"lereon-app\"\nversion = \"1.0.0\"\n"),
    CSV("csv", "CSV", "csv", Color(0xFF2E7D32),
        "id,language,status\n1,Python,Ready\n2,Rust,Ready\n3,Go,Ready\n"),
    MARKDOWN("markdown", "Markdown", "md", Color(0xFF00B0FF),
        "# Lereon Studio\n\nMade by LEREON Technologies.\n"),
    SQL("sql", "SQL", "sql", Color(0xFFE91E63),
        "-- Lereon SQL Query\nSELECT * FROM files ORDER BY id DESC;\n"),
    XML("xml", "XML", "xml", Color(0xFFFF9800),
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest>\n</manifest>\n"),
    SHELL("shell", "Shell Script", "sh", Color(0xFF4CAF50),
        "#!/system/bin/sh\necho \"Hello from Lereon Shell\"\nls -la\n"),
    TEXT("text", "Plain Text", "txt", Color(0xFF9E9E9E),
        "Lereon Studio Notes\n");

    companion object {
        fun fromExtension(ext: String): CodeLanguage {
            return when (val cleanExt = ext.trimStart('.').lowercase()) {
                "pyw", "pyi" -> PYTHON
                "jsx", "mjs", "cjs" -> JAVASCRIPT
                "tsx" -> TYPESCRIPT
                "bash", "zsh" -> SHELL
                "h" -> C
                "cc", "cxx", "hpp", "hxx", "hh" -> CPP
                "yml" -> YAML
                "pm" -> PERL
                "phtml" -> PHP
                "kts" -> KOTLIN
                else -> entries.find { it.extension == cleanExt } ?: TEXT
            }
        }

        fun fromFileName(fileName: String): CodeLanguage {
            val ext = fileName.substringAfterLast('.', "")
            return fromExtension(ext)
        }
    }
}

enum class SplitPaneMode(val label: String) {
    NONE("Single"),
    DUAL_FILE("Split File"),
    LIVE_PREVIEW("Split Preview"),
    CONSOLE("Split Console")
}

enum class GitStatus(val symbol: String, val label: String, val color: Color) {
    UNTRACKED("U", "Untracked", Color(0xFF4CAF50)),
    MODIFIED("M", "Modified", Color(0xFFFFA000)),
    STAGED("S", "Staged", Color(0xFF00E5FF)),
    COMMITTED("", "Committed", Color(0xFF81C784)),
    DELETED("D", "Deleted", Color(0xFFE53935))
}

enum class AiProvider(
    val displayName: String,
    val defaultBaseUrl: String,
    val recommendedModels: List<String>,
    val description: String,
    val requiresApiKey: Boolean = true,
    val apiKeyHelpUrl: String = ""
) {
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        recommendedModels = listOf(
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-4-argon",
            "gemini-4-hydrogen"
        ),
        description = "Google Gemini Developer API — bring your own Gemini API key (aistudio.google.com/apikey) for coding, debugging, and reasoning.",
        requiresApiKey = true,
        apiKeyHelpUrl = "https://aistudio.google.com/apikey"
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        recommendedModels = listOf(
            "claude-sonnet-5-5",
            "claude-opus-5-5",
            "claude-haiku-5-5",
            "claude-fable-5-2"
        ),
        description = "Anthropic Claude Messages API for deep architecture, refactoring, and code review.",
        apiKeyHelpUrl = "https://console.anthropic.com"
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        recommendedModels = listOf(
            "gpt-6.2-sol",
            "gpt-6.2-astra",
            "gpt-6.1-terra",
            "gpt-6-luna"
        ),
        description = "OpenAI GPT-6 flagship coding, reasoning, and fast developer models.",
        apiKeyHelpUrl = "https://platform.openai.com/api-keys"
    ),
    GROQ(
        displayName = "Groq Cloud (Ultra Fast)",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        recommendedModels = listOf(
            "qwen/qwen3.8-27b",
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            "minimaxai/minimax-m2.7"
        ),
        description = "Ultra-fast LPU inference running active Qwen 3.8, GPT-OSS, and MiniMax M2.7 models.",
        apiKeyHelpUrl = "https://console.groq.com/keys"
    ),
    OPENROUTER(
        displayName = "OpenRouter (Free & Paid)",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        recommendedModels = listOf(
            "openrouter/free",
            "qwen/qwen3-next-80b-a3b-instruct:free",
            "nvidia/nemotron-3-ultra-550b-a55b:free",
            "deepseek/deepseek-r1:free",
            "anthropic/claude-sonnet-5-5",
            "openai/gpt-6.2-sol"
        ),
        description = "Unified gateway featuring the active openrouter/free router, Qwen3 Next, Nemotron Ultra, and frontier models.",
        apiKeyHelpUrl = "https://openrouter.ai/keys"
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        recommendedModels = listOf(
            "deepseek-flash",
            "deepseek-v4-pro"
        ),
        description = "DeepSeek V4 & Flash specialized reasoning and high-efficiency code synthesis.",
        apiKeyHelpUrl = "https://platform.deepseek.com"
    ),
    GROK(
        displayName = "xAI Grok",
        defaultBaseUrl = "https://api.x.ai/v1",
        recommendedModels = listOf(
            "grok-4.7",
            "grok-4.1-fast",
            "grok-code-fast-1",
            "grok-4"
        ),
        description = "xAI Grok 4.7 and low-latency grok-code-fast-1 coding models.",
        apiKeyHelpUrl = "https://console.x.ai"
    ),
    MISTRAL(
        displayName = "Mistral AI",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        recommendedModels = listOf(
            "codestral-2508",
            "mistral-large-latest",
            "mistral-small-latest",
            "ministral-8b-2512"
        ),
        description = "Mistral AI and Codestral 2508 models tuned for multi-language code generation.",
        apiKeyHelpUrl = "https://console.mistral.ai"
    ),
    TOGETHER(
        displayName = "Together AI",
        defaultBaseUrl = "https://api.together.xyz/v1",
        recommendedModels = listOf(
            "deepseek-ai/DeepSeek-V4.1-Flash",
            "deepseek-ai/DeepSeek-V4-Pro-0813",
            "Qwen/Qwen4-Max",
            "Qwen/Qwen3.8-Flash",
            "meta-llama/Llama-4-Maverick-17B-128E-Instruct"
        ),
        description = "Serverless open-weights cloud inference for DeepSeek V4.1, Qwen4 Max, and Llama 4 Maverick.",
        apiKeyHelpUrl = "https://api.together.xyz"
    ),
    PERPLEXITY(
        displayName = "Perplexity Sonar",
        defaultBaseUrl = "https://api.perplexity.ai/v1",
        recommendedModels = listOf(
            "perplexity/sonar-pro",
            "perplexity/sonar",
            "perplexity/sonar-reasoning-pro",
            "perplexity/sonar-deep-research"
        ),
        description = "Web-grounded Perplexity Agent API with live Sonar Pro & Deep Research synthesis.",
        apiKeyHelpUrl = "https://www.perplexity.ai/settings/api"
    ),
    COHERE(
        displayName = "Cohere Command",
        defaultBaseUrl = "https://api.cohere.ai/compatibility/v1",
        recommendedModels = listOf(
            "command-a-plus-05-2026",
            "command-a",
            "command-r7b"
        ),
        description = "Cohere Command A+ & Command R enterprise reasoning and structured code tooling.",
        apiKeyHelpUrl = "https://dashboard.cohere.com/api-keys"
    ),
    CEREBRAS(
        displayName = "Cerebras (Ultra Fast)",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        recommendedModels = listOf(
            "gpt-oss-120b",
            "qwen-3.8-27b"
        ),
        description = "Wafer-scale high-throughput inference for instant code iterations.",
        apiKeyHelpUrl = "https://cloud.cerebras.ai"
    ),
    OLLAMA(
        displayName = "Ollama Cloud / Local",
        defaultBaseUrl = "http://localhost:11434/v1",
        recommendedModels = listOf(
            "qwen3.8",
            "deepseek-r1",
            "codestral",
            "llama4"
        ),
        description = "Run open-source models locally or through a self-hosted Ollama endpoint with zero API key.",
        requiresApiKey = false
    ),
    CUSTOM(
        displayName = "Custom OpenAI-Compatible",
        defaultBaseUrl = "https://api.openai.com/v1",
        recommendedModels = listOf(
            "gpt-6.2-sol",
            "claude-sonnet-5-5",
            "deepseek-flash"
        ),
        description = "Connect to LM Studio, vLLM, LiteLLM, or any OpenAI-compatible completions endpoint."
    );

    companion object {
        fun fromNameOrDefault(name: String): AiProvider {
            return entries.find { it.name.equals(name, ignoreCase = true) } ?: GEMINI
        }
    }
}

enum class AiActionType(val label: String) {
    WRITE_FILE("Write File"),
    CREATE_FILE("Create File"),
    CREATE_FOLDER("Create Folder"),
    RENAME_FILE("Rename File"),
    DELETE_FILE("Delete File"),
    FORMAT_FILE("Format File"),
    SEARCH_REPLACE("Search & Replace"),
    RUN_FILE("Run Code File"),
    RUN_COMMAND("Run Terminal Command"),
    RUN_TESTS("Run Quality Tests"),
    OPEN_PREVIEW("Open Live Preview"),
    GIT_STAGE_ALL("Git Stage All"),
    GIT_COMMIT("Git Commit"),
    GIT_CREATE_BRANCH("Git Create Branch"),
    GIT_SWITCH_BRANCH("Git Switch Branch"),
    GIT_PUSH("Git Push"),
    OPEN_FILE("Open File"),
    SWITCH_TAB("Switch IDE Tab"),
    CHANGE_THEME("Change App Theme"),
    UPDATE_SETTING("Update IDE Setting"),
    CREATE_PROJECT("Create Project"),
    SWITCH_PROJECT("Switch Project"),
    OPEN_DIALOG("Open IDE Panel")
}

data class AiAgentAction(
    val id: String = java.util.UUID.randomUUID().toString(),
    val type: AiActionType,
    val targetPath: String = "",
    val content: String = "",
    val summary: String = "",
    val applied: Boolean = false,
    val requiresConfirmation: Boolean = false,
    val metadata: Map<String, String> = emptyMap()
)

data class CodeIssue(
    val fileId: Long,
    val filePath: String,
    val lineNumber: Int,
    val severity: String,
    val message: String
)

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: MessageSender,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val codeSnippet: String? = null,
    val actions: List<AiAgentAction> = emptyList()
)

enum class MessageSender {
    USER,
    AI,
    SYSTEM
}

data class CodeSnippet(
    val trigger: String,
    val label: String,
    val detail: String,
    val template: String
)

data class TerminalLine(
    val text: String,
    val type: TerminalLineType = TerminalLineType.OUTPUT
)

enum class TerminalLineType {
    INPUT,
    OUTPUT,
    ERROR,
    SUCCESS,
    SYSTEM
}

data class ThemeConfig(
    val name: String,
    val primaryColor: Long,
    val secondaryColor: Long,
    val isDark: Boolean = true
)

data class ProjectSearchMatch(
    val fileId: Long,
    val fileName: String,
    val filePath: String,
    val language: CodeLanguage,
    val lineNumber: Int,
    val lineContent: String,
    val matchStartInLine: Int,
    val matchEndInLine: Int
)

data class FileSearchResult(
    val fileId: Long,
    val fileName: String,
    val filePath: String,
    val language: CodeLanguage,
    val matches: List<ProjectSearchMatch>
)
