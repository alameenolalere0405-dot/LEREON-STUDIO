package com.example.runtime

import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/**
 * Lightweight, zero-dependency JavaScript / TypeScript evaluator for headless terminal & console runs
 * (`node file.js`, `ts-node file.ts`, and IDE Run Console). Visual DOM/HTML runs use WebView.
 */
object JsEvaluator {

    private class JsReturnSignal(val value: Any?) : RuntimeException()
    private class JsBreakSignal : RuntimeException()
    private class JsContinueSignal : RuntimeException()
    private class JsFunction(
        val name: String,
        val params: List<String>,
        val body: List<String>,
        val closure: MutableMap<String, Any?>
    )

    fun execute(
        filePath: String,
        source: String,
        isTypeScript: Boolean = false
    ): CodeRunResult {
        val start = System.currentTimeMillis()
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val lines = mutableListOf<TerminalLine>()
        var stepCount = 0
        val maxSteps = 120_000

        fun emitOut(text: String, type: TerminalLineType = TerminalLineType.OUTPUT) {
            stdout.appendLine(text)
            text.lines().forEach { lines.add(TerminalLine(it, type)) }
        }

        fun emitErr(text: String) {
            stderr.appendLine(text)
            text.lines().forEach { lines.add(TerminalLine(it, TerminalLineType.ERROR)) }
        }

        try {
            val prepared = if (isTypeScript) stripTypeScriptAnnotations(source) else source
            val statements = parseJsStatements(prepared)
            val globalScope = mutableMapOf<String, Any?>()

            fun lookup(scope: MutableMap<String, Any?>, name: String): Any? {
                if (scope.containsKey(name)) return scope[name]
                if (globalScope.containsKey(name)) return globalScope[name]
                return when (name) {
                    "undefined" -> null
                    "null" -> null
                    "true" -> true
                    "false" -> false
                    else -> null
                }
            }

            fun assignVar(scope: MutableMap<String, Any?>, name: String, value: Any?, declareLocal: Boolean) {
                if (declareLocal || scope.containsKey(name) || !globalScope.containsKey(name)) {
                    scope[name] = value
                } else {
                    globalScope[name] = value
                }
            }

            lateinit var evalExpr: (String, MutableMap<String, Any?>) -> Any?
            lateinit var execBlock: (List<String>, MutableMap<String, Any?>) -> Unit

            fun callJsFunction(fn: JsFunction, args: List<Any?>): Any? {
                val local = HashMap(fn.closure)
                fn.params.forEachIndexed { idx, p ->
                    val cleanParam = p.substringBefore('=').trim()
                    if (idx < args.size) {
                        local[cleanParam] = args[idx]
                    } else if (p.contains('=')) {
                        local[cleanParam] = evalExpr(p.substringAfter('=').trim(), local)
                    } else {
                        local[cleanParam] = null
                    }
                }
                return try {
                    execBlock(fn.body, local)
                    null
                } catch (ret: JsReturnSignal) {
                    ret.value
                }
            }

            fun isTruthy(v: Any?): Boolean = when (v) {
                null -> false
                is Boolean -> v
                is Number -> v.toDouble() != 0.0 && !v.toDouble().isNaN()
                is String -> v.isNotEmpty()
                else -> true
            }

            fun jsStringify(v: Any?): String = when (v) {
                null -> "null"
                is Boolean -> v.toString()
                is Double -> if (v % 1.0 == 0.0 && abs(v) < 1e15) v.toLong().toString() else v.toString()
                is Int, is Long -> v.toString()
                is String -> v
                is List<*> -> "[ " + v.joinToString(", ") { item ->
                    if (item is String) "\"$item\"" else jsStringify(item)
                } + " ]"
                is Map<*, *> -> "{ " + v.entries.joinToString(", ") { (k, valItem) ->
                    "$k: ${if (valItem is String) "\"$valItem\"" else jsStringify(valItem)}"
                } + " }"
                is JsFunction -> "[Function: ${v.name.ifBlank { "anonymous" }}]"
                else -> v.toString()
            }

            fun evalTemplate(raw: String, scope: MutableMap<String, Any?>): String {
                val inner = raw.substring(1, raw.length - 1)
                val out = StringBuilder()
                var i = 0
                while (i < inner.length) {
                    if (inner[i] == '$' && i + 1 < inner.length && inner[i + 1] == '{') {
                        var depth = 1
                        var j = i + 2
                        while (j < inner.length && depth > 0) {
                            if (inner[j] == '{') depth++
                            else if (inner[j] == '}') depth--
                            j++
                        }
                        val expr = inner.substring(i + 2, j - 1)
                        out.append(jsStringify(evalExpr(expr, scope)))
                        i = j
                    } else {
                        out.append(inner[i])
                        i++
                    }
                }
                return out.toString()
            }

            evalExpr = { rawExpr, scope ->
                val expr = rawExpr.trim()
                if (expr.isEmpty()) null
                else if (expr == "true") true
                else if (expr == "false") false
                else if (expr == "null" || expr == "undefined") null
                else if ((expr.startsWith("\"") && expr.endsWith("\"") && isWrappedString(expr, '"')) ||
                    (expr.startsWith("'") && expr.endsWith("'") && isWrappedString(expr, '\''))
                ) {
                    unescapeString(expr.substring(1, expr.length - 1))
                } else if (expr.startsWith("`") && expr.endsWith("`") && isWrappedString(expr, '`')) {
                    evalTemplate(expr, scope)
                } else if (expr.startsWith("[") && expr.endsWith("]") && isWrappedBracket(expr, '[', ']')) {
                    val inner = expr.substring(1, expr.length - 1).trim()
                    if (inner.isEmpty()) mutableListOf<Any?>()
                    else splitTopLevel(inner, ',').map { evalExpr(it, scope) }.toMutableList()
                } else if (expr.startsWith("{") && expr.endsWith("}") && isWrappedBracket(expr, '{', '}')) {
                    val inner = expr.substring(1, expr.length - 1).trim()
                    val map = linkedMapOf<String, Any?>()
                    if (inner.isNotEmpty()) {
                        for (pair in splitTopLevel(inner, ',')) {
                            val idx = findTopLevelChar(pair, ':')
                            if (idx > 0) {
                                val k = pair.substring(0, idx).trim().removeSurrounding("\"").removeSurrounding("'")
                                val v = evalExpr(pair.substring(idx + 1), scope)
                                map[k] = v
                            } else {
                                val k = pair.trim()
                                map[k] = lookup(scope, k)
                            }
                        }
                    }
                    map
                } else if (expr.toLongOrNull() != null) {
                    expr.toLong()
                } else if (expr.toDoubleOrNull() != null) {
                    expr.toDouble()
                } else {
                    // Arrow function: (a, b) => expr  or x => expr
                    val arrowIdx = findTopLevelToken(expr, "=>")
                    if (arrowIdx > 0) {
                        val lhs = expr.substring(0, arrowIdx).trim()
                        val rhs = expr.substring(arrowIdx + 2).trim()
                        val params = lhs.removeSurrounding("(", ")")
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        val bodyStmts = if (rhs.startsWith("{") && rhs.endsWith("}")) {
                            parseJsStatements(rhs.substring(1, rhs.length - 1))
                        } else {
                            listOf("return $rhs")
                        }
                        JsFunction("arrow", params, bodyStmts, HashMap(scope))
                    } else {
                        // Ternary ?:
                        val qIdx = findTopLevelChar(expr, '?')
                        val cIdx = if (qIdx > 0) findTopLevelChar(expr, ':', qIdx + 1) else -1
                        if (qIdx > 0 && cIdx > qIdx) {
                            val cond = evalExpr(expr.substring(0, qIdx), scope)
                            if (isTruthy(cond)) evalExpr(expr.substring(qIdx + 1, cIdx), scope)
                            else evalExpr(expr.substring(cIdx + 1), scope)
                        } else {
                            evalBinaryOrCall(expr, scope, ::lookup, evalExpr, ::callJsFunction, ::isTruthy, ::jsStringify, ::emitOut, ::emitErr)
                        }
                    }
                }
            }

            execBlock = { stmts, scope ->
                var idx = 0
                while (idx < stmts.size) {
                    if (++stepCount > maxSteps) throw IllegalStateException("Execution limit exceeded (possible infinite loop)")
                    val stmt = stmts[idx].trim()
                    idx++
                    if (stmt.isEmpty() || stmt.startsWith("//")) continue

                    when {
                        stmt.startsWith("function ") -> {
                            val header = stmt.substringAfter("function ").trim()
                            val name = header.substringBefore('(').trim()
                            val parenEnd = findMatchingParen(header, header.indexOf('('))
                            val paramsRaw = header.substring(header.indexOf('(') + 1, parenEnd)
                            val params = splitTopLevel(paramsRaw, ',').map { it.trim() }.filter { it.isNotEmpty() }
                            val bodyRaw = header.substring(parenEnd + 1).trim().removeSurrounding("{", "}")
                            scope[name] = JsFunction(name, params, parseJsStatements(bodyRaw), HashMap(scope))
                        }
                        stmt.startsWith("return") && (stmt == "return" || stmt[6].isWhitespace()) -> {
                            val rhs = stmt.removePrefix("return").trim()
                            throw JsReturnSignal(if (rhs.isEmpty()) null else evalExpr(rhs, scope))
                        }
                        stmt == "break" -> throw JsBreakSignal()
                        stmt == "continue" -> throw JsContinueSignal()
                        stmt.startsWith("if") && (stmt.length == 2 || stmt[2] == '(' || stmt[2].isWhitespace()) -> {
                            execJsIfChain(stmt, scope, evalExpr, execBlock, ::isTruthy)
                        }
                        stmt.startsWith("while") && (stmt.length == 5 || stmt[5] == '(' || stmt[5].isWhitespace()) -> {
                            val openP = stmt.indexOf('(')
                            val closeP = findMatchingParen(stmt, openP)
                            val condExpr = stmt.substring(openP + 1, closeP)
                            val bodyRaw = stmt.substring(closeP + 1).trim().removeSurrounding("{", "}")
                            val bodyStmts = parseJsStatements(bodyRaw)
                            while (isTruthy(evalExpr(condExpr, scope))) {
                                if (++stepCount > maxSteps) throw IllegalStateException("While loop execution limit exceeded")
                                try {
                                    execBlock(bodyStmts, scope)
                                } catch (_: JsBreakSignal) {
                                    break
                                } catch (_: JsContinueSignal) {
                                    continue
                                }
                            }
                        }
                        stmt.startsWith("for") && (stmt.length == 3 || stmt[3] == '(' || stmt[3].isWhitespace()) -> {
                            execJsForLoop(stmt, scope, evalExpr, execBlock, ::isTruthy, ::assignVar)
                        }
                        stmt.startsWith("const ") || stmt.startsWith("let ") || stmt.startsWith("var ") -> {
                            val decl = stmt.substringAfter(' ').trim()
                            val eqIdx = findTopLevelChar(decl, '=')
                            if (eqIdx > 0) {
                                val varName = decl.substring(0, eqIdx).trim()
                                val valExpr = decl.substring(eqIdx + 1).trim()
                                assignVar(scope, varName, evalExpr(valExpr, scope), declareLocal = true)
                            } else {
                                assignVar(scope, decl.trim(), null, declareLocal = true)
                            }
                        }
                        stmt.endsWith("++") -> {
                            val name = stmt.dropLast(2).trim()
                            val cur = toDouble(lookup(scope, name))
                            assignVar(scope, name, normalizeNumber(cur + 1.0), false)
                        }
                        stmt.endsWith("--") -> {
                            val name = stmt.dropLast(2).trim()
                            val cur = toDouble(lookup(scope, name))
                            assignVar(scope, name, normalizeNumber(cur - 1.0), false)
                        }
                        findTopLevelAssignment(stmt) != null -> {
                            val (lhs, op, rhs) = findTopLevelAssignment(stmt)!!
                            val rhsVal = evalExpr(rhs, scope)
                            val newVal = if (op == "=") rhsVal else {
                                val cur = evalExpr(lhs, scope)
                                applyCompoundOp(op, cur, rhsVal)
                            }
                            if (lhs.contains('[') && lhs.endsWith(']')) {
                                val target = evalExpr(lhs.substringBeforeLast('['), scope)
                                val key = evalExpr(lhs.substringAfterLast('[').dropLast(1), scope)
                                @Suppress("UNCHECKED_CAST")
                                when (target) {
                                    is MutableList<*> -> {
                                        val i = toDouble(key).toInt()
                                        val mut = target as MutableList<Any?>
                                        if (i in mut.indices) mut[i] = newVal
                                    }
                                    is MutableMap<*, *> -> {
                                        (target as MutableMap<String, Any?>)[key.toString()] = newVal
                                    }
                                }
                            } else if (lhs.contains('.')) {
                                val obj = evalExpr(lhs.substringBeforeLast('.'), scope)
                                val prop = lhs.substringAfterLast('.').trim()
                                @Suppress("UNCHECKED_CAST")
                                (obj as? MutableMap<String, Any?>)?.set(prop, newVal)
                            } else {
                                assignVar(scope, lhs.trim(), newVal, false)
                            }
                        }
                        else -> {
                            evalExpr(stmt, scope)
                        }
                    }
                }
            }

            execBlock(statements, globalScope)

            val outStr = stdout.toString().trimEnd()
            val errStr = stderr.toString().trimEnd()
            if (outStr.isEmpty() && errStr.isEmpty()) {
                lines.add(TerminalLine("(Program exited with code 0, no output)", TerminalLineType.SYSTEM))
            }
            return CodeRunResult(
                success = errStr.isEmpty(),
                engineKind = ExecutionEngineKind.JAVASCRIPT_SANDBOX,
                engineLabel = if (isTypeScript) "TypeScript / JS Engine" else ExecutionEngineKind.JAVASCRIPT_SANDBOX.label,
                filePath = filePath,
                stdout = outStr,
                stderr = errStr,
                exitCode = if (errStr.isEmpty()) 0 else 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } catch (e: Exception) {
            val err = "JS Runtime Error: ${e.message ?: e.javaClass.simpleName}"
            lines.add(TerminalLine(err, TerminalLineType.ERROR))
            return CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.JAVASCRIPT_SANDBOX,
                engineLabel = if (isTypeScript) "TypeScript / JS Engine" else ExecutionEngineKind.JAVASCRIPT_SANDBOX.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd(),
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        }
    }

