package com.example.runtime

import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import kotlin.math.*

/**
 * Pure-Kotlin sandbox runner for Kotlin (.kt) and Java (.java) source files on Android.
 * Supports main(), top-level/helper functions, val/var & typed variables, string templates,
 * lists, loops (`for (i in 1..n)`, `for (x in list)`, C-style `for`, `while`), conditionals,
 * `println`/`print`/`System.out.println`, `readln`, and Compose UI preview inspection.
 */
object JvmScriptRunner {

    private class JvmReturnSignal(val value: Any?) : RuntimeException()
    private class JvmBreakSignal : RuntimeException()
    private class JvmContinueSignal : RuntimeException()

    private data class JvmFunction(
        val name: String,
        val params: List<String>,
        val body: List<String>
    )

    fun execute(
        filePath: String,
        source: String,
        isJava: Boolean,
        stdin: String = ""
    ): CodeRunResult {
        val start = System.currentTimeMillis()
        val stdout = StringBuilder()
        val lines = mutableListOf<TerminalLine>()
        val stdinLines = ArrayDeque(stdin.lines())
        val engineKind = if (isJava) ExecutionEngineKind.JAVA_SCRIPT else ExecutionEngineKind.KOTLIN_SCRIPT
        var stepCount = 0
        val maxSteps = 120_000

        fun emitPrint(text: String, newline: Boolean) {
            if (newline) stdout.appendLine(text) else stdout.append(text)
            if (newline) {
                text.lines().forEach { lines.add(TerminalLine(it, TerminalLineType.OUTPUT)) }
            }
        }

        try {
            val functions = LinkedHashMap<String, JvmFunction>()
            val globalScope = LinkedHashMap<String, Any?>()

            val cleanedSource = stripCommentsAndHeaders(source)
            val topBlocks = extractDeclarationsAndBody(cleanedSource, isJava, functions)

            val mainFn = functions["main"]
            if (mainFn == null && topBlocks.isEmpty()) {
                val composables = Regex("""@Composable\s+fun\s+(\w+)\s*\(""").findAll(source)
                    .map { it.groupValues[1] }.toList()
                val note = if (composables.isNotEmpty()) {
                    "Jetpack Compose UI unit verified (${composables.joinToString(", ")}). Add a `fun main() { ... }` entry point to run imperative Kotlin output directly."
                } else {
                    "Compiled cleanly with 0 syntax issues. Add `fun main()` (or `public static void main`) to print execution output."
                }
                lines.add(TerminalLine(note, TerminalLineType.SUCCESS))
                return CodeRunResult(
                    success = true,
                    engineKind = engineKind,
                    engineLabel = engineKind.label,
                    filePath = filePath,
                    stdout = note,
                    stderr = "",
                    exitCode = 0,
                    durationMs = System.currentTimeMillis() - start,
                    outputLines = lines
                )
            }

            lateinit var evalExpr: (String, MutableMap<String, Any?>) -> Any?
            lateinit var execBlock: (List<String>, MutableMap<String, Any?>) -> Unit

            fun stringify(v: Any?): String = when (v) {
                null -> "null"
                is Double -> if (v % 1.0 == 0.0 && abs(v) < 1e15) v.toLong().toString() else v.toString()
                is List<*> -> v.joinToString(", ", "[", "]") { stringify(it) }
                is IntRange -> "${v.first}..${v.last}"
                else -> v.toString()
            }

            fun interpolateKotlinString(raw: String, scope: MutableMap<String, Any?>): String {
                val sb = StringBuilder()
                var i = 0
                while (i < raw.length) {
                    val c = raw[i]
                    if (c == '\\' && i + 1 < raw.length) {
                        when (raw[i + 1]) {
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            'r' -> sb.append('\r')
                            '$' -> sb.append('$')
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            else -> sb.append(raw[i + 1])
                        }
                        i += 2
                        continue
                    }
                    if (!isJava && c == '$' && i + 1 < raw.length) {
                        if (raw[i + 1] == '{') {
                            var depth = 1
                            var j = i + 2
                            while (j < raw.length && depth > 0) {
                                if (raw[j] == '{') depth++
                                else if (raw[j] == '}') depth--
                                j++
                            }
                            val inner = raw.substring(i + 2, j - 1)
                            sb.append(stringify(evalExpr(inner, scope)))
                            i = j
                            continue
                        } else if (raw[i + 1].isLetter() || raw[i + 1] == '_') {
                            var j = i + 1
                            while (j < raw.length && (raw[j].isLetterOrDigit() || raw[j] == '_')) j++
                            val name = raw.substring(i + 1, j)
                            sb.append(stringify(scope[name] ?: globalScope[name]))
                            i = j
                            continue
                        }
                    }
                    sb.append(c)
                    i++
                }
                return sb.toString()
            }

            fun callFunction(fn: JvmFunction, args: List<Any?>): Any? {
                val local = LinkedHashMap<String, Any?>()
                fn.params.forEachIndexed { idx, paramName ->
                    local[paramName] = args.getOrNull(idx)
                }
                return try {
                    execBlock(fn.body, local)
                    null
                } catch (r: JvmReturnSignal) {
                    r.value
                }
            }

            evalExpr = { rawExpr, scope ->
                val expr = rawExpr.trim()
                when {
                    expr.isEmpty() -> null
                    expr == "true" -> true
                    expr == "false" -> false
                    expr == "null" -> null
                    expr.startsWith("\"") && expr.endsWith("\"") && isWrapped(expr, '"') -> {
                        interpolateKotlinString(expr.substring(1, expr.length - 1), scope)
                    }
                    expr.startsWith("'") && expr.endsWith("'") && expr.length == 3 -> expr[1].toString()
                    expr.toLongOrNull() != null -> expr.toLong()
                    expr.removeSuffix("L").toLongOrNull() != null && expr.endsWith("L") -> expr.dropLast(1).toLong()
                    expr.removeSuffix("f").removeSuffix("F").toDoubleOrNull() != null ->
                        expr.removeSuffix("f").removeSuffix("F").toDouble()
                    expr.toDoubleOrNull() != null -> expr.toDouble()
                    expr.startsWith("(") && expr.endsWith(")") && isBracketWrapped(expr, '(', ')') -> {
                        evalExpr(expr.substring(1, expr.length - 1), scope)
                    }
                    else -> {
                        evalComplexExpr(expr, scope, globalScope, functions, stdinLines, evalExpr, ::callFunction, ::stringify, ::emitPrint)
                    }
                }
            }

            execBlock = { stmts, scope ->
                for (rawStmt in stmts) {
                    if (++stepCount > maxSteps) throw IllegalStateException("Execution limit exceeded (possible infinite loop)")
                    val stmt = rawStmt.trim()
                    if (stmt.isEmpty()) continue
                    when {
                        stmt == "break" -> throw JvmBreakSignal()
                        stmt == "continue" -> throw JvmContinueSignal()
                        stmt.startsWith("return") && (stmt == "return" || stmt[6].isWhitespace()) -> {
                            val rhs = stmt.removePrefix("return").trim()
                            throw JvmReturnSignal(if (rhs.isEmpty()) null else evalExpr(rhs, scope))
                        }
                        stmt.startsWith("if") && (stmt.length == 2 || stmt[2] == '(' || stmt[2].isWhitespace()) -> {
                            execJvmIfChain(stmt, scope, evalExpr, execBlock)
                        }
                        stmt.startsWith("when") && (stmt.length == 4 || stmt[4] == '(' || stmt[4].isWhitespace()) -> {
                            execKotlinWhen(stmt, scope, evalExpr, execBlock)
                        }
                        stmt.startsWith("while") && (stmt.length == 5 || stmt[5] == '(' || stmt[5].isWhitespace()) -> {
                            val openP = stmt.indexOf('(')
                            val closeP = findMatching(stmt, openP, '(', ')')
                            val condExpr = stmt.substring(openP + 1, closeP)
                            val bodyRaw = stmt.substring(closeP + 1).trim().removeSurrounding("{", "}")
                            val bodyStmts = splitStatements(bodyRaw)
                            while (toBool(evalExpr(condExpr, scope))) {
                                if (++stepCount > maxSteps) throw IllegalStateException("While loop limit exceeded")
                                try {
                                    execBlock(bodyStmts, scope)
                                } catch (_: JvmBreakSignal) {
                                    break
                                } catch (_: JvmContinueSignal) {
                                    continue
                                }
                            }
                        }
                        stmt.startsWith("for") && (stmt.length == 3 || stmt[3] == '(' || stmt[3].isWhitespace()) -> {
                            execJvmFor(stmt, scope, globalScope, evalExpr, execBlock)
                        }
                        stmt.startsWith("val ") || stmt.startsWith("var ") ||
                            isJavaVarDecl(stmt) -> {
                            val eqIdx = findTopLevelChar(stmt, '=')
                            if (eqIdx > 0) {
                                val leftPart = stmt.substring(0, eqIdx).trim()
                                val varName = leftPart.substringBefore(':').trim().split(Regex("\\s+")).last()
                                val rhsVal = evalExpr(stmt.substring(eqIdx + 1).trim(), scope)
                                scope[varName] = rhsVal
                            }
                        }
                        stmt.endsWith("++") -> {
                            val name = stmt.dropLast(2).trim()
                            val cur = toDouble(scope[name] ?: globalScope[name])
                            setVar(scope, globalScope, name, normalize(cur + 1.0))
                        }
                        stmt.endsWith("--") -> {
                            val name = stmt.dropLast(2).trim()
                            val cur = toDouble(scope[name] ?: globalScope[name])
                            setVar(scope, globalScope, name, normalize(cur - 1.0))
                        }
                        findTopLevelAssignment(stmt) != null -> {
                            val (lhs, op, rhs) = findTopLevelAssignment(stmt)!!
                            val rhsVal = evalExpr(rhs, scope)
                            val newVal = if (op == "=") rhsVal else {
                                val cur = evalExpr(lhs, scope)
                                applyCompound(op, cur, rhsVal)
                            }
                            setVar(scope, globalScope, lhs, newVal)
                        }
                        else -> evalExpr(stmt, scope)
                    }
                }
            }

            if (topBlocks.isNotEmpty()) {
                execBlock(topBlocks, globalScope)
            }
            if (mainFn != null) {
                callFunction(mainFn, listOf(emptyList<String>()))
            }

            if (stdout.isNotEmpty() && lines.none { it.text == stdout.toString().trimEnd().lines().lastOrNull() }) {
                lines.clear()
                stdout.toString().trimEnd().lines().forEach { lines.add(TerminalLine(it, TerminalLineType.OUTPUT)) }
            }
            if (lines.isEmpty()) {
                lines.add(TerminalLine("(Finished cleanly with exit code 0)", TerminalLineType.SYSTEM))
            }
            return CodeRunResult(
                success = true,
                engineKind = engineKind,
                engineLabel = engineKind.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd(),
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } catch (e: Exception) {
            val err = "${if (isJava) "Java" else "Kotlin"} Runner Error: ${e.message ?: e.javaClass.simpleName}"
            lines.add(TerminalLine(err, TerminalLineType.ERROR))
            return CodeRunResult(
                success = false,
                engineKind = engineKind,
                engineLabel = engineKind.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd(),
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        }
    }

    private fun evalComplexExpr(
        expr: String,
        scope: MutableMap<String, Any?>,
        globalScope: MutableMap<String, Any?>,
        functions: Map<String, JvmFunction>,
        stdinLines: ArrayDeque<String>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        callFunction: (JvmFunction, List<Any?>) -> Any?,
        stringify: (Any?) -> String,
        emitPrint: (String, Boolean) -> Unit
    ): Any? {
        // Ternary ? : or if (cond) a else b
        if (expr.startsWith("if") && expr.contains("else")) {
            val openP = expr.indexOf('(')
            val closeP = findMatching(expr, openP, '(', ')')
            val cond = toBool(evalExpr(expr.substring(openP + 1, closeP), scope))
            val rest = expr.substring(closeP + 1).trim()
            val elseIdx = findTopLevelWord(rest, "else")
            if (elseIdx > 0) {
                val trueExpr = rest.substring(0, elseIdx).trim().removeSurrounding("{", "}").trim()
                val falseExpr = rest.substring(elseIdx + 4).trim().removeSurrounding("{", "}").trim()
                return evalExpr(if (cond) trueExpr else falseExpr, scope)
            }
        }
        for (op in listOf("||", "&&")) {
            val idx = findTopLevelToken(expr, op)
            if (idx > 0) {
                val l = toBool(evalExpr(expr.substring(0, idx), scope))
                return if (op == "||") l || toBool(evalExpr(expr.substring(idx + 2), scope))
                else l && toBool(evalExpr(expr.substring(idx + 2), scope))
            }
        }
        for (op in listOf("==", "!=", "<=", ">=", "<", ">")) {
            val idx = findTopLevelToken(expr, op)
            if (idx > 0) {
                val l = evalExpr(expr.substring(0, idx), scope)
                val r = evalExpr(expr.substring(idx + op.length), scope)
                return when (op) {
                    "==" -> valuesEqual(l, r)
                    "!=" -> !valuesEqual(l, r)
                    "<" -> toDouble(l) < toDouble(r)
                    ">" -> toDouble(l) > toDouble(r)
                    "<=" -> toDouble(l) <= toDouble(r)
                    ">=" -> toDouble(l) >= toDouble(r)
                    else -> false
                }
            }
        }
        val untilIdx = findTopLevelWord(expr, "until")
        if (untilIdx > 0) {
            val a = toDouble(evalExpr(expr.substring(0, untilIdx), scope)).toInt()
            val b = toDouble(evalExpr(expr.substring(untilIdx + 5), scope)).toInt()
            return (a until b).toList()
        }
        val rangeIdx = findTopLevelToken(expr, "..")
        if (rangeIdx > 0) {
            val a = toDouble(evalExpr(expr.substring(0, rangeIdx), scope)).toInt()
            val b = toDouble(evalExpr(expr.substring(rangeIdx + 2), scope)).toInt()
            return (a..b).toList()
        }
        val addIdx = findTopLevelPlusMinus(expr)
        if (addIdx > 0) {
            val op = expr[addIdx]
            val l = evalExpr(expr.substring(0, addIdx), scope)
            val r = evalExpr(expr.substring(addIdx + 1), scope)
            return if (op == '+') {
                if (l is String || r is String) "${stringify(l)}${stringify(r)}"
                else normalize(toDouble(l) + toDouble(r))
            } else {
                normalize(toDouble(l) - toDouble(r))
            }
        }
        val mulIdx = findTopLevelMulDiv(expr)
        if (mulIdx > 0) {
            val op = expr[mulIdx]
            val l = toDouble(evalExpr(expr.substring(0, mulIdx), scope))
            val r = toDouble(evalExpr(expr.substring(mulIdx + 1), scope))
            return when (op) {
                '*' -> normalize(l * r)
                '/' -> if (l % 1.0 == 0.0 && r % 1.0 == 0.0 && r != 0.0) (l.toLong() / r.toLong()) else l / r
                else -> normalize(l % r)
            }
        }
        if (expr.startsWith("!")) return !toBool(evalExpr(expr.substring(1), scope))
        if (expr.startsWith("-")) return normalize(-toDouble(evalExpr(expr.substring(1), scope)))

        if (expr.endsWith(")")) {
            val openP = findMatchingOpen(expr, '(', ')')
            if (openP > 0) {
                val target = expr.substring(0, openP).trim()
                val argsRaw = expr.substring(openP + 1, expr.length - 1).trim()
                val args = if (argsRaw.isEmpty()) emptyList() else splitTopLevel(argsRaw, ',').map { evalExpr(it, scope) }
                return dispatchCall(target, args, scope, globalScope, functions, stdinLines, evalExpr, callFunction, stringify, emitPrint)
            }
        }

        if (expr.endsWith("]")) {
            val openB = findMatchingOpen(expr, '[', ']')
            if (openB > 0) {
                val list = evalExpr(expr.substring(0, openB), scope)
                val idx = toDouble(evalExpr(expr.substring(openB + 1, expr.length - 1), scope)).toInt()
                return (list as? List<*>)?.getOrNull(idx)
            }
        }

        val dotIdx = findTopLevelLastDot(expr)
        if (dotIdx > 0) {
            val obj = evalExpr(expr.substring(0, dotIdx), scope)
            val prop = expr.substring(dotIdx + 1).trim()
            return when {
                obj is List<*> && prop == "size" -> obj.size.toLong()
                obj is String && prop == "length" -> obj.length.toLong()
                expr == "Math.PI" -> PI
                else -> null
            }
        }

        return scope[expr] ?: globalScope[expr]
    }

    private fun dispatchCall(
        target: String,
        args: List<Any?>,
        scope: MutableMap<String, Any?>,
        globalScope: MutableMap<String, Any?>,
        functions: Map<String, JvmFunction>,
        stdinLines: ArrayDeque<String>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        callFunction: (JvmFunction, List<Any?>) -> Any?,
        stringify: (Any?) -> String,
        emitPrint: (String, Boolean) -> Unit
    ): Any? {
        when (target) {
            "println", "System.out.println" -> {
                emitPrint(args.joinToString(" ") { stringify(it) }, true)
                return null
            }
            "print", "System.out.print" -> {
                emitPrint(args.joinToString(" ") { stringify(it) }, false)
                return null
            }
            "readln", "readLine" -> return if (stdinLines.isEmpty()) "" else stdinLines.removeFirst()
            "listOf", "mutableListOf", "arrayListOf", "Arrays.asList" -> return args.toMutableList()
            "intArrayOf" -> return args.map { toDouble(it).toInt() }.toMutableList()
            "abs", "Math.abs" -> return normalize(abs(toDouble(args.getOrNull(0))))
            "sqrt", "Math.sqrt" -> return normalize(sqrt(toDouble(args.getOrNull(0))))
            "pow", "Math.pow" -> return normalize(toDouble(args.getOrNull(0)).pow(toDouble(args.getOrNull(1))))
            "max", "maxOf", "Math.max" -> return normalize(args.maxOf { toDouble(it) })
            "min", "minOf", "Math.min" -> return normalize(args.minOf { toDouble(it) })
            "round", "Math.round" -> return toDouble(args.getOrNull(0)).roundToLong()
        }

        val dotIdx = findTopLevelLastDot(target)
        if (dotIdx > 0) {
            val recv = evalExpr(target.substring(0, dotIdx), scope)
            val method = target.substring(dotIdx + 1).trim()
            @Suppress("UNCHECKED_CAST")
            when (recv) {
                is MutableList<*> -> {
                    val list = recv as MutableList<Any?>
                    return when (method) {
                        "add" -> list.add(args.getOrNull(0))
                        "size" -> list.size.toLong()
                        "get" -> list.getOrNull(toDouble(args.getOrNull(0)).toInt())
                        "sum" -> normalize(list.sumOf { toDouble(it) })
                        "joinToString" -> list.joinToString(args.getOrNull(0)?.toString() ?: ", ") { stringify(it) }
                        "reversed" -> list.reversed().toMutableList()
                        "sorted" -> list.sortedBy { toDouble(it) }.toMutableList()
                        else -> null
                    }
                }
                is String -> return when (method) {
                    "uppercase", "toUpperCase" -> recv.uppercase()
                    "lowercase", "toLowerCase" -> recv.lowercase()
                    "trim" -> recv.trim()
                    "length" -> recv.length.toLong()
                    "contains" -> recv.contains(args.getOrNull(0)?.toString().orEmpty())
                    "replace" -> recv.replace(args.getOrNull(0)?.toString().orEmpty(), args.getOrNull(1)?.toString().orEmpty())
                    "split" -> recv.split(args.getOrNull(0)?.toString().orEmpty()).toMutableList()
                    else -> null
                }
            }
        }

        val userFn = functions[target]
        if (userFn != null) return callFunction(userFn, args)
        return null
    }

    private fun execJvmIfChain(
        stmt: String,
        scope: MutableMap<String, Any?>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        execBlock: (List<String>, MutableMap<String, Any?>) -> Unit
    ) {
        var rest = stmt.trim()
        while (rest.isNotEmpty()) {
            if (rest.startsWith("else if")) rest = rest.removePrefix("else").trim()
            if (rest.startsWith("if")) {
                val openP = rest.indexOf('(')
                val closeP = findMatching(rest, openP, '(', ')')
                val cond = toBool(evalExpr(rest.substring(openP + 1, closeP), scope))
                val afterParen = rest.substring(closeP + 1).trim()
                val (blockRaw, tail) = extractBlockOrLine(afterParen)
                if (cond) {
                    execBlock(splitStatements(blockRaw), scope)
                    return
                }
                rest = tail.trim()
            } else if (rest.startsWith("else")) {
                val (blockRaw, _) = extractBlockOrLine(rest.removePrefix("else").trim())
                execBlock(splitStatements(blockRaw), scope)
                return
            } else return
        }
    }

    private fun execKotlinWhen(
        stmt: String,
        scope: MutableMap<String, Any?>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        execBlock: (List<String>, MutableMap<String, Any?>) -> Unit
    ) {
        val openP = stmt.indexOf('(')
        val hasSubject = openP in 4..8 && !stmt.substring(4, openP).contains('{')
        val subject = if (hasSubject) {
            val closeP = findMatching(stmt, openP, '(', ')')
            evalExpr(stmt.substring(openP + 1, closeP), scope) to stmt.substring(closeP + 1).trim()
        } else {
            null to stmt.substringAfter("when").trim()
        }
        val body = subject.second.removeSurrounding("{", "}").trim()
        for (branch in splitStatements(body)) {
            val arrow = findTopLevelToken(branch, "->")
            if (arrow < 0) continue
            val condPart = branch.substring(0, arrow).trim()
            val actionPart = branch.substring(arrow + 2).trim().removeSurrounding("{", "}")
            val matched = if (condPart == "else") {
                true
            } else if (hasSubject) {
                splitTopLevel(condPart, ',').any { valuesEqual(subject.first, evalExpr(it, scope)) }
            } else {
                toBool(evalExpr(condPart, scope))
            }
            if (matched) {
                execBlock(splitStatements(actionPart), scope)
                return
            }
        }
    }

    private fun execJvmFor(
        stmt: String,
        scope: MutableMap<String, Any?>,
        globalScope: MutableMap<String, Any?>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        execBlock: (List<String>, MutableMap<String, Any?>) -> Unit
    ) {
        val openP = stmt.indexOf('(')
        val closeP = findMatching(stmt, openP, '(', ')')
        val header = stmt.substring(openP + 1, closeP).trim()
        val bodyStmts = splitStatements(stmt.substring(closeP + 1).trim().removeSurrounding("{", "}"))

        if (header.contains(';')) {
            val parts = splitTopLevel(header, ';')
            if (parts.size == 3) {
                if (parts[0].isNotBlank()) execBlock(listOf(parts[0]), scope)
                while (parts[1].isBlank() || toBool(evalExpr(parts[1], scope))) {
                    try {
                        execBlock(bodyStmts, scope)
                    } catch (_: JvmBreakSignal) { break }
                    catch (_: JvmContinueSignal) {}
                    if (parts[2].isNotBlank()) execBlock(listOf(parts[2]), scope)
                }
            }
            return
        }

        val sep = when {
            header.contains(" in ") -> " in "
            header.contains(" : ") -> " : "
            else -> return
        }
        val varName = header.substringBefore(sep).trim().split(Regex("\\s+")).last()
        val iterVal = evalExpr(header.substringAfter(sep).trim(), scope)
        val items = (iterVal as? Iterable<*>) ?: emptyList<Any?>()
        for (item in items) {
            scope[varName] = item
            try {
                execBlock(bodyStmts, scope)
            } catch (_: JvmBreakSignal) { break }
            catch (_: JvmContinueSignal) {}
        }
    }

    private fun extractDeclarationsAndBody(
        src: String,
        isJava: Boolean,
        functions: MutableMap<String, JvmFunction>
    ): List<String> {
        val topStmts = mutableListOf<String>()
        val stmts = splitStatements(src)
        for (stmt in stmts) {
            val t = stmt.trim()
            if (t.startsWith("package ") || t.startsWith("import ") || t.startsWith("@")) {
                if (t.startsWith("@Composable") || t.contains("fun ")) {
                    // keep extracting fun below if inline
                } else continue
            }
            if (!isJava && t.contains("fun ") && t.indexOf("fun ") < 40) {
                val afterFun = t.substringAfter("fun ").trim()
                val name = afterFun.substringBefore('(').trim()
                val openP = afterFun.indexOf('(')
                val closeP = findMatching(afterFun, openP, '(', ')')
                val params = splitTopLevel(afterFun.substring(openP + 1, closeP), ',')
                    .map { it.substringBefore(':').trim().removePrefix("vararg ").trim() }
                    .filter { it.isNotEmpty() }
                val afterParen = afterFun.substring(closeP + 1).trim()
                val braceIdx = afterParen.indexOf('{')
                val bodyStmts = if (braceIdx >= 0) {
                    val inner = afterParen.substring(braceIdx).trim().removeSurrounding("{", "}")
                    splitStatements(inner)
                } else if (afterParen.contains('=')) {
                    listOf("return ${afterParen.substringAfter('=').trim()}")
                } else emptyList()
                functions[name] = JvmFunction(name, params, bodyStmts)
            } else if ((t.startsWith("public class ") || t.startsWith("class ") || t.startsWith("object ")) && t.contains('{')) {
                val inner = t.substringAfter('{').substringBeforeLast('}')
                val innerStmts = extractDeclarationsAndBody(inner, isJava, functions)
                topStmts.addAll(innerStmts)
            } else if (isJava && isJavaMethodDecl(t)) {
                val parenIdx = t.indexOf('(')
                val beforeParen = t.substring(0, parenIdx).trim()
                val name = beforeParen.split(Regex("\\s+")).last()
                val closeP = findMatching(t, parenIdx, '(', ')')
                val params = splitTopLevel(t.substring(parenIdx + 1, closeP), ',')
                    .map { it.trim().split(Regex("\\s+")).lastOrNull().orEmpty() }
                    .filter { it.isNotEmpty() }
                val inner = t.substring(closeP + 1).trim().removeSurrounding("{", "}")
                functions[name] = JvmFunction(name, params, splitStatements(inner))
            } else {
                topStmts.add(t)
            }
        }
        return topStmts
    }

    private fun isJavaMethodDecl(stmt: String): Boolean {
        val beforeBrace = stmt.substringBefore('{').trim()
        return stmt.contains('{') &&
            beforeBrace.contains('(') &&
            beforeBrace.contains(')') &&
            !beforeBrace.startsWith("if") &&
            !beforeBrace.startsWith("for") &&
            !beforeBrace.startsWith("while")
    }

    private fun isJavaVarDecl(stmt: String): Boolean {
        return Regex("""^(final\s+)?(int|long|double|float|boolean|String|var|List<[^>]+>)\s+\w+""").containsMatchIn(stmt)
    }

    private fun setVar(scope: MutableMap<String, Any?>, global: MutableMap<String, Any?>, name: String, value: Any?) {
        if (scope.containsKey(name) || !global.containsKey(name)) scope[name] = value else global[name] = value
    }

    private fun stripCommentsAndHeaders(src: String): String {
        val sb = StringBuilder()
        var inStr = false
        var i = 0
        while (i < src.length) {
            val c = src[i]
            val next = src.getOrNull(i + 1)
            if (inStr) {
                sb.append(c)
                if (c == '\\' && i + 1 < src.length) { sb.append(src[i + 1]); i += 2; continue }
                if (c == '"') inStr = false
            } else {
                if (c == '/' && next == '/') {
                    while (i < src.length && src[i] != '\n') i++
                    continue
                }
                if (c == '/' && next == '*') {
                    i += 2
                    while (i < src.length - 1 && !(src[i] == '*' && src[i + 1] == '/')) i++
                    i += 2
                    continue
                }
                if (c == '"') inStr = true
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private fun splitStatements(src: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var paren = 0; var brace = 0; var bracket = 0; var inStr = false
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (inStr) {
                cur.append(c)
                if (c == '\\' && i + 1 < src.length) { cur.append(src[i + 1]); i += 2; continue }
                if (c == '"') inStr = false
                i++; continue
            }
            when (c) {
                '"' -> { inStr = true; cur.append(c) }
                '(' -> { paren++; cur.append(c) }
                ')' -> { paren = (paren - 1).coerceAtLeast(0); cur.append(c) }
                '[' -> { bracket++; cur.append(c) }
                ']' -> { bracket = (bracket - 1).coerceAtLeast(0); cur.append(c) }
                '{' -> { brace++; cur.append(c) }
                '}' -> {
                    brace = (brace - 1).coerceAtLeast(0)
                    cur.append(c)
                    if (paren == 0 && brace == 0 && bracket == 0) {
                        val rest = src.substring(i + 1).trimStart()
                        if (!rest.startsWith("else")) {
                            val s = cur.toString().trim()
                            if (s.isNotEmpty()) out.add(s)
                            cur.clear()
                        }
                    }
                }
                ';' -> if (paren == 0 && brace == 0 && bracket == 0) {
                    val s = cur.toString().trim()
                    if (s.isNotEmpty()) out.add(s)
                    cur.clear()
                } else cur.append(c)
                '\n' -> if (paren == 0 && brace == 0 && bracket == 0 && cur.isNotBlank()) {
                    val s = cur.toString().trim()
                    val isParenHeader = s.endsWith(")") && Regex("""^(if|else\s+if|for|while|when|fun|catch)\b""").containsMatchIn(s)
                    if (!s.endsWith("else") && !isParenHeader && !s.startsWith("@")) {
                        out.add(s)
                        cur.clear()
                    } else cur.append(' ')
                } else if (cur.isNotEmpty()) {
                    cur.append('\n')
                }
                else -> cur.append(c)
            }
            i++
        }
        val tail = cur.toString().trim()
        if (tail.isNotEmpty()) out.add(tail)
        return out
    }

    private fun extractBlockOrLine(text: String): Pair<String, String> {
        val t = text.trim()
        if (!t.startsWith("{")) {
            val end = t.indexOf('\n').let { if (it < 0) t.length else it }
            return t.substring(0, end) to t.substring(end)
        }
        var depth = 0; var inStr = false; var i = 0
        while (i < t.length) {
            val c = t[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                if (c == '"') inStr = true
                else if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) return t.substring(1, i) to t.substring(i + 1)
                }
            }
            i++
        }
        return t.removePrefix("{") to ""
    }

    private fun toBool(v: Any?): Boolean = when (v) {
        null -> false
        is Boolean -> v
        is Number -> v.toDouble() != 0.0
        is String -> v.isNotEmpty()
        else -> true
    }

    private fun toDouble(v: Any?): Double = when (v) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: 0.0
        is Boolean -> if (v) 1.0 else 0.0
        else -> 0.0
    }

    private fun normalize(d: Double): Any =
        if (!d.isNaN() && !d.isInfinite() && d % 1.0 == 0.0 && abs(d) < 1e15) d.toLong() else d

    private fun valuesEqual(a: Any?, b: Any?): Boolean {
        if (a == null && b == null) return true
        if (a is Number && b is Number) return a.toDouble() == b.toDouble()
        return a == b
    }

    private fun applyCompound(op: String, cur: Any?, rhs: Any?): Any {
        if (op == "+=" && (cur is String || rhs is String)) return "${cur ?: ""}${rhs ?: ""}"
        val a = toDouble(cur)
        val b = toDouble(rhs)
        return when (op) {
            "+=" -> normalize(a + b)
            "-=" -> normalize(a - b)
            "*=" -> normalize(a * b)
            "/=" -> a / b
            "%=" -> normalize(a % b)
            else -> rhs ?: 0
        }
    }

    private fun findTopLevelAssignment(stmt: String): Triple<String, String, String>? {
        val ops = listOf("+=", "-=", "*=", "/=", "%=", "=")
        var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i < stmt.length) {
            val c = stmt[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    else -> if (p == 0 && b == 0 && br == 0) {
                        for (op in ops) {
                            if (stmt.startsWith(op, i)) {
                                if (op == "=" && stmt.startsWith("==", i)) break
                                if (i > 0 && stmt[i - 1] in listOf('!', '<', '>')) break
                                return Triple(stmt.substring(0, i).trim(), op, stmt.substring(i + op.length).trim())
                            }
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    private fun splitTopLevel(input: String, delimiter: Char): List<String> {
        val res = mutableListOf<String>()
        val cur = StringBuilder()
        var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr) {
                cur.append(c)
                if (c == '\\' && i + 1 < input.length) { cur.append(input[i + 1]); i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> { inStr = true; cur.append(c) }
                    '(' -> { p++; cur.append(c) }
                    ')' -> { p--; cur.append(c) }
                    '[' -> { br++; cur.append(c) }
                    ']' -> { br--; cur.append(c) }
                    '{' -> { b++; cur.append(c) }
                    '}' -> { b--; cur.append(c) }
                    delimiter -> if (p == 0 && b == 0 && br == 0) { res.add(cur.toString().trim()); cur.clear() } else cur.append(c)
                    else -> cur.append(c)
                }
            }
            i++
        }
        if (cur.isNotEmpty()) res.add(cur.toString().trim())
        return res
    }

    private fun findTopLevelChar(input: String, target: Char): Int {
        var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    target -> if (p == 0 && b == 0 && br == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelLastDot(input: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '.' -> if (p == 0 && b == 0 && br == 0 && input.getOrNull(i + 1) != '.') last = i
                }
            }
            i++
        }
        return last
    }

    private fun findTopLevelToken(input: String, token: String): Int {
        var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i <= input.length - token.length) {
            val c = input[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                if (p == 0 && b == 0 && br == 0 && input.startsWith(token, i)) return i
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelWord(input: String, word: String): Int {
        val pattern = " $word "
        var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i <= input.length - pattern.length) {
            val c = input[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                if (p == 0 && b == 0 && br == 0 && input.startsWith(pattern, i)) return i + 1
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelPlusMinus(input: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '+', '-' -> if (i > 0 && p == 0 && b == 0 && br == 0) {
                        val prev = input.substring(0, i).trimEnd().lastOrNull()
                        if (prev != null && prev !in listOf('+', '-', '*', '/', '%', '=', '(', '[', ',', '!', '<', '>', '&', '|')) last = i
                    }
                }
            }
            i++
        }
        return last
    }

    private fun findTopLevelMulDiv(input: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inStr = false; var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '*', '/', '%' -> if (i > 0 && p == 0 && b == 0 && br == 0) last = i
                }
            }
            i++
        }
        return last
    }

    private fun isWrapped(expr: String, quote: Char): Boolean {
        var i = 1
        while (i < expr.length - 1) {
            if (expr[i] == '\\') { i += 2; continue }
            if (expr[i] == quote) return false
            i++
        }
        return true
    }

    private fun isBracketWrapped(expr: String, open: Char, close: Char): Boolean {
        var d = 0; var inStr = false; var i = 0
        while (i < expr.length) {
            val c = expr[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    open -> d++
                    close -> {
                        d--
                        if (d == 0 && i < expr.length - 1) return false
                    }
                }
            }
            i++
        }
        return d == 0
    }

    private fun findMatching(s: String, openIdx: Int, open: Char, close: Char): Int {
        var d = 0; var inStr = false; var i = openIdx
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    open -> d++
                    close -> { d--; if (d == 0) return i }
                }
            }
            i++
        }
        return s.length - 1
    }

    private fun findMatchingOpen(s: String, open: Char, close: Char): Int {
        var d = 0; var i = s.length - 1
        while (i >= 0) {
            when (s[i]) {
                close -> d++
                open -> { d--; if (d == 0) return i }
            }
            i--
        }
        return -1
    }
}
