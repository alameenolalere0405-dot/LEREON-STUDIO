package com.example.runtime

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.*
import kotlin.random.Random

internal sealed interface PyValue {
    fun asBool(): Boolean = true
    fun pyRepr(): String = pyStr()
    fun pyStr(): String
}

internal object PyNone : PyValue {
    override fun asBool() = false
    override fun pyStr() = "None"
}

internal data class PyBool(val value: Boolean) : PyValue {
    override fun asBool() = value
    override fun pyStr() = if (value) "True" else "False"
}

internal data class PyInt(val value: Long) : PyValue {
    override fun asBool() = value != 0L
    override fun pyStr() = value.toString()
}

internal data class PyFloat(val value: Double) : PyValue {
    override fun asBool() = value != 0.0 && !value.isNaN()
    override fun pyStr() = when {
        value.isNaN() -> "nan"
        value == Double.POSITIVE_INFINITY -> "inf"
        value == Double.NEGATIVE_INFINITY -> "-inf"
        value % 1.0 == 0.0 && abs(value) < 1e15 -> "${value.toLong()}.0"
        else -> value.toString()
    }
}

internal data class PyStr(val value: String) : PyValue {
    override fun asBool() = value.isNotEmpty()
    override fun pyStr() = value
    override fun pyRepr() = "'${value.replace("\\", "\\\\").replace("'", "\\'")}'"
}

internal class PyList(val items: MutableList<PyValue> = mutableListOf()) : PyValue {
    override fun asBool() = items.isNotEmpty()
    override fun pyStr() = items.joinToString(", ", "[", "]") { it.pyRepr() }
}

internal class PyTuple(val items: List<PyValue>) : PyValue {
    override fun asBool() = items.isNotEmpty()
    override fun pyStr() = if (items.size == 1) "(${items[0].pyRepr()},)" else items.joinToString(", ", "(", ")") { it.pyRepr() }
}

internal class PyDict(val map: LinkedHashMap<Any, PyValue> = linkedMapOf()) : PyValue {
    override fun asBool() = map.isNotEmpty()
    override fun pyStr(): String = map.entries.joinToString(", ", "{", "}") { (k, v) ->
        "${keyToPy(k).pyRepr()}: ${v.pyRepr()}"
    }

    companion object {
        fun pyToKey(v: PyValue): Any = when (v) {
            is PyBool -> if (v.value) 1L else 0L
            is PyInt -> v.value
            is PyFloat -> if (v.value % 1.0 == 0.0) v.value.toLong() else v.value
            is PyStr -> "s:${v.value}"
            PyNone -> PyNone
            else -> v.pyRepr()
        }

        fun keyToPy(k: Any): PyValue = when (k) {
            is Long -> PyInt(k)
            is Double -> PyFloat(k)
            is String -> PyStr(k.removePrefix("s:"))
            PyNone -> PyNone
            else -> PyStr(k.toString())
        }
    }
}

internal class PySet(val items: LinkedHashSet<Any> = linkedSetOf()) : PyValue {
    override fun asBool() = items.isNotEmpty()
    override fun pyStr() = if (items.isEmpty()) "set()" else items.joinToString(", ", "{", "}") { PyDict.keyToPy(it).pyRepr() }
}

internal data class PyRange(val start: Long, val stop: Long, val step: Long) : PyValue {
    override fun asBool(): Boolean = toSequence().any()
    override fun pyStr() = if (step == 1L) "range($start, $stop)" else "range($start, $stop, $step)"
    fun toSequence(): Sequence<PyInt> = sequence {
        if (step > 0L) {
            var c = start
            while (c < stop) {
                yield(PyInt(c))
                c += step
            }
        } else if (step < 0L) {
            var c = start
            while (c > stop) {
                yield(PyInt(c))
                c += step
            }
        }
    }
}

