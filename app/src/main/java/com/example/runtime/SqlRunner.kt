package com.example.runtime

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.example.data.local.FileEntity
import com.example.model.TerminalLine
import com.example.model.TerminalLineType

object SqlRunner {

    fun execute(
        filePath: String,
        sqlScript: String,
        workspaceFiles: List<FileEntity> = emptyList()
    ): CodeRunResult {
        val start = System.currentTimeMillis()
        val out = StringBuilder()
        val lines = mutableListOf<TerminalLine>()
        var db: SQLiteDatabase? = null

        try {
            db = SQLiteDatabase.create(null)
            seedWorkspaceTable(db, workspaceFiles)

            val statements = splitSqlStatements(sqlScript)
            if (statements.isEmpty()) {
                val msg = "No SQL statements to execute."
                lines.add(TerminalLine(msg, TerminalLineType.SYSTEM))
                return CodeRunResult(
                    success = true,
                    engineKind = ExecutionEngineKind.SQLITE,
                    engineLabel = ExecutionEngineKind.SQLITE.label,
                    filePath = filePath,
                    stdout = msg,
                    stderr = "",
                    exitCode = 0,
                    durationMs = System.currentTimeMillis() - start,
                    outputLines = lines
                )
            }

            for (stmt in statements) {
                val trimmed = stmt.trim()
                if (trimmed.isEmpty()) continue
                val keyword = trimmed.split(Regex("\\s+")).firstOrNull()?.uppercase().orEmpty()
                if (keyword in setOf("SELECT", "PRAGMA", "WITH", "EXPLAIN", "VALUES")) {
                    db.rawQuery(trimmed, null).use { cursor ->
                        val colNames = cursor.columnNames
                        val rows = mutableListOf<List<String>>()
                        while (cursor.moveToNext()) {
                            val row = (0 until colNames.size).map { col ->
                                try {
                                    cursor.getString(col) ?: "NULL"
                                } catch (_: Exception) {
                                    "<BLOB>"
                                }
                            }
                            rows.add(row)
                        }
                        val formatted = formatAsciiTable(colNames.toList(), rows)
                        out.appendLine(formatted)
                        formatted.lines().forEach {
                            lines.add(TerminalLine(it, TerminalLineType.OUTPUT))
                        }
                        val summary = "(${rows.size} row(s) returned)"
                        out.appendLine(summary)
                        lines.add(TerminalLine(summary, TerminalLineType.SUCCESS))
                    }
                } else {
                    db.execSQL(trimmed)
                    val okMsg = "Executed $keyword statement successfully."
                    out.appendLine(okMsg)
                    lines.add(TerminalLine(okMsg, TerminalLineType.SUCCESS))
                }
            }

            return CodeRunResult(
                success = true,
                engineKind = ExecutionEngineKind.SQLITE,
                engineLabel = ExecutionEngineKind.SQLITE.label,
                filePath = filePath,
                stdout = out.toString().trimEnd(),
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } catch (e: Exception) {
            val err = "SQLite Error: ${e.message ?: e.javaClass.simpleName}"
            lines.add(TerminalLine(err, TerminalLineType.ERROR))
            return CodeRunResult(
                success = false,
                engineKind = ExecutionEngineKind.SQLITE,
                engineLabel = ExecutionEngineKind.SQLITE.label,
                filePath = filePath,
                stdout = out.toString().trimEnd(),
                stderr = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - start,
                outputLines = lines
            )
        } finally {
            try {
                db?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun seedWorkspaceTable(db: SQLiteDatabase, workspaceFiles: List<FileEntity>) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS files (
                id INTEGER PRIMARY KEY,
                name TEXT,
                path TEXT,
                extension TEXT,
                language TEXT,
                size INTEGER,
                git_status TEXT,
                content TEXT
            )
            """.trimIndent()
        )
        workspaceFiles.filter { !it.isFolder }.forEachIndexed { idx, file ->
            val values = ContentValues().apply {
                put("id", if (file.id > 0L) file.id else (idx + 1).toLong())
                put("name", file.name)
                put("path", file.path)
                put("extension", file.extension)
                put("language", file.language.name)
                put("size", file.size)
                put("git_status", file.gitStatus)
                put("content", file.content.take(500))
            }
            db.insert("files", null, values)
        }
    }

    internal fun splitSqlStatements(sql: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < sql.length) {
            val c = sql[i]
            val next = sql.getOrNull(i + 1)
            if (!inSingle && !inDouble && c == '-' && next == '-') {
                while (i < sql.length && sql[i] != '\n') i++
                continue
            }
            if (!inSingle && !inDouble && c == '/' && next == '*') {
                i += 2
                while (i < sql.length - 1 && !(sql[i] == '*' && sql[i + 1] == '/')) i++
                i += 2
                continue
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble
            }
            if (c == ';' && !inSingle && !inDouble) {
                val s = current.toString().trim()
                if (s.isNotEmpty()) result.add(s)
                current.clear()
            } else {
                current.append(c)
            }
            i++
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(tail)
        return result
    }

    private fun formatAsciiTable(headers: List<String>, rows: List<List<String>>): String {
        if (headers.isEmpty()) return "(no columns)"
        val widths = headers.indices.map { col ->
            val maxRow = rows.maxOfOrNull { it.getOrElse(col) { "" }.length } ?: 0
            maxOf(headers[col].length, maxRow).coerceAtMost(32)
        }
        fun pad(s: String, w: Int): String {
            val clipped = if (s.length > w) s.take(w - 1) + "…" else s
            return clipped.padEnd(w)
        }
        val sep = widths.joinToString("-+-", "+-", "-+") { "-".repeat(it) }
        val sb = StringBuilder()
        sb.appendLine(sep)
        sb.appendLine(headers.mapIndexed { idx, h -> pad(h, widths[idx]) }.joinToString(" | ", "| ", " |"))
        sb.appendLine(sep)
        rows.take(100).forEach { row ->
            sb.appendLine(widths.indices.joinToString(" | ", "| ", " |") { col ->
                pad(row.getOrElse(col) { "" }, widths[col])
            })
        }
        sb.append(sep)
        if (rows.size > 100) sb.append("\n... showing first 100 of ${rows.size} rows")
        return sb.toString()
    }
}
