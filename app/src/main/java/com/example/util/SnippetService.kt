package com.example.util

import com.example.model.CodeLanguage
import com.example.model.CodeSnippet

object SnippetService {

    fun getSnippetsForLanguage(language: CodeLanguage, queryPrefix: String = ""): List<CodeSnippet> {
        val all = when (language) {
            CodeLanguage.KOTLIN -> listOf(
                CodeSnippet("fun", "fun name()", "Define a function", "fun functionName() {\n    \n}"),
                CodeSnippet("comp", "@Composable", "Jetpack Compose function", "@Composable\nfun ComponentName(modifier: Modifier = Modifier) {\n    \n}"),
                CodeSnippet("val", "val name = value", "Immutable value declaration", "val variableName = "),
                CodeSnippet("var", "var name = value", "Mutable variable declaration", "var variableName = "),
                CodeSnippet("state", "remember { mutableStateOf() }", "Compose mutable state", "var state by remember { mutableStateOf() }"),
                CodeSnippet("effect", "LaunchedEffect", "Compose launched side effect", "LaunchedEffect(Unit) {\n    \n}"),
                CodeSnippet("col", "Column { ... }", "Vertical Compose layout", "Column(\n    modifier = Modifier.fillMaxWidth()\n) {\n    \n}"),
                CodeSnippet("row", "Row { ... }", "Horizontal Compose layout", "Row(\n    modifier = Modifier.fillMaxWidth(),\n    verticalAlignment = Alignment.CenterVertically\n) {\n    \n}"),
                CodeSnippet("box", "Box { ... }", "Compose stacking box", "Box(modifier = Modifier.fillMaxSize()) {\n    \n}"),
                CodeSnippet("btn", "Button { ... }", "Material 3 Button", "Button(onClick = { /* TODO */ }) {\n    Text(\"Click Me\")\n}"),
                CodeSnippet("card", "Card { ... }", "Material 3 Card", "Card(modifier = Modifier.fillMaxWidth()) {\n    \n}"),
                CodeSnippet("flow", "Flow<T>", "Coroutines Flow builder", "flow {\n    emit(value)\n}"),
                CodeSnippet("class", "data class", "Kotlin data class", "data class ModelName(\n    val id: String,\n    val name: String\n)")
            )
            CodeLanguage.JAVASCRIPT, CodeLanguage.TYPESCRIPT -> listOf(
                CodeSnippet("const", "const x = ...", "Constant declaration", "const variable = "),
                CodeSnippet("let", "let x = ...", "Variable declaration", "let variable = "),
                CodeSnippet("fn", "function name()", "Function declaration", "function name(args) {\n  \n}"),
                CodeSnippet("afn", "const fn = () => {}", "Arrow function", "const func = () => {\n  \n};"),
                CodeSnippet("import", "import ... from ...", "ES Module import", "import { } from '';"),
                CodeSnippet("export", "export default", "Export module", "export default "),
                CodeSnippet("async", "async function", "Async function", "async function fetchAsync() {\n  \n}"),
                CodeSnippet("try", "try ... catch", "Exception handling", "try {\n  \n} catch (error) {\n  console.error(error);\n}"),
                CodeSnippet("log", "console.log()", "Print to console", "console.log();"),
                CodeSnippet("state", "useState()", "React state hook", "const [state, setState] = useState();"),
                CodeSnippet("effect", "useEffect()", "React effect hook", "useEffect(() => {\n  \n}, []);")
            )
            CodeLanguage.HTML -> listOf(
                CodeSnippet("div", "<div class=\"\">", "Division container", "<div class=\"\">\n  \n</div>"),
                CodeSnippet("span", "<span>", "Inline span element", "<span></span>"),
                CodeSnippet("p", "<p>Paragraph</p>", "Paragraph text", "<p></p>"),
                CodeSnippet("h1", "<h1>Heading</h1>", "Top level heading", "<h1></h1>"),
                CodeSnippet("button", "<button>", "Interactive button", "<button type=\"button\"></button>"),
                CodeSnippet("input", "<input type=\"text\" />", "Form input field", "<input type=\"text\" placeholder=\"\" />"),
                CodeSnippet("section", "<section>", "Document section", "<section>\n  \n</section>"),
                CodeSnippet("style", "<style>", "Internal CSS stylesheet", "<style>\n  \n</style>")
            )
            CodeLanguage.CSS -> listOf(
                CodeSnippet("flex", "display: flex", "Flexbox display layout", "display: flex;\nalign-items: center;\njustify-content: space-between;"),
                CodeSnippet("grid", "display: grid", "CSS grid layout", "display: grid;\ngrid-template-columns: repeat(auto-fit, minmax(200px, 1fr));\ngap: 1rem;"),
                CodeSnippet("color", "color: #...", "Text color property", "color: var(--primary);"),
                CodeSnippet("bg", "background: #...", "Background color", "background: #181824;"),
                CodeSnippet("pad", "padding: ...", "Padding spacing", "padding: 12px;"),
                CodeSnippet("rad", "border-radius: ...", "Rounded corners", "border-radius: 8px;")
            )
            CodeLanguage.PYTHON -> listOf(
                CodeSnippet("def", "def function():", "Define Python function", "def function_name(args):\n    pass"),
                CodeSnippet("class", "class Name:", "Define class", "class ClassName:\n    def __init__(self):\n        pass"),
                CodeSnippet("ifmain", "if __name__ == '__main__':", "Main module entry point", "if __name__ == '__main__':\n    main()"),
                CodeSnippet("import", "import module", "Import statement", "import "),
                CodeSnippet("try", "try: ... except:", "Exception block", "try:\n    pass\nexcept Exception as e:\n    print(e)"),
                CodeSnippet("for", "for item in list:", "For loop", "for item in items:\n    print(item)")
            )
            CodeLanguage.JSON -> listOf(
                CodeSnippet("obj", "{\n  \"key\": \"val\"\n}", "JSON object", "{\n  \"key\": \"value\"\n}"),
                CodeSnippet("arr", "[\n  \"item\"\n]", "JSON array", "[\n  \"value\"\n]")
            )
            CodeLanguage.C, CodeLanguage.CPP -> listOf(
                CodeSnippet("main", "int main()", "Main entry point", "int main() {\n    \n    return 0;\n}"),
                CodeSnippet("for", "for (int i = 0; i < n; i++)", "Indexed for loop", "for (int i = 0; i < n; i++) {\n    \n}"),
                CodeSnippet("printf", "printf(\"%d\\n\", val);", "Formatted stdout", "printf(\"%d\\n\", value);"),
                CodeSnippet("cout", "cout << ... << endl;", "C++ output stream", "cout << \"Value: \" << val << endl;")
            )
            CodeLanguage.GO -> listOf(
                CodeSnippet("main", "func main()", "Go main function", "func main() {\n    fmt.Println(\"Hello Go\")\n}"),
                CodeSnippet("func", "func name() {}", "Go function", "func compute(a int, b int) int {\n    return a + b\n}"),
                CodeSnippet("for", "for i := 0; i < n; i++", "Go loop", "for i := 0; i < n; i++ {\n    fmt.Println(i)\n}")
            )
            CodeLanguage.RUST -> listOf(
                CodeSnippet("main", "fn main()", "Rust main entry point", "fn main() {\n    println!(\"Hello Rust!\");\n}"),
                CodeSnippet("fn", "fn name() -> i32", "Rust function", "fn add(a: i32, b: i32) -> i32 {\n    a + b\n}"),
                CodeSnippet("for", "for i in 0..5", "Rust range loop", "for i in 0..5 {\n    println!(\"{}\", i);\n}")
            )
            CodeLanguage.RUBY -> listOf(
                CodeSnippet("def", "def method ... end", "Ruby method", "def greet(name)\n  puts \"Hello #{name}\"\nend"),
                CodeSnippet("each", "for x in arr", "Ruby loop", "for i in 1..5\n  puts i\nend")
            )
            CodeLanguage.PHP -> listOf(
                CodeSnippet("fn", "function name()", "PHP function", "function greet(\$name) {\n    return \"Hello \$name\";\n}"),
                CodeSnippet("echo", "echo ...;", "Print output", "echo \"Hello PHP\\n\";")
            )
            CodeLanguage.LUA -> listOf(
                CodeSnippet("fn", "local function ... end", "Lua function", "local function add(a, b)\n    return a + b\nend"),
                CodeSnippet("for", "for i = 1, 5 do", "Numeric for loop", "for i = 1, 5 do\n    print(i)\nend")
            )
            CodeLanguage.DART -> listOf(
                CodeSnippet("main", "void main()", "Dart main entry point", "void main() {\n  print('Hello Dart!');\n}"),
                CodeSnippet("for", "for (var i = 0; ...)", "Dart for loop", "for (var i = 0; i < 5; i++) {\n  print(i);\n}")
            )
            CodeLanguage.R -> listOf(
                CodeSnippet("fn", "fn <- function(x)", "R function", "square <- function(x) {\n  return(x * x)\n}"),
                CodeSnippet("vec", "c(1, 2, 3)", "R numeric vector", "values <- c(10, 20, 30, 40)\ncat(\"Mean:\", mean(values), \"\\n\")")
            )
            CodeLanguage.PERL -> listOf(
                CodeSnippet("say", "say \"...\";", "Print line", "say \"Hello Perl!\";"),
                CodeSnippet("sub", "sub name { ... }", "Perl subroutine", "sub compute {\n    my \$x = 10;\n    return \$x * 2;\n}")
            )
            CodeLanguage.YAML -> listOf(
                CodeSnippet("svc", "service block", "YAML service block", "service:\n  name: app\n  port: 8080")
            )
            CodeLanguage.TOML -> listOf(
                CodeSnippet("pkg", "[package]", "TOML package section", "[package]\nname = \"app\"\nversion = \"1.0.0\"")
            )
            CodeLanguage.CSV -> listOf(
                CodeSnippet("row", "id,name,value", "CSV header & sample", "id,name,value\n1,Alpha,100")
            )
            else -> listOf(
                CodeSnippet("date", "Current Timestamp", "Insert date string", "${System.currentTimeMillis()}"),
                CodeSnippet("todo", "// TODO: ", "TODO comment marker", "// TODO: ")
            )
        }

        if (queryPrefix.isBlank()) return all
        return all.filter {
            it.trigger.contains(queryPrefix, ignoreCase = true) ||
            it.label.contains(queryPrefix, ignoreCase = true)
        }
    }
}
