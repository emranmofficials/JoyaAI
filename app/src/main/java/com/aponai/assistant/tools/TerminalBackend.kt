package com.aponai.assistant.tools

import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.math.min

data class TerminalResult(
    val ok: Boolean,
    val command: String,
    val workingDir: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val timedOut: Boolean = false,
    val blockedReason: String? = null,
    val durationMs: Long = 0L
) {
    fun toMarkdownBlock(): String = buildString {
        appendLine("```terminal")
        appendLine("$ $command")
        appendLine("# cwd: $workingDir · exit $exitCode${if (timedOut) " (timed out)" else ""} · ${durationMs}ms")
        val outClean = stdout.trimEnd()
        val errClean = stderr.trimEnd()
        if (outClean.isNotEmpty()) {
            appendLine(outClean)
        }
        if (errClean.isNotEmpty()) {
            if (outClean.isNotEmpty()) appendLine()
            appendLine("[stderr]")
            appendLine(errClean)
        }
        if (outClean.isEmpty() && errClean.isEmpty() && blockedReason.isNullOrBlank()) {
            appendLine("(no output)")
        }
        if (!blockedReason.isNullOrBlank()) {
            appendLine("[blocked] $blockedReason")
        }
        append("```")
    }

    fun toToolJson(): JsonObject = JsonObject().apply {
        addProperty("ok", ok)
        addProperty("command", command)
        addProperty("cwd", workingDir)
        addProperty("exit_code", exitCode)
        addProperty("timed_out", timedOut)
        addProperty("duration_ms", durationMs)
        if (blockedReason != null) addProperty("error", blockedReason)
        addProperty("stdout", stdout)
        addProperty("stderr", stderr)
    }
}

/**
 * Persistent Android-sandbox shell backend powering Joya's Chat Terminal frontend
 * (`$_` mode / `!` prefix) and the `run_terminal` Gemini Live tool.
 *
 * Enforces safety policies (blocks destructive/privilege-escalation/secret-dumping commands),
 * maintains a validated current working directory across commands, bounds captured output size,
 * enforces execution timeouts, and redacts accidental credential patterns from stdout/stderr.
 */