internal data class PySlice(val start: Long?, val stop: Long?, val step: Long?) : PyValue {
    override fun pyStr() = "slice(${start ?: "None"}, ${stop ?: "None"}, ${step ?: "None"})"
}

internal class PyBuiltin(
    val name: String,
    val fn: (pos: List<PyValue>, kw: Map<String, PyValue>) -> PyValue
) : PyValue {
    override fun pyStr() = "<built-in function $name>"
}

internal class PyModule(
    val name: String,
    val attrs: MutableMap<String, PyValue> = linkedMapOf()
) : PyValue {
    override fun pyStr() = "<module '$name'>"
}

internal data class PyParam(
    val name: String,
    val defaultExpr: String? = null,
    val isVarArgs: Boolean = false,
    val isKwArgs: Boolean = false
)

internal class PyFunction(
    val name: String,
    val params: List<PyParam>,
    val body: List<PythonInterpreter.PyStmt>,
    val closure: PythonInterpreter.PyEnv,
    val isLambda: Boolean = false,
    val lambdaExpr: String? = null
) : PyValue {
    override fun pyStr() = "<function $name>"
}

internal class PyClass(
    val name: String,
    val bases: List<PyClass>,
    val attrs: MutableMap<String, PyValue>
) : PyValue {
    override fun pyStr() = "<class '$name'>"
    fun lookup(attr: String): PyValue? {
        attrs[attr]?.let { return it }
        for (b in bases) {
            b.lookup(attr)?.let { return it }
        }
        return null
    }
}

internal class PyInstance(
    val klass: PyClass,
    val fields: MutableMap<String, PyValue> = linkedMapOf()
) : PyValue {
    override fun pyStr() = "<${klass.name} object>"
}

internal class PyBoundMethod(val instance: PyInstance, val function: PyValue) : PyValue {
    override fun pyStr() = "<bound method ${instance.klass.name}>"
}

internal class PySuperProxy(val currentClass: PyClass, val instance: PyInstance) : PyValue {
    override fun pyStr() = "<super: ${currentClass.name}>"
}

internal class PyExceptionValue(val typeName: String, val message: String) : PyValue {
    override fun pyStr() = if (message.isEmpty()) typeName else "$typeName: $message"
}

internal class PyRuntimeException(val typeName: String, message: String, val line: Int = 0) :
    RuntimeException(if (line > 0) "Line $line: $typeName: $message" else "$typeName: $message")

internal object PythonStdlib {

    fun loadModule(
        name: String,
        invokeCallable: (PyValue, List<PyValue>, Map<String, PyValue>) -> PyValue
    ): PyModule? = when (name) {
        "math" -> buildMathModule()
        "random" -> buildRandomModule()
        "json" -> buildJsonModule()
        "re" -> buildReModule()
        "datetime" -> buildDateTimeModule()
        "time" -> buildTimeModule()
        "os" -> buildOsModule()
        "os.path" -> buildOsPathModule()
        "sys" -> buildSysModule()
        "collections" -> buildCollectionsModule()
        "itertools" -> buildItertoolsModule()
        "functools" -> buildFunctoolsModule(invokeCallable)
        "statistics" -> buildStatisticsModule()
        "hashlib" -> buildHashlibModule()
        "base64" -> buildBase64Module()
        "string" -> buildStringModule()
        "csv" -> buildCsvModule()
        else -> null
    }

    private fun num(v: PyValue): Double = when (v) {
        is PyInt -> v.value.toDouble()
        is PyFloat -> v.value
        is PyBool -> if (v.value) 1.0 else 0.0
        else -> throw PyRuntimeException("TypeError", "must be real number, not ${v.pyStr()}")
    }

