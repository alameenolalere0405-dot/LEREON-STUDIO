package com.example.model

import com.example.data.local.FileEntity

data class ProjectStarterTemplate(
    val id: String,
    val title: String,
    val category: String,
    val subtitle: String,
    val badge: String,
    val accentHex: Long
)

object ProjectTemplates {

    val all: List<ProjectStarterTemplate> = listOf(
        ProjectStarterTemplate(
            id = "Empty Workspace",
            title = "Empty Workspace",
            category = "Minimal",
            subtitle = "Blank slate ready for your own files or folder import",
            badge = "BLANK",
            accentHex = 0xFF94A3B8
        ),
        ProjectStarterTemplate(
            id = "Python",
            title = "Python CLI & Data Lab",
            category = "Python",
            subtitle = "Multi-module Python 3.12 starter with utils & CSV data",
            badge = "PY 3.12",
            accentHex = 0xFF3776AB
        ),
        ProjectStarterTemplate(
            id = "HTML / Web",
            title = "Interactive Web App",
            category = "Web",
            subtitle = "HTML5, CSS3 & interactive JS ready for Live Browser Preview",
            badge = "WEB",
            accentHex = 0xFFE34F26
        ),
        ProjectStarterTemplate(
            id = "Kotlin Compose",
            title = "Kotlin OOP & Algorithms",
            category = "JVM",
            subtitle = "Clean Kotlin runner workspace with data models & main()",
            badge = "KT",
            accentHex = 0xFF7F52FF
        ),
        ProjectStarterTemplate(
            id = "C Systems Sandbox",
            title = "C Systems Sandbox",
            category = "Systems",
            subtitle = "Portable C99 program with loops, functions & formatted printf",
            badge = "C",
            accentHex = 0xFF5C6BC0
        ),
        ProjectStarterTemplate(
            id = "C++ Algorithms",
            title = "C++ Algorithms",
            category = "Systems",
            subtitle = "C++ starter featuring recursion, arrays & cout streams",
            badge = "C++",
            accentHex = 0xFF00599C
        ),
        ProjectStarterTemplate(
            id = "Go Concurrent CLI",
            title = "Go CLI & Utilities",
            category = "Systems",
            subtitle = "Clean Go package main with fmt.Printf & helper functions",
            badge = "GO",
            accentHex = 0xFF00ADD8
        ),
        ProjectStarterTemplate(
            id = "Rust Memory-Safe CLI",
            title = "Rust CLI Sandbox",
            category = "Systems",
            subtitle = "Rust fn main() starter with vectors, loops & println!",
            badge = "RUST",
            accentHex = 0xFFDEA584
        ),
        ProjectStarterTemplate(
            id = "Polyglot Pack",
            title = "Ruby / Lua / PHP / Dart Pack",
            category = "Polyglot",
            subtitle = "Runnable examples for Ruby, Lua, PHP, Dart, R & Perl",
            badge = "MULTI",
            accentHex = 0xFFCC342D
        ),
        ProjectStarterTemplate(
            id = "SQLite & CSV Playground",
            title = "SQL & CSV Data Playground",
            category = "Data",
            subtitle = "In-memory SQLite 3 queries paired with sample CSV & YAML",
            badge = "SQL/CSV",
            accentHex = 0xFFE91E63
        )
    )

