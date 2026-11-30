package com.example.runtime

import com.example.data.local.FileEntity
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import java.util.Locale
import kotlin.math.*

/**
 * Pure-Kotlin Python 3 Interpreter for on-device execution inside Lereon Studio.
 * Zero native CPython/NDK dependencies; works offline across phones, tablets, and Robolectric tests.
 */
object PythonInterpreter {

    internal class PyEnv(val parent: PyEnv? = null) {
        val vars = LinkedHashMap<String, PyValue>()

        fun get(name: String): PyValue? = vars[name] ?: parent?.get(name)

        fun set(name: String, value: PyValue) {
            vars[name] = value
        }

        fun delete(name: String) {
            if (vars.containsKey(name)) vars.remove(name) else parent?.delete(name)
        }
    }

    internal data class PyStmt(
        val line: Int,
        val indent: Int,
        val text: String,
        val body: List<PyStmt> = emptyList(),
        val branches: List<Pair<String, List<PyStmt>>> = emptyList(),
        val elseBody: List<PyStmt> = emptyList(),
        val finallyBody: List<PyStmt> = emptyList()
    )

    private class ReturnSignal(val value: PyValue) : RuntimeException()
    private class BreakSignal : RuntimeException()
    private class ContinueSignal : RuntimeException()
    private class RaisedSignal(val exc: PyExceptionValue, val line: Int) : RuntimeException(exc.pyStr())