    private fun buildMathModule(): PyModule {
        val m = linkedMapOf<String, PyValue>(
            "pi" to PyFloat(PI),
            "e" to PyFloat(E),
            "tau" to PyFloat(2.0 * PI),
            "inf" to PyFloat(Double.POSITIVE_INFINITY),
            "nan" to PyFloat(Double.NaN),
            "sqrt" to PyBuiltin("sqrt") { p, _ -> PyFloat(sqrt(num(p[0]))) },
            "pow" to PyBuiltin("pow") { p, _ -> PyFloat(num(p[0]).pow(num(p[1]))) },
            "sin" to PyBuiltin("sin") { p, _ -> PyFloat(sin(num(p[0]))) },
            "cos" to PyBuiltin("cos") { p, _ -> PyFloat(cos(num(p[0]))) },
            "tan" to PyBuiltin("tan") { p, _ -> PyFloat(tan(num(p[0]))) },
            "asin" to PyBuiltin("asin") { p, _ -> PyFloat(asin(num(p[0]))) },
            "acos" to PyBuiltin("acos") { p, _ -> PyFloat(acos(num(p[0]))) },
            "atan" to PyBuiltin("atan") { p, _ -> PyFloat(atan(num(p[0]))) },
            "atan2" to PyBuiltin("atan2") { p, _ -> PyFloat(atan2(num(p[0]), num(p[1]))) },
            "log" to PyBuiltin("log") { p, _ ->
                if (p.size >= 2) PyFloat(ln(num(p[0])) / ln(num(p[1]))) else PyFloat(ln(num(p[0])))
            },
            "log10" to PyBuiltin("log10") { p, _ -> PyFloat(log10(num(p[0]))) },
            "log2" to PyBuiltin("log2") { p, _ -> PyFloat(log2(num(p[0]))) },
            "exp" to PyBuiltin("exp") { p, _ -> PyFloat(exp(num(p[0]))) },
            "floor" to PyBuiltin("floor") { p, _ -> PyInt(floor(num(p[0])).toLong()) },
            "ceil" to PyBuiltin("ceil") { p, _ -> PyInt(ceil(num(p[0])).toLong()) },
            "fabs" to PyBuiltin("fabs") { p, _ -> PyFloat(abs(num(p[0]))) },
            "radians" to PyBuiltin("radians") { p, _ -> PyFloat(Math.toRadians(num(p[0]))) },
            "degrees" to PyBuiltin("degrees") { p, _ -> PyFloat(Math.toDegrees(num(p[0]))) },
            "hypot" to PyBuiltin("hypot") { p, _ -> PyFloat(hypot(num(p[0]), num(p[1]))) },
            "factorial" to PyBuiltin("factorial") { p, _ ->
                val n = num(p[0]).toLong()
                var acc = 1L
                for (i in 2L..n) acc *= i
                PyInt(acc)
            },
            "gcd" to PyBuiltin("gcd") { p, _ ->
                var a = abs(num(p[0]).toLong())
                var b = abs(num(p[1]).toLong())
                while (b != 0L) {
                    val t = a % b
                    a = b
                    b = t
                }
                PyInt(a)
            }
        )
        return PyModule("math", m)
    }