    private fun execJsIfChain(
        stmt: String,
        scope: MutableMap<String, Any?>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        execBlock: (List<String>, MutableMap<String, Any?>) -> Unit,
        isTruthy: (Any?) -> Boolean
    ) {
        var rest = stmt.trim()
        while (rest.isNotEmpty()) {
            if (rest.startsWith("else if")) {
                rest = rest.removePrefix("else").trim()
            }
            if (rest.startsWith("if")) {
                val openP = rest.indexOf('(')
                val closeP = findMatchingParen(rest, openP)
                val cond = evalExpr(rest.substring(openP + 1, closeP), scope)
                val afterParen = rest.substring(closeP + 1).trim()
                val (blockRaw, tail) = extractBraceOrStatement(afterParen)
                if (isTruthy(cond)) {
                    execBlock(parseJsStatements(blockRaw), scope)
                    return
                }
                rest = tail.trim()
            } else if (rest.startsWith("else")) {
                val afterElse = rest.removePrefix("else").trim()
                val (blockRaw, _) = extractBraceOrStatement(afterElse)
                execBlock(parseJsStatements(blockRaw), scope)
                return
            } else {
                return
            }
        }
    }

    private fun execJsForLoop(
        stmt: String,
        scope: MutableMap<String, Any?>,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        execBlock: (List<String>, MutableMap<String, Any?>) -> Unit,
        isTruthy: (Any?) -> Boolean,
        assignVar: (MutableMap<String, Any?>, String, Any?, Boolean) -> Unit
    ) {
        val openP = stmt.indexOf('(')
        val closeP = findMatchingParen(stmt, openP)
        val header = stmt.substring(openP + 1, closeP).trim()
        val bodyRaw = stmt.substring(closeP + 1).trim().removeSurrounding("{", "}")
        val bodyStmts = parseJsStatements(bodyRaw)

        if (header.contains(" of ")) {
            val left = header.substringBefore(" of ").removePrefix("const ").removePrefix("let ").removePrefix("var ").trim()
            val iterable = evalExpr(header.substringAfter(" of ").trim(), scope)
            val items: Iterable<Any?> = when (iterable) {
                is Iterable<*> -> iterable
                is String -> iterable.map { it.toString() }
                else -> emptyList()
            }
            for (item in items) {
                assignVar(scope, left, item, true)
                try {
                    execBlock(bodyStmts, scope)
                } catch (_: JsBreakSignal) {
                    break
                } catch (_: JsContinueSignal) {
                    continue
                }
            }
        } else {
            val parts = splitTopLevel(header, ';')
            if (parts.size == 3) {
                if (parts[0].isNotBlank()) execBlock(listOf(parts[0]), scope)
                while (parts[1].isBlank() || isTruthy(evalExpr(parts[1], scope))) {
                    try {
                        execBlock(bodyStmts, scope)
                    } catch (_: JsBreakSignal) {
                        break
                    } catch (_: JsContinueSignal) {
                        // proceed to increment
                    }
                    if (parts[2].isNotBlank()) execBlock(listOf(parts[2]), scope)
                }
            }
        }
    }

