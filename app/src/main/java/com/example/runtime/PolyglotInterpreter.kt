package com.example.runtime

import com.example.model.CodeLanguage
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import java.util.Locale
import kotlin.math.*

/**
 * Pure-Kotlin Multi-Language On-Device Interpreter for Lereon Studio.
 * Executes C, C++, Go, Rust, Ruby, PHP, Lua, Dart, R, and Perl offline with zero native binaries.
 */
object PolyglotInterpreter {

    private sealed interface PolyVal {
        fun asBool(): Boolean = true
        fun asDouble(): Double = 0.0
        fun asLong(): Long = asDouble().toLong()
        fun display(): String
    }

    private object PolyNull : PolyVal {
        override fun asBool() = false
        override fun display() = "null"
    }

    private data class PolyBool(val value: Boolean) : PolyVal {
        override fun asBool() = value
        override fun asDouble() = if (value) 1.0 else 0.0
        override fun display() = if (value) "true" else "false"
    }

    private data class PolyNum(val value: Double, val isInt: Boolean = false) : PolyVal {
        override fun asBool() = value != 0.0 && !value.isNaN()
        override fun asDouble() = value
        override fun asLong() = value.toLong()
        override fun display(): String {
            if (isInt || (value % 1.0 == 0.0 && abs(value) < 1e15)) {
                return value.toLong().toString()
            }
            return value.toString()
        }
    }

    private data class PolyStr(val value: String) : PolyVal {
        override fun asBool() = value.isNotEmpty()
        override fun asDouble() = value.toDoubleOrNull() ?: 0.0
        override fun display() = value
    }

    private class PolyList(val items: MutableList<PolyVal> = mutableListOf()) : PolyVal {
        override fun asBool() = items.isNotEmpty()
        override fun asDouble() = items.size.toDouble()
        override fun display() = items.joinToString(", ", "[", "]") { it.display() }
    }

    private class Env(val parent: Env? = null) {
        val vars = LinkedHashMap<String, PolyVal>()
        fun get(name: String): PolyVal? = vars[name] ?: parent?.get(name)
        fun set(name: String, value: PolyVal, preferLocal: Boolean = false) {
            if (!preferLocal && vars.containsKey(name)) {
                vars[name] = value
                return
            }
            if (!preferLocal && parent != null && parent.has(name)) {
                parent.set(name, value, preferLocal = false)
                return
            }
            vars[name] = value
        }
        fun has(name: String): Boolean = vars.containsKey(name) || (parent?.has(name) == true)
    }

    private data class FnDef(
        val name: String,
        val params: List<String>,
        val body: List<Stmt>
    )

    private sealed interface Stmt {
        val line: Int
    }

    private data class SimpleStmt(override val line: Int, val text: String) : Stmt
    private data class BlockStmt(
        override val line: Int,
        val kind: BlockKind,
        val header: String,
        val branches: List<Pair<String, List<Stmt>>> = emptyList(),
        val elseBody: List<Stmt> = emptyList(),
        val body: List<Stmt> = emptyList()
    ) : Stmt

    private enum class BlockKind {
        IF, FOR, WHILE, LOOP
    }

    private class ReturnSignal(val value: PolyVal) : RuntimeException()
    private class BreakSignal : RuntimeException()
    private class ContinueSignal : RuntimeException()
    private class PolyError(message: String, val line: Int = 0) :
        RuntimeException(if (line > 0) "Line $line: $message" else message)

    fun engineFor(language: CodeLanguage): ExecutionEngineKind = when (language) {
        CodeLanguage.C -> ExecutionEngineKind.C_RUNNER
        CodeLanguage.CPP -> ExecutionEngineKind.CPP_RUNNER
        CodeLanguage.GO -> ExecutionEngineKind.GO_RUNNER
        CodeLanguage.RUST -> ExecutionEngineKind.RUST_RUNNER
        CodeLanguage.RUBY -> ExecutionEngineKind.RUBY_RUNNER
        CodeLanguage.PHP -> ExecutionEngineKind.PHP_RUNNER
        CodeLanguage.LUA -> ExecutionEngineKind.LUA_RUNNER
        CodeLanguage.DART -> ExecutionEngineKind.DART_RUNNER
        CodeLanguage.R -> ExecutionEngineKind.R_RUNNER
        CodeLanguage.PERL -> ExecutionEngineKind.PERL_RUNNER
        else -> ExecutionEngineKind.PLAIN_TEXT
    }