    private fun buildRandomModule(): PyModule {
        val m = linkedMapOf<String, PyValue>(
            "random" to PyBuiltin("random") { _, _ -> PyFloat(Random.nextDouble()) },
            "randint" to PyBuiltin("randint") { p, _ ->
                val a = num(p[0]).toLong()
                val b = num(p[1]).toLong()
                PyInt(Random.nextLong(a, b + 1))
            },
            "randrange" to PyBuiltin("randrange") { p, _ ->
                val a = if (p.size == 1) 0L else num(p[0]).toLong()
                val b = if (p.size == 1) num(p[0]).toLong() else num(p[1]).toLong()
                PyInt(Random.nextLong(a, b))
            },
            "uniform" to PyBuiltin("uniform") { p, _ ->
                val a = num(p[0]); val b = num(p[1])
                PyFloat(a + Random.nextDouble() * (b - a))
            },
            "choice" to PyBuiltin("choice") { p, _ ->
                val seq = when (val arg = p[0]) {
                    is PyList -> arg.items
                    is PyTuple -> arg.items
                    is PyStr -> arg.value.map { PyStr(it.toString()) }
                    else -> throw PyRuntimeException("TypeError", "object has no len()")
                }
                if (seq.isEmpty()) throw PyRuntimeException("IndexError", "Cannot choose from an empty sequence")
                seq[Random.nextInt(seq.size)]
            },
            "shuffle" to PyBuiltin("shuffle") { p, _ ->
                val list = p[0] as? PyList ?: throw PyRuntimeException("TypeError", "expected list")
                list.items.shuffle()
                PyNone
            },
            "sample" to PyBuiltin("sample") { p, _ ->
                val seq = when (val arg = p[0]) {
                    is PyList -> arg.items
                    is PyTuple -> arg.items
                    is PyRange -> arg.toSequence().toList()
                    else -> emptyList()
                }
                val k = num(p[1]).toInt()
                PyList(seq.shuffled().take(k).toMutableList())
            },
            "seed" to PyBuiltin("seed") { _, _ -> PyNone }
        )
        return PyModule("random", m)
    }

    private fun buildJsonModule(): PyModule {
        fun pyToJsonAny(v: PyValue): Any = when (v) {
            PyNone -> JSONObject.NULL
            is PyBool -> v.value
            is PyInt -> v.value
            is PyFloat -> v.value
            is PyStr -> v.value
            is PyList -> JSONArray().apply { v.items.forEach { put(pyToJsonAny(it)) } }
            is PyTuple -> JSONArray().apply { v.items.forEach { put(pyToJsonAny(it)) } }
            is PyDict -> JSONObject().apply {
                v.map.forEach { (k, valItem) ->
                    put(PyDict.keyToPy(k).pyStr(), pyToJsonAny(valItem))
                }
            }
            else -> v.pyStr()
        }

        fun jsonAnyToPy(v: Any?): PyValue = when (v) {
            null, JSONObject.NULL -> PyNone
            is Boolean -> PyBool(v)
            is Int -> PyInt(v.toLong())
            is Long -> PyInt(v)
            is Double -> PyFloat(v)
            is String -> PyStr(v)
            is JSONArray -> PyList((0 until v.length()).map { jsonAnyToPy(v.opt(it)) }.toMutableList())
            is JSONObject -> {
                val map = linkedMapOf<Any, PyValue>()
                v.keys().forEach { k -> map[PyDict.pyToKey(PyStr(k))] = jsonAnyToPy(v.opt(k)) }
                PyDict(map)
            }
            else -> PyStr(v.toString())
        }

        fun formatCompactJson(v: Any?): String = when (v) {
            null, JSONObject.NULL -> "null"
            is Boolean -> v.toString()
            is Number -> v.toString()
            is String -> JSONObject.quote(v)
            is JSONArray -> (0 until v.length()).joinToString(", ", "[", "]") { formatCompactJson(v.opt(it)) }
            is JSONObject -> {
                val keys = mutableListOf<String>()
                v.keys().forEach { keys.add(it) }
                keys.joinToString(", ", "{", "}") { k -> "${JSONObject.quote(k)}: ${formatCompactJson(v.opt(k))}" }
            }
            else -> JSONObject.quote(v.toString())
        }

        return PyModule(
            "json",
            linkedMapOf(
                "dumps" to PyBuiltin("dumps") { p, kw ->
                    val indent = (kw["indent"] as? PyInt)?.value?.toInt()
                    val j = pyToJsonAny(p[0])
                    val txt = when {
                        indent != null && j is JSONObject -> j.toString(indent)
                        indent != null && j is JSONArray -> j.toString(indent)
                        else -> formatCompactJson(j)
                    }
                    PyStr(txt)
                },
                "loads" to PyBuiltin("loads") { p, _ ->
                    val raw = p[0].pyStr().trim()
                    when {
                        raw.startsWith("{") -> jsonAnyToPy(JSONObject(raw))
                        raw.startsWith("[") -> jsonAnyToPy(JSONArray(raw))
                        raw == "true" -> PyBool(true)
                        raw == "false" -> PyBool(false)
                        raw == "null" -> PyNone
                        raw.toLongOrNull() != null -> PyInt(raw.toLong())
                        raw.toDoubleOrNull() != null -> PyFloat(raw.toDouble())
                        else -> PyStr(raw.removeSurrounding("\""))
                    }
                }
            )
        )
    }

