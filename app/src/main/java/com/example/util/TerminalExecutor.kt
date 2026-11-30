package com.example.util

import android.os.Build
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

data class TerminalSessionState(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String = "sh #1",
    val workingDirPath: String = "~/workspace",
    val lines: List<TerminalLine> = listOf(
        TerminalLine("Lereon Studio Shell v2.0 (LEREON Technologies)", TerminalLineType.SYSTEM),
        TerminalLine("Sandbox OS process execution ready. Type 'help' for commands.", TerminalLineType.OUTPUT)
    ),
    val envVars: Map<String, String> = mapOf(
        "IDE" to "Lereon Studio",
        "VENDOR" to "LEREON Technologies",
        "LANG" to "en_US.UTF-8"
    ),
    val isRunning: Boolean = false
)

class TerminalExecutor(private val workspaceRoot: File) {

    @Volatile
    var currentDir: File = workspaceRoot
        private set

    private val customEnvVars = ConcurrentHashMap<String, String>().apply {
        put("IDE", "Lereon Studio")
        put("VENDOR", "LEREON Technologies")
    }

    private val activeProcess = AtomicReference<Process?>(null)

    fun setEnvVar(key: String, value: String) {
        val cleanKey = key.trim()
        if (cleanKey.isNotBlank()) {
            customEnvVars[cleanKey] = value
        }
    }

    fun unsetEnvVar(key: String) {
        customEnvVars.remove(key.trim())
    }

    fun envVarsSnapshot(): Map<String, String> = customEnvVars.toMap()

    fun relativeCwdDisplay(): String {
        val rootPath = workspaceRoot.canonicalPath
        val curPath = currentDir.canonicalPath
        return if (curPath == rootPath) {
            "~/workspace"
        } else if (curPath.startsWith(rootPath + File.separator)) {
            "~/workspace/" + curPath.removePrefix(rootPath + File.separator)
        } else {
            curPath
        }
    }

    fun changeDirectory(targetArg: String): Result<File> {
        val clean = targetArg.trim()
        val candidate = when {
            clean.isEmpty() || clean == "~" -> workspaceRoot
            clean.startsWith("~/") -> File(workspaceRoot, clean.removePrefix("~/"))
            clean.startsWith("/") -> File(clean)
            else -> File(currentDir, clean)
        }.canonicalFile

        if (!candidate.exists() || !candidate.isDirectory) {
            return Result.failure(IllegalArgumentException("cd: no such directory: $targetArg"))
        }
        val rootCanonical = workspaceRoot.canonicalFile
        if (candidate.path != rootCanonical.path &&
            !candidate.path.startsWith(rootCanonical.path + File.separator)
        ) {
            currentDir = rootCanonical
            return Result.success(rootCanonical)
        }
        currentDir = candidate
        return Result.success(candidate)
    }

    private fun resolveShellExecutable(): String {
        val candidates = listOf("/system/bin/sh", "/bin/sh")
        return candidates.firstOrNull { File(it).canExecute() } ?: "sh"
    }

    fun executeProcess(
        command: String,
        sessionEnvOverrides: Map<String, String> = emptyMap(),
        workingDirectoryOverride: File? = null
    ): Flow<TerminalLine> = channelFlow {
        val runDir = workingDirectoryOverride ?: currentDir
        if (!runDir.exists()) runDir.mkdirs()

        val shell = resolveShellExecutable()
        val processBuilder = ProcessBuilder(shell, "-c", command).apply {
            directory(runDir)
            val env = environment()
            env["HOME"] = workspaceRoot.canonicalPath
            env["PWD"] = runDir.canonicalPath
            customEnvVars.forEach { (k, v) -> env[k] = v }
            sessionEnvOverrides.forEach { (k, v) -> env[k] = v }
        }

        val process = try {
            processBuilder.start()
        } catch (e: Exception) {
            send(TerminalLine("Failed to start process: ${e.message}", TerminalLineType.ERROR))
            return@channelFlow
        }

        activeProcess.set(process)
        try {
            coroutineScope {
                val stdoutJob = async(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        var line: String?
                        while (isActive) {
                            line = reader.readLine() ?: break
                            trySend(TerminalLine(line, TerminalLineType.OUTPUT))
                        }
                    }
                }
                val stderrJob = async(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                        var line: String?
                        while (isActive) {
                            line = reader.readLine() ?: break
                            trySend(TerminalLine(line, TerminalLineType.ERROR))
                        }
                    }
                }
                stdoutJob.await()
                stderrJob.await()
            }

            val exitCode = process.waitFor()
            if (exitCode != 0) {
                send(TerminalLine("[exit code $exitCode]", TerminalLineType.ERROR))
            }
        } catch (e: CancellationException) {
            terminateProcess(process)
            send(TerminalLine("[process interrupted]", TerminalLineType.SYSTEM))
            throw e
        } catch (e: Exception) {
            send(TerminalLine("Process error: ${e.message}", TerminalLineType.ERROR))
        } finally {
            activeProcess.compareAndSet(process, null)
            process.destroy()
        }
    }.flowOn(Dispatchers.IO)

    fun cancelRunningProcess() {
        activeProcess.getAndSet(null)?.let { proc ->
            try {
                terminateProcess(proc)
            } catch (_: Exception) {
            }
        }
    }

    private fun terminateProcess(process: Process) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.destroyForcibly()
        } else {
            process.destroy()
        }
    }
}