    fun execute(
        filePath: String,
        source: String,
        language: CodeLanguage,
        stdin: String = ""
    ): CodeRunResult {
        val start = System.currentTimeMillis()
        val engine = engineFor(language)
        val stdout = StringBuilder()
        val outputLines = mutableListOf<TerminalLine>()
        val stdinTokens = ArrayDeque(
            if (stdin.isBlank()) emptyList()
            else stdin.trim().split(Regex("""\s+"""))
        )
        val stdinLines = ArrayDeque(
            if (stdin.isEmpty()) emptyList() else stdin.lines()
        )

        var stepCount = 0
        val maxSteps = 200_000
        var recursionDepth = 0
        val maxRecursion = 120

        fun emit(text: String, appendNewline: Boolean) {
            val formatted = decodeEscapes(text)
            stdout.append(formatted)
            if (appendNewline) stdout.append("\n")
        }

        fun checkStep(line: Int) {
            if (++stepCount > maxSteps) {
                throw PolyError("Execution step limit exceeded (infinite loop guard)", line)
            }
        }

        val functions = LinkedHashMap<String, FnDef>()
        val globalEnv = Env()

        return try {
            val linesWithNum = preprocessSource(source, language)
            val usesEndBlocks = language == CodeLanguage.RUBY || language == CodeLanguage.LUA
            val topStmts = parseProgram(linesWithNum, functions, usesEndBlocks, language)

            lateinit var evalExpr: (String, Env, Int) -> PolyVal
            lateinit var execBlock: (List<Stmt>, Env) -> Unit

            fun invokeFunction(name: String, args: List<PolyVal>, callerEnv: Env, line: Int): PolyVal? {
                functions[name]?.let { fn ->
                    if (recursionDepth >= maxRecursion) {
                        throw PolyError("Maximum recursion depth exceeded calling '$name'", line)
                    }
                    recursionDepth++
                    try {
                        val fnEnv = Env(globalEnv)
                        fn.params.forEachIndexed { idx, paramName ->
                            fnEnv.set(paramName, args.getOrNull(idx) ?: PolyNull, preferLocal = true)
                        }
                        try {
                            execBlock(fn.body, fnEnv)
                        } catch (r: ReturnSignal) {
                            return r.value
                        }
                        return PolyNull
                    } finally {
                        recursionDepth--
                    }
                }
                return evalBuiltin(name, args, callerEnv, stdinTokens, stdinLines, ::emit, line)
            }

            fun evalFmtInterpolatedString(raw: String, env: Env, line: Int): String {
                val out = StringBuilder()
                var i = 0
                while (i < raw.length) {
                    val ch = raw[i]
                    if ((ch == '#' || ch == '$') && i + 1 < raw.length && raw[i + 1] == '{') {
                        val close = findMatching(raw, i + 1, '{', '}')
                        if (close > i + 1) {
                            val exprText = raw.substring(i + 2, close)
                            out.append(evalExpr(exprText, env, line).display())
                            i = close + 1
                            continue
                        }
                    }
                    if (ch == '$' && (language == CodeLanguage.PHP || language == CodeLanguage.PERL || language == CodeLanguage.DART)) {
                        var j = i + 1
                        while (j < raw.length && (raw[j].isLetterOrDigit() || raw[j] == '_')) j++
                        if (j > i + 1) {
                            val varName = raw.substring(i + 1, j)
                            val found = env.get(varName) ?: env.get("$$varName")
                            if (found != null) {
                                out.append(found.display())
                                i = j
                                continue
                            }
                        }
                    }
                    out.append(ch)
                    i++
                }
                return decodeEscapes(out.toString())
            }

            evalExpr = expr@{ rawExpr, env, line ->
                val expr = stripOuterParens(rawExpr.trim())
                if (expr.isEmpty()) return@expr PolyNull

                // String literal
                if ((expr.startsWith("\"") && expr.endsWith("\"") && isSingleStringLiteral(expr)) ||
                    (expr.startsWith("'") && expr.endsWith("'") && isSingleStringLiteral(expr))
                ) {
                    val inner = expr.substring(1, expr.length - 1)
                    return@expr if (expr.startsWith("\"")) {
                        PolyStr(evalFmtInterpolatedString(inner, env, line))
                    } else {
                        PolyStr(decodeEscapes(inner))
                    }
                }

                // Boolean / Null literals
                when (expr) {
                    "true", "TRUE", "True" -> return@expr PolyBool(true)
                    "false", "FALSE", "False" -> return@expr PolyBool(false)
                    "null", "nil", "NULL", "None", "undef" -> return@expr PolyNull
                }

                // Numeric literals
                expr.toLongOrNull()?.let { return@expr PolyNum(it.toDouble(), isInt = true) }
                if (expr.startsWith("0x", ignoreCase = true)) {
                    expr.substring(2).toLongOrNull(16)?.let { return@expr PolyNum(it.toDouble(), isInt = true) }
                }
                expr.toDoubleOrNull()?.let { return@expr PolyNum(it, isInt = false) }

                // Array / List literal: [1, 2, 3] or {1, 2, 3} or vec![1, 2] or c(1, 2)
                if ((expr.startsWith("[") && expr.endsWith("]") && isBalancedPair(expr, '[', ']')) ||
                    (expr.startsWith("vec![") && expr.endsWith("]")) ||
                    (expr.startsWith("c(") && expr.endsWith(")") && language == CodeLanguage.R)
                ) {
                    val inner = when {
                        expr.startsWith("vec![") -> expr.removePrefix("vec![").dropLast(1)
                        expr.startsWith("c(") -> expr.removePrefix("c(").dropLast(1)
                        else -> expr.substring(1, expr.length - 1)
                    }
                    val elems = splitTopLevelArgs(inner).filter { it.isNotBlank() }.map { evalExpr(it, env, line) }
                    return@expr PolyList(elems.toMutableList())
                }

                // Ternary operator cond ? a : b
                val qIdx = findTopLevelToken(expr, "?")
                if (qIdx > 0) {
                    val cIdx = findTopLevelTokenFrom(expr, ":", qIdx + 1)
                    if (cIdx > qIdx) {
                        val condVal = evalExpr(expr.substring(0, qIdx), env, line)
                        return@expr if (condVal.asBool()) {
                            evalExpr(expr.substring(qIdx + 1, cIdx), env, line)
                        } else {
                            evalExpr(expr.substring(cIdx + 1), env, line)
                        }
                    }
                }

                // Logical OR / AND
                for (op in listOf("||", " or ")) {
                    val idx = findTopLevelOperatorRightToLeft(expr, op)
                    if (idx > 0) {
                        val left = evalExpr(expr.substring(0, idx), env, line)
                        if (left.asBool()) return@expr PolyBool(true)
                        return@expr PolyBool(evalExpr(expr.substring(idx + op.length), env, line).asBool())
                    }
                }
                for (op in listOf("&&", " and ")) {
                    val idx = findTopLevelOperatorRightToLeft(expr, op)
                    if (idx > 0) {
                        val left = evalExpr(expr.substring(0, idx), env, line)
                        if (!left.asBool()) return@expr PolyBool(false)
                        return@expr PolyBool(evalExpr(expr.substring(idx + op.length), env, line).asBool())
                    }
                }

                // Equality / Comparisons
                for (op in listOf("===", "!==", "==", "!=", "<=", ">=", "<", ">")) {
                    val idx = findTopLevelComparison(expr, op)
                    if (idx > 0) {
                        val l = evalExpr(expr.substring(0, idx), env, line)
                        val r = evalExpr(expr.substring(idx + op.length), env, line)
                        val res = compareVals(l, r, op)
                        return@expr PolyBool(res)
                    }
                }

                // String concatenation (Lua .., PHP/Perl .)
                if (language == CodeLanguage.LUA) {
                    val dotDot = findTopLevelOperatorRightToLeft(expr, "..")
                    if (dotDot > 0) {
                        val l = evalExpr(expr.substring(0, dotDot), env, line)
                        val r = evalExpr(expr.substring(dotDot + 2), env, line)
                        return@expr PolyStr(l.display() + r.display())
                    }
                }
                if (language == CodeLanguage.PHP || language == CodeLanguage.PERL) {
                    val concatDot = findTopLevelConcatDot(expr)
                    if (concatDot > 0) {
                        val l = evalExpr(expr.substring(0, concatDot), env, line)
                        val r = evalExpr(expr.substring(concatDot + 1), env, line)
                        return@expr PolyStr(l.display() + r.display())
                    }
                }

                // Addition / Subtraction
                val addIdx = findTopLevelAddSub(expr)
                if (addIdx > 0) {
                    val op = expr[addIdx]
                    val l = evalExpr(expr.substring(0, addIdx), env, line)
                    val r = evalExpr(expr.substring(addIdx + 1), env, line)
                    if (op == '+' && (l is PolyStr || r is PolyStr)) {
                        return@expr PolyStr(l.display() + r.display())
                    }
                    val lv = l.asDouble()
                    val rv = r.asDouble()
                    val result = if (op == '+') lv + rv else lv - rv
                    val isInt = (l is PolyNum && l.isInt) && (r is PolyNum && r.isInt)
                    return@expr PolyNum(result, isInt = isInt)
                }

                // Mul / Div / Mod
                val mulIdx = findTopLevelMulDivMod(expr)
                if (mulIdx > 0) {
                    val op = expr[mulIdx]
                    val l = evalExpr(expr.substring(0, mulIdx), env, line)
                    val r = evalExpr(expr.substring(mulIdx + 1), env, line)
                    val lv = l.asDouble()
                    val rv = r.asDouble()
                    if ((op == '/' || op == '%') && rv == 0.0) {
                        throw PolyError("Division by zero", line)
                    }
                    val isInt = (l is PolyNum && l.isInt) && (r is PolyNum && r.isInt)
                    return@expr when (op) {
                        '*' -> PolyNum(lv * rv, isInt = isInt)
                        '/' -> if (isInt && language in setOf(CodeLanguage.C, CodeLanguage.CPP, CodeLanguage.GO, CodeLanguage.RUST)) {
                            PolyNum((lv.toLong() / rv.toLong()).toDouble(), isInt = true)
                        } else {
                            PolyNum(lv / rv, isInt = false)
                        }
                        else -> PolyNum((lv.toLong() % rv.toLong()).toDouble(), isInt = true)
                    }
                }

                // Unary ops
                if (expr.startsWith("!") || expr.startsWith("not ")) {
                    val sub = if (expr.startsWith("!")) expr.substring(1) else expr.removePrefix("not ")
                    return@expr PolyBool(!evalExpr(sub, env, line).asBool())
                }
                if (expr.startsWith("-")) {
                    val v = evalExpr(expr.substring(1), env, line)
                    return@expr PolyNum(-v.asDouble(), isInt = (v as? PolyNum)?.isInt == true)
                }
                if (language == CodeLanguage.LUA && expr.startsWith("#")) {
                    val target = evalExpr(expr.substring(1), env, line)
                    val len = when (target) {
                        is PolyList -> target.items.size
                        is PolyStr -> target.value.length
                        else -> 0
                    }
                    return@expr PolyNum(len.toDouble(), isInt = true)
                }

                // Property/method access like arr.len(), arr.length, list.push(x)
                val methodMatch = Regex("""^([A-Za-z_$][A-Za-z0-9_$]*)\.([A-Za-z_][A-Za-z0-9_]*)\((.*)\)$""").find(expr)
                if (methodMatch != null) {
                    val recvName = cleanVarName(methodMatch.groupValues[1], language)
                    val method = methodMatch.groupValues[2]
                    val argRaw = methodMatch.groupValues[3]
                    val args = splitTopLevelArgs(argRaw).filter { it.isNotBlank() }.map { evalExpr(it, env, line) }
                    val recv = env.get(recvName)
                    if (recv is PolyList) {
                        when (method) {
                            "len", "size", "count" -> return@expr PolyNum(recv.items.size.toDouble(), isInt = true)
                            "push", "push_back", "add", "append" -> {
                                args.forEach { recv.items.add(it) }
                                return@expr PolyNum(recv.items.size.toDouble(), isInt = true)
                            }
                            "pop" -> return@expr if (recv.items.isNotEmpty()) recv.items.removeAt(recv.items.lastIndex) else PolyNull
                        }
                    } else if (recv is PolyStr) {
                        when (method) {
                            "len", "length", "size" -> return@expr PolyNum(recv.value.length.toDouble(), isInt = true)
                            "toUpperCase", "to_uppercase", "upcase", "upper" -> return@expr PolyStr(recv.value.uppercase())
                            "toLowerCase", "to_lowercase", "downcase", "lower" -> return@expr PolyStr(recv.value.lowercase())
                        }
                    }
                }
                val propMatch = Regex("""^([A-Za-z_$][A-Za-z0-9_$]*)\.(length|size|len)$""").find(expr)
                if (propMatch != null) {
                    val recvName = cleanVarName(propMatch.groupValues[1], language)
                    val recv = env.get(recvName)
                    val sz = when (recv) {
                        is PolyList -> recv.items.size
                        is PolyStr -> recv.value.length
                        else -> 0
                    }
                    return@expr PolyNum(sz.toDouble(), isInt = true)
                }

                // Array indexing arr[i]
                if (expr.endsWith("]") && expr.contains("[")) {
                    val open = expr.lastIndexOf('[')
                    val targetName = cleanVarName(expr.substring(0, open).trim(), language)
                    val idxExpr = expr.substring(open + 1, expr.length - 1)
                    val target = env.get(targetName)
                    val idx = evalExpr(idxExpr, env, line).asLong().toInt()
                    val adjusted = if (language == CodeLanguage.LUA || language == CodeLanguage.R) idx - 1 else idx
                    if (target is PolyList && adjusted in target.items.indices) {
                        return@expr target.items[adjusted]
                    }
                    if (target is PolyStr && adjusted in target.value.indices) {
                        return@expr PolyStr(target.value[adjusted].toString())
                    }
                    return@expr PolyNull
                }

                // Function call: name(args...) or name!(args...)
                val fnOpen = findCallOpenParen(expr)
                if (fnOpen > 0 && expr.endsWith(")")) {
                    val fnName = expr.substring(0, fnOpen).trim()
                    val argsText = expr.substring(fnOpen + 1, expr.length - 1)
                    val args = splitTopLevelArgs(argsText).filter { it.isNotBlank() }.map { evalExpr(it, env, line) }
                    val res = invokeFunction(fnName, args, env, line)
                    if (res != null) return@expr res
                    throw PolyError("Undefined function '$fnName'", line)
                }

                // Identifier lookup
                val varKey = cleanVarName(expr, language)
                env.get(varKey)?.let { return@expr it }
                if (varKey == "M_PI" || varKey == "PI" || varKey == "pi") return@expr PolyNum(PI)

                throw PolyError("Undefined symbol '$expr'", line)
            }

            fun assignVar(targetRaw: String, value: PolyVal, env: Env, line: Int, preferLocal: Boolean = false) {
                val target = targetRaw.trim()
                if (target.endsWith("]") && target.contains("[")) {
                    val open = target.lastIndexOf('[')
                    val arrName = cleanVarName(target.substring(0, open), language)
                    val idx = evalExpr(target.substring(open + 1, target.length - 1), env, line).asLong().toInt()
                    val adjusted = if (language == CodeLanguage.LUA || language == CodeLanguage.R) idx - 1 else idx
                    val list = env.get(arrName) as? PolyList
                    if (list != null && adjusted in list.items.indices) {
                        list.items[adjusted] = value
                    }
                    return
                }
                env.set(cleanVarName(target, language), value, preferLocal = preferLocal)
            }

            fun execSimpleStatement(raw: String, env: Env, line: Int) {
                val stmt = raw.trim().removeSuffix(";").trim()
                if (stmt.isEmpty()) return

                // Return
                if (stmt == "return" || stmt.startsWith("return ")) {
                    val rhs = stmt.removePrefix("return").trim()
                    val v = if (rhs.isEmpty()) PolyNull else evalExpr(rhs, env, line)
                    throw ReturnSignal(v)
                }
                if (stmt == "break" || stmt == "last") throw BreakSignal()
                if (stmt == "continue" || stmt == "next") throw ContinueSignal()

                // C++ cout << a << b << endl;
                if (stmt.startsWith("cout") && stmt.contains("<<")) {
                    val parts = splitStreamChain(stmt.substringAfter("<<"))
                    var hasNewline = false
                    val sb = StringBuilder()
                    for (p in parts) {
                        val pt = p.trim()
                        if (pt == "endl" || pt == "std::endl") {
                            hasNewline = true
                        } else if (pt.isNotEmpty()) {
                            sb.append(evalExpr(pt, env, line).display())
                        }
                    }
                    emit(sb.toString(), hasNewline)
                    return
                }
                if (stmt.startsWith("std::cout") && stmt.contains("<<")) {
                    val parts = splitStreamChain(stmt.substringAfter("<<"))
                    var hasNewline = false
                    val sb = StringBuilder()
                    for (p in parts) {
                        val pt = p.trim()
                        if (pt == "endl" || pt == "std::endl") hasNewline = true
                        else if (pt.isNotEmpty()) sb.append(evalExpr(pt, env, line).display())
                    }
                    emit(sb.toString(), hasNewline)
                    return
                }
                // C++ cin >> x >> y
                if ((stmt.startsWith("cin") || stmt.startsWith("std::cin")) && stmt.contains(">>")) {
                    val targets = stmt.substringAfter(">>").split(">>").map { it.trim() }.filter { it.isNotEmpty() }
                    for (t in targets) {
                        val tok = if (stdinTokens.isNotEmpty()) stdinTokens.removeFirst() else "0"
                        val numVal = tok.toLongOrNull()?.let { PolyNum(it.toDouble(), isInt = true) }
                            ?: tok.toDoubleOrNull()?.let { PolyNum(it, isInt = false) }
                            ?: PolyStr(tok)
                        assignVar(t, numVal, env, line)
                    }
                    return
                }

                // PHP echo / Ruby puts / print without parens
                val printKwMatch = Regex("""^(echo|puts|say|print)\s+(.+)$""").find(stmt)
                if (printKwMatch != null && !stmt.startsWith("print(") && !stmt.startsWith("printf(")) {
                    val kw = printKwMatch.groupValues[1]
                    val rest = printKwMatch.groupValues[2].trim()
                    val args = splitTopLevelArgs(rest).filter { it.isNotBlank() }.map { evalExpr(it, env, line) }
                    val txt = args.joinToString(if (kw == "puts") "\n" else "") { it.display() }
                    val addNewline = kw == "puts" || kw == "say"
                    emit(txt, addNewline)
                    return
                }

                // Increment / Decrement: x++ / ++x / x-- / --x
                if (stmt.endsWith("++") || stmt.startsWith("++")) {
                    val name = cleanVarName(stmt.removeSuffix("++").removePrefix("++"), language)
                    val cur = env.get(name)?.asDouble() ?: 0.0
                    env.set(name, PolyNum(cur + 1.0, isInt = true))
                    return
                }
                if (stmt.endsWith("--") || stmt.startsWith("--")) {
                    val name = cleanVarName(stmt.removeSuffix("--").removePrefix("--"), language)
                    val cur = env.get(name)?.asDouble() ?: 0.0
                    env.set(name, PolyNum(cur - 1.0, isInt = true))
                    return
                }

                // Compound assignment += -= *= /= %=
                val compMatch = Regex("""^([A-Za-z_$][A-Za-z0-9_$\[\]]*)\s*(\+=|-=|\*=|/=|%=)\s*(.+)$""").find(stmt)
                if (compMatch != null) {
                    val lhs = compMatch.groupValues[1]
                    val op = compMatch.groupValues[2]
                    val rhs = evalExpr(compMatch.groupValues[3], env, line)
                    val cur = evalExpr(lhs, env, line)
                    val newVal: PolyVal = when (op) {
                        "+=" -> if (cur is PolyStr || rhs is PolyStr) PolyStr(cur.display() + rhs.display())
                        else PolyNum(cur.asDouble() + rhs.asDouble(), isInt = (cur as? PolyNum)?.isInt == true && (rhs as? PolyNum)?.isInt == true)
                        "-=" -> PolyNum(cur.asDouble() - rhs.asDouble(), isInt = (cur as? PolyNum)?.isInt == true && (rhs as? PolyNum)?.isInt == true)
                        "*=" -> PolyNum(cur.asDouble() * rhs.asDouble(), isInt = (cur as? PolyNum)?.isInt == true && (rhs as? PolyNum)?.isInt == true)
                        "/=" -> PolyNum(cur.asDouble() / rhs.asDouble())
                        else -> PolyNum((cur.asLong() % rhs.asLong()).toDouble(), isInt = true)
                    }
                    assignVar(lhs, newVal, env, line)
                    return
                }

                // R assignment `x <- expr`
                if (language == CodeLanguage.R && stmt.contains("<-") && !stmt.contains("function")) {
                    val lhs = stmt.substringBefore("<-").trim()
                    val rhs = stmt.substringAfter("<-").trim()
                    assignVar(lhs, evalExpr(rhs, env, line), env, line)
                    return
                }

                // Go short decl `x := expr`
                if (stmt.contains(":=")) {
                    val lhs = stmt.substringBefore(":=").trim()
                    val rhs = stmt.substringAfter(":=").trim()
                    assignVar(lhs, evalExpr(rhs, env, line), env, line, preferLocal = true)
                    return
                }

                // Assignment / declaration: [types/modifiers] name = expr
                val eqIdx = findAssignmentEquals(stmt)
                if (eqIdx > 0) {
                    val lhsFull = stmt.substring(0, eqIdx).trim()
                    val rhsFull = stmt.substring(eqIdx + 1).trim()
                    val cleanLhs = stripDeclKeywords(lhsFull)
                    val isLocal = lhsFull.startsWith("local ") || lhsFull.startsWith("let ") || lhsFull.startsWith("var ") ||
                        lhsFull.startsWith("my ") || lhsFull.startsWith("const ") || lhsFull.startsWith("final ") ||
                        lhsFull.startsWith("int ") || lhsFull.startsWith("long ") || lhsFull.startsWith("double ") ||
                        lhsFull.startsWith("float ") || lhsFull.startsWith("bool ") || lhsFull.startsWith("string ")
                    // Handle C/C++ array init like int arr[] = {1, 2, 3}
                    val valObj = if (rhsFull.startsWith("{") && rhsFull.endsWith("}")) {
                        val items = splitTopLevelArgs(rhsFull.substring(1, rhsFull.length - 1))
                            .filter { it.isNotBlank() }
                            .map { evalExpr(it, env, line) }
                        PolyList(items.toMutableList())
                    } else {
                        evalExpr(rhsFull, env, line)
                    }
                    assignVar(cleanLhs, valObj, env, line, preferLocal = isLocal)
                    return
                }

                // Bare uninitialized declaration: int x;
                val declOnly = stripDeclKeywords(stmt)
                if (declOnly != stmt && declOnly.matches(Regex("""^[A-Za-z_$][A-Za-z0-9_$]*$"""))) {
                    env.set(cleanVarName(declOnly, language), PolyNum(0.0, isInt = true), preferLocal = true)
                    return
                }

                // Expression statement (e.g. function call)
                evalExpr(stmt, env, line)
            }

            execBlock = { stmts, env ->
                for (st in stmts) {
                    checkStep(st.line)
                    when (st) {
                        is SimpleStmt -> execSimpleStatement(st.text, env, st.line)
                        is BlockStmt -> when (st.kind) {
                            BlockKind.IF -> {
                                var matched = false
                                for ((cond, branchBody) in st.branches) {
                                    if (evalExpr(cond, env, st.line).asBool()) {
                                        execBlock(branchBody, Env(env))
                                        matched = true
                                        break
                                    }
                                }
                                if (!matched && st.elseBody.isNotEmpty()) {
                                    execBlock(st.elseBody, Env(env))
                                }
                            }
                            BlockKind.WHILE -> {
                                while (evalExpr(st.header, env, st.line).asBool()) {
                                    checkStep(st.line)
                                    try {
                                        execBlock(st.body, Env(env))
                                    } catch (_: BreakSignal) {
                                        break
                                    } catch (_: ContinueSignal) {
                                        continue
                                    }
                                }
                            }
                            BlockKind.LOOP -> {
                                while (true) {
                                    checkStep(st.line)
                                    try {
                                        execBlock(st.body, Env(env))
                                    } catch (_: BreakSignal) {
                                        break
                                    } catch (_: ContinueSignal) {
                                        continue
                                    }
                                }
                            }
                            BlockKind.FOR -> {
                                val loopEnv = Env(env)
                                val h = st.header.trim().removePrefix("(").removeSuffix(")").trim()
                                when {
                                    // C-style for (init; cond; step)
                                    h.contains(";") -> {
                                        val parts = h.split(";", limit = 3)
                                        val init = parts.getOrNull(0)?.trim().orEmpty()
                                        val cond = parts.getOrNull(1)?.trim().orEmpty()
                                        val step = parts.getOrNull(2)?.trim().orEmpty()
                                        if (init.isNotEmpty()) execSimpleStatement(init, loopEnv, st.line)
                                        while (cond.isEmpty() || evalExpr(cond, loopEnv, st.line).asBool()) {
                                            checkStep(st.line)
                                            try {
                                                execBlock(st.body, Env(loopEnv))
                                            } catch (_: BreakSignal) {
                                                break
                                            } catch (_: ContinueSignal) {
                                                // continue to step
                                            }
                                            if (step.isNotEmpty()) execSimpleStatement(step, loopEnv, st.line)
                                        }
                                    }
                                    // Lua numeric for i = start, stop [, step]
                                    language == CodeLanguage.LUA && h.contains("=") && h.contains(",") -> {
                                        val varName = h.substringBefore("=").trim()
                                        val rangeParts = splitTopLevelArgs(h.substringAfter("="))
                                        val startV = evalExpr(rangeParts[0], loopEnv, st.line).asLong()
                                        val stopV = evalExpr(rangeParts[1], loopEnv, st.line).asLong()
                                        val stepV = rangeParts.getOrNull(2)?.let { evalExpr(it, loopEnv, st.line).asLong() } ?: 1L
                                        var i = startV
                                        while ((stepV > 0 && i <= stopV) || (stepV < 0 && i >= stopV)) {
                                            checkStep(st.line)
                                            loopEnv.set(varName, PolyNum(i.toDouble(), isInt = true), preferLocal = true)
                                            try {
                                                execBlock(st.body, Env(loopEnv))
                                            } catch (_: BreakSignal) {
                                                break
                                            } catch (_: ContinueSignal) {
                                            }
                                            i += stepV
                                        }
                                    }
                                    // Rust/Ruby/Dart/R `in` loop: `i in 0..5`, `i in 1..=5`, `x in arr`
                                    h.contains(" in ") -> {
                                        val varName = cleanVarName(h.substringBefore(" in ").trim().removePrefix("var ").removePrefix("final "), language)
                                        val iterRaw = h.substringAfter(" in ").trim()
                                        val seq: List<PolyVal> = expandIterable(iterRaw, loopEnv, st.line, evalExpr)
                                        for (item in seq) {
                                            checkStep(st.line)
                                            loopEnv.set(varName, item, preferLocal = true)
                                            try {
                                                execBlock(st.body, Env(loopEnv))
                                            } catch (_: BreakSignal) {
                                                break
                                            } catch (_: ContinueSignal) {
                                            }
                                        }
                                    }
                                    // Go range: `_, v := range arr` or `i := range 5`
                                    h.contains(":=") && h.contains("range ") -> {
                                        val lhs = h.substringBefore(":=").trim()
                                        val iterRaw = h.substringAfter("range ").trim()
                                        val targetVal = evalExpr(iterRaw, loopEnv, st.line)
                                        val seq = when (targetVal) {
                                            is PolyList -> targetVal.items.mapIndexed { i, v -> i to v }
                                            is PolyNum -> (0 until targetVal.asLong().toInt()).map { it to PolyNum(it.toDouble(), true) }
                                            else -> emptyList()
                                        }
                                        val lhsParts = lhs.split(",").map { it.trim() }
                                        for ((idx, v) in seq) {
                                            checkStep(st.line)
                                            if (lhsParts.size >= 2) {
                                                if (lhsParts[0] != "_") loopEnv.set(lhsParts[0], PolyNum(idx.toDouble(), true), true)
                                                if (lhsParts[1] != "_") loopEnv.set(lhsParts[1], v, true)
                                            } else if (lhsParts[0] != "_") {
                                                loopEnv.set(lhsParts[0], PolyNum(idx.toDouble(), true), true)
                                            }
                                            try {
                                                execBlock(st.body, Env(loopEnv))
                                            } catch (_: BreakSignal) {
                                                break
                                            } catch (_: ContinueSignal) {
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            execBlock(topStmts, globalEnv)
            functions["main"]?.let { mainFn ->
                try {
                    execBlock(mainFn.body, Env(globalEnv))
                } catch (_: ReturnSignal) {
                }
            }

            val finalOut = stdout.toString().trimEnd('\n')
            if (finalOut.isNotEmpty()) {
                finalOut.lines().forEach { outputLines.add(TerminalLine(it, TerminalLineType.OUTPUT)) }
            } else {
                outputLines.add(TerminalLine("[Execution completed with no stdout]", TerminalLineType.SUCCESS))
            }

            CodeRunResult(
                success = true,
                engineKind = engine,
                engineLabel = engine.label,
                filePath = filePath,
                stdout = finalOut,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = outputLines
            )
        } catch (e: PolyError) {
            val msg = e.message ?: "Runtime error"
            CodeRunResult(
                success = false,
                engineKind = engine,
                engineLabel = engine.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd('\n'),
                stderr = msg,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(msg, TerminalLineType.ERROR))
            )
        } catch (e: Exception) {
            val msg = "RuntimeError: ${e.message ?: e::class.simpleName}"
            CodeRunResult(
                success = false,
                engineKind = engine,
                engineLabel = engine.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd('\n'),
                stderr = msg,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = listOf(TerminalLine(msg, TerminalLineType.ERROR))
            )
        }
    }

    private fun evalBuiltin(
        name: String,
        args: List<PolyVal>,
        env: Env,
        stdinTokens: ArrayDeque<String>,
        stdinLines: ArrayDeque<String>,
        emit: (String, Boolean) -> Unit,
        line: Int
    ): PolyVal? {
        return when (name) {
            "printf", "fmt.Printf" -> {
                val fmt = args.firstOrNull()?.display() ?: ""
                emit(formatPrintf(fmt, args.drop(1)), false)
                PolyNull
            }
            "sprintf" -> {
                val fmt = args.firstOrNull()?.display() ?: ""
                PolyStr(formatPrintf(fmt, args.drop(1)))
            }
            "println", "fmt.Println", "puts", "say" -> {
                emit(args.joinToString(" ") { it.display() }, true)
                PolyNull
            }
            "println!" -> {
                val fmt = args.firstOrNull()?.display() ?: ""
                emit(if (args.size > 1) formatRustBrace(fmt, args.drop(1)) else fmt, true)
                PolyNull
            }
            "print!", "fmt.Print", "io.write" -> {
                val fmt = args.firstOrNull()?.display() ?: ""
                val text = if (name == "print!" && args.size > 1) formatRustBrace(fmt, args.drop(1))
                else args.joinToString("") { it.display() }
                emit(text, false)
                PolyNull
            }
            "print" -> {
                emit(args.joinToString(" ") { it.display() }, true)
                PolyNull
            }
            "cat" -> {
                emit(args.joinToString(" ") { it.display() }, false)
                PolyNull
            }
            "io.read", "gets", "readline" -> {
                PolyStr(if (stdinLines.isNotEmpty()) stdinLines.removeFirst() else "")
            }
            "scanf" -> {
                val tok = if (stdinTokens.isNotEmpty()) stdinTokens.removeFirst() else "0"
                PolyNum(tok.toDoubleOrNull() ?: 0.0, isInt = tok.toLongOrNull() != null)
            }
            "len", "length", "count" -> {
                val v = args.firstOrNull()
                val sz = when (v) {
                    is PolyList -> v.items.size
                    is PolyStr -> v.value.length
                    else -> 0
                }
                PolyNum(sz.toDouble(), isInt = true)
            }
            "append" -> {
                val list = args.firstOrNull() as? PolyList
                if (list != null) {
                    args.drop(1).forEach { list.items.add(it) }
                    list
                } else PolyNull
            }
            "sum" -> {
                val nums = extractAllNums(args)
                val isInt = args.all { it is PolyNum && it.isInt }
                PolyNum(nums.sum(), isInt = isInt)
            }
            "mean" -> {
                val nums = extractAllNums(args)
                PolyNum(if (nums.isEmpty()) 0.0 else nums.average())
            }
            "min" -> {
                val nums = extractAllNums(args)
                PolyNum(nums.minOrNull() ?: 0.0)
            }
            "max" -> {
                val nums = extractAllNums(args)
                PolyNum(nums.maxOrNull() ?: 0.0)
            }
            "abs", "fabs" -> {
                val a = args.firstOrNull() ?: PolyNum(0.0, true)
                PolyNum(abs(a.asDouble()), isInt = (a as? PolyNum)?.isInt == true)
            }
            "sqrt", "math.Sqrt" -> PolyNum(sqrt(args.firstOrNull()?.asDouble() ?: 0.0))
            "pow", "math.Pow" -> PolyNum((args.getOrNull(0)?.asDouble() ?: 0.0).pow(args.getOrNull(1)?.asDouble() ?: 1.0))
            "floor", "math.Floor" -> PolyNum(floor(args.firstOrNull()?.asDouble() ?: 0.0), isInt = true)
            "ceil", "math.Ceil" -> PolyNum(ceil(args.firstOrNull()?.asDouble() ?: 0.0), isInt = true)
            "round" -> PolyNum(round(args.firstOrNull()?.asDouble() ?: 0.0), isInt = true)
            "sin" -> PolyNum(sin(args.firstOrNull()?.asDouble() ?: 0.0))
            "cos" -> PolyNum(cos(args.firstOrNull()?.asDouble() ?: 0.0))
            "seq" -> {
                val a = args.getOrNull(0)?.asLong() ?: 1L
                val b = args.getOrNull(1)?.asLong() ?: a
                val step = args.getOrNull(2)?.asLong() ?: 1L
                val list = mutableListOf<PolyVal>()
                if (step > 0) {
                    var c = a
                    while (c <= b && list.size < 10_000) {
                        list.add(PolyNum(c.toDouble(), true))
                        c += step
                    }
                }
                PolyList(list)
            }
            "toupper", "strtoupper", "uc" -> PolyStr((args.firstOrNull()?.display() ?: "").uppercase())
            "tolower", "strtolower", "lc" -> PolyStr((args.firstOrNull()?.display() ?: "").lowercase())
            "strlen" -> PolyNum((args.firstOrNull()?.display()?.length ?: 0).toDouble(), isInt = true)
            "int", "parseInt" -> PolyNum((args.firstOrNull()?.asLong() ?: 0L).toDouble(), isInt = true)
            "float", "parseDouble" -> PolyNum(args.firstOrNull()?.asDouble() ?: 0.0)
            "str", "tostring", "toString" -> PolyStr(args.firstOrNull()?.display() ?: "")
            else -> null
        }
    }

    private fun extractAllNums(args: List<PolyVal>): List<Double> {
        val out = mutableListOf<Double>()
        for (a in args) {
            when (a) {
                is PolyList -> out.addAll(a.items.map { it.asDouble() })
                else -> out.add(a.asDouble())
            }
        }
        return out
    }

    private fun formatPrintf(fmt: String, args: List<PolyVal>): String {
        val out = StringBuilder()
        var argIdx = 0
        var i = 0
        while (i < fmt.length) {
            if (fmt[i] == '%' && i + 1 < fmt.length) {
                var j = i + 1
                while (j < fmt.length && (fmt[j].isDigit() || fmt[j] == '.' || fmt[j] == '-' || fmt[j] == '+')) j++
                if (j < fmt.length) {
                    val spec = fmt[j]
                    if (spec == '%') {
                        out.append('%')
                        i = j + 1
                        continue
                    }
                    val v = args.getOrNull(argIdx++)
                    val precMatch = Regex("""\.(\d+)""").find(fmt.substring(i + 1, j))
                    val precision = precMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val rendered = when (spec) {
                        'd', 'i', 'l', 'u' -> (v?.asLong() ?: 0L).toString()
                        'f', 'g' -> {
                            val d = v?.asDouble() ?: 0.0
                            if (precision != null) String.format(Locale.US, "%.${precision}f", d)
                            else d.toString()
                        }
                        's', 'v' -> v?.display() ?: ""
                        'c' -> (v?.asLong()?.toInt()?.toChar() ?: '?').toString()
                        'x' -> (v?.asLong() ?: 0L).toString(16)
                        else -> v?.display() ?: ""
                    }
                    out.append(rendered)
                    i = j + 1
                    continue
                }
            }
            out.append(fmt[i])
            i++
        }
        return decodeEscapes(out.toString())
    }

    private fun formatRustBrace(fmt: String, args: List<PolyVal>): String {
        val out = StringBuilder()
        var idx = 0
        var i = 0
        while (i < fmt.length) {
            if (fmt[i] == '{' && i + 1 < fmt.length && fmt[i + 1] == '}') {
                out.append(args.getOrNull(idx++)?.display() ?: "{}")
                i += 2
            } else if (fmt.startsWith("{:?}", i)) {
                out.append(args.getOrNull(idx++)?.display() ?: "{:?}")
                i += 4
            } else {
                out.append(fmt[i])
                i++
            }
        }
        return decodeEscapes(out.toString())
    }

    private fun expandIterable(
        iterRaw: String,
        env: Env,
        line: Int,
        evalExpr: (String, Env, Int) -> PolyVal
    ): List<PolyVal> {
        val clean = iterRaw.trim().removePrefix("(").removeSuffix(")").trim()
        val inclMatch = Regex("""^(.+?)\.\.=(.+)$""").find(clean)
        if (inclMatch != null) {
            val s = evalExpr(inclMatch.groupValues[1], env, line).asLong()
            val e = evalExpr(inclMatch.groupValues[2], env, line).asLong()
            return (s..e).map { PolyNum(it.toDouble(), isInt = true) }
        }
        val dotDotMatch = Regex("""^(.+?)\.\.\.(.+)$""").find(clean)
        if (dotDotMatch != null) {
            val s = evalExpr(dotDotMatch.groupValues[1], env, line).asLong()
            val e = evalExpr(dotDotMatch.groupValues[2], env, line).asLong()
            return (s until e).map { PolyNum(it.toDouble(), isInt = true) }
        }
        val exclMatch = Regex("""^(.+?)\.\.(.+)$""").find(clean)
        if (exclMatch != null) {
            val s = evalExpr(exclMatch.groupValues[1], env, line).asLong()
            val e = evalExpr(exclMatch.groupValues[2], env, line).asLong()
            return (s until e).map { PolyNum(it.toDouble(), isInt = true) }
        }
        val colonMatch = Regex("""^(\d+):(\d+)$""").find(clean)
        if (colonMatch != null) {
            val s = colonMatch.groupValues[1].toLong()
            val e = colonMatch.groupValues[2].toLong()
            return (s..e).map { PolyNum(it.toDouble(), isInt = true) }
        }
        val v = evalExpr(clean, env, line)
        return when (v) {
            is PolyList -> v.items.toList()
            is PolyStr -> v.value.map { PolyStr(it.toString()) }
            else -> emptyList()
        }
    }

    private data class CodeLine(val lineNum: Int, val text: String)

    private fun preprocessSource(source: String, language: CodeLanguage): List<CodeLine> {
        val result = mutableListOf<CodeLine>()
        var inBlockComment = false
        source.lines().forEachIndexed { idx, rawLine ->
            val lineNum = idx + 1
            var line = rawLine
            if (inBlockComment) {
                val endIdx = line.indexOf("*/")
                if (endIdx >= 0) {
                    line = line.substring(endIdx + 2)
                    inBlockComment = false
                } else {
                    return@forEachIndexed
                }
            }
            while (true) {
                val startIdx = line.indexOf("/*")
                if (startIdx >= 0) {
                    val endIdx = line.indexOf("*/", startIdx + 2)
                    if (endIdx >= 0) {
                        line = line.substring(0, startIdx) + line.substring(endIdx + 2)
                    } else {
                        line = line.substring(0, startIdx)
                        inBlockComment = true
                        break
                    }
                } else break
            }

            line = stripLineComment(line, language).trim()
            if (line.isEmpty()) return@forEachIndexed
            if (line == "<?php" || line == "?>" || line.startsWith("#include") || line.startsWith("using namespace") ||
                line.startsWith("package ") || line.startsWith("import ") || line.startsWith("use ") ||
                line.startsWith("require")
            ) {
                return@forEachIndexed
            }

            // Split `{` and `}` onto separate tokens when needed unless it's a brace array initializer
            val expanded = splitBraceBoundaries(line)
            expanded.forEach { piece ->
                if (piece.isNotBlank()) result.add(CodeLine(lineNum, piece.trim()))
            }
        }
        return result
    }

    private fun splitBraceBoundaries(line: String): List<String> {
        if (line.contains("=") && line.contains("{") && line.contains("}") && !line.contains("function")) {
            return listOf(line)
        }
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes: Char? = null
        var escaped = false
        for (i in line.indices) {
            val ch = line[i]
            if (escaped) {
                cur.append(ch)
                escaped = false
                continue
            }
            if (ch == '\\' && inQuotes != null) {
                cur.append(ch)
                escaped = true
                continue
            }
            if ((ch == '"' || ch == '\'')) {
                inQuotes = when {
                    inQuotes == null -> ch
                    inQuotes == ch -> null
                    else -> inQuotes
                }
                cur.append(ch)
                continue
            }
            if (inQuotes == null && ch == '{') {
                // Keep #{...} or ${...} string interpolation untouched (handled inside quotes anyway)
                cur.append('{')
                out.add(cur.toString().trim())
                cur.clear()
            } else if (inQuotes == null && ch == '}') {
                if (cur.isNotBlank()) {
                    out.add(cur.toString().trim())
                    cur.clear()
                }
                out.add("}")
            } else {
                cur.append(ch)
            }
        }
        if (cur.isNotBlank()) out.add(cur.toString().trim())
        return out
    }

    private fun stripLineComment(line: String, language: CodeLanguage): String {
        var inQ: Char? = null
        var esc = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (esc) { esc = false; i++; continue }
            if (c == '\\' && inQ != null) { esc = true; i++; continue }
            if (c == '"' || c == '\'') {
                inQ = when {
                    inQ == null -> c
                    inQ == c -> null
                    else -> inQ
                }
                i++; continue
            }
            if (inQ == null) {
                if (c == '/' && i + 1 < line.length && line[i + 1] == '/') return line.substring(0, i)
                if (language == CodeLanguage.LUA && c == '-' && i + 1 < line.length && line[i + 1] == '-') {
                    return line.substring(0, i)
                }
                if (language in setOf(CodeLanguage.RUBY, CodeLanguage.PHP, CodeLanguage.R, CodeLanguage.PERL) && c == '#') {
                    return line.substring(0, i)
                }
            }
            i++
        }
        return line
    }

    private fun parseProgram(
        lines: List<CodeLine>,
        functions: MutableMap<String, FnDef>,
        usesEndBlocks: Boolean,
        language: CodeLanguage
    ): List<Stmt> {
        var idx = 0

        fun parseBlock(stopOnBrace: Boolean, stopOnElseOrEnd: Boolean): Pair<List<Stmt>, String?> {
            val stmts = mutableListOf<Stmt>()
            while (idx < lines.size) {
                val (lineNum, raw) = lines[idx]
                val t = raw.trim()

                if (stopOnBrace && t == "}") {
                    idx++
                    return stmts to "}"
                }
                if (stopOnBrace && t.startsWith("}")) {
                    val rest = t.removePrefix("}").trim()
                    if (rest.startsWith("else")) {
                        return stmts to rest
                    }
                    idx++
                    return stmts to "}"
                }
                if (stopOnElseOrEnd) {
                    if (t == "end" || t.startsWith("else") || t.startsWith("elsif ") || t.startsWith("elseif ")) {
                        return stmts to t
                    }
                }

                // Function definition detection
                val fnDef = matchFunctionHeader(t, language)
                if (fnDef != null) {
                    idx++
                    val (fnName, params) = fnDef
                    val (body, endTok) = parseBlock(
                        stopOnBrace = t.endsWith("{") || (!usesEndBlocks),
                        stopOnElseOrEnd = usesEndBlocks
                    )
                    if (usesEndBlocks && endTok == "end") idx++
                    functions[fnName] = FnDef(fnName, params, body)
                    continue
                }

                // IF block
                if (t.startsWith("if ") || t.startsWith("if(")) {
                    val cond = extractHeaderCondition(t.removePrefix("if"))
                    val isBraceBlock = t.endsWith("{")
                    idx++
                    val branches = mutableListOf<Pair<String, List<Stmt>>>()
                    var elseBody = emptyList<Stmt>()
                    val (firstBody, term0) = parseBlock(isBraceBlock || !usesEndBlocks, usesEndBlocks)
                    branches.add(cond to firstBody)

                    var term = term0
                    while (term != null && (term.startsWith("else if") || term.startsWith("elsif") || term.startsWith("elseif"))) {
                        val nextCond = extractHeaderCondition(
                            term.removePrefix("else if").removePrefix("elsif").removePrefix("elseif")
                        )
                        val termHasBrace = term.endsWith("{")
                        idx++
                        val (bBody, nextTerm) = parseBlock(termHasBrace || !usesEndBlocks, usesEndBlocks)
                        branches.add(nextCond to bBody)
                        term = nextTerm
                    }
                    if (term != null && term.startsWith("else")) {
                        val termHasBrace = term.endsWith("{")
                        idx++
                        val (eBody, endTerm) = parseBlock(termHasBrace || !usesEndBlocks, usesEndBlocks)
                        elseBody = eBody
                        term = endTerm
                    }
                    if (usesEndBlocks && term == "end") idx++
                    stmts.add(BlockStmt(lineNum, BlockKind.IF, cond, branches = branches, elseBody = elseBody))
                    continue
                }

                // WHILE block
                if (t.startsWith("while ") || t.startsWith("while(")) {
                    val cond = extractHeaderCondition(t.removePrefix("while")).removeSuffix("do").trim()
                    val isBrace = t.endsWith("{")
                    idx++
                    val (body, endTok) = parseBlock(isBrace || !usesEndBlocks, usesEndBlocks)
                    if (usesEndBlocks && endTok == "end") idx++
                    stmts.add(BlockStmt(lineNum, BlockKind.WHILE, cond, body = body))
                    continue
                }

                // LOOP block (Rust `loop { ... }`)
                if (t == "loop {" || t == "loop{") {
                    idx++
                    val (body, _) = parseBlock(stopOnBrace = true, stopOnElseOrEnd = false)
                    stmts.add(BlockStmt(lineNum, BlockKind.LOOP, "", body = body))
                    continue
                }

                // FOR block
                if (t.startsWith("for ") || t.startsWith("for(") || t.startsWith("foreach ") || t.startsWith("foreach(")) {
                    val header = t.removePrefix("foreach").removePrefix("for").trim()
                        .removeSuffix("{").removeSuffix("do").trim()
                    val isBrace = t.endsWith("{")
                    idx++
                    val (body, endTok) = parseBlock(isBrace || !usesEndBlocks, usesEndBlocks)
                    if (usesEndBlocks && endTok == "end") idx++
                    stmts.add(BlockStmt(lineNum, BlockKind.FOR, header, body = body))
                    continue
                }

                // Multi-statements separated by semicolon on one line (not for-loop header)
                idx++
                splitSemicolonStatements(t).forEach { s ->
                    stmts.add(SimpleStmt(lineNum, s))
                }
            }
            if (stopOnBrace && !usesEndBlocks) {
                val lastLine = lines.lastOrNull()?.lineNum ?: 1
                throw PolyError("SyntaxError: Unclosed '{' block", lastLine)
            }
            return stmts to null
        }

        val (program, _) = parseBlock(stopOnBrace = false, stopOnElseOrEnd = false)
        return program
    }

    private fun matchFunctionHeader(line: String, language: CodeLanguage): Pair<String, List<String>>? {
        val clean = line.removeSuffix("{").trim()
        val patterns = listOf(
            // C/C++/Dart/Java-like: int add(int a, int b)
            Regex("""^(?:void|int|long|double|float|bool|char\*?|string|String|auto|var)\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(([^)]*)\)$"""),
            // Go: func add(a int, b int) int
            Regex("""^func\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(([^)]*)\).*$"""),
            // Rust: fn add(a: i32, b: i32) -> i32
            Regex("""^fn\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(([^)]*)\).*$"""),
            // PHP/Lua: function add($a, $b) / local function add(a, b)
            Regex("""^(?:local\s+)?function\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(([^)]*)\)$"""),
            // Ruby: def add(a, b)
            Regex("""^def\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?:\(([^)]*)\))?$"""),
            // Perl: sub add
            Regex("""^sub\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?:\(([^)]*)\))?$"""),
            // R: name <- function(a, b)
            Regex("""^([A-Za-z_][A-Za-z0-9_]*)\s*<-\s*function\s*\(([^)]*)\)$""")
        )
        for (p in patterns) {
            val m = p.find(clean) ?: continue
            val fnName = m.groupValues[1]
            if (fnName in setOf("if", "for", "while", "switch")) continue
            val rawParams = m.groupValues.getOrNull(2).orEmpty()
            val params = rawParams.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { param ->
                    // Extract identifier from typed param like "int a", "a: i32", "a int", "$a"
                    val noColon = param.substringBefore(":").trim()
                    val lastTok = noColon.split(Regex("""\s+""")).let { toks ->
                        if (language == CodeLanguage.GO && toks.size >= 2) toks.first() else toks.last()
                    }
                    cleanVarName(lastTok.removePrefix("&").removePrefix("*"), language)
                }
            return fnName to params
        }
        return null
    }

    private fun extractHeaderCondition(afterKw: String): String {
        val t = afterKw.trim().removeSuffix("{").removeSuffix("then").removeSuffix("do").trim()
        return stripOuterParens(t)
    }

    private fun splitSemicolonStatements(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQ: Char? = null
        var esc = false
        for (c in line) {
            if (esc) { cur.append(c); esc = false; continue }
            if (c == '\\' && inQ != null) { cur.append(c); esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when {
                    inQ == null -> c
                    inQ == c -> null
                    else -> inQ
                }
                cur.append(c); continue
            }
            if (c == ';' && inQ == null) {
                if (cur.isNotBlank()) out.add(cur.toString().trim())
                cur.clear()
            } else {
                cur.append(c)
            }
        }
        if (cur.isNotBlank()) out.add(cur.toString().trim())
        return out
    }

    private fun stripDeclKeywords(lhs: String): String {
        var s = lhs.trim()
        val prefixes = listOf(
            "local ", "let mut ", "let ", "var ", "const ", "final ", "my ",
            "unsigned long ", "unsigned int ", "long long ", "std::string ",
            "int ", "long ", "double ", "float ", "bool ", "char ", "string ", "String ", "auto "
        )
        var changed = true
        while (changed) {
            changed = false
            for (p in prefixes) {
                if (s.startsWith(p)) {
                    s = s.removePrefix(p).trim()
                    changed = true
                }
            }
        }
        return s.removeSuffix("[]").trim()
    }

    private fun cleanVarName(raw: String, language: CodeLanguage): String {
        val s = raw.trim()
        return if (language == CodeLanguage.PHP || language == CodeLanguage.PERL) {
            s.removePrefix("$")
        } else {
            s
        }
    }

    private fun stripOuterParens(expr: String): String {
        var s = expr.trim()
        while (s.startsWith("(") && s.endsWith(")") && isBalancedPair(s, '(', ')')) {
            s = s.substring(1, s.length - 1).trim()
        }
        return s
    }

    private fun isBalancedPair(s: String, open: Char, close: Char): Boolean {
        var depth = 0
        var inQ: Char? = null
        var esc = false
        for (i in s.indices) {
            val c = s[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when {
                    inQ == null -> c
                    inQ == c -> null
                    else -> inQ
                }
                continue
            }
            if (inQ != null) continue
            if (c == open) depth++
            else if (c == close) {
                depth--
                if (depth == 0 && i < s.lastIndex) return false
            }
        }
        return depth == 0
    }

    private fun isSingleStringLiteral(expr: String): Boolean {
        val quote = expr.first()
        var esc = false
        for (i in 1 until expr.length - 1) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\') { esc = true; continue }
            if (c == quote) return false
        }
        return true
    }

    private fun findMatching(s: String, startIdx: Int, open: Char, close: Char): Int {
        var depth = 0
        for (i in startIdx until s.length) {
            if (s[i] == open) depth++
            else if (s[i] == close) {
                depth--
                if (depth == 0) return i
            }
        }
        return -1
    }

    private fun splitTopLevelArgs(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var paren = 0; var bracket = 0; var brace = 0
        var inQ: Char? = null; var esc = false
        for (c in text) {
            if (esc) { cur.append(c); esc = false; continue }
            if (c == '\\' && inQ != null) { cur.append(c); esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                cur.append(c); continue
            }
            if (inQ == null) {
                when (c) {
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                    ',' -> if (paren == 0 && bracket == 0 && brace == 0) {
                        out.add(cur.toString().trim())
                        cur.clear()
                        continue
                    }
                }
            }
            cur.append(c)
        }
        if (cur.isNotEmpty()) out.add(cur.toString().trim())
        return out
    }

    private fun splitStreamChain(text: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        var start = 0
        var inQ: Char? = null
        var esc = false
        while (i < text.length) {
            val c = text[i]
            if (esc) { esc = false; i++; continue }
            if (c == '\\' && inQ != null) { esc = true; i++; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                i++; continue
            }
            if (inQ == null && c == '<' && i + 1 < text.length && text[i + 1] == '<') {
                out.add(text.substring(start, i))
                i += 2
                start = i
                continue
            }
            i++
        }
        out.add(text.substring(start))
        return out
    }

    private fun findCallOpenParen(expr: String): Int {
        var inQ: Char? = null
        var esc = false
        for (i in expr.indices) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ == null && c == '(') {
                val prefix = expr.substring(0, i).trim()
                if (prefix.matches(Regex("""^[A-Za-z_][A-Za-z0-9_.:]*!?$"""))) {
                    return i
                }
                return -1
            }
        }
        return -1
    }

    private fun findAssignmentEquals(stmt: String): Int {
        var paren = 0; var bracket = 0
        var inQ: Char? = null; var esc = false
        for (i in stmt.indices) {
            val c = stmt[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ != null) continue
            when (c) {
                '(' -> paren++
                ')' -> paren--
                '[' -> bracket++
                ']' -> bracket--
                '=' -> if (paren == 0 && bracket == 0) {
                    val prev = stmt.getOrNull(i - 1)
                    val next = stmt.getOrNull(i + 1)
                    if (prev !in setOf('=', '!', '<', '>', '+', '-', '*', '/', '%', ':') && next != '=') {
                        return i
                    }
                }
            }
        }
        return -1
    }

    private fun findTopLevelToken(expr: String, token: String): Int = findTopLevelTokenFrom(expr, token, 0)

    private fun findTopLevelTokenFrom(expr: String, token: String, fromIndex: Int): Int {
        var paren = 0; var bracket = 0; var brace = 0
        var inQ: Char? = null; var esc = false
        for (i in expr.indices) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ != null) continue
            when (c) {
                '(' -> paren++
                ')' -> paren--
                '[' -> bracket++
                ']' -> bracket--
                '{' -> brace++
                '}' -> brace--
            }
            if (i >= fromIndex && paren == 0 && bracket == 0 && brace == 0 && expr.startsWith(token, i)) {
                return i
            }
        }
        return -1
    }

    private fun findTopLevelOperatorRightToLeft(expr: String, op: String): Int {
        var paren = 0; var bracket = 0; var brace = 0
        var inQ: Char? = null
        var lastFound = -1
        var i = 0
        while (i < expr.length) {
            val c = expr[i]
            if (c == '\\' && inQ != null) { i += 2; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                i++; continue
            }
            if (inQ == null) {
                when (c) {
                    '(' -> paren++; ')' -> paren--
                    '[' -> bracket++; ']' -> bracket--
                    '{' -> brace++; '}' -> brace--
                }
                if (paren == 0 && bracket == 0 && brace == 0 && expr.startsWith(op, i)) {
                    lastFound = i
                }
            }
            i++
        }
        return lastFound
    }

    private fun findTopLevelConcatDot(expr: String): Int {
        var paren = 0; var bracket = 0
        var inQ: Char? = null; var esc = false
        var lastFound = -1
        for (i in expr.indices) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ == null) {
                when (c) { '(' -> paren++; ')' -> paren--; '[' -> bracket++; ']' -> bracket-- }
                if (paren == 0 && bracket == 0 && c == '.') {
                    val prev = expr.getOrNull(i - 1)
                    val next = expr.getOrNull(i + 1)
                    if (prev != '.' && next != '.' && !(prev?.isDigit() == true && next?.isDigit() == true)) {
                        lastFound = i
                    }
                }
            }
        }
        return lastFound
    }