    private fun buildReModule(): PyModule {
        fun makeMatchObj(m: MatchResult?): PyValue {
            if (m == null) return PyNone
            return PyInstance(
                PyClass(
                    "re.Match",
                    emptyList(),
                    mutableMapOf(
                        "group" to PyBuiltin("group") { p, _ ->
                            val idx = (p.getOrNull(1) as? PyInt)?.value?.toInt() ?: 0
                            PyStr(m.groupValues.getOrNull(idx).orEmpty())
                        },
                        "groups" to PyBuiltin("groups") { _, _ ->
                            PyTuple(m.groupValues.drop(1).map { PyStr(it) })
                        },
                        "span" to PyBuiltin("span") { _, _ ->
                            PyTuple(listOf(PyInt(m.range.first.toLong()), PyInt((m.range.last + 1).toLong())))
                        }
                    )
                )
            )
        }
        return PyModule(
            "re",
            linkedMapOf(
                "search" to PyBuiltin("search") { p, _ ->
                    makeMatchObj(Regex(p[0].pyStr()).find(p[1].pyStr()))
                },
                "match" to PyBuiltin("match") { p, _ ->
                    val m = Regex(p[0].pyStr()).matchAt(p[1].pyStr(), 0)
                    makeMatchObj(m)
                },
                "findall" to PyBuiltin("findall") { p, _ ->
                    val matches = Regex(p[0].pyStr()).findAll(p[1].pyStr()).map { m ->
                        if (m.groupValues.size > 2) PyTuple(m.groupValues.drop(1).map { PyStr(it) })
                        else if (m.groupValues.size == 2) PyStr(m.groupValues[1])
                        else PyStr(m.value)
                    }.toMutableList()
                    PyList(matches)
                },
                "sub" to PyBuiltin("sub") { p, _ ->
                    PyStr(Regex(p[0].pyStr()).replace(p[2].pyStr(), p[1].pyStr()))
                },
                "split" to PyBuiltin("split") { p, _ ->
                    PyList(Regex(p[0].pyStr()).split(p[1].pyStr()).map { PyStr(it) }.toMutableList())
                }
            )
        )
    }

    private fun buildDateTimeModule(): PyModule {
        val dtClass = PyClass("datetime", emptyList(), mutableMapOf(
            "now" to PyBuiltin("now") { _, _ ->
                val cal = Calendar.getInstance()
                val inst = PyInstance(PyClass("datetime", emptyList(), mutableMapOf()))
                inst.fields["year"] = PyInt(cal.get(Calendar.YEAR).toLong())
                inst.fields["month"] = PyInt((cal.get(Calendar.MONTH) + 1).toLong())
                inst.fields["day"] = PyInt(cal.get(Calendar.DAY_OF_MONTH).toLong())
                inst.fields["hour"] = PyInt(cal.get(Calendar.HOUR_OF_DAY).toLong())
                inst.fields["minute"] = PyInt(cal.get(Calendar.MINUTE).toLong())
                inst.fields["second"] = PyInt(cal.get(Calendar.SECOND).toLong())
                val iso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                inst.fields["strftime"] = PyBuiltin("strftime") { p, _ ->
                    val fmt = (p.getOrNull(1)?.pyStr() ?: "%Y-%m-%d %H:%M:%S")
                        .replace("%Y", "yyyy").replace("%m", "MM").replace("%d", "dd")
                        .replace("%H", "HH").replace("%M", "mm").replace("%S", "ss")
                    PyStr(SimpleDateFormat(fmt, Locale.US).format(cal.time))
                }
                inst.fields["isoformat"] = PyBuiltin("isoformat") { _, _ -> PyStr(iso.replace(' ', 'T')) }
                inst.fields["__str__"] = PyBuiltin("__str__") { _, _ -> PyStr(iso) }
                inst
            }
        ))
        return PyModule("datetime", linkedMapOf("datetime" to dtClass))
    }