    fun execute(
        filePath: String,
        source: String,
        stdin: String = "",
        workspaceFiles: List<FileEntity> = emptyList()
    ): CodeRunResult {
        val start = System.currentTimeMillis()
        val stdout = StringBuilder()
        val lines = mutableListOf<TerminalLine>()
        val stdinQueue = ArrayDeque(stdin.lines().let { if (stdin.isEmpty()) emptyList() else it })
        val virtualFiles = LinkedHashMap<String, String>()
        workspaceFiles.filter { !it.isFolder }.forEach { virtualFiles[it.path] = it.content }

        var stepCount = 0
        val maxSteps = 250_000
        var recursionDepth = 0
        val maxRecursion = 140

        val rootEnv = PyEnv()

        fun emitOut(text: String, end: String = "\n") {
            stdout.append(text).append(end)
            val display = if (end == "\n") text else "$text$end"
            if (display.isNotEmpty() || end == "\n") {
                display.lines().forEach { lines.add(TerminalLine(it, TerminalLineType.OUTPUT)) }
            }
        }

        lateinit var evalExpr: (String, PyEnv, Int) -> PyValue
        lateinit var invokeCallable: (PyValue, List<PyValue>, Map<String, PyValue>, Int) -> PyValue
        lateinit var execBlock: (List<PyStmt>, PyEnv) -> Unit

        fun toIterList(v: PyValue, line: Int): List<PyValue> = when (v) {
            is PyList -> v.items.toList()
            is PyTuple -> v.items
            is PyRange -> v.toSequence().toList()
            is PyStr -> v.value.map { PyStr(it.toString()) }
            is PyDict -> v.map.keys.map { PyDict.keyToPy(it) }
            is PySet -> v.items.map { PyDict.keyToPy(it) }
            else -> throw PyRuntimeException("TypeError", "'${v.pyStr()}' object is not iterable", line)
        }

        fun toNum(v: PyValue, line: Int): Double = when (v) {
            is PyInt -> v.value.toDouble()
            is PyFloat -> v.value
            is PyBool -> if (v.value) 1.0 else 0.0
            else -> throw PyRuntimeException("TypeError", "Expected number, got ${v.pyStr()}", line)
        }

        fun valuesEqual(a: PyValue, b: PyValue): Boolean = when {
            a === PyNone && b === PyNone -> true
            a is PyBool && b is PyBool -> a.value == b.value
            a is PyBool && b is PyInt -> (if (a.value) 1L else 0L) == b.value
            a is PyInt && b is PyBool -> a.value == (if (b.value) 1L else 0L)
            a is PyInt && b is PyInt -> a.value == b.value
            (a is PyInt || a is PyFloat) && (b is PyInt || b is PyFloat) ->
                toNum(a, 0) == toNum(b, 0)
            a is PyStr && b is PyStr -> a.value == b.value
            a is PyList && b is PyList -> a.items.size == b.items.size && a.items.indices.all { valuesEqual(a.items[it], b.items[it]) }
            a is PyTuple && b is PyTuple -> a.items.size == b.items.size && a.items.indices.all { valuesEqual(a.items[it], b.items[it]) }
            else -> a == b
        }

        fun compareNumsOrStrings(a: PyValue, b: PyValue, line: Int): Int {
            if (a is PyStr && b is PyStr) return a.value.compareTo(b.value)
            if ((a is PyInt || a is PyFloat || a is PyBool) && (b is PyInt || b is PyFloat || b is PyBool)) {
                return toNum(a, line).compareTo(toNum(b, line))
            }
            if (a is PyTuple && b is PyTuple) {
                for (i in 0 until minOf(a.items.size, b.items.size)) {
                    val c = compareNumsOrStrings(a.items[i], b.items[i], line)
                    if (c != 0) return c
                }
                return a.items.size.compareTo(b.items.size)
            }
            throw PyRuntimeException("TypeError", "'<' not supported between instances", line)
        }

        fun containsValue(container: PyValue, target: PyValue, line: Int): Boolean = when (container) {
            is PyStr -> container.value.contains(target.pyStr())
            is PyList -> container.items.any { valuesEqual(it, target) }
            is PyTuple -> container.items.any { valuesEqual(it, target) }
            is PyDict -> container.map.containsKey(PyDict.pyToKey(target))
            is PySet -> container.items.contains(PyDict.pyToKey(target))
            is PyRange -> toIterList(container, line).any { valuesEqual(it, target) }
            else -> throw PyRuntimeException("TypeError", "argument is not iterable", line)
        }

        fun registerBuiltins(env: PyEnv) {
            env.set("None", PyNone)
            env.set("True", PyBool(true))
            env.set("False", PyBool(false))
            env.set("__name__", PyStr("__main__"))
            env.set("print", PyBuiltin("print") { pos, kw ->
                val sep = kw["sep"]?.pyStr() ?: " "
                val end = kw["end"]?.pyStr() ?: "\n"
                emitOut(pos.joinToString(sep) { item ->
                    if (item is PyInstance) {
                        val strFn = item.klass.lookup("__str__") ?: item.fields["__str__"]
                        if (strFn != null) invokeCallable(strFn, listOf(item), emptyMap(), 0).pyStr() else item.pyStr()
                    } else item.pyStr()
                }, end)
                PyNone
            })
            env.set("input", PyBuiltin("input") { pos, _ ->
                if (pos.isNotEmpty()) emitOut(pos[0].pyStr(), end = "")
                PyStr(if (stdinQueue.isNotEmpty()) stdinQueue.removeFirst() else "")
            })
            env.set("len", PyBuiltin("len") { pos, _ ->
                val v = pos[0]
                val sz = when (v) {
                    is PyStr -> v.value.length
                    is PyList -> v.items.size
                    is PyTuple -> v.items.size
                    is PyDict -> v.map.size
                    is PySet -> v.items.size
                    is PyRange -> v.toSequence().count()
                    is PyInstance -> {
                        val lenFn = v.klass.lookup("__len__")
                        if (lenFn != null) return@PyBuiltin invokeCallable(lenFn, listOf(v), emptyMap(), 0)
                        throw PyRuntimeException("TypeError", "object has no len()")
                    }
                    else -> throw PyRuntimeException("TypeError", "object has no len()")
                }
                PyInt(sz.toLong())
            })
            env.set("range", PyBuiltin("range") { pos, _ ->
                when (pos.size) {
                    1 -> PyRange(0L, toNum(pos[0], 0).toLong(), 1L)
                    2 -> PyRange(toNum(pos[0], 0).toLong(), toNum(pos[1], 0).toLong(), 1L)
                    3 -> {
                        val step = toNum(pos[2], 0).toLong()
                        if (step == 0L) throw PyRuntimeException("ValueError", "range() arg 3 must not be zero")
                        PyRange(toNum(pos[0], 0).toLong(), toNum(pos[1], 0).toLong(), step)
                    }
                    else -> throw PyRuntimeException("TypeError", "range expected 1 to 3 arguments")
                }
            })
            env.set("enumerate", PyBuiltin("enumerate") { pos, _ ->
                val startIdx = if (pos.size >= 2) toNum(pos[1], 0).toLong() else 0L
                val list: MutableList<PyValue> = toIterList(pos[0], 0).mapIndexed { i, item ->
                    PyTuple(listOf(PyInt(startIdx + i), item))
                }.toMutableList()
                PyList(list)
            })
            env.set("zip", PyBuiltin("zip") { pos, _ ->
                val lists = pos.map { toIterList(it, 0) }
                val minLen = lists.minOfOrNull { it.size } ?: 0
                PyList((0 until minLen).map { i -> PyTuple(lists.map { it[i] }) }.toMutableList())
            })
            env.set("map", PyBuiltin("map") { pos, _ ->
                val fn = pos[0]
                val items = toIterList(pos[1], 0)
                PyList(items.map { invokeCallable(fn, listOf(it), emptyMap(), 0) }.toMutableList())
            })
            env.set("filter", PyBuiltin("filter") { pos, _ ->
                val fn = pos[0]
                val items = toIterList(pos[1], 0)
                PyList(items.filter { item ->
                    if (fn === PyNone) item.asBool() else invokeCallable(fn, listOf(item), emptyMap(), 0).asBool()
                }.toMutableList())
            })
            env.set("sorted", PyBuiltin("sorted") { pos, kw ->
                val items = toIterList(pos[0], 0).toMutableList()
                val keyFn = kw["key"]
                val rev = kw["reverse"]?.asBool() == true
                items.sortWith { a, b ->
                    val ka = if (keyFn != null) invokeCallable(keyFn, listOf(a), emptyMap(), 0) else a
                    val kb = if (keyFn != null) invokeCallable(keyFn, listOf(b), emptyMap(), 0) else b
                    compareNumsOrStrings(ka, kb, 0)
                }
                if (rev) items.reverse()
                PyList(items)
            })
            env.set("reversed", PyBuiltin("reversed") { pos, _ ->
                PyList(toIterList(pos[0], 0).reversed().toMutableList())
            })
            env.set("sum", PyBuiltin("sum") { pos, _ ->
                val items = toIterList(pos[0], 0)
                var hasFloat = pos.getOrNull(1) is PyFloat
                var acc = pos.getOrNull(1)?.let { toNum(it, 0) } ?: 0.0
                for (item in items) {
                    if (item is PyFloat) hasFloat = true
                    acc += toNum(item, 0)
                }
                if (hasFloat) PyFloat(acc) else PyInt(acc.toLong())
            })
            env.set("min", PyBuiltin("min") { pos, _ ->
                val items = if (pos.size == 1) toIterList(pos[0], 0) else pos
                items.minWithOrNull { a, b -> compareNumsOrStrings(a, b, 0) }
                    ?: throw PyRuntimeException("ValueError", "min() arg is an empty sequence")
            })
            env.set("max", PyBuiltin("max") { pos, _ ->
                val items = if (pos.size == 1) toIterList(pos[0], 0) else pos
                items.maxWithOrNull { a, b -> compareNumsOrStrings(a, b, 0) }
                    ?: throw PyRuntimeException("ValueError", "max() arg is an empty sequence")
            })
            env.set("abs", PyBuiltin("abs") { pos, _ ->
                when (val v = pos[0]) {
                    is PyInt -> PyInt(abs(v.value))
                    is PyFloat -> PyFloat(abs(v.value))
                    else -> PyInt(abs(toNum(v, 0).toLong()))
                }
            })
            env.set("round", PyBuiltin("round") { pos, _ ->
                val d = toNum(pos[0], 0)
                val digits = (pos.getOrNull(1) as? PyInt)?.value?.toInt()
                if (digits == null) PyInt(d.roundToLong())
                else {
                    val factor = 10.0.pow(digits)
                    PyFloat((d * factor).roundToLong() / factor)
                }
            })
            env.set("pow", PyBuiltin("pow") { pos, _ ->
                val a = pos[0]; val b = pos[1]
                if (a is PyInt && b is PyInt && b.value >= 0) {
                    val res = a.value.toDouble().pow(b.value.toDouble()).toLong()
                    if (pos.size >= 3) PyInt(res % toNum(pos[2], 0).toLong()) else PyInt(res)
                } else {
                    PyFloat(toNum(a, 0).pow(toNum(b, 0)))
                }
            })
            env.set("divmod", PyBuiltin("divmod") { pos, _ ->
                val a = toNum(pos[0], 0).toLong(); val b = toNum(pos[1], 0).toLong()
                PyTuple(listOf(PyInt(Math.floorDiv(a, b)), PyInt(Math.floorMod(a, b))))
            })
            env.set("any", PyBuiltin("any") { pos, _ -> PyBool(toIterList(pos[0], 0).any { it.asBool() }) })
            env.set("all", PyBuiltin("all") { pos, _ -> PyBool(toIterList(pos[0], 0).all { it.asBool() }) })
            env.set("int", PyBuiltin("int") { pos, _ ->
                when (val v = pos.getOrNull(0) ?: PyInt(0L)) {
                    is PyInt -> v
                    is PyFloat -> PyInt(v.value.toLong())
                    is PyBool -> PyInt(if (v.value) 1L else 0L)
                    is PyStr -> {
                        val base = (pos.getOrNull(1) as? PyInt)?.value?.toInt() ?: 10
                        val parsed = v.value.trim().toLongOrNull(base)
                            ?: throw PyRuntimeException("ValueError", "invalid literal for int(): '${v.value}'")
                        PyInt(parsed)
                    }
                    else -> throw PyRuntimeException("TypeError", "int() argument must be string or number")
                }
            })
            env.set("float", PyBuiltin("float") { pos, _ ->
                when (val v = pos.getOrNull(0) ?: PyFloat(0.0)) {
                    is PyFloat -> v
                    is PyInt -> PyFloat(v.value.toDouble())
                    is PyBool -> PyFloat(if (v.value) 1.0 else 0.0)
                    is PyStr -> PyFloat(v.value.trim().toDoubleOrNull()
                        ?: throw PyRuntimeException("ValueError", "could not convert string to float: '${v.value}'"))
                    else -> throw PyRuntimeException("TypeError", "float() argument invalid")
                }
            })
            env.set("str", PyBuiltin("str") { pos, _ -> PyStr(pos.getOrNull(0)?.pyStr() ?: "") })
            env.set("bool", PyBuiltin("bool") { pos, _ -> PyBool(pos.getOrNull(0)?.asBool() == true) })
            env.set("list", PyBuiltin("list") { pos, _ ->
                if (pos.isEmpty()) PyList() else PyList(toIterList(pos[0], 0).toMutableList())
            })
            env.set("tuple", PyBuiltin("tuple") { pos, _ ->
                if (pos.isEmpty()) PyTuple(emptyList()) else PyTuple(toIterList(pos[0], 0))
            })
            env.set("set", PyBuiltin("set") { pos, _ ->
                val s = PySet()
                if (pos.isNotEmpty()) toIterList(pos[0], 0).forEach { s.items.add(PyDict.pyToKey(it)) }
                s
            })
            env.set("dict", PyBuiltin("dict") { pos, kw ->
                val d = PyDict()
                if (pos.isNotEmpty() && pos[0] is PyDict) {
                    d.map.putAll((pos[0] as PyDict).map)
                }
                kw.forEach { (k, v) -> d.map[PyDict.pyToKey(PyStr(k))] = v }
                d
            })
            env.set("chr", PyBuiltin("chr") { pos, _ -> PyStr(toNum(pos[0], 0).toInt().toChar().toString()) })
            env.set("ord", PyBuiltin("ord") { pos, _ -> PyInt(pos[0].pyStr()[0].code.toLong()) })
            env.set("hex", PyBuiltin("hex") { pos, _ -> PyStr("0x" + toNum(pos[0], 0).toLong().toString(16)) })
            env.set("bin", PyBuiltin("bin") { pos, _ -> PyStr("0b" + toNum(pos[0], 0).toLong().toString(2)) })
            env.set("oct", PyBuiltin("oct") { pos, _ -> PyStr("0o" + toNum(pos[0], 0).toLong().toString(8)) })
            env.set("repr", PyBuiltin("repr") { pos, _ -> PyStr(pos[0].pyRepr()) })
            env.set("type", PyBuiltin("type") { pos, _ ->
                val t = when (val v = pos[0]) {
                    PyNone -> "NoneType"
                    is PyBool -> "bool"
                    is PyInt -> "int"
                    is PyFloat -> "float"
                    is PyStr -> "str"
                    is PyList -> "list"
                    is PyTuple -> "tuple"
                    is PyDict -> "dict"
                    is PySet -> "set"
                    is PyInstance -> v.klass.name
                    else -> "object"
                }
                PyStr("<class '$t'>")
            })
            env.set("isinstance", PyBuiltin("isinstance") { pos, _ ->
                val obj = pos[0]; val target = pos[1]
                val ok = when (target) {
                    is PyClass -> obj is PyInstance && isSubclass(obj.klass, target)
                    else -> {
                        val tStr = target.pyStr()
                        (tStr.contains("int") && obj is PyInt) ||
                            (tStr.contains("float") && obj is PyFloat) ||
                            (tStr.contains("str") && obj is PyStr) ||
                            (tStr.contains("list") && obj is PyList) ||
                            (tStr.contains("dict") && obj is PyDict) ||
                            (tStr.contains("bool") && obj is PyBool)
                    }
                }
                PyBool(ok)
            })
            env.set("hasattr", PyBuiltin("hasattr") { pos, _ ->
                val obj = pos[0]; val attr = pos[1].pyStr()
                val has = when (obj) {
                    is PyInstance -> obj.fields.containsKey(attr) || obj.klass.lookup(attr) != null
                    is PyModule -> obj.attrs.containsKey(attr)
                    else -> false
                }
                PyBool(has)
            })
            env.set("getattr", PyBuiltin("getattr") { pos, _ ->
                val obj = pos[0]; val attr = pos[1].pyStr()
                val v = when (obj) {
                    is PyInstance -> obj.fields[attr] ?: obj.klass.lookup(attr)
                    is PyModule -> obj.attrs[attr]
                    else -> null
                }
                v ?: pos.getOrNull(2) ?: throw PyRuntimeException("AttributeError", "has no attribute '$attr'")
            })
            env.set("setattr", PyBuiltin("setattr") { pos, _ ->
                val obj = pos[0] as? PyInstance ?: throw PyRuntimeException("TypeError", "object does not support setattr")
                obj.fields[pos[1].pyStr()] = pos[2]
                PyNone
            })
            env.set("callable", PyBuiltin("callable") { pos, _ ->
                PyBool(pos[0] is PyFunction || pos[0] is PyBuiltin || pos[0] is PyClass || pos[0] is PyBoundMethod)
            })
            env.set("open", PyBuiltin("open") { pos, _ ->
                val path = pos[0].pyStr()
                val mode = pos.getOrNull(1)?.pyStr() ?: "r"
                val contentBuf = StringBuilder(if (mode.contains("a")) virtualFiles[path] ?: "" else if (mode.contains("w")) "" else virtualFiles[path] ?: "")
                val cls = PyClass("TextIOWrapper", emptyList(), mutableMapOf())
                val inst = PyInstance(cls)
                inst.fields["read"] = PyBuiltin("read") { _, _ -> PyStr(contentBuf.toString()) }
                inst.fields["readlines"] = PyBuiltin("readlines") { _, _ ->
                    PyList(contentBuf.toString().lines().map { PyStr(it) }.toMutableList())
                }
                inst.fields["write"] = PyBuiltin("write") { p, _ ->
                    val s = p[0].pyStr()
                    contentBuf.append(s)
                    virtualFiles[path] = contentBuf.toString()
                    PyInt(s.length.toLong())
                }
                inst.fields["close"] = PyBuiltin("close") { _, _ -> PyNone }
                inst.fields["__enter__"] = PyBuiltin("__enter__") { _, _ -> inst }
                inst.fields["__exit__"] = PyBuiltin("__exit__") { _, _ -> PyNone }
                inst
            })
            listOf("Exception", "ValueError", "TypeError", "KeyError", "IndexError", "ZeroDivisionError", "RuntimeError").forEach { name ->
                env.set(name, PyBuiltin(name) { pos, _ ->
                    PyExceptionValue(name, pos.firstOrNull()?.pyStr().orEmpty())
                })
            }
        }

        fun resolveMethodCall(
            recv: PyValue,
            method: String,
            posArgs: List<PyValue>,
            kwArgs: Map<String, PyValue>,
            line: Int
        ): PyValue {
            when (recv) {
                is PyStr -> return callStringMethod(recv.value, method, posArgs, line)
                is PyList -> return callListMethod(recv, method, posArgs, kwArgs, invokeCallable, ::compareNumsOrStrings, line)
                is PyDict -> return callDictMethod(recv, method, posArgs, line)
                is PySet -> return callSetMethod(recv, method, posArgs, line)
                is PyModule -> {
                    val target = recv.attrs[method]
                        ?: throw PyRuntimeException("AttributeError", "module '${recv.name}' has no attribute '$method'", line)
                    return invokeCallable(target, posArgs, kwArgs, line)
                }
                is PyInstance -> {
                    val fieldCallable = recv.fields[method]
                    if (fieldCallable != null) {
                        val effectiveArgs = if (fieldCallable is PyFunction) listOf(recv) + posArgs else posArgs
                        return invokeCallable(fieldCallable, effectiveArgs, kwArgs, line)
                    }
                    val clsMethod = recv.klass.lookup(method)
                        ?: throw PyRuntimeException("AttributeError", "'${recv.klass.name}' object has no attribute '$method'", line)
                    val bound = if (clsMethod is PyFunction) listOf(recv) + posArgs else posArgs
                    return invokeCallable(clsMethod, bound, kwArgs, line)
                }
                is PySuperProxy -> {
                    for (base in recv.currentClass.bases) {
                        val m = base.lookup(method)
                        if (m != null) {
                            return invokeCallable(m, listOf(recv.instance) + posArgs, kwArgs, line)
                        }
                    }
                    throw PyRuntimeException("AttributeError", "super has no attribute '$method'", line)
                }
                is PyClass -> {
                    val clsAttr = recv.lookup(method)
                        ?: throw PyRuntimeException("AttributeError", "type object '${recv.name}' has no attribute '$method'", line)
                    return invokeCallable(clsAttr, posArgs, kwArgs, line)
                }
                else -> throw PyRuntimeException("AttributeError", "object has no method '$method'", line)
            }
        }

        invokeCallable = { target, pos, kw, line ->
            when (target) {
                is PyBuiltin -> target.fn(pos, kw)
                is PyBoundMethod -> {
                    val args = if (target.function is PyFunction) listOf(target.instance) + pos else pos
                    invokeCallable(target.function, args, kw, line)
                }
                is PyFunction -> {
                    if (++recursionDepth > maxRecursion) {
                        throw PyRuntimeException("RecursionError", "maximum recursion depth exceeded", line)
                    }
                    try {
                        val local = PyEnv(target.closure)
                        bindParameters(target.params, pos, kw, local, target.closure, evalExpr, line)
                        if (target.isLambda && target.lambdaExpr != null) {
                            evalExpr(target.lambdaExpr, local, line)
                        } else {
                            try {
                                execBlock(target.body, local)
                                PyNone
                            } catch (ret: ReturnSignal) {
                                ret.value
                            }
                        }
                    } finally {
                        recursionDepth--
                    }
                }
                is PyClass -> {
                    val inst = PyInstance(target)
                    val initFn = target.lookup("__init__")
                    if (initFn != null) {
                        invokeCallable(initFn, listOf(inst) + pos, kw, line)
                    }
                    inst
                }
                else -> throw PyRuntimeException("TypeError", "'${target.pyStr()}' object is not callable", line)
            }
        }

        fun evalFString(raw: String, env: PyEnv, line: Int): PyValue {
            val inner = unwrapQuoteBody(raw)
            val sb = StringBuilder()
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (c == '{') {
                    if (i + 1 < inner.length && inner[i + 1] == '{') {
                        sb.append('{'); i += 2; continue
                    }
                    var depth = 1; var j = i + 1; var inQ: Char? = null
                    while (j < inner.length && depth > 0) {
                        val ch = inner[j]
                        if (inQ != null) {
                            if (ch == '\\') { j += 2; continue }
                            if (ch == inQ) inQ = null
                        } else {
                            if (ch == '\'' || ch == '"') inQ = ch
                            else if (ch == '{') depth++
                            else if (ch == '}') depth--
                        }
                        j++
                    }
                    val token = inner.substring(i + 1, j - 1)
                    val colonIdx = findTopLevelCharOutsideStrings(token, ':')
                    val exprPartRaw = if (colonIdx >= 0) token.substring(0, colonIdx) else token
                    val spec = if (colonIdx >= 0) token.substring(colonIdx + 1) else ""
                    val isDebugEq = exprPartRaw.trimEnd().endsWith("=")
                    val cleanExpr = if (isDebugEq) exprPartRaw.trimEnd().dropLast(1) else exprPartRaw
                    val valResult = evalExpr(cleanExpr, env, line)
                    val formattedVal = formatPySpec(valResult, spec)
                    if (isDebugEq) sb.append("$cleanExpr=$formattedVal") else sb.append(formattedVal)
                    i = j
                } else if (c == '}' && i + 1 < inner.length && inner[i + 1] == '}') {
                    sb.append('}'); i += 2
                } else {
                    sb.append(c); i++
                }
            }
            return PyStr(unescapePyString(sb.toString()))
        }