    fun buildFilesForTemplate(
        projectId: Long,
        srcDirId: Long?,
        projectName: String,
        template: String,
        now: Long
    ): List<FileEntity> {
        val srcFolder = FileEntity(
            projectId = projectId,
            directoryId = srcDirId,
            name = "src",
            path = "src",
            parentPath = "",
            isFolder = true,
            createdAt = now,
            updatedAt = now,
            gitStatus = GitStatus.COMMITTED.name
        )

        fun srcFile(name: String, ext: String, content: String): FileEntity = FileEntity(
            projectId = projectId,
            directoryId = srcDirId,
            name = name,
            path = "src/$name",
            parentPath = "src",
            isFolder = false,
            extension = ext,
            content = content.trimIndent() + "\n",
            size = content.toByteArray().size.toLong(),
            createdAt = now,
            updatedAt = now,
            gitStatus = GitStatus.UNTRACKED.name
        )

        val starterFiles = when {
            template.contains("Python", ignoreCase = true) -> listOf(
                srcFile(
                    "main.py", "py",
                    """
                    # $projectName — Python 3.12 Starter
                    import math
                    import statistics
                    from helpers import format_banner

                    def analyze(nums):
                        return {
                            "count": len(nums),
                            "mean": round(statistics.mean(nums), 2),
                            "sqrt_max": round(math.sqrt(max(nums)), 2)
                        }

                    if __name__ == "__main__":
                        print(format_banner("$projectName"))
                        print("Metrics:", analyze([12, 18, 25, 36, 49]))
                    """
                ),
                srcFile(
                    "helpers.py", "py",
                    """
                    def format_banner(title):
                        return f"=== {title} (Lereon Python Runtime) ==="
                    """
                )
            )
            template.contains("Web", ignoreCase = true) || template.contains("HTML", ignoreCase = true) -> listOf(
                srcFile(
                    "index.html", "html",
                    """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                        <meta charset="UTF-8" />
                        <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                        <title>$projectName</title>
                        <link rel="stylesheet" href="styles.css" />
                    </head>
                    <body>
                        <main class="card">
                            <h1>$projectName</h1>
                            <p id="status">Interactive Web App running in Lereon Studio.</p>
                            <button onclick="increment()">Tap Counter (<span id="count">0</span>)</button>
                        </main>
                        <script src="app.js"></script>
                    </body>
                    </html>
                    """
                ),
                srcFile(
                    "styles.css", "css",
                    """
                    body {
                        font-family: system-ui, sans-serif;
                        background: #0d111a;
                        color: #e6f1ff;
                        padding: 24px;
                    }
                    .card {
                        max-width: 480px;
                        margin: 0 auto;
                        background: #161c2d;
                        border: 1px solid #2b3554;
                        border-radius: 14px;
                        padding: 20px;
                    }
                    button {
                        background: #00d8ff;
                        color: #09101a;
                        font-weight: bold;
                        border: none;
                        padding: 10px 16px;
                        border-radius: 8px;
                    }
                    """
                ),
                srcFile(
                    "app.js", "js",
                    """
                    let clicks = 0;
                    function increment() {
                        clicks++;
                        const el = document.getElementById("count");
                        if (el) el.innerText = clicks;
                    }
                    console.log("Web app initialized:", "$projectName");
                    """
                )
            )
            template.contains("C++", ignoreCase = true) -> listOf(
                srcFile(
                    "main.cpp", "cpp",
                    """
                    #include <iostream>
                    using namespace std;

                    int fib(int n) {
                        if (n <= 1) return n;
                        return fib(n - 1) + fib(n - 2);
                    }

                    int main() {
                        cout << "=== $projectName (C++ Runner) ===" << endl;
                        for (int i = 0; i < 8; i++) {
                            cout << "fib(" << i << ") = " << fib(i) << endl;
                        }
                        return 0;
                    }
                    """
                )
            )
            template.contains("C Systems", ignoreCase = true) || template.equals("C", ignoreCase = true) -> listOf(
                srcFile(
                    "main.c", "c",
                    """
                    #include <stdio.h>

                    int factorial(int n) {
                        if (n <= 1) return 1;
                        return n * factorial(n - 1);
                    }

                    int main() {
                        printf("=== %s (C Runner) ===\n", "$projectName");
                        for (int i = 1; i <= 6; i++) {
                            printf("%d! = %d\n", i, factorial(i));
                        }
                        return 0;
                    }
                    """
                )
            )
            template.contains("Go ", ignoreCase = true) || template.equals("Go", ignoreCase = true) -> listOf(
                srcFile(
                    "main.go", "go",
                    """
                    package main

                    import "fmt"

                    func square(n int) int {
                        return n * n
                    }

                    func main() {
                        fmt.Println("=== $projectName (Go Runner) ===")
                        for i := 1; i <= 5; i++ {
                            fmt.Printf("square(%d) = %d\n", i, square(i))
                        }
                    }
                    """
                )
            )
            template.contains("Rust", ignoreCase = true) -> listOf(
                srcFile(
                    "main.rs", "rs",
                    """
                    fn sum_squares(limit: i32) -> i32 {
                        let mut total = 0;
                        for i in 1..=limit {
                            total += i * i;
                        }
                        return total;
                    }

                    fn main() {
                        println!("=== {} (Rust Runner) ===", "$projectName");
                        println!("Sum of squares(1..=5) = {}", sum_squares(5));
                    }
                    """
                )
            )
            template.contains("Polyglot", ignoreCase = true) -> listOf(
                srcFile(
                    "hello.rb", "rb",
                    """
                    def greet(name)
                      "Hello from Ruby, #{name}!"
                    end

                    puts greet("$projectName")
                    for i in 1..3
                      puts "Ruby step #{i}"
                    end
                    """
                ),
                srcFile(
                    "script.lua", "lua",
                    """
                    local function double(x)
                        return x * 2
                    end

                    for i = 1, 4 do
                        print("Lua " .. i .. " -> " .. double(i))
                    end
                    """
                ),
                srcFile(
                    "app.php", "php",
                    """
                    <?php
                    function welcome(${'$'}app) {
                        return "PHP running: " . ${'$'}app;
                    }
                    echo welcome("$projectName") . "\n";
                    ?>
                    """
                ),
                srcFile(
                    "main.dart", "dart",
                    """
                    int add(int a, int b) {
                      return a + b;
                    }

                    void main() {
                      var total = add(19, 23);
                      print('Dart ready for $projectName: total = ${'$'}total');
                    }
                    """
                )
            )
            template.contains("SQL", ignoreCase = true) || template.contains("CSV", ignoreCase = true) -> listOf(
                srcFile(
                    "queries.sql", "sql",
                    """
                    CREATE TABLE metrics (id INTEGER PRIMARY KEY, language TEXT, score INTEGER);
                    INSERT INTO metrics VALUES (1, 'Python', 98), (2, 'Rust', 96), (3, 'Go', 95);
                    SELECT language, score FROM metrics ORDER BY score DESC;
                    """
                ),
                srcFile(
                    "dataset.csv", "csv",
                    """
                    id,language,engine
                    1,Python,On-Device
                    2,C++,Polyglot
                    3,Rust,Polyglot
                    """
                ),
                srcFile(
                    "config.yaml", "yaml",
                    """
                    project: $projectName
                    runtime:
                      mode: hybrid
                      offline: true
                    """
                )
            )
            else -> listOf(
                srcFile(
                    "Main.kt", "kt",
                    """
                    package com.lereon.project

                    fun main() {
                        println("Welcome to $projectName on Lereon Studio!")
                    }
                    """
                )
            )
        }

        val readme = FileEntity(
            projectId = projectId,
            directoryId = null,
            name = "README.md",
            path = "README.md",
            parentPath = "",
            isFolder = false,
            extension = "md",
            content = "# $projectName\n\nCreated in **Lereon Studio** ($template).\nWebsite: https://lereontech.netlify.app\n",
            size = 120L,
            createdAt = now,
            updatedAt = now,
            gitStatus = GitStatus.COMMITTED.name
        )

        return listOf(srcFolder) + starterFiles + readme
    }
}