    private fun buildTimeModule(): PyModule = PyModule(
        "time",
        linkedMapOf(
            "time" to PyBuiltin("time") { _, _ -> PyFloat(System.currentTimeMillis() / 1000.0) },
            "perf_counter" to PyBuiltin("perf_counter") { _, _ -> PyFloat(System.nanoTime() / 1_000_000_000.0) },
            "sleep" to PyBuiltin("sleep") { p, _ ->
                val sec = num(p[0]).coerceIn(0.0, 2.0)
                try { Thread.sleep((sec * 1000).toLong()) } catch (_: InterruptedException) {}
                PyNone
            }
        )
    )

    private fun buildOsModule(): PyModule = PyModule(
        "os",
        linkedMapOf(
            "name" to PyStr("posix"),
            "getcwd" to PyBuiltin("getcwd") { _, _ -> PyStr("/workspace") },
            "path" to buildOsPathModule(),
            "environ" to PyDict(linkedMapOf(PyDict.pyToKey(PyStr("IDE")) to PyStr("Lereon Studio")))
        )
    )

    private fun buildOsPathModule(): PyModule = PyModule(
        "os.path",
        linkedMapOf(
            "join" to PyBuiltin("join") { p, _ -> PyStr(p.joinToString("/") { it.pyStr().trimEnd('/') }) },
            "basename" to PyBuiltin("basename") { p, _ -> PyStr(p[0].pyStr().substringAfterLast('/')) },
            "dirname" to PyBuiltin("dirname") { p, _ -> PyStr(p[0].pyStr().substringBeforeLast('/', "")) }
        )
    )

    private fun buildSysModule(): PyModule = PyModule(
        "sys",
        linkedMapOf(
            "version" to PyStr("3.12.0 (Lereon On-Device Python Runtime)"),
            "platform" to PyStr("android"),
            "argv" to PyList(mutableListOf(PyStr("main.py")))
        )
    )

    private fun buildCollectionsModule(): PyModule = PyModule(
        "collections",
        linkedMapOf(
            "Counter" to PyBuiltin("Counter") { p, _ ->
                val map = linkedMapOf<Any, PyValue>()
                val src = p.getOrNull(0)
                val elements: List<PyValue> = when (src) {
                    is PyList -> src.items
                    is PyTuple -> src.items
                    is PyStr -> src.value.map { PyStr(it.toString()) }
                    else -> emptyList()
                }
                for (el in elements) {
                    val k = PyDict.pyToKey(el)
                    val cur = (map[k] as? PyInt)?.value ?: 0L
                    map[k] = PyInt(cur + 1L)
                }
                PyDict(map)
            },
            "deque" to PyBuiltin("deque") { p, _ ->
                val src = p.getOrNull(0)
                val items = when (src) {
                    is PyList -> src.items.toMutableList()
                    is PyTuple -> src.items.toMutableList()
                    else -> mutableListOf()
                }
                PyList(items)
            },
            "defaultdict" to PyBuiltin("defaultdict") { _, _ ->
                PyDict(linkedMapOf())
            }
        )
    )