    private fun evalBinaryOrCall(
        expr: String,
        scope: MutableMap<String, Any?>,
        lookup: (MutableMap<String, Any?>, String) -> Any?,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        callJsFunction: (JsFunction, List<Any?>) -> Any?,
        isTruthy: (Any?) -> Boolean,
        jsStringify: (Any?) -> String,
        emitOut: (String, TerminalLineType) -> Unit,
        emitErr: (String) -> Unit
    ): Any? {
        if (expr.startsWith("(") && expr.endsWith(")") && isWrappedBracket(expr, '(', ')')) {
            return evalExpr(expr.substring(1, expr.length - 1), scope)
        }
        for (op in listOf("||", "&&")) {
            val idx = findTopLevelToken(expr, op)
            if (idx > 0) {
                val left = evalExpr(expr.substring(0, idx), scope)
                return if (op == "||") {
                    if (isTruthy(left)) left else evalExpr(expr.substring(idx + 2), scope)
                } else {
                    if (!isTruthy(left)) left else evalExpr(expr.substring(idx + 2), scope)
                }
            }
        }
        for (op in listOf("===", "!==", "==", "!=", "<=", ">=", "<", ">")) {
            val idx = findTopLevelToken(expr, op)
            if (idx > 0) {
                val l = evalExpr(expr.substring(0, idx), scope)
                val r = evalExpr(expr.substring(idx + op.length), scope)
                return when (op) {
                    "===", "==" -> valuesEqual(l, r)
                    "!==", "!=" -> !valuesEqual(l, r)
                    "<" -> toDouble(l) < toDouble(r)
                    ">" -> toDouble(l) > toDouble(r)
                    "<=" -> toDouble(l) <= toDouble(r)
                    ">=" -> toDouble(l) >= toDouble(r)
                    else -> false
                }
            }
        }
        val addIdx = findTopLevelLastBinaryPlusMinus(expr)
        if (addIdx > 0) {
            val op = expr[addIdx]
            val l = evalExpr(expr.substring(0, addIdx), scope)
            val r = evalExpr(expr.substring(addIdx + 1), scope)
            return if (op == '+') {
                if (l is String || r is String) "${jsStringify(l)}${jsStringify(r)}"
                else normalizeNumber(toDouble(l) + toDouble(r))
            } else {
                normalizeNumber(toDouble(l) - toDouble(r))
            }
        }
        val mulIdx = findTopLevelLastMulDiv(expr)
        if (mulIdx > 0) {
            val op = expr[mulIdx]
            val l = toDouble(evalExpr(expr.substring(0, mulIdx), scope))
            val r = toDouble(evalExpr(expr.substring(mulIdx + 1), scope))
            return when (op) {
                '*' -> normalizeNumber(l * r)
                '/' -> l / r
                else -> normalizeNumber(l % r)
            }
        }
        if (expr.startsWith("!")) return !isTruthy(evalExpr(expr.substring(1), scope))
        if (expr.startsWith("-")) return normalizeNumber(-toDouble(evalExpr(expr.substring(1), scope)))
        if (expr.startsWith("typeof ")) {
            return when (evalExpr(expr.removePrefix("typeof "), scope)) {
                null -> "undefined"
                is Boolean -> "boolean"
                is Number -> "number"
                is String -> "string"
                is JsFunction -> "function"
                else -> "object"
            }
        }

        // Function / method call
        if (expr.endsWith(")")) {
            val openP = findMatchingOpenParenFromEnd(expr)
            if (openP > 0) {
                val target = expr.substring(0, openP).trim()
                val argsRaw = expr.substring(openP + 1, expr.length - 1).trim()
                val args = if (argsRaw.isEmpty()) emptyList() else splitTopLevel(argsRaw, ',').map { evalExpr(it, scope) }
                return dispatchJsCall(target, args, scope, lookup, evalExpr, callJsFunction, isTruthy, jsStringify, emitOut, emitErr)
            }
        }

        // Subscript
        if (expr.endsWith("]")) {
            val openB = findMatchingOpenBracketFromEnd(expr)
            if (openB > 0) {
                val target = evalExpr(expr.substring(0, openB), scope)
                val key = evalExpr(expr.substring(openB + 1, expr.length - 1), scope)
                return when (target) {
                    is List<*> -> target.getOrNull(toDouble(key).toInt())
                    is Map<*, *> -> target[key.toString()]
                    is String -> target.getOrNull(toDouble(key).toInt())?.toString()
                    else -> null
                }
            }
        }

        // Property access
        val dotIdx = findTopLevelCharFromEnd(expr, '.')
        if (dotIdx > 0) {
            val leftName = expr.substring(0, dotIdx).trim()
            val prop = expr.substring(dotIdx + 1).trim()
            if (leftName == "Math") {
                return when (prop) {
                    "PI" -> PI
                    "E" -> E
                    else -> null
                }
            }
            val obj = evalExpr(leftName, scope)
            return when {
                obj is List<*> && prop == "length" -> obj.size.toLong()
                obj is String && prop == "length" -> obj.length.toLong()
                obj is Map<*, *> -> obj[prop]
                else -> null
            }
        }

        return lookup(scope, expr)
    }