        evalExpr = { rawExpr, env, line ->
            val expr = rawExpr.trim()
            if (expr.isEmpty()) PyNone
            else if (expr == "None") PyNone
            else if (expr == "True") PyBool(true)
            else if (expr == "False") PyBool(false)
            else if ((expr.startsWith("f\"") || expr.startsWith("f'") || expr.startsWith("F\"") || expr.startsWith("F'")) && isSingleStringLiteral(expr.drop(1))) {
                evalFString(expr.drop(1), env, line)
            } else if ((expr.startsWith("r\"") || expr.startsWith("r'") || expr.startsWith("R\"") || expr.startsWith("R'")) && isSingleStringLiteral(expr.drop(1))) {
                PyStr(unwrapQuoteBody(expr.drop(1)))
            } else if ((expr.startsWith("\"") || expr.startsWith("'")) && isSingleStringLiteral(expr)) {
                PyStr(unescapePyString(unwrapQuoteBody(expr)))
            } else if (expr.startsWith("lambda ") || expr.startsWith("lambda:")) {
                val colonIdx = findTopLevelCharOutsideStrings(expr, ':')
                val paramsPart = expr.substring(6, colonIdx).trim()
                val bodyExpr = expr.substring(colonIdx + 1).trim()
                PyFunction("lambda", parseParams(paramsPart), emptyList(), env, isLambda = true, lambdaExpr = bodyExpr)
            } else if (expr.startsWith("[") && expr.endsWith("]") && isBalancedWrap(expr, '[', ']')) {
                val inner = expr.substring(1, expr.length - 1).trim()
                if (inner.isEmpty()) PyList()
                else if (containsTopLevelKeyword(inner, "for")) {
                    PyList(evalComprehension(inner, env, line, evalExpr, ::toIterList, ::assignTarget).toMutableList())
                } else {
                    PyList(splitTopLevelArgs(inner, ',').filter { it.isNotEmpty() }.map { evalExpr(it, env, line) }.toMutableList())
                }
            } else if (expr.startsWith("{") && expr.endsWith("}") && isBalancedWrap(expr, '{', '}')) {
                val inner = expr.substring(1, expr.length - 1).trim()
                if (inner.isEmpty()) PyDict()
                else if (containsTopLevelKeyword(inner, "for")) {
                    evalDictOrSetComprehension(inner, env, line, evalExpr, ::toIterList, ::assignTarget)
                } else {
                    val entries = splitTopLevelArgs(inner, ',').filter { it.isNotEmpty() }
                    val firstColon = entries.firstOrNull()?.let { findTopLevelCharOutsideStrings(it, ':') } ?: -1
                    if (firstColon >= 0) {
                        val map = linkedMapOf<Any, PyValue>()
                        for (entry in entries) {
                            val c = findTopLevelCharOutsideStrings(entry, ':')
                            val k = evalExpr(entry.substring(0, c), env, line)
                            val v = evalExpr(entry.substring(c + 1), env, line)
                            map[PyDict.pyToKey(k)] = v
                        }
                        PyDict(map)
                    } else {
                        val set = PySet()
                        entries.forEach { set.items.add(PyDict.pyToKey(evalExpr(it, env, line))) }
                        set
                    }
                }
            } else if (expr.startsWith("(") && expr.endsWith(")") && isBalancedWrap(expr, '(', ')')) {
                val inner = expr.substring(1, expr.length - 1).trim()
                if (inner.isEmpty()) PyTuple(emptyList())
                else if (containsTopLevelKeyword(inner, "for")) {
                    PyList(evalComprehension(inner, env, line, evalExpr, ::toIterList, ::assignTarget).toMutableList())
                } else {
                    val parts = splitTopLevelArgs(inner, ',')
                    if (parts.size > 1 || inner.endsWith(",")) {
                        PyTuple(parts.filter { it.isNotEmpty() }.map { evalExpr(it, env, line) })
                    } else {
                        evalExpr(inner, env, line)
                    }
                }
            } else {
                parseNumberOrOperator(expr, env, line, evalExpr, invokeCallable, ::resolveMethodCall, ::valuesEqual, ::compareNumsOrStrings, ::containsValue, ::toNum, ::toIterList)
            }
        }

        fun loadModuleByName(moduleName: String, line: Int): PyModule {
            PythonStdlib.loadModule(moduleName) { fn, pos, kw -> invokeCallable(fn, pos, kw, line) }?.let { return it }
            val candidates = listOf("$moduleName.py", "src/$moduleName.py", moduleName.replace('.', '/') + ".py")
            val match = workspaceFiles.firstOrNull { !it.isFolder && (it.path in candidates || it.name == "$moduleName.py") }
            if (match != null) {
                val modEnv = PyEnv()
                registerBuiltins(modEnv)
                modEnv.set("__name__", PyStr(moduleName))
                execBlock(parseStatements(match.content), modEnv)
                return PyModule(moduleName, modEnv.vars)
            }
            throw PyRuntimeException("ModuleNotFoundError", "No module named '$moduleName'", line)
        }