    private fun buildItertoolsModule(): PyModule = PyModule(
        "itertools",
        linkedMapOf(
            "chain" to PyBuiltin("chain") { p, _ ->
                val res = mutableListOf<PyValue>()
                p.forEach { item ->
                    when (item) {
                        is PyList -> res.addAll(item.items)
                        is PyTuple -> res.addAll(item.items)
                        is PyRange -> res.addAll(item.toSequence())
                        is PyStr -> res.addAll(item.value.map { PyStr(it.toString()) })
                        else -> {}
                    }
                }
                PyList(res)
            },
            "repeat" to PyBuiltin("repeat") { p, _ ->
                val times = (p.getOrNull(1) as? PyInt)?.value?.toInt()?.coerceIn(0, 1000) ?: 1
                PyList(MutableList(times) { p[0] })
            },
            "combinations" to PyBuiltin("combinations") { p, _ ->
                val items = (p[0] as? PyList)?.items ?: (p[0] as? PyTuple)?.items ?: emptyList()
                val r = num(p[1]).toInt()
                val out = mutableListOf<PyValue>()
                fun dfs(start: Int, cur: MutableList<PyValue>) {
                    if (cur.size == r) { out.add(PyTuple(cur.toList())); return }
                    for (i in start until items.size) {
                        cur.add(items[i]); dfs(i + 1, cur); cur.removeAt(cur.lastIndex)
                    }
                }
                dfs(0, mutableListOf())
                PyList(out)
            },
            "permutations" to PyBuiltin("permutations") { p, _ ->
                val items = (p[0] as? PyList)?.items ?: (p[0] as? PyTuple)?.items ?: emptyList()
                val r = if (p.size >= 2) num(p[1]).toInt() else items.size
                val out = mutableListOf<PyValue>()
                val used = BooleanArray(items.size)
                fun dfs(cur: MutableList<PyValue>) {
                    if (cur.size == r) { out.add(PyTuple(cur.toList())); return }
                    for (i in items.indices) {
                        if (used[i]) continue
                        used[i] = true; cur.add(items[i]); dfs(cur); cur.removeAt(cur.lastIndex); used[i] = false
                    }
                }
                dfs(mutableListOf())
                PyList(out)
            }
        )
    )

    private fun buildFunctoolsModule(
        invokeCallable: (PyValue, List<PyValue>, Map<String, PyValue>) -> PyValue
    ): PyModule = PyModule(
        "functools",
        linkedMapOf(
            "reduce" to PyBuiltin("reduce") { p, _ ->
                val fn = p[0]
                val seq = when (val arg = p[1]) {
                    is PyList -> arg.items
                    is PyTuple -> arg.items
                    is PyRange -> arg.toSequence().toList()
                    else -> emptyList()
                }
                var acc = if (p.size >= 3) p[2] else seq.firstOrNull()
                    ?: throw PyRuntimeException("TypeError", "reduce() of empty sequence")
                val startIdx = if (p.size >= 3) 0 else 1
                for (i in startIdx until seq.size) {
                    acc = invokeCallable(fn, listOf(acc, seq[i]), emptyMap())
                }
                acc
            }
        )
    )

    private fun buildStatisticsModule(): PyModule = PyModule(
        "statistics",
        linkedMapOf(
            "mean" to PyBuiltin("mean") { p, _ ->
                val nums = extractNums(p[0])
                PyFloat(nums.average())
            },
            "median" to PyBuiltin("median") { p, _ ->
                val nums = extractNums(p[0]).sorted()
                val m = nums.size / 2
                if (nums.size % 2 == 1) PyFloat(nums[m]) else PyFloat((nums[m - 1] + nums[m]) / 2.0)
            },
            "variance" to PyBuiltin("variance") { p, _ ->
                val nums = extractNums(p[0])
                val avg = nums.average()
                PyFloat(nums.sumOf { (it - avg) * (it - avg) } / (nums.size - 1).coerceAtLeast(1))
            },
            "stdev" to PyBuiltin("stdev") { p, _ ->
                val nums = extractNums(p[0])
                val avg = nums.average()
                PyFloat(sqrt(nums.sumOf { (it - avg) * (it - avg) } / (nums.size - 1).coerceAtLeast(1)))
            }
        )
    )