    private fun findTopLevelComparison(expr: String, op: String): Int {
        var paren = 0; var bracket = 0; var brace = 0
        var inQ: Char? = null; var esc = false
        for (i in expr.indices) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ != null) continue
            when (c) { '(' -> paren++; ')' -> paren--; '[' -> bracket++; ']' -> bracket--; '{' -> brace++; '}' -> brace-- }
            if (paren == 0 && bracket == 0 && brace == 0 && expr.startsWith(op, i)) {
                if (op == "<" && (expr.getOrNull(i + 1) == '=' || expr.getOrNull(i + 1) == '<' || expr.getOrNull(i - 1) == '<')) continue
                if (op == ">" && (expr.getOrNull(i + 1) == '=' || expr.getOrNull(i + 1) == '>' || expr.getOrNull(i - 1) == '>' || expr.getOrNull(i - 1) == '-')) continue
                if ((op == "=" || op == "==" || op == "!=") && expr.getOrNull(i + op.length) == '=') continue
                return i
            }
        }
        return -1
    }

    private fun findTopLevelAddSub(expr: String): Int {
        var paren = 0; var bracket = 0; var brace = 0
        var inQ: Char? = null; var esc = false
        var last = -1
        for (i in expr.indices) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ != null) continue
            when (c) { '(' -> paren++; ')' -> paren--; '[' -> bracket++; ']' -> bracket--; '{' -> brace++; '}' -> brace-- }
            if (paren == 0 && bracket == 0 && brace == 0 && (c == '+' || c == '-') && i > 0) {
                val prev = expr.substring(0, i).trimEnd().lastOrNull()
                if (prev != null && prev !in setOf('+', '-', '*', '/', '%', '=', '<', '>', '!', '&', '|', '(', '[', ',', ':')) {
                    last = i
                }
            }
        }
        return last
    }

    private fun findTopLevelMulDivMod(expr: String): Int {
        var paren = 0; var bracket = 0; var brace = 0
        var inQ: Char? = null; var esc = false
        var last = -1
        for (i in expr.indices) {
            val c = expr[i]
            if (esc) { esc = false; continue }
            if (c == '\\' && inQ != null) { esc = true; continue }
            if (c == '"' || c == '\'') {
                inQ = when { inQ == null -> c; inQ == c -> null; else -> inQ }
                continue
            }
            if (inQ != null) continue
            when (c) { '(' -> paren++; ')' -> paren--; '[' -> bracket++; ']' -> bracket--; '{' -> brace++; '}' -> brace-- }
            if (paren == 0 && bracket == 0 && brace == 0 && (c == '*' || c == '/' || c == '%') && i > 0) {
                last = i
            }
        }
        return last
    }

    private fun compareVals(l: PolyVal, r: PolyVal, op: String): Boolean {
        val cmp = when {
            l is PolyStr && r is PolyStr -> l.value.compareTo(r.value)
            l is PolyNull && r is PolyNull -> 0
            l is PolyNull || r is PolyNull -> if (op == "==" || op == "===") return false else if (op == "!=" || op == "!==") return true else 0
            else -> l.asDouble().compareTo(r.asDouble())
        }
        return when (op) {
            "==", "===" -> cmp == 0
            "!=", "!==" -> cmp != 0
            "<" -> cmp < 0
            "<=" -> cmp <= 0
            ">" -> cmp > 0
            ">=" -> cmp >= 0
            else -> false
        }
    }

    private fun decodeEscapes(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    '\'' -> sb.append('\'')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else {
                sb.append(s[i])
                i++
            }
        }
        return sb.toString()
    }
}