        execBlock = { stmts, env ->
            for (stmt in stmts) {
                if (++stepCount > maxSteps) throw PyRuntimeException("RuntimeError", "Execution limit exceeded (infinite loop guard)", stmt.line)
                val t = stmt.text.trim()
                if (t.isEmpty() || t == "pass") continue

                when {
                    t == "break" -> throw BreakSignal()
                    t == "continue" -> throw ContinueSignal()
                    t == "return" || t.startsWith("return ") -> {
                        val rhs = t.removePrefix("return").trim()
                        val v = if (rhs.isEmpty()) PyNone else evalTupleOrExpr(rhs, env, stmt.line, evalExpr)
                        throw ReturnSignal(v)
                    }
                    t == "raise" || t.startsWith("raise ") -> {
                        val rhs = t.removePrefix("raise").trim()
                        val excVal = if (rhs.isEmpty()) PyExceptionValue("RuntimeError", "re-raised")
                        else {
                            val evaluated = evalExpr(rhs, env, stmt.line)
                            evaluated as? PyExceptionValue ?: PyExceptionValue("Exception", evaluated.pyStr())
                        }
                        throw RaisedSignal(excVal, stmt.line)
                    }
                    t.startsWith("assert ") -> {
                        val body = t.removePrefix("assert ").trim()
                        val commaIdx = findTopLevelCharOutsideStrings(body, ',')
                        val condExpr = if (commaIdx >= 0) body.substring(0, commaIdx) else body
                        val msgExpr = if (commaIdx >= 0) body.substring(commaIdx + 1) else ""
                        if (!evalExpr(condExpr, env, stmt.line).asBool()) {
                            val msg = if (msgExpr.isNotBlank()) evalExpr(msgExpr, env, stmt.line).pyStr() else condExpr
                            throw RaisedSignal(PyExceptionValue("AssertionError", msg), stmt.line)
                        }
                    }
                    t.startsWith("del ") -> {
                        val target = t.removePrefix("del ").trim()
                        env.delete(target)
                    }
                    t.startsWith("global ") || t.startsWith("nonlocal ") -> Unit
                    t.startsWith("import ") -> {
                        val specs = t.removePrefix("import ").split(",")
                        for (spec in specs) {
                            val parts = spec.trim().split(Regex("""\s+as\s+"""))
                            val modName = parts[0].trim()
                            val alias = parts.getOrNull(1)?.trim() ?: modName.substringBefore('.')
                            val loaded = loadModuleByName(modName, stmt.line)
                            env.set(alias, loaded)
                        }
                    }
                    t.startsWith("from ") && t.contains(" import ") -> {
                        val modName = t.substringAfter("from ").substringBefore(" import ").trim()
                        val importsRaw = t.substringAfter(" import ").trim()
                        val loaded = loadModuleByName(modName, stmt.line)
                        if (importsRaw == "*") {
                            loaded.attrs.forEach { (k, v) -> if (!k.startsWith("_")) env.set(k, v) }
                        } else {
                            for (spec in importsRaw.split(",")) {
                                val parts = spec.trim().split(Regex("""\s+as\s+"""))
                                val sym = parts[0].trim()
                                val alias = parts.getOrNull(1)?.trim() ?: sym
                                env.set(alias, loaded.attrs[sym]
                                    ?: throw PyRuntimeException("ImportError", "cannot import name '$sym' from '$modName'", stmt.line))
                            }
                        }
                    }
                    stmt.branches.isNotEmpty() && t.startsWith("if ") -> {
                        var executed = false
                        for ((cond, branchBody) in stmt.branches) {
                            if (evalExpr(cond, env, stmt.line).asBool()) {
                                execBlock(branchBody, env)
                                executed = true
                                break
                            }
                        }
                        if (!executed && stmt.elseBody.isNotEmpty()) {
                            execBlock(stmt.elseBody, env)
                        }
                    }
                    t.startsWith("while ") -> {
                        val cond = t.removePrefix("while ").removeSuffix(":").trim()
                        var broke = false
                        while (evalExpr(cond, env, stmt.line).asBool()) {
                            if (++stepCount > maxSteps) throw PyRuntimeException("RuntimeError", "While loop limit exceeded", stmt.line)
                            try {
                                execBlock(stmt.body, env)
                            } catch (_: BreakSignal) {
                                broke = true
                                break
                            } catch (_: ContinueSignal) {
                                continue
                            }
                        }
                        if (!broke && stmt.elseBody.isNotEmpty()) execBlock(stmt.elseBody, env)
                    }
                    t.startsWith("for ") && t.contains(" in ") -> {
                        val header = t.removePrefix("for ").removeSuffix(":").trim()
                        val inIdx = findTopLevelKeywordOutsideStrings(header, "in")
                        val target = header.substring(0, inIdx).trim()
                        val iterExpr = header.substring(inIdx + 2).trim()
                        val items = toIterList(evalExpr(iterExpr, env, stmt.line), stmt.line)
                        var broke = false
                        for (item in items) {
                            assignTarget(target, item, env, stmt.line, evalExpr)
                            try {
                                execBlock(stmt.body, env)
                            } catch (_: BreakSignal) {
                                broke = true
                                break
                            } catch (_: ContinueSignal) {
                                continue
                            }
                        }
                        if (!broke && stmt.elseBody.isNotEmpty()) execBlock(stmt.elseBody, env)
                    }
                    t.startsWith("try:") -> {
                        try {
                            execBlock(stmt.body, env)
                            if (stmt.elseBody.isNotEmpty()) execBlock(stmt.elseBody, env)
                        } catch (sig: RaisedSignal) {
                            var caught = false
                            for ((exceptHeader, exceptBody) in stmt.branches) {
                                val alias = if (exceptHeader.contains(" as ")) exceptHeader.substringAfter(" as ").trim() else null
                                val typePart = exceptHeader.substringBefore(" as ").removePrefix("except").trim()
                                if (typePart.isEmpty() || typePart == "Exception" || sig.exc.typeName == typePart) {
                                    if (!alias.isNullOrBlank()) env.set(alias, sig.exc)
                                    execBlock(exceptBody, env)
                                    caught = true
                                    break
                                }
                            }
                            if (!caught) throw sig
                        } catch (pyErr: PyRuntimeException) {
                            var caught = false
                            for ((exceptHeader, exceptBody) in stmt.branches) {
                                val alias = if (exceptHeader.contains(" as ")) exceptHeader.substringAfter(" as ").trim() else null
                                val typePart = exceptHeader.substringBefore(" as ").removePrefix("except").trim()
                                if (typePart.isEmpty() || typePart == "Exception" || pyErr.typeName == typePart) {
                                    if (!alias.isNullOrBlank()) env.set(alias, PyExceptionValue(pyErr.typeName, pyErr.message.orEmpty()))
                                    execBlock(exceptBody, env)
                                    caught = true
                                    break
                                }
                            }
                            if (!caught) throw pyErr
                        } finally {
                            if (stmt.finallyBody.isNotEmpty()) execBlock(stmt.finallyBody, env)
                        }
                    }
                    t.startsWith("with ") -> {
                        val header = t.removePrefix("with ").removeSuffix(":").trim()
                        val parts = header.split(Regex("""\s+as\s+"""))
                        val ctxObj = evalExpr(parts[0].trim(), env, stmt.line)
                        val alias = parts.getOrNull(1)?.trim()
                        val entered = if (ctxObj is PyInstance && (ctxObj.fields["__enter__"] != null || ctxObj.klass.lookup("__enter__") != null)) {
                            resolveMethodCall(ctxObj, "__enter__", emptyList(), emptyMap(), stmt.line)
                        } else ctxObj
                        if (!alias.isNullOrBlank()) env.set(alias, entered)
                        try {
                            execBlock(stmt.body, env)
                        } finally {
                            if (ctxObj is PyInstance && (ctxObj.fields["__exit__"] != null || ctxObj.klass.lookup("__exit__") != null)) {
                                resolveMethodCall(ctxObj, "__exit__", listOf(PyNone, PyNone, PyNone), emptyMap(), stmt.line)
                            }
                        }
                    }
                    t.startsWith("def ") -> {
                        val header = t.removePrefix("def ").removeSuffix(":").trim()
                        val name = header.substringBefore('(').trim()
                        val openP = header.indexOf('(')
                        val closeP = findMatchingChar(header, openP, '(', ')')
                        val paramsRaw = header.substring(openP + 1, closeP)
                        env.set(name, PyFunction(name, parseParams(paramsRaw), stmt.body, env))
                    }
                    t.startsWith("class ") -> {
                        val header = t.removePrefix("class ").removeSuffix(":").trim()
                        val name = header.substringBefore('(').trim()
                        val bases = if (header.contains('(')) {
                            val openP = header.indexOf('(')
                            val closeP = findMatchingChar(header, openP, '(', ')')
                            splitTopLevelArgs(header.substring(openP + 1, closeP), ',')
                                .mapNotNull { env.get(it.trim()) as? PyClass }
                        } else emptyList()
                        val clsEnv = PyEnv(env)
                        val klass = PyClass(name, bases, clsEnv.vars)
                        clsEnv.set("super", PyBuiltin("super") { pos, _ ->
                            val inst = (pos.firstOrNull() as? PyInstance)
                                ?: (clsEnv.get("self") as? PyInstance)
                                ?: throw PyRuntimeException("TypeError", "super() requires an instance", stmt.line)
                            PySuperProxy(klass, inst)
                        })
                        execBlock(stmt.body, clsEnv)
                        klass.attrs.putAll(clsEnv.vars)
                        env.set(name, klass)
                    }
                    else -> {
                        val assign = findTopLevelAssignment(t)
                        if (assign != null) {
                            val (lhs, op, rhs) = assign
                            val rhsVal = evalTupleOrExpr(rhs, env, stmt.line, evalExpr)
                            if (op == "=") {
                                assignTarget(lhs, rhsVal, env, stmt.line, evalExpr)
                            } else {
                                val current = evalExpr(lhs, env, stmt.line)
                                val combined = applyAugmentedOp(op, current, rhsVal, stmt.line, ::toNum)
                                assignTarget(lhs, combined, env, stmt.line, evalExpr)
                            }
                        } else {
                            evalTupleOrExpr(t, env, stmt.line, evalExpr)
                        }
                    }
                }
            }
        }

        return try {
            registerBuiltins(rootEnv)
            val statements = parseStatements(source)
            execBlock(statements, rootEnv)
            val outText = stdout.toString().trimEnd()
            if (lines.isEmpty()) {
                lines.add(TerminalLine("(Python exited cleanly with code 0)", TerminalLineType.SYSTEM))
            }
            CodeRunResult(
                success = true,
                engineKind = ExecutionEngineKind.PYTHON3,
                engineLabel = ExecutionEngineKind.PYTHON3.label,
                filePath = filePath,
                stdout = outText,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } catch (sig: RaisedSignal) {
            val err = "Traceback (line ${sig.line}): ${sig.exc.pyStr()}"
            lines.add(TerminalLine(err, TerminalLineType.ERROR))
            CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.PYTHON3,
                engineLabel = ExecutionEngineKind.PYTHON3.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd(),
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } catch (e: Exception) {
            val err = e.message ?: e.javaClass.simpleName
            lines.add(TerminalLine(err, TerminalLineType.ERROR))
            CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.PYTHON3,
                engineLabel = ExecutionEngineKind.PYTHON3.label,
                filePath = filePath,
                stdout = stdout.toString().trimEnd(),
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        }
    }

    // --- Logical line parser & indentation block builder ---
    private fun parseStatements(source: String): List<PyStmt> {
        val logicalLines = joinLogicalLines(source)
        val (stmts, _) = parseBlock(logicalLines, 0, baseIndent = 0)
        return stmts
    }