    @Suppress("UNCHECKED_CAST")
    private fun dispatchJsCall(
        target: String,
        args: List<Any?>,
        scope: MutableMap<String, Any?>,
        lookup: (MutableMap<String, Any?>, String) -> Any?,
        evalExpr: (String, MutableMap<String, Any?>) -> Any?,
        callJsFunction: (JsFunction, List<Any?>) -> Any?,
        isTruthy: (Any?) -> Boolean,
        jsStringify: (Any?) -> String,
        emitOut: (String, TerminalLineType) -> Unit,
        emitErr: (String) -> Unit
    ): Any? {
        val dotIdx = findTopLevelCharFromEnd(target, '.')
        if (dotIdx > 0) {
            val recvRaw = target.substring(0, dotIdx).trim()
            val method = target.substring(dotIdx + 1).trim()
            when (recvRaw) {
                "console" -> {
                    val line = args.joinToString(" ") { jsStringify(it) }
                    when (method) {
                        "error" -> emitErr(line)
                        "warn" -> emitOut("[WARN] $line", TerminalLineType.SYSTEM)
                        else -> emitOut(line, TerminalLineType.OUTPUT)
                    }
                    return null
                }
                "Math" -> {
                    val a = toDouble(args.getOrNull(0))
                    val b = toDouble(args.getOrNull(1))
                    return when (method) {
                        "abs" -> normalizeNumber(abs(a))
                        "sqrt" -> normalizeNumber(sqrt(a))
                        "pow" -> normalizeNumber(a.pow(b))
                        "floor" -> floor(a).toLong()
                        "ceil" -> ceil(a).toLong()
                        "round" -> a.roundToLong()
                        "max" -> normalizeNumber(args.maxOf { toDouble(it) })
                        "min" -> normalizeNumber(args.minOf { toDouble(it) })
                        "random" -> Math.random()
                        "sin" -> sin(a)
                        "cos" -> cos(a)
                        "tan" -> tan(a)
                        "log" -> ln(a)
                        else -> null
                    }
                }
                "JSON" -> {
                    return when (method) {
                        "stringify" -> toJsonText(args.getOrNull(0))
                        "parse" -> parseJsonValue(args.getOrNull(0)?.toString().orEmpty())
                        else -> null
                    }
                }
            }
            val recv = evalExpr(recvRaw, scope)
            when (recv) {
                is MutableList<*> -> {
                    val list = recv as MutableList<Any?>
                    return when (method) {
                        "push" -> {
                            args.forEach { list.add(it) }
                            list.size.toLong()
                        }
                        "pop" -> if (list.isEmpty()) null else list.removeAt(list.lastIndex)
                        "join" -> list.joinToString(args.getOrNull(0)?.toString() ?: ",") { jsStringify(it) }
                        "map" -> {
                            val fn = args.getOrNull(0) as? JsFunction ?: return list
                            list.mapIndexed { idx, item -> callJsFunction(fn, listOf(item, idx.toLong())) }.toMutableList()
                        }
                        "filter" -> {
                            val fn = args.getOrNull(0) as? JsFunction ?: return list
                            list.filterIndexed { idx, item -> isTruthy(callJsFunction(fn, listOf(item, idx.toLong()))) }.toMutableList()
                        }
                        "forEach" -> {
                            val fn = args.getOrNull(0) as? JsFunction ?: return null
                            list.forEachIndexed { idx, item -> callJsFunction(fn, listOf(item, idx.toLong())) }
                            null
                        }
                        "reduce" -> {
                            val fn = args.getOrNull(0) as? JsFunction ?: return null
                            var acc = if (args.size > 1) args[1] else list.firstOrNull()
                            val startIdx = if (args.size > 1) 0 else 1
                            for (i in startIdx until list.size) {
                                acc = callJsFunction(fn, listOf(acc, list[i]))
                            }
                            acc
                        }
                        "includes" -> list.any { valuesEqual(it, args.getOrNull(0)) }
                        "reverse" -> list.apply { reverse() }
                        "slice" -> {
                            val s = toDouble(args.getOrNull(0) ?: 0).toInt().coerceIn(0, list.size)
                            val e = if (args.size > 1) toDouble(args[1]).toInt().coerceIn(s, list.size) else list.size
                            list.subList(s, e).toMutableList()
                        }
                        else -> null
                    }
                }
                is String -> {
                    return when (method) {
                        "toUpperCase" -> recv.uppercase()
                        "toLowerCase" -> recv.lowercase()
                        "trim" -> recv.trim()
                        "split" -> recv.split(args.getOrNull(0)?.toString() ?: "").toMutableList()
                        "includes" -> recv.contains(args.getOrNull(0)?.toString().orEmpty())
                        "replace" -> recv.replaceFirst(args.getOrNull(0)?.toString().orEmpty(), args.getOrNull(1)?.toString().orEmpty())
                        "slice", "substring" -> {
                            val s = toDouble(args.getOrNull(0) ?: 0).toInt().coerceIn(0, recv.length)
                            val e = if (args.size > 1) toDouble(args[1]).toInt().coerceIn(s, recv.length) else recv.length
                            recv.substring(s, e)
                        }
                        else -> null
                    }
                }
            }
        }

        return when (target) {
            "Number" -> normalizeNumber(toDouble(args.getOrNull(0)))
            "String" -> jsStringify(args.getOrNull(0))
            "Boolean" -> isTruthy(args.getOrNull(0))
            "parseInt" -> args.getOrNull(0)?.toString()?.trim()?.toLongOrNull() ?: 0L
            "parseFloat" -> args.getOrNull(0)?.toString()?.trim()?.toDoubleOrNull() ?: Double.NaN
            "Array" -> args.toMutableList()
            else -> {
                val fn = lookup(scope, target) as? JsFunction
                if (fn != null) callJsFunction(fn, args) else null
            }
        }
    }