    private fun buildHashlibModule(): PyModule = PyModule(
        "hashlib",
        linkedMapOf(
            "sha256" to PyBuiltin("sha256") { p, _ -> makeHashObj("SHA-256", p.getOrNull(0)) },
            "sha1" to PyBuiltin("sha1") { p, _ -> makeHashObj("SHA-1", p.getOrNull(0)) },
            "md5" to PyBuiltin("md5") { p, _ -> makeHashObj("MD5", p.getOrNull(0)) }
        )
    )

    private fun makeHashObj(alg: String, data: PyValue?): PyInstance {
        val hex = MessageDigest.getInstance(alg)
            .digest((data?.pyStr() ?: "").toByteArray())
            .joinToString("") { "%02x".format(it) }
        return PyInstance(
            PyClass(alg, emptyList(), mutableMapOf()),
            mutableMapOf("hexdigest" to PyBuiltin("hexdigest") { _, _ -> PyStr(hex) })
        )
    }

    private fun buildBase64Module(): PyModule = PyModule(
        "base64",
        linkedMapOf(
            "b64encode" to PyBuiltin("b64encode") { p, _ ->
                PyStr(Base64.encodeToString(p[0].pyStr().toByteArray(), Base64.NO_WRAP))
            },
            "b64decode" to PyBuiltin("b64decode") { p, _ ->
                PyStr(String(Base64.decode(p[0].pyStr(), Base64.DEFAULT)))
            }
        )
    )

    private fun buildStringModule(): PyModule = PyModule(
        "string",
        linkedMapOf(
            "ascii_lowercase" to PyStr("abcdefghijklmnopqrstuvwxyz"),
            "ascii_uppercase" to PyStr("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
            "ascii_letters" to PyStr("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"),
            "digits" to PyStr("0123456789")
        )
    )

    private fun buildCsvModule(): PyModule = PyModule(
        "csv",
        linkedMapOf(
            "reader" to PyBuiltin("reader") { p, _ ->
                val rawLines = when (val arg = p.getOrNull(0)) {
                    is PyList -> arg.items.map { it.pyStr() }
                    is PyStr -> arg.value.lines()
                    else -> emptyList()
                }.filter { it.isNotBlank() }
                val rows = rawLines.map { line ->
                    PyList(StructuredDataRunner.parseCsvRow(line).map { PyStr(it) }.toMutableList())
                }.toMutableList<PyValue>()
                PyList(rows)
            },
            "DictReader" to PyBuiltin("DictReader") { p, _ ->
                val rawLines = when (val arg = p.getOrNull(0)) {
                    is PyList -> arg.items.map { it.pyStr() }
                    is PyStr -> arg.value.lines()
                    else -> emptyList()
                }.filter { it.isNotBlank() }
                if (rawLines.isEmpty()) return@PyBuiltin PyList(mutableListOf())
                val headers = StructuredDataRunner.parseCsvRow(rawLines.first())
                val out = rawLines.drop(1).map { line ->
                    val vals = StructuredDataRunner.parseCsvRow(line)
                    val dict = linkedMapOf<Any, PyValue>()
                    headers.forEachIndexed { idx, h ->
                        dict[PyDict.pyToKey(PyStr(h))] = PyStr(vals.getOrNull(idx).orEmpty())
                    }
                    PyDict(dict)
                }.toMutableList<PyValue>()
                PyList(out)
            }
        )
    )

    private fun extractNums(v: PyValue): List<Double> = when (v) {
        is PyList -> v.items.map { num(it) }
        is PyTuple -> v.items.map { num(it) }
        is PyRange -> v.toSequence().map { it.value.toDouble() }.toList()
        else -> emptyList()
    }
}