    private fun joinLogicalLines(source: String): List<Triple<Int, Int, String>> {
        val rawLines = source.lines()
        val result = mutableListOf<Triple<Int, Int, String>>()
        var i = 0
        while (i < rawLines.size) {
            val startLineNum = i + 1
            val firstRaw = rawLines[i]
            val indent = firstRaw.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4 else 1 }
            val stripped = stripInlineComment(firstRaw).trim()
            if (stripped.isEmpty()) {
                i++
                continue
            }
            val buf = StringBuilder(stripped)
            var parenDepth = countBracketDelta(stripped)
            var tripleQuote = detectOpenTripleQuote(stripped)
            while ((parenDepth > 0 || tripleQuote != null || buf.endsWith("\\")) && i + 1 < rawLines.size) {
                if (buf.endsWith("\\")) buf.deleteCharAt(buf.length - 1)
                i++
                val nextLine = if (tripleQuote != null) rawLines[i] else stripInlineComment(rawLines[i]).trim()
                if (tripleQuote != null) buf.append('\n').append(nextLine)
                else if (nextLine.isNotEmpty()) buf.append(' ').append(nextLine)
                parenDepth = countBracketDelta(buf.toString())
                tripleQuote = detectOpenTripleQuote(buf.toString())
            }
            result.add(Triple(startLineNum, indent, buf.toString()))
            i++
        }
        return result
    }

    private fun parseBlock(lines: List<Triple<Int, Int, String>>, startIdx: Int, baseIndent: Int): Pair<List<PyStmt>, Int> {
        val out = mutableListOf<PyStmt>()
        var i = startIdx
        while (i < lines.size) {
            val (lineNum, indent, text) = lines[i]
            if (indent < baseIndent) break

            // Handle decorator(s) by wrapping the decorated def/class cleanly or skipping decorator sugar cleanly
            if (text.startsWith("@")) {
                i++
                continue
            }

            if (text.startsWith("if ") && text.endsWith(":")) {
                val branches = mutableListOf<Pair<String, List<PyStmt>>>()
                var elseBody = emptyList<PyStmt>()
                val cond = text.removePrefix("if ").removeSuffix(":").trim()
                val (body, nextAfterIf) = parseChildBlock(lines, i + 1, indent)
                branches.add(cond to body)
                i = nextAfterIf
                while (i < lines.size && lines[i].second == indent) {
                    val nextText = lines[i].third
                    if (nextText.startsWith("elif ") && nextText.endsWith(":")) {
                        val eCond = nextText.removePrefix("elif ").removeSuffix(":").trim()
                        val (eBody, afterElif) = parseChildBlock(lines, i + 1, indent)
                        branches.add(eCond to eBody)
                        i = afterElif
                    } else if (nextText == "else:") {
                        val (elBody, afterElse) = parseChildBlock(lines, i + 1, indent)
                        elseBody = elBody
                        i = afterElse
                        break
                    } else break
                }
                out.add(PyStmt(lineNum, indent, text, branches = branches, elseBody = elseBody))
                continue
            }

            if ((text.startsWith("for ") || text.startsWith("while ")) && text.endsWith(":")) {
                val (body, nextIdx) = parseChildBlock(lines, i + 1, indent)
                var elseBody = emptyList<PyStmt>()
                i = nextIdx
                if (i < lines.size && lines[i].second == indent && lines[i].third == "else:") {
                    val (elBody, afterElse) = parseChildBlock(lines, i + 1, indent)
                    elseBody = elBody
                    i = afterElse
                }
                out.add(PyStmt(lineNum, indent, text, body = body, elseBody = elseBody))
                continue
            }

            if (text == "try:") {
                val (tryBody, nextIdx) = parseChildBlock(lines, i + 1, indent)
                val exceptBranches = mutableListOf<Pair<String, List<PyStmt>>>()
                var elseBody = emptyList<PyStmt>()
                var finallyBody = emptyList<PyStmt>()
                i = nextIdx
                while (i < lines.size && lines[i].second == indent) {
                    val nt = lines[i].third
                    when {
                        nt.startsWith("except") && nt.endsWith(":") -> {
                            val (eb, afterE) = parseChildBlock(lines, i + 1, indent)
                            exceptBranches.add(nt.removeSuffix(":") to eb)
                            i = afterE
                        }
                        nt == "else:" -> {
                            val (eb, afterE) = parseChildBlock(lines, i + 1, indent)
                            elseBody = eb
                            i = afterE
                        }
                        nt == "finally:" -> {
                            val (fb, afterF) = parseChildBlock(lines, i + 1, indent)
                            finallyBody = fb
                            i = afterF
                            break
                        }
                        else -> break
                    }
                }
                out.add(PyStmt(lineNum, indent, text, body = tryBody, branches = exceptBranches, elseBody = elseBody, finallyBody = finallyBody))
                continue
            }

            if ((text.startsWith("def ") || text.startsWith("class ") || text.startsWith("with ")) && text.endsWith(":")) {
                val (body, nextIdx) = parseChildBlock(lines, i + 1, indent)
                out.add(PyStmt(lineNum, indent, text, body = body))
                i = nextIdx
                continue
            }

            // Single-line if/for/def header with inline statement (e.g. `if x: return 1`)
            out.add(PyStmt(lineNum, indent, text))
            i++
        }
        return out to i
    }

    private fun parseChildBlock(lines: List<Triple<Int, Int, String>>, idx: Int, parentIndent: Int): Pair<List<PyStmt>, Int> {
        if (idx >= lines.size || lines[idx].second <= parentIndent) return emptyList<PyStmt>() to idx
        return parseBlock(lines, idx, lines[idx].second)
    }

    private fun bindParameters(
        params: List<PyParam>,
        pos: List<PyValue>,
        kw: Map<String, PyValue>,
        local: PyEnv,
        closure: PyEnv,
        evalExpr: (String, PyEnv, Int) -> PyValue,
        line: Int
    ) {
        val remainingKw = kw.toMutableMap()
        var posIdx = 0
        for (p in params) {
            when {
                p.isVarArgs -> {
                    val rest = if (posIdx < pos.size) pos.subList(posIdx, pos.size) else emptyList()
                    posIdx = pos.size
                    local.set(p.name, PyTuple(rest))
                }
                p.isKwArgs -> {
                    val d = PyDict()
                    remainingKw.forEach { (k, v) -> d.map[PyDict.pyToKey(PyStr(k))] = v }
                    remainingKw.clear()
                    local.set(p.name, d)
                }
                else -> {
                    val value = when {
                        posIdx < pos.size -> pos[posIdx++]
                        remainingKw.containsKey(p.name) -> remainingKw.remove(p.name)!!
                        p.defaultExpr != null -> evalExpr(p.defaultExpr, closure, line)
                        else -> throw PyRuntimeException("TypeError", "missing required positional argument: '${p.name}'", line)
                    }
                    local.set(p.name, value)
                }
            }
        }
    }

    private fun evalTupleOrExpr(
        raw: String,
        env: PyEnv,
        line: Int,
        evalExpr: (String, PyEnv, Int) -> PyValue
    ): PyValue {
        val parts = splitTopLevelArgs(raw, ',')
        return if (parts.size > 1) {
            PyTuple(parts.filter { it.isNotEmpty() }.map { evalExpr(it, env, line) })
        } else {
            evalExpr(raw, env, line)
        }
    }

    private fun assignTarget(
        lhsRaw: String,
        value: PyValue,
        env: PyEnv,
        line: Int,
        evalExpr: (String, PyEnv, Int) -> PyValue
    ) {
        val lhs = lhsRaw.trim()
        val parts = splitTopLevelArgs(lhs.removeSurrounding("(", ")"), ',')
        if (parts.size > 1) {
            val items = when (value) {
                is PyTuple -> value.items
                is PyList -> value.items
                is PyRange -> value.toSequence().toList()
                is PyStr -> value.value.map { PyStr(it.toString()) }
                else -> throw PyRuntimeException("TypeError", "cannot unpack non-iterable", line)
            }
            if (items.size != parts.size) {
                throw PyRuntimeException("ValueError", "expected ${parts.size} values to unpack, got ${items.size}", line)
            }
            parts.forEachIndexed { idx, p -> assignTarget(p, items[idx], env, line, evalExpr) }
            return
        }

        // Subscript target: arr[i] = v or d[k] = v
        if (lhs.endsWith("]")) {
            val openB = findMatchingOpenOutsideStrings(lhs, '[', ']')
            if (openB > 0) {
                val container = evalExpr(lhs.substring(0, openB), env, line)
                val key = evalExpr(lhs.substring(openB + 1, lhs.length - 1), env, line)
                when (container) {
                    is PyList -> {
                        var idx = (key as PyInt).value.toInt()
                        if (idx < 0) idx += container.items.size
                        if (idx !in container.items.indices) throw PyRuntimeException("IndexError", "list assignment index out of range", line)
                        container.items[idx] = value
                    }
                    is PyDict -> container.map[PyDict.pyToKey(key)] = value
                    else -> throw PyRuntimeException("TypeError", "object does not support item assignment", line)
                }
                return
            }
        }

        // Attribute target: self.x = v
        val dotIdx = findLastTopLevelDot(lhs)
        if (dotIdx > 0) {
            val obj = evalExpr(lhs.substring(0, dotIdx), env, line)
            val attr = lhs.substring(dotIdx + 1).trim()
            when (obj) {
                is PyInstance -> obj.fields[attr] = value
                is PyModule -> obj.attrs[attr] = value
                is PyClass -> obj.attrs[attr] = value
                else -> throw PyRuntimeException("AttributeError", "cannot set attribute '$attr'", line)
            }
            return
        }

        val cleanName = lhs.substringBefore(':').trim()
        env.set(cleanName, value)
    }

    private fun evalComprehension(
        inner: String,
        env: PyEnv,
        line: Int,
        evalExpr: (String, PyEnv, Int) -> PyValue,
        toIterList: (PyValue, Int) -> List<PyValue>,
        assignTarget: (String, PyValue, PyEnv, Int, (String, PyEnv, Int) -> PyValue) -> Unit
    ): List<PyValue> {
        val forIdx = findTopLevelKeywordOutsideStrings(inner, "for")
        val elemExpr = inner.substring(0, forIdx).trim()
        val rest = inner.substring(forIdx + 3).trim()
        val inIdx = findTopLevelKeywordOutsideStrings(rest, "in")
        val target = rest.substring(0, inIdx).trim()
        val afterIn = rest.substring(inIdx + 2).trim()
        val ifIdx = findTopLevelKeywordOutsideStrings(afterIn, "if")
        val iterExpr = if (ifIdx >= 0) afterIn.substring(0, ifIdx).trim() else afterIn
        val condExpr = if (ifIdx >= 0) afterIn.substring(ifIdx + 2).trim() else null

        val items = toIterList(evalExpr(iterExpr, env, line), line)
        val compEnv = PyEnv(env)
        val out = mutableListOf<PyValue>()
        for (item in items) {
            assignTarget(target, item, compEnv, line, evalExpr)
            if (condExpr == null || evalExpr(condExpr, compEnv, line).asBool()) {
                out.add(evalExpr(elemExpr, compEnv, line))
            }
        }
        return out
    }

    private fun evalDictOrSetComprehension(
        inner: String,
        env: PyEnv,
        line: Int,
        evalExpr: (String, PyEnv, Int) -> PyValue,
        toIterList: (PyValue, Int) -> List<PyValue>,
        assignTarget: (String, PyValue, PyEnv, Int, (String, PyEnv, Int) -> PyValue) -> Unit
    ): PyValue {
        val forIdx = findTopLevelKeywordOutsideStrings(inner, "for")
        val elemExpr = inner.substring(0, forIdx).trim()
        val colonIdx = findTopLevelCharOutsideStrings(elemExpr, ':')
        val rest = inner.substring(forIdx + 3).trim()
        val inIdx = findTopLevelKeywordOutsideStrings(rest, "in")
        val target = rest.substring(0, inIdx).trim()
        val afterIn = rest.substring(inIdx + 2).trim()
        val ifIdx = findTopLevelKeywordOutsideStrings(afterIn, "if")
        val iterExpr = if (ifIdx >= 0) afterIn.substring(0, ifIdx).trim() else afterIn
        val condExpr = if (ifIdx >= 0) afterIn.substring(ifIdx + 2).trim() else null

        val items = toIterList(evalExpr(iterExpr, env, line), line)
        val compEnv = PyEnv(env)
        return if (colonIdx >= 0) {
            val kExpr = elemExpr.substring(0, colonIdx)
            val vExpr = elemExpr.substring(colonIdx + 1)
            val d = PyDict()
            for (item in items) {
                assignTarget(target, item, compEnv, line, evalExpr)
                if (condExpr == null || evalExpr(condExpr, compEnv, line).asBool()) {
                    val k = evalExpr(kExpr, compEnv, line)
                    val v = evalExpr(vExpr, compEnv, line)
                    d.map[PyDict.pyToKey(k)] = v
                }
            }
            d
        } else {
            val s = PySet()
            for (item in items) {
                assignTarget(target, item, compEnv, line, evalExpr)
                if (condExpr == null || evalExpr(condExpr, compEnv, line).asBool()) {
                    s.items.add(PyDict.pyToKey(evalExpr(elemExpr, compEnv, line)))
                }
            }
            s
        }
    }

    private fun parseNumberOrOperator(
        expr: String,
        env: PyEnv,
        line: Int,
        evalExpr: (String, PyEnv, Int) -> PyValue,
        invokeCallable: (PyValue, List<PyValue>, Map<String, PyValue>, Int) -> PyValue,
        resolveMethodCall: (PyValue, String, List<PyValue>, Map<String, PyValue>, Int) -> PyValue,
        valuesEqual: (PyValue, PyValue) -> Boolean,
        compareNumsOrStrings: (PyValue, PyValue, Int) -> Int,
        containsValue: (PyValue, PyValue, Int) -> Boolean,
        toNum: (PyValue, Int) -> Double,
        toIterList: (PyValue, Int) -> List<PyValue>
    ): PyValue {
        // Ternary: a if cond else b
        val ifIdx = findTopLevelKeywordOutsideStrings(expr, "if")
        if (ifIdx > 0) {
            val afterIf = expr.substring(ifIdx + 2)
            val elseIdx = findTopLevelKeywordOutsideStrings(afterIf, "else")
            if (elseIdx > 0) {
                val trueExpr = expr.substring(0, ifIdx).trim()
                val condExpr = afterIf.substring(0, elseIdx).trim()
                val falseExpr = afterIf.substring(elseIdx + 4).trim()
                return if (evalExpr(condExpr, env, line).asBool()) evalExpr(trueExpr, env, line)
                else evalExpr(falseExpr, env, line)
            }
        }

        // Boolean: or / and / not
        val orIdx = findTopLevelKeywordOutsideStrings(expr, "or")
        if (orIdx > 0) {
            val left = evalExpr(expr.substring(0, orIdx), env, line)
            return if (left.asBool()) left else evalExpr(expr.substring(orIdx + 2), env, line)
        }
        val andIdx = findTopLevelKeywordOutsideStrings(expr, "and")
        if (andIdx > 0) {
            val left = evalExpr(expr.substring(0, andIdx), env, line)
            return if (!left.asBool()) left else evalExpr(expr.substring(andIdx + 3), env, line)
        }
        if (expr.startsWith("not ") || expr == "not") {
            return PyBool(!evalExpr(expr.removePrefix("not").trim(), env, line).asBool())
        }

        // Comparisons (supports chained comparisons like `0 <= x < 10`)
        val cmpTokens = listOf("not in", "is not", "<=", ">=", "==", "!=", "<", ">", "in", "is")
        val cmpSplit = findComparisonChain(expr, cmpTokens)
        if (cmpSplit != null) {
            val (operands, ops) = cmpSplit
            var prevVal = evalExpr(operands[0], env, line)
            for (i in ops.indices) {
                val nextVal = evalExpr(operands[i + 1], env, line)
                val ok = when (ops[i]) {
                    "==" -> valuesEqual(prevVal, nextVal)
                    "!=" -> !valuesEqual(prevVal, nextVal)
                    "<" -> compareNumsOrStrings(prevVal, nextVal, line) < 0
                    ">" -> compareNumsOrStrings(prevVal, nextVal, line) > 0
                    "<=" -> compareNumsOrStrings(prevVal, nextVal, line) <= 0
                    ">=" -> compareNumsOrStrings(prevVal, nextVal, line) >= 0
                    "in" -> containsValue(nextVal, prevVal, line)
                    "not in" -> !containsValue(nextVal, prevVal, line)
                    "is" -> prevVal === nextVal || (prevVal is PyNone && nextVal is PyNone) || valuesEqual(prevVal, nextVal)
                    "is not" -> prevVal !== nextVal && !valuesEqual(prevVal, nextVal)
                    else -> false
                }
                if (!ok) return PyBool(false)
                prevVal = nextVal
            }
            return PyBool(true)
        }

        // Bitwise | ^ & << >>
        for ((tok, fn) in listOf(
            "|" to { a: Long, b: Long -> a or b },
            "^" to { a: Long, b: Long -> a xor b },
            "&" to { a: Long, b: Long -> a and b },
            "<<" to { a: Long, b: Long -> a shl b.toInt() },
            ">>" to { a: Long, b: Long -> a shr b.toInt() }
        )) {
            val idx = findLastTopLevelToken(expr, tok)
            if (idx > 0) {
                val l = evalExpr(expr.substring(0, idx), env, line)
                val r = evalExpr(expr.substring(idx + tok.length), env, line)
                if (tok == "|" && l is PySet && r is PySet) {
                    return PySet(LinkedHashSet(l.items).apply { addAll(r.items) })
                }
                return PyInt(fn(toNum(l, line).toLong(), toNum(r, line).toLong()))
            }
        }

        // Addition / Subtraction
        val addIdx = findLastTopLevelPlusMinus(expr)
        if (addIdx > 0) {
            val op = expr[addIdx]
            val l = evalExpr(expr.substring(0, addIdx), env, line)
            val r = evalExpr(expr.substring(addIdx + 1), env, line)
            return if (op == '+') {
                when {
                    l is PyStr && r is PyStr -> PyStr(l.value + r.value)
                    l is PyList && r is PyList -> PyList((l.items + r.items).toMutableList())
                    l is PyTuple && r is PyTuple -> PyTuple(l.items + r.items)
                    l is PyFloat || r is PyFloat -> PyFloat(toNum(l, line) + toNum(r, line))
                    else -> PyInt(toNum(l, line).toLong() + toNum(r, line).toLong())
                }
            } else {
                if (l is PySet && r is PySet) PySet(LinkedHashSet(l.items).apply { removeAll(r.items) })
                else if (l is PyFloat || r is PyFloat) PyFloat(toNum(l, line) - toNum(r, line))
                else PyInt(toNum(l, line).toLong() - toNum(r, line).toLong())
            }
        }

        // Multiplication / Division / FloorDiv / Modulo
        val mulIdx = findLastTopLevelMulDiv(expr)
        if (mulIdx > 0) {
            val isFloorDiv = expr[mulIdx] == '/' && expr.getOrNull(mulIdx - 1) == '/'
            val opStart = if (isFloorDiv) mulIdx - 1 else mulIdx
            val op = if (isFloorDiv) "//" else expr[mulIdx].toString()
            val l = evalExpr(expr.substring(0, opStart), env, line)
            val r = evalExpr(expr.substring(mulIdx + 1), env, line)
            return when (op) {
                "*" -> when {
                    l is PyStr && (r is PyInt || r is PyBool) -> PyStr(l.value.repeat(toNum(r, line).toInt().coerceAtLeast(0)))
                    r is PyStr && (l is PyInt || l is PyBool) -> PyStr(r.value.repeat(toNum(l, line).toInt().coerceAtLeast(0)))
                    l is PyList && (r is PyInt || r is PyBool) -> {
                        val n = toNum(r, line).toInt().coerceAtLeast(0)
                        PyList(MutableList(n) { l.items }.flatten().toMutableList())
                    }
                    l is PyFloat || r is PyFloat -> PyFloat(toNum(l, line) * toNum(r, line))
                    else -> PyInt(toNum(l, line).toLong() * toNum(r, line).toLong())
                }
                "/" -> {
                    val denom = toNum(r, line)
                    if (denom == 0.0) throw PyRuntimeException("ZeroDivisionError", "division by zero", line)
                    PyFloat(toNum(l, line) / denom)
                }
                "//" -> {
                    val denom = toNum(r, line)
                    if (denom == 0.0) throw PyRuntimeException("ZeroDivisionError", "integer division by zero", line)
                    if (l is PyFloat || r is PyFloat) PyFloat(floor(toNum(l, line) / denom))
                    else PyInt(Math.floorDiv(toNum(l, line).toLong(), denom.toLong()))
                }
                else -> {
                    val denom = toNum(r, line)
                    if (denom == 0.0) throw PyRuntimeException("ZeroDivisionError", "modulo by zero", line)
                    if (l is PyFloat || r is PyFloat) PyFloat(toNum(l, line) % denom)
                    else PyInt(Math.floorMod(toNum(l, line).toLong(), denom.toLong()))
                }
            }
        }

        // Unary +, -, ~
        if (expr.startsWith("-")) {
            val v = evalExpr(expr.substring(1), env, line)
            return if (v is PyFloat) PyFloat(-v.value) else PyInt(-toNum(v, line).toLong())
        }
        if (expr.startsWith("+")) return evalExpr(expr.substring(1), env, line)
        if (expr.startsWith("~")) return PyInt(toNum(evalExpr(expr.substring(1), env, line), line).toLong().inv())

        // Power ** (right-associative; check after unary so `-2**2 == -(2**2)`)
        val powIdx = findFirstTopLevelPower(expr)
        if (powIdx > 0) {
            val l = evalExpr(expr.substring(0, powIdx), env, line)
            val r = evalExpr(expr.substring(powIdx + 2), env, line)
            val lv = toNum(l, line); val rv = toNum(r, line)
            return if (l is PyInt && r is PyInt && rv >= 0) PyInt(lv.pow(rv).toLong()) else PyFloat(lv.pow(rv))
        }

        // Numeric literal (handles underscores and hex/bin/oct)
        val cleanNum = expr.replace("_", "")
        if (cleanNum.startsWith("0x", true)) return PyInt(cleanNum.drop(2).toLong(16))
        if (cleanNum.startsWith("0b", true)) return PyInt(cleanNum.drop(2).toLong(2))
        if (cleanNum.startsWith("0o", true)) return PyInt(cleanNum.drop(2).toLong(8))
        cleanNum.toLongOrNull()?.let { return PyInt(it) }
        cleanNum.toDoubleOrNull()?.let { return PyFloat(it) }

        // Function / Method call: target(...)
        if (expr.endsWith(")")) {
            val openP = findMatchingOpenOutsideStrings(expr, '(', ')')
            if (openP > 0) {
                val target = expr.substring(0, openP).trim()
                val argsRaw = expr.substring(openP + 1, expr.length - 1).trim()
                val posArgs = mutableListOf<PyValue>()
                val kwArgs = linkedMapOf<String, PyValue>()
                if (argsRaw.isNotEmpty()) {
                    if (containsTopLevelKeyword(argsRaw, "for")) {
                        posArgs.add(PyList(evalComprehension(argsRaw, env, line, evalExpr, toIterList) { t, v, e, l, ev ->
                            assignTarget(t, v, e, l, ev)
                        }.toMutableList()))
                    } else {
                        for (argToken in splitTopLevelArgs(argsRaw, ',')) {
                            if (argToken.isEmpty()) continue
                            val eq = findSingleTopLevelEquals(argToken)
                            if (eq > 0) {
                                val k = argToken.substring(0, eq).trim()
                                kwArgs[k] = evalExpr(argToken.substring(eq + 1), env, line)
                            } else if (argToken.startsWith("*")) {
                                val starVal = evalExpr(argToken.removePrefix("*"), env, line)
                                posArgs.addAll(toIterList(starVal, line))
                            } else {
                                posArgs.add(evalExpr(argToken, env, line))
                            }
                        }
                    }
                }
                val dotIdx = findLastTopLevelDot(target)
                return if (dotIdx > 0) {
                    val recv = evalExpr(target.substring(0, dotIdx), env, line)
                    val method = target.substring(dotIdx + 1).trim()
                    resolveMethodCall(recv, method, posArgs, kwArgs, line)
                } else {
                    val fnVal = evalExpr(target, env, line)
                    invokeCallable(fnVal, posArgs, kwArgs, line)
                }
            }
        }

        // Indexing / Slicing: target[index_or_slice]
        if (expr.endsWith("]")) {
            val openB = findMatchingOpenOutsideStrings(expr, '[', ']')
            if (openB > 0) {
                val target = evalExpr(expr.substring(0, openB), env, line)
                val inner = expr.substring(openB + 1, expr.length - 1).trim()
                if (findTopLevelCharOutsideStrings(inner, ':') >= 0) {
                    return applySlice(target, inner, env, line, evalExpr, toNum)
                }
                val key = evalExpr(inner, env, line)
                return when (target) {
                    is PyStr -> {
                        var idx = toNum(key, line).toInt()
                        if (idx < 0) idx += target.value.length
                        PyStr(target.value.getOrNull(idx)?.toString()
                            ?: throw PyRuntimeException("IndexError", "string index out of range", line))
                    }
                    is PyList -> {
                        var idx = toNum(key, line).toInt()
                        if (idx < 0) idx += target.items.size
                        target.items.getOrNull(idx)
                            ?: throw PyRuntimeException("IndexError", "list index out of range", line)
                    }
                    is PyTuple -> {
                        var idx = toNum(key, line).toInt()
                        if (idx < 0) idx += target.items.size
                        target.items.getOrNull(idx)
                            ?: throw PyRuntimeException("IndexError", "tuple index out of range", line)
                    }
                    is PyDict -> target.map[PyDict.pyToKey(key)]
                        ?: throw PyRuntimeException("KeyError", key.pyRepr(), line)
                    else -> throw PyRuntimeException("TypeError", "object is not subscriptable", line)
                }
            }
        }

        // Attribute lookup: obj.attr
        val dotIdx = findLastTopLevelDot(expr)
        if (dotIdx > 0) {
            val obj = evalExpr(expr.substring(0, dotIdx), env, line)
            val attr = expr.substring(dotIdx + 1).trim()
            return when (obj) {
                is PyModule -> obj.attrs[attr]
                    ?: throw PyRuntimeException("AttributeError", "module '${obj.name}' has no attribute '$attr'", line)
                is PyInstance -> obj.fields[attr]
                    ?: obj.klass.lookup(attr)?.let { if (it is PyFunction) PyBoundMethod(obj, it) else it }
                    ?: throw PyRuntimeException("AttributeError", "'${obj.klass.name}' object has no attribute '$attr'", line)
                is PyClass -> obj.lookup(attr)
                    ?: throw PyRuntimeException("AttributeError", "type '${obj.name}' has no attribute '$attr'", line)
                else -> throw PyRuntimeException("AttributeError", "object has no attribute '$attr'", line)
            }
        }

        return env.get(expr) ?: throw PyRuntimeException("NameError", "name '$expr' is not defined", line)
    }

    private fun applySlice(
        target: PyValue,
        sliceSpec: String,
        env: PyEnv,
        line: Int,
        evalExpr: (String, PyEnv, Int) -> PyValue,
        toNum: (PyValue, Int) -> Double
    ): PyValue {
        val parts = sliceSpec.split(":")
        val startArg = parts.getOrNull(0)?.trim()?.takeIf { it.isNotEmpty() }?.let { toNum(evalExpr(it, env, line), line).toInt() }
        val stopArg = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { toNum(evalExpr(it, env, line), line).toInt() }
        val step = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }?.let { toNum(evalExpr(it, env, line), line).toInt() } ?: 1
        if (step == 0) throw PyRuntimeException("ValueError", "slice step cannot be zero", line)

        fun <T> sliceList(src: List<T>): List<T> {
            val n = src.size
            val s = if (startArg == null) (if (step > 0) 0 else n - 1) else (if (startArg < 0) n + startArg else startArg).coerceIn(if (step > 0) 0 else -1, if (step > 0) n else n - 1)
            val e = if (stopArg == null) (if (step > 0) n else -1) else (if (stopArg < 0) n + stopArg else stopArg).coerceIn(-1, n)
            val res = mutableListOf<T>()
            var idx = s
            while ((step > 0 && idx < e) || (step < 0 && idx > e)) {
                if (idx in 0 until n) res.add(src[idx])
                idx += step
            }
            return res
        }

        return when (target) {
            is PyStr -> PyStr(sliceList(target.value.toList()).joinToString(""))
            is PyList -> PyList(sliceList(target.items).toMutableList())
            is PyTuple -> PyTuple(sliceList(target.items))
            else -> throw PyRuntimeException("TypeError", "object is not subscriptable", line)
        }
    }

    private fun callStringMethod(s: String, method: String, args: List<PyValue>, line: Int): PyValue = when (method) {
        "upper" -> PyStr(s.uppercase(Locale.ROOT))
        "lower" -> PyStr(s.lowercase(Locale.ROOT))
        "title" -> PyStr(s.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } })
        "capitalize" -> PyStr(s.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) })
        "strip" -> {
            val chars = args.firstOrNull()?.pyStr()?.toCharArray()
            PyStr(if (chars == null) s.trim() else s.trim(*chars))
        }
        "lstrip" -> {
            val chars = args.firstOrNull()?.pyStr()?.toCharArray()
            PyStr(if (chars == null) s.trimStart() else s.trimStart(*chars))
        }
        "rstrip" -> {
            val chars = args.firstOrNull()?.pyStr()?.toCharArray()
            PyStr(if (chars == null) s.trimEnd() else s.trimEnd(*chars))
        }
        "split" -> {
            val sep = args.firstOrNull()?.takeIf { it !is PyNone }?.pyStr()
            val parts = if (sep == null) s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() } else s.split(sep)
            PyList(parts.map { PyStr(it) }.toMutableList())
        }
        "splitlines" -> PyList(s.lines().map { PyStr(it) }.toMutableList())
        "join" -> {
            val items = when (val col = args[0]) {
                is PyList -> col.items.map { it.pyStr() }
                is PyTuple -> col.items.map { it.pyStr() }
                is PyStr -> col.value.map { it.toString() }
                else -> emptyList()
            }
            PyStr(items.joinToString(s))
        }
        "replace" -> PyStr(s.replace(args[0].pyStr(), args[1].pyStr()))
        "find" -> PyInt(s.indexOf(args[0].pyStr()).toLong())
        "index" -> {
            val i = s.indexOf(args[0].pyStr())
            if (i < 0) throw PyRuntimeException("ValueError", "substring not found", line)
            PyInt(i.toLong())
        }
        "count" -> PyInt(Regex.escape(args[0].pyStr()).toRegex().findAll(s).count().toLong())
        "startswith" -> PyBool(s.startsWith(args[0].pyStr()))
        "endswith" -> PyBool(s.endsWith(args[0].pyStr()))
        "isdigit" -> PyBool(s.isNotEmpty() && s.all { it.isDigit() })
        "isalpha" -> PyBool(s.isNotEmpty() && s.all { it.isLetter() })
        "isalnum" -> PyBool(s.isNotEmpty() && s.all { it.isLetterOrDigit() })
        "isspace" -> PyBool(s.isNotEmpty() && s.all { it.isWhitespace() })
        "zfill" -> PyStr(s.padStart((args[0] as PyInt).value.toInt(), '0'))
        "format" -> {
            var res = s
            args.forEachIndexed { idx, arg ->
                res = res.replaceFirst("{}", arg.pyStr()).replace("{$idx}", arg.pyStr())
            }
            PyStr(res)
        }
        else -> throw PyRuntimeException("AttributeError", "'str' object has no attribute '$method'", line)
    }

    private fun callListMethod(
        list: PyList,
        method: String,
        args: List<PyValue>,
        kw: Map<String, PyValue>,
        invokeCallable: (PyValue, List<PyValue>, Map<String, PyValue>, Int) -> PyValue,
        compareNumsOrStrings: (PyValue, PyValue, Int) -> Int,
        line: Int
    ): PyValue = when (method) {
        "append" -> { list.items.add(args[0]); PyNone }
        "extend" -> {
            when (val col = args[0]) {
                is PyList -> list.items.addAll(col.items)
                is PyTuple -> list.items.addAll(col.items)
                is PyRange -> list.items.addAll(col.toSequence())
                else -> {}
            }
            PyNone
        }
        "insert" -> {
            val idx = (args[0] as PyInt).value.toInt().coerceIn(0, list.items.size)
            list.items.add(idx, args[1])
            PyNone
        }
        "pop" -> {
            if (list.items.isEmpty()) throw PyRuntimeException("IndexError", "pop from empty list", line)
            val idx = (args.firstOrNull() as? PyInt)?.value?.toInt()?.let { if (it < 0) list.items.size + it else it } ?: list.items.lastIndex
            list.items.removeAt(idx)
        }
        "remove" -> {
            val idx = list.items.indexOfFirst { it.pyRepr() == args[0].pyRepr() }
            if (idx < 0) throw PyRuntimeException("ValueError", "list.remove(x): x not in list", line)
            list.items.removeAt(idx)
            PyNone
        }
        "clear" -> { list.items.clear(); PyNone }
        "reverse" -> { list.items.reverse(); PyNone }
        "copy" -> PyList(list.items.toMutableList())
        "count" -> PyInt(list.items.count { it.pyRepr() == args[0].pyRepr() }.toLong())
        "index" -> {
            val idx = list.items.indexOfFirst { it.pyRepr() == args[0].pyRepr() }
            if (idx < 0) throw PyRuntimeException("ValueError", "value not in list", line)
            PyInt(idx.toLong())
        }
        "sort" -> {
            val keyFn = kw["key"]
            val rev = kw["reverse"]?.asBool() == true
            list.items.sortWith { a, b ->
                val ka = if (keyFn != null) invokeCallable(keyFn, listOf(a), emptyMap(), line) else a
                val kb = if (keyFn != null) invokeCallable(keyFn, listOf(b), emptyMap(), line) else b
                compareNumsOrStrings(ka, kb, line)
            }
            if (rev) list.items.reverse()
            PyNone
        }
        else -> throw PyRuntimeException("AttributeError", "'list' object has no attribute '$method'", line)
    }

    private fun callDictMethod(dict: PyDict, method: String, args: List<PyValue>, line: Int): PyValue = when (method) {
        "get" -> dict.map[PyDict.pyToKey(args[0])] ?: args.getOrNull(1) ?: PyNone
        "keys" -> PyList(dict.map.keys.map { PyDict.keyToPy(it) }.toMutableList())
        "values" -> PyList(dict.map.values.toMutableList())
        "items" -> PyList(dict.map.entries.map { (k, v) -> PyTuple(listOf(PyDict.keyToPy(k), v)) }.toMutableList())
        "pop" -> {
            val k = PyDict.pyToKey(args[0])
            dict.map.remove(k) ?: args.getOrNull(1) ?: throw PyRuntimeException("KeyError", args[0].pyRepr(), line)
        }
        "setdefault" -> {
            val k = PyDict.pyToKey(args[0])
            dict.map.getOrPut(k) { args.getOrNull(1) ?: PyNone }
        }
        "update" -> {
            (args.firstOrNull() as? PyDict)?.let { dict.map.putAll(it.map) }
            PyNone
        }
        "clear" -> { dict.map.clear(); PyNone }
        "copy" -> PyDict(LinkedHashMap(dict.map))
        else -> throw PyRuntimeException("AttributeError", "'dict' object has no attribute '$method'", line)
    }

    private fun callSetMethod(set: PySet, method: String, args: List<PyValue>, line: Int): PyValue = when (method) {
        "add" -> { set.items.add(PyDict.pyToKey(args[0])); PyNone }
        "discard" -> { set.items.remove(PyDict.pyToKey(args[0])); PyNone }
        "remove" -> {
            if (!set.items.remove(PyDict.pyToKey(args[0]))) throw PyRuntimeException("KeyError", args[0].pyRepr(), line)
            PyNone
        }
        "clear" -> { set.items.clear(); PyNone }
        "copy" -> PySet(LinkedHashSet(set.items))
        "union" -> PySet(LinkedHashSet(set.items).apply { (args[0] as? PySet)?.let { addAll(it.items) } })
        "intersection" -> PySet(LinkedHashSet(set.items).apply { (args[0] as? PySet)?.let { retainAll(it.items) } })
        "difference" -> PySet(LinkedHashSet(set.items).apply { (args[0] as? PySet)?.let { removeAll(it.items) } })
        else -> throw PyRuntimeException("AttributeError", "'set' object has no attribute '$method'", line)
    }

    // --- Helper utilities ---
    private fun applyAugmentedOp(op: String, l: PyValue, r: PyValue, line: Int, toNum: (PyValue, Int) -> Double): PyValue = when (op) {
        "+=" -> when {
            l is PyStr && r is PyStr -> PyStr(l.value + r.value)
            l is PyList && r is PyList -> { l.items.addAll(r.items); l }
            l is PyFloat || r is PyFloat -> PyFloat(toNum(l, line) + toNum(r, line))
            else -> PyInt(toNum(l, line).toLong() + toNum(r, line).toLong())
        }
        "-=" -> if (l is PyFloat || r is PyFloat) PyFloat(toNum(l, line) - toNum(r, line)) else PyInt(toNum(l, line).toLong() - toNum(r, line).toLong())
        "*=" -> if (l is PyFloat || r is PyFloat) PyFloat(toNum(l, line) * toNum(r, line)) else PyInt(toNum(l, line).toLong() * toNum(r, line).toLong())
        "/=" -> PyFloat(toNum(l, line) / toNum(r, line))
        "//=" -> PyInt(Math.floorDiv(toNum(l, line).toLong(), toNum(r, line).toLong()))
        "%=" -> PyInt(Math.floorMod(toNum(l, line).toLong(), toNum(r, line).toLong()))
        "**=" -> PyFloat(toNum(l, line).pow(toNum(r, line)))
        else -> r
    }

    private fun parseParams(raw: String): List<PyParam> {
        if (raw.isBlank()) return emptyList()
        return splitTopLevelArgs(raw, ',').filter { it.isNotEmpty() }.map { token ->
            val t = token.trim()
            when {
                t.startsWith("**") -> PyParam(t.removePrefix("**").substringBefore(':').trim(), isKwArgs = true)
                t.startsWith("*") -> PyParam(t.removePrefix("*").substringBefore(':').trim(), isVarArgs = true)
                else -> {
                    val eq = findTopLevelCharOutsideStrings(t, '=')
                    if (eq > 0) {
                        val name = t.substring(0, eq).substringBefore(':').trim()
                        val def = t.substring(eq + 1).trim()
                        PyParam(name, defaultExpr = def)
                    } else {
                        PyParam(t.substringBefore(':').trim())
                    }
                }
            }
        }
    }

    private fun formatPySpec(v: PyValue, spec: String): String {
        if (spec.isBlank()) return v.pyStr()
        val fMatch = Regex("""\.(\d+)f""").find(spec)
        if (fMatch != null && (v is PyInt || v is PyFloat)) {
            val digits = fMatch.groupValues[1].toInt()
            val num = if (v is PyFloat) v.value else (v as PyInt).value.toDouble()
            return String.format(Locale.US, "%.${digits}f", num)
        }
        return v.pyStr()
    }

    private fun isSubclass(cls: PyClass, target: PyClass): Boolean {
        if (cls === target) return true
        return cls.bases.any { isSubclass(it, target) }
    }

    private fun stripInlineComment(line: String): String {
        var inQ: String? = null; var i = 0
        while (i < line.length) {
            if (inQ != null) {
                if (line[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (line.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (line.startsWith("\"\"\"", i) || line.startsWith("'''", i)) { inQ = line.substring(i, i + 3); i += 3; continue }
                if (line[i] == '"' || line[i] == '\'') { inQ = line[i].toString(); i++; continue }
                if (line[i] == '#') return line.substring(0, i)
            }
            i++
        }
        return line
    }

    private fun countBracketDelta(s: String): Int {
        var d = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(', '[', '{' -> d++
                    ')', ']', '}' -> d--
                }
            }
            i++
        }
        return d
    }

    private fun detectOpenTripleQuote(s: String): String? {
        var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                if (s[i] == '"' || s[i] == '\'') inQ = s[i].toString()
            }
            i++
        }
        return if (inQ == "\"\"\"" || inQ == "'''") inQ else null
    }

    private fun isSingleStringLiteral(expr: String): Boolean {
        val q = when {
            expr.startsWith("\"\"\"") && expr.endsWith("\"\"\"") && expr.length >= 6 -> "\"\"\""
            expr.startsWith("'''") && expr.endsWith("'''") && expr.length >= 6 -> "'''"
            expr.startsWith("\"") && expr.endsWith("\"") && expr.length >= 2 -> "\""
            expr.startsWith("'") && expr.endsWith("'") && expr.length >= 2 -> "'"
            else -> return false
        }
        var i = q.length
        while (i < expr.length - q.length) {
            if (expr[i] == '\\' && q.length == 1) { i += 2; continue }
            if (expr.startsWith(q, i)) return false
            i++
        }
        return true
    }

    private fun unwrapQuoteBody(expr: String): String = when {
        expr.startsWith("\"\"\"") && expr.endsWith("\"\"\"") -> expr.substring(3, expr.length - 3)
        expr.startsWith("'''") && expr.endsWith("'''") -> expr.substring(3, expr.length - 3)
        else -> expr.substring(1, expr.length - 1)
    }

    private fun unescapePyString(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\t", "\t")
        .replace("\\r", "\r")
        .replace("\\\"", "\"")
        .replace("\\'", "'")
        .replace("\\\\", "\\")

    private fun isBalancedWrap(s: String, open: Char, close: Char): Boolean {
        var d = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    open -> d++
                    close -> {
                        d--
                        if (d == 0 && i < s.length - 1) return false
                    }
                }
            }
            i++
        }
        return d == 0
    }

    private fun splitTopLevelArgs(s: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            val c = s[i]
            if (inQ != null) {
                if (c == '\\' && inQ.length == 1 && i + 1 < s.length) { cur.append(c).append(s[i + 1]); i += 2; continue }
                if (s.startsWith(inQ, i)) { cur.append(inQ); i += inQ.length; inQ = null; continue }
                cur.append(c)
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { val q = s.substring(i, i + 3); cur.append(q); inQ = q; i += 3; continue }
                when (c) {
                    '"', '\'' -> { inQ = c.toString(); cur.append(c) }
                    '(' -> { p++; cur.append(c) }
                    ')' -> { p--; cur.append(c) }
                    '[' -> { br++; cur.append(c) }
                    ']' -> { br--; cur.append(c) }
                    '{' -> { b++; cur.append(c) }
                    '}' -> { b--; cur.append(c) }
                    sep -> if (p == 0 && b == 0 && br == 0) { out.add(cur.toString().trim()); cur.clear() } else cur.append(c)
                    else -> cur.append(c)
                }
            }
            i++
        }
        if (cur.isNotEmpty() || s.trimEnd().endsWith(sep)) out.add(cur.toString().trim())
        return out
    }

    private fun findTopLevelAssignment(stmt: String): Triple<String, String, String>? {
        val ops = listOf("+=", "-=", "*=", "//=", "/=", "%=", "**=", "=")
        var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < stmt.length) {
            if (inQ != null) {
                if (stmt[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (stmt.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (stmt.startsWith("\"\"\"", i) || stmt.startsWith("'''", i)) { inQ = stmt.substring(i, i + 3); i += 3; continue }
                when (stmt[i]) {
                    '"', '\'' -> inQ = stmt[i].toString()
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

    private fun findSingleTopLevelEquals(token: String): Int {
        var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < token.length) {
            if (inQ != null) {
                if (token[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (token.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (token.startsWith("\"\"\"", i) || token.startsWith("'''", i)) { inQ = token.substring(i, i + 3); i += 3; continue }
                when (token[i]) {
                    '"', '\'' -> inQ = token[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '=' -> if (p == 0 && b == 0 && br == 0 && token.getOrNull(i + 1) != '=' && token.getOrNull(i - 1) !in listOf('!', '<', '>', '=')) return i
                }
            }
            i++
        }
        return -1
    }

    private fun findTopLevelCharOutsideStrings(s: String, ch: Char): Int {
        var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    ch -> if (p == 0 && b == 0 && br == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun containsTopLevelKeyword(s: String, kw: String): Boolean = findTopLevelKeywordOutsideStrings(s, kw) >= 0

    private fun findTopLevelKeywordOutsideStrings(s: String, kw: String): Int {
        var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i <= s.length - kw.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                if (p == 0 && b == 0 && br == 0 && s.startsWith(kw, i)) {
                    val beforeOk = i == 0 || !s[i - 1].isLetterOrDigit() && s[i - 1] != '_'
                    val afterOk = i + kw.length == s.length || (!s[i + kw.length].isLetterOrDigit() && s[i + kw.length] != '_')
                    if (beforeOk && afterOk) return i
                }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                }
            }
            i++
        }
        return -1
    }

    private fun findComparisonChain(expr: String, ops: List<String>): Pair<List<String>, List<String>>? {
        val operands = mutableListOf<String>()
        val foundOps = mutableListOf<String>()
        var lastCut = 0; var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < expr.length) {
            if (inQ != null) {
                if (expr[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (expr.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
                i++; continue
            }
            if (expr.startsWith("\"\"\"", i) || expr.startsWith("'''", i)) { inQ = expr.substring(i, i + 3); i += 3; continue }
            when (expr[i]) {
                '"', '\'' -> inQ = expr[i].toString()
                '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                else -> if (p == 0 && b == 0 && br == 0) {
                    val matchedOp = ops.firstOrNull { op ->
                        expr.startsWith(op, i) && if (op[0].isLetter()) {
                            val beforeOk = i > 0 && expr[i - 1].isWhitespace()
                            val afterOk = i + op.length < expr.length && expr[i + op.length].isWhitespace()
                            beforeOk && afterOk
                        } else if (op == "<" || op == ">") {
                            expr.getOrNull(i - 1) != expr[i] && expr.getOrNull(i + 1) != expr[i]
                        } else true
                    }
                    if (matchedOp != null) {
                        operands.add(expr.substring(lastCut, i).trim())
                        foundOps.add(matchedOp)
                        i += matchedOp.length
                        lastCut = i
                        continue
                    }
                }
            }
            i++
        }
        if (foundOps.isEmpty()) return null
        operands.add(expr.substring(lastCut).trim())
        return if (operands.any { it.isEmpty() }) null else operands to foundOps
    }

    private fun findLastTopLevelToken(s: String, tok: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i <= s.length - tok.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                if (p == 0 && b == 0 && br == 0 && s.startsWith(tok, i)) last = i
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                }
            }
            i++
        }
        return last
    }

    private fun findLastTopLevelPlusMinus(s: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '+', '-' -> if (i > 0 && p == 0 && b == 0 && br == 0) {
                        val prev = s.substring(0, i).trimEnd().lastOrNull()
                        if (prev != null && prev !in listOf('+', '-', '*', '/', '%', '=', '(', '[', '{', ',', ':', '<', '>', '&', '|', '^')) last = i
                    }
                }
            }
            i++
        }
        return last
    }

    private fun findLastTopLevelMulDiv(s: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '*', '/', '%' -> if (i > 0 && p == 0 && b == 0 && br == 0) {
                        if (s[i] == '*' && (s.getOrNull(i - 1) == '*' || s.getOrNull(i + 1) == '*')) {
                            // skip power operator **
                        } else if (s[i] == '/' && s.getOrNull(i + 1) == '/') {
                            // match at second slash in //
                        } else {
                            val prev = s.substring(0, i).trimEnd().lastOrNull()
                            if (prev != null && prev !in listOf(',', '(', '[', '*')) last = i
                        }
                    }
                }
            }
            i++
        }
        return last
    }

    private fun findFirstTopLevelPower(s: String): Int {
        var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < s.length - 1) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                if (p == 0 && b == 0 && br == 0 && s[i] == '*' && s[i + 1] == '*') return i
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                }
            }
            i++
        }
        return -1
    }

    private fun findLastTopLevelDot(s: String): Int {
        var last = -1; var p = 0; var b = 0; var br = 0; var inQ: String? = null; var i = 0
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    '(' -> p++; ')' -> p--; '[' -> br++; ']' -> br--; '{' -> b++; '}' -> b--
                    '.' -> if (p == 0 && b == 0 && br == 0) {
                        val beforeDigit = s.getOrNull(i - 1)?.isDigit() == true
                        val afterDigit = s.getOrNull(i + 1)?.isDigit() == true
                        if (!(beforeDigit && afterDigit)) last = i
                    }
                }
            }
            i++
        }
        return last
    }

    private fun findMatchingChar(s: String, openIdx: Int, open: Char, close: Char): Int {
        var d = 0; var inQ: String? = null; var i = openIdx
        while (i < s.length) {
            if (inQ != null) {
                if (s[i] == '\\' && inQ.length == 1) { i += 2; continue }
                if (s.startsWith(inQ, i)) { i += inQ.length; inQ = null; continue }
            } else {
                if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) { inQ = s.substring(i, i + 3); i += 3; continue }
                when (s[i]) {
                    '"', '\'' -> inQ = s[i].toString()
                    open -> d++
                    close -> { d--; if (d == 0) return i }
                }
            }
            i++
        }
        return s.length - 1
    }

    private fun findMatchingOpenOutsideStrings(s: String, open: Char, close: Char): Int {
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