class TerminalBackend(
    private val homeDir: File,
    private val tempDir: File = homeDir,
    private val shellPath: String = "/system/bin/sh"
) {
    private val dirLock = Any()

    init {
        if (!homeDir.exists()) homeDir.mkdirs()
        if (!tempDir.exists()) tempDir.mkdirs()
    }

    @Volatile
    private var currentDir: File = homeDir.canonicalFile

    private val _cwdFlow = MutableStateFlow(currentDir.absolutePath)
    val cwdFlow: StateFlow<String> = _cwdFlow.asStateFlow()

    fun currentWorkingDirectory(): String = synchronized(dirLock) { currentDir.absolutePath }

    fun displayCwd(): String {
        val path = currentWorkingDirectory()
        val homePath = homeDir.canonicalPath
        return when {
            path == homePath -> "~/workspace"
            path.startsWith("$homePath/") -> "~/workspace/${path.removePrefix("$homePath/")}"
            else -> path
        }
    }

    suspend fun execute(
        rawCommand: String,
        timeoutSeconds: Int = DEFAULT_TIMEOUT_SEC
    ): TerminalResult = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val cmd = rawCommand.trim()
        val cwd = currentWorkingDirectory()

        if (cmd.isEmpty()) {
            return@withContext TerminalResult(
                ok = false,
                command = rawCommand,
                workingDir = cwd,
                stdout = "",
                stderr = "Command is empty.",
                exitCode = 1,
                blockedReason = "Command is empty.",
                durationMs = 0L
            )
        }

        val blockReason = checkCommandSafety(cmd)
        if (blockReason != null) {
            return@withContext TerminalResult(
                ok = false,
                command = cmd,
                workingDir = cwd,
                stdout = "",
                stderr = blockReason,
                exitCode = 126,
                blockedReason = blockReason,
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        // Built-in stateful commands so directory navigation & quick inspection persist cleanly
        handleBuiltInCommand(cmd, startedAt)?.let { return@withContext it }

        val clampedTimeout = timeoutSeconds.coerceIn(1, MAX_TIMEOUT_SEC)
        runCatching {
            val resolvedShell = if (File(shellPath).exists()) shellPath else "sh"
            val pb = ProcessBuilder(resolvedShell, "-c", cmd)
                .directory(File(currentWorkingDirectory()))
            pb.environment()["HOME"] = homeDir.canonicalPath
            pb.environment()["TMPDIR"] = tempDir.canonicalPath

            val process = pb.start()
            val outBuffer = ByteArrayOutputStream()
            val errBuffer = ByteArrayOutputStream()

            val outThread = Thread {
                readBounded(process.inputStream, outBuffer)
            }.apply { isDaemon = true; start() }
            val errThread = Thread {
                readBounded(process.errorStream, errBuffer)
            }.apply { isDaemon = true; start() }

            val finished = process.waitFor(clampedTimeout.toLong(), TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                outThread.join(400)
                errThread.join(400)
                val outText = redactSecrets(outBuffer.toString(StandardCharsets.UTF_8.name()))
                val errText = redactSecrets(errBuffer.toString(StandardCharsets.UTF_8.name()))
                return@withContext TerminalResult(
                    ok = false,
                    command = cmd,
                    workingDir = currentWorkingDirectory(),
                    stdout = outText,
                    stderr = if (errText.isBlank()) "Timed out after ${clampedTimeout}s" else errText,
                    exitCode = 124,
                    timedOut = true,
                    blockedReason = "Timed out after ${clampedTimeout}s",
                    durationMs = System.currentTimeMillis() - startedAt
                )
            }

            outThread.join(1_000)
            errThread.join(1_000)
            val exitCode = process.exitValue()
            val outText = redactSecrets(outBuffer.toString(StandardCharsets.UTF_8.name()))
            val errText = redactSecrets(errBuffer.toString(StandardCharsets.UTF_8.name()))

            TerminalResult(
                ok = exitCode == 0,
                command = cmd,
                workingDir = currentWorkingDirectory(),
                stdout = outText,
                stderr = errText,
                exitCode = exitCode,
                timedOut = false,
                durationMs = System.currentTimeMillis() - startedAt
            )
        }.getOrElse { err ->
            TerminalResult(
                ok = false,
                command = cmd,
                workingDir = currentWorkingDirectory(),
                stdout = "",
                stderr = err.message ?: "Shell execution error",
                exitCode = 127,
                blockedReason = err.message ?: "Shell execution error",
                durationMs = System.currentTimeMillis() - startedAt
            )
        }
    }

    private fun handleBuiltInCommand(cmd: String, startedAt: Long): TerminalResult? {
        if (cmd == "pwd") {
            val cwd = currentWorkingDirectory()
            return TerminalResult(
                ok = true,
                command = cmd,
                workingDir = cwd,
                stdout = cwd,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        if (cmd == "help" || cmd == "?") {
            val cwd = currentWorkingDirectory()
            val helpText = """
                Apon AI Android Terminal Backend (App Sandbox Shell)
                Built-ins: cd [dir], pwd, help
                Common commands: ls -la, cat <file>, mkdir <dir>, touch <file>, echo, date, uname -a, id, df -h, ps, getprop
                Tip: In Chat mode, toggle ${'$'}_ or prefix with !cmd (e.g. !ls -la) to run directly.
            """.trimIndent()
            return TerminalResult(
                ok = true,
                command = cmd,
                workingDir = cwd,
                stdout = helpText,
                stderr = "",
                exitCode = 0,
                durationMs = System.currentTimeMillis() - startedAt
            )
        }

        if (cmd == "cd" || cmd.startsWith("cd ")) {
            val targetArg = cmd.removePrefix("cd").trim().trim('"', '\'')
            return synchronized(dirLock) {
                val targetFile = when {
                    targetArg.isEmpty() || targetArg == "~" -> homeDir.canonicalFile
                    targetArg.startsWith("~/") -> File(homeDir, targetArg.removePrefix("~/")).canonicalFile
                    targetArg.startsWith("/") -> File(targetArg).canonicalFile
                    else -> File(currentDir, targetArg).canonicalFile
                }
                if (!targetFile.exists() || !targetFile.isDirectory) {
                    TerminalResult(
                        ok = false,
                        command = cmd,
                        workingDir = currentDir.absolutePath,
                        stdout = "",
                        stderr = "cd: ${targetFile.path}: No such directory",
                        exitCode = 1,
                        durationMs = System.currentTimeMillis() - startedAt
                    )
                } else if (isSensitiveDirectoryPath(targetFile.canonicalPath)) {
                    TerminalResult(
                        ok = false,
                        command = cmd,
                        workingDir = currentDir.absolutePath,
                        stdout = "",
                        stderr = "Blocked: access to private credential storage directories is not allowed.",
                        exitCode = 126,
                        blockedReason = "Access to sensitive storage directory is blocked.",
                        durationMs = System.currentTimeMillis() - startedAt
                    )
                } else {
                    currentDir = targetFile
                    _cwdFlow.value = currentDir.absolutePath
                    TerminalResult(
                        ok = true,
                        command = cmd,
                        workingDir = currentDir.absolutePath,
                        stdout = "Changed directory to ${currentDir.absolutePath}",
                        stderr = "",
                        exitCode = 0,
                        durationMs = System.currentTimeMillis() - startedAt
                    )
                }
            }
        }

        return null
    }

    private fun readBounded(stream: java.io.InputStream, dest: ByteArrayOutputStream) {
        val buf = ByteArray(2048)
        var total = 0
        var truncated = false
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            val remaining = MAX_OUTPUT_BYTES - total
            if (remaining > 0) {
                val toWrite = min(read, remaining)
                dest.write(buf, 0, toWrite)
                total += toWrite
                if (toWrite < read) truncated = true
            } else {
                truncated = true
            }
        }
        if (truncated) {
            dest.write("\n...[output truncated at $MAX_OUTPUT_BYTES bytes]".toByteArray(StandardCharsets.UTF_8))
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_SEC = 10
        const val MAX_TIMEOUT_SEC = 15
        const val MAX_OUTPUT_BYTES = 16 * 1024

        private val BLOCKED_COMMAND_PATTERNS = listOf(
            Regex("""\brm\s+-[^\s]*r[^\s]*f[^\s]*\s+/(?:\s|$|\*)"""),
            Regex("""\brm\s+-[^\s]*f[^\s]*r[^\s]*\s+/(?:\s|$|\*)"""),
            Regex("""\b(mkfs|reboot|shutdown|poweroff|halt|setprop)\b"""),
            Regex("""(^|[;|&])\s*(su|sudo)(\s|$)"""),
            Regex("""\bdd\s+.*\bof=/dev/"""),
            Regex("""\bpm\s+(uninstall|clear|disable)\b"""),
            Regex(""":\(\)\s*\{\s*:\|:&\s*\};:"""),
            Regex("""shared_prefs|joya_secure_prefs|joya_prefs|jaya_secure_prefs|jaya_prefs|speaker_profile|gemini_api_key""", RegexOption.IGNORE_CASE)
        )

        private val SECRET_REDACTION_PATTERNS = listOf(
            Regex("""AIza[0-9A-Za-z_-]{20,}"""),
            Regex("""(?i)Bearer\s+[A-Za-z0-9._-]{16,}""")
        )

        fun checkCommandSafety(command: String): String? {
            val normalized = command.trim()
            if (normalized.isEmpty()) return "Command cannot be blank."
            if (normalized.length > 1000) return "Command exceeds 1000-character safety limit."
            for (pattern in BLOCKED_COMMAND_PATTERNS) {
                if (pattern.containsMatchIn(normalized)) {
                    return "Blocked unsafe or privileged terminal command."
                }
            }
            return null
        }

        fun isSensitiveDirectoryPath(canonicalPath: String): Boolean {
            val lower = canonicalPath.lowercase()
            return lower.contains("/shared_prefs") || lower.endsWith("/shared_prefs")
        }

        fun redactSecrets(text: String): String {
            var clean = text
            for (pattern in SECRET_REDACTION_PATTERNS) {
                clean = pattern.replace(clean, "[REDACTED]")
            }
            return clean
        }

        fun parseDirectTerminalCommand(rawText: String, isTerminalMode: Boolean): String? {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return null
            if (isTerminalMode) return trimmed
            if (trimmed.startsWith("!")) {
                return trimmed.removePrefix("!").trim().takeIf { it.isNotEmpty() }
            }
            if (trimmed.startsWith("/sh ")) {
                return trimmed.removePrefix("/sh ").trim().takeIf { it.isNotEmpty() }
            }
            return null
        }
    }
}