    private fun toJsonText(v: Any?): String = when (v) {
        null -> "null"
        is String -> JSONObject.quote(v)
        is Number, is Boolean -> v.toString()
        is List<*> -> JSONArray(v).toString()
        is Map<*, *> -> JSONObject(v.mapKeys { it.key.toString() }).toString()
        else -> JSONObject.quote(v.toString())
    }

    private fun parseJsonValue(raw: String): Any? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("{") -> jsonToMap(JSONObject(trimmed))
            trimmed.startsWith("[") -> jsonToList(JSONArray(trimmed))
            else -> trimmed.removeSurrounding("\"")
        }
    }

    private fun jsonToMap(obj: JSONObject): MutableMap<String, Any?> {
        val map = linkedMapOf<String, Any?>()
        obj.keys().forEach { k ->
            map[k] = unwrapJson(obj.opt(k))
        }
        return map
    }

    private fun jsonToList(arr: JSONArray): MutableList<Any?> {
        return (0 until arr.length()).map { unwrapJson(arr.opt(it)) }.toMutableList()
    }

    private fun unwrapJson(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> jsonToMap(v)
        is JSONArray -> jsonToList(v)
        is Int -> v.toLong()
        else -> v
    }

    private fun stripTypeScriptAnnotations(src: String): String {
        val lines = src.lines()
        val out = StringBuilder()
        var skippingBlock = 0
        for (line in lines) {
            val trimmed = line.trim()
            if (skippingBlock > 0) {
                skippingBlock += trimmed.count { it == '{' } - trimmed.count { it == '}' }
                continue
            }
            if (trimmed.startsWith("interface ") || trimmed.startsWith("type ") || trimmed.startsWith("export type ")) {
                if (trimmed.contains("{")) {
                    skippingBlock = trimmed.count { it == '{' } - trimmed.count { it == '}' }
                }
                continue
            }
            val cleaned = line
                .replace(Regex("""\b(const|let|var)\s+(\w+)\s*:\s*[^=;]+=""")) { m ->
                    "${m.groupValues[1]} ${m.groupValues[2]} ="
                }
                .replace(Regex("""\)\s*:\s*[A-Za-z0-9_<>\[\]\|\s]+\s*\{"""), ") {")
                .replace(Regex("""(\w+)\s*:\s*(string|number|boolean|any|void|unknown)\b""")) { m ->
                    m.groupValues[1]
                }
            out.appendLine(cleaned)
        }
        return out.toString()
    }

    private fun parseJsStatements(src: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var paren = 0
        var brace = 0
        var bracket = 0
        var inStr: Char? = null
        var i = 0
        while (i < src.length) {
            val c = src[i]
            val next = src.getOrNull(i + 1)
            if (inStr == null && c == '/' && next == '/') {
                while (i < src.length && src[i] != '\n') i++
                if (cur.isNotBlank() && paren == 0 && brace == 0 && bracket == 0) {
                    val t = cur.toString().trim()
                    if (!t.endsWith("else")) {
                        out.add(t)
                        cur.clear()
                    }
                }
                continue
            }
            if (inStr == null && c == '/' && next == '*') {
                i += 2
                while (i < src.length - 1 && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
                continue
            }
            if (inStr != null) {
                cur.append(c)
                if (c == '\\' && i + 1 < src.length) {
                    cur.append(src[i + 1])
                    i += 2
                    continue
                }
                if (c == inStr) inStr = null
                i++
                continue
            }
            if (c == '"' || c == '\'' || c == '`') {
                inStr = c
                cur.append(c)
                i++
                continue
            }
            when (c) {
                '(' -> paren++
                ')' -> paren = (paren - 1).coerceAtLeast(0)
                '[' -> bracket++
                ']' -> bracket = (bracket - 1).coerceAtLeast(0)
                '{' -> brace++
                '}' -> {
                    brace = (brace - 1).coerceAtLeast(0)
                    cur.append(c)
                    if (paren == 0 && brace == 0 && bracket == 0) {
                        val remaining = src.substring(i + 1).trimStart()
                        if (!remaining.startsWith("else")) {
                            val s = cur.toString().trim()
                            if (s.isNotEmpty()) out.add(s)
                            cur.clear()
                        }
                    }
                    i++
                    continue
                }
                ';' -> if (paren == 0 && brace == 0 && bracket == 0) {
                    val s = cur.toString().trim()
                    if (s.isNotEmpty()) out.add(s)
                    cur.clear()
                    i++
                    continue
                }
                '\n' -> if (paren == 0 && brace == 0 && bracket == 0 && cur.isNotBlank()) {
                    val soFar = cur.toString().trim()
                    if (!soFar.endsWith("else") && !soFar.endsWith(")") && !soFar.endsWith("{")) {
                        out.add(soFar)
                        cur.clear()
                        i++
                        continue
                    }
                }
            }
            cur.append(c)
            i++
        }
        val tail = cur.toString().trim()
        if (tail.isNotEmpty()) out.add(tail)
        return out
    }

    private fun extractBraceOrStatement(text: String): Pair<String, String> {
        val t = text.trim()
        if (!t.startsWith("{")) {
            val endIdx = t.indexOf('\n').let { if (it < 0) t.length else it }
            return t.substring(0, endIdx) to t.substring(endIdx)
        }
        var depth = 0
        var inStr: Char? = null
        var i = 0
        while (i < t.length) {
            val c = t[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                if (c == '"' || c == '\'' || c == '`') inStr = c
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

    private fun valuesEqual(a: Any?, b: Any?): Boolean {
        if (a == null && b == null) return true
        if (a is Number && b is Number) return a.toDouble() == b.toDouble()
        return a == b
    }

    private fun toDouble(v: Any?): Double = when (v) {
        is Number -> v.toDouble()
        is Boolean -> if (v) 1.0 else 0.0
        is String -> v.toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    private fun normalizeNumber(d: Double): Any {
        return if (!d.isNaN() && !d.isInfinite() && d % 1.0 == 0.0 && abs(d) < 1e15) d.toLong() else d
    }

    private fun applyCompoundOp(op: String, cur: Any?, rhs: Any?): Any {
        if (op == "+=" && (cur is String || rhs is String)) return "${cur ?: ""}${rhs ?: ""}"
        val a = toDouble(cur)
        val b = toDouble(rhs)
        return when (op) {
            "+=" -> normalizeNumber(a + b)
            "-=" -> normalizeNumber(a - b)
            "*=" -> normalizeNumber(a * b)
            "/=" -> a / b
            "%=" -> normalizeNumber(a % b)
            else -> rhs ?: 0
        }
    }

    private fun findTopLevelAssignment(stmt: String): Triple<String, String, String>? {
        val ops = listOf("+=", "-=", "*=", "/=", "%=", "=")
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = 0
        while (i < stmt.length) {
            val c = stmt[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                    else -> if (paren == 0 && brace == 0 && bracket == 0) {
                        for (op in ops) {
                            if (stmt.startsWith(op, i)) {
                                if (op == "=" && (stmt.startsWith("==", i) || stmt.startsWith("=>", i))) break
                                if (i > 0 && stmt[i - 1] in listOf('!', '<', '>')) break
                                return Triple(
                                    stmt.substring(0, i).trim(),
                                    op,
                                    stmt.substring(i + op.length).trim()
                                )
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
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr != null) {
                cur.append(c)
                if (c == '\\' && i + 1 < input.length) { cur.append(input[i + 1]); i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> { inStr = c; cur.append(c) }
                    '(' -> { paren++; cur.append(c) }
                    ')' -> { paren--; cur.append(c) }
                    '[' -> { bracket++; cur.append(c) }
                    ']' -> { bracket--; cur.append(c) }
                    '{' -> { brace++; cur.append(c) }
                    '}' -> { brace--; cur.append(c) }
                    delimiter -> if (paren == 0 && brace == 0 && bracket == 0) {
                        res.add(cur.toString().trim())
                        cur.clear()
                    } else cur.append(c)
                    else -> cur.append(c)
                }
            }
            i++
        }
        if (cur.isNotEmpty()) res.add(cur.toString().trim())
        return res
    }

    private fun findTopLevelChar(input: String, target: Char, startIndex: Int = 0): Int {
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = startIndex
        while (i < input.length) {
            val c = input[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                    target -> if (paren == 0 && brace == 0 && bracket == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelCharFromEnd(input: String, target: Char): Int {
        var last = -1
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                    target -> if (paren == 0 && brace == 0 && bracket == 0) last = i
                }
            }
            i++
        }
        return last
    }

    private fun findTopLevelToken(input: String, token: String): Int {
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = 0
        while (i <= input.length - token.length) {
            val c = input[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                if (paren == 0 && brace == 0 && bracket == 0 && input.startsWith(token, i)) return i
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelLastBinaryPlusMinus(input: String): Int {
        var last = -1
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                    '+', '-' -> if (i > 0 && paren == 0 && brace == 0 && bracket == 0) {
                        val prev = input.substring(0, i).trimEnd().lastOrNull()
                        if (prev != null && prev !in listOf('+', '-', '*', '/', '%', '=', '(', '[', ',', '!', '<', '>', '&', '|', ':')) {
                            last = i
                        }
                    }
                }
            }
            i++
        }
        return last
    }

    private fun findTopLevelLastMulDiv(input: String): Int {
        var last = -1
        var paren = 0; var brace = 0; var bracket = 0; var inStr: Char? = null
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> bracket++
                    ']' -> bracket--
                    '{' -> brace++
                    '}' -> brace--
                    '*', '/', '%' -> if (i > 0 && paren == 0 && brace == 0 && bracket == 0) last = i
                }
            }
            i++
        }
        return last
    }

    private fun isWrappedString(expr: String, quote: Char): Boolean {
        var i = 1
        while (i < expr.length - 1) {
            if (expr[i] == '\\') { i += 2; continue }
            if (expr[i] == quote) return false
            i++
        }
        return true
    }

    private fun isWrappedBracket(expr: String, open: Char, close: Char): Boolean {
        var depth = 0
        var inStr: Char? = null
        var i = 0
        while (i < expr.length) {
            val c = expr[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0 && i < expr.length - 1) return false
                    }
                }
            }
            i++
        }
        return depth == 0
    }

    private fun findMatchingParen(s: String, openIdx: Int): Int {
        var depth = 0
        var inStr: Char? = null
        var i = openIdx
        while (i < s.length) {
            val c = s[i]
            if (inStr != null) {
                if (c == '\\') { i += 2; continue }
                if (c == inStr) inStr = null
            } else {
                when (c) {
                    '"', '\'', '`' -> inStr = c
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return s.length - 1
    }

    private fun findMatchingOpenParenFromEnd(s: String): Int {
        var depth = 0
        var i = s.length - 1
        while (i >= 0) {
            when (s[i]) {
                ')' -> depth++
                '(' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i--
        }
        return -1
    }

    private fun findMatchingOpenBracketFromEnd(s: String): Int {
        var depth = 0
        var i = s.length - 1
        while (i >= 0) {
            when (s[i]) {
                ']' -> depth++
                '[' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i--
        }
        return -1
    }

    private fun unescapeString(raw: String): String {
        return raw.replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\r", "\r")
            .replace("\\\"", "\"")
            .replace("\\'", "'")
            .replace("\\\\", "\\")
    }
}
