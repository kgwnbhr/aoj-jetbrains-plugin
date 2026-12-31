package com.github.kgwnbhr.aoj.runner

import com.github.kgwnbhr.aoj.api.AojSampleCase
import com.github.kgwnbhr.aoj.language.ExecutableEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.absolutePathString

enum class LocalVerdict(val label: String) {
    AC("AC"),
    WA("WA"),
    TLE("TLE"),
    RE("RE"),
    CE("CE"),
    ERR("ERR"),
}

data class LocalCaseResult(
    val sample: AojSampleCase,
    val verdict: LocalVerdict,
    val actualOutput: String = "",
    val stderr: String = "",
    val exitCode: Int? = null,
    val elapsedMs: Long = 0L,
    val message: String = "",
)

data class LocalRunSummary(
    val compileSuccess: Boolean,
    val compileOutput: String = "",
    val compileElapsedMs: Long = 0L,
    val results: List<LocalCaseResult> = emptyList(),
) {
    val allPassed: Boolean
        get() = compileSuccess && results.isNotEmpty() && results.all { it.verdict == LocalVerdict.AC }
}

data class LocalRunConfig(
    val sourceFile: Path,
    val compileCommand: String,
    val runCommand: String,
    val timeLimitSec: Int = 2,
    val ignoreTrailingWhitespace: Boolean = true,
    val floatTolerance: Double? = null,
    val extraPathEntries: String = "",
    val compileTimeoutMs: Long = 30_000L,
)

class LocalTestRunner {
    fun runAll(
        config: LocalRunConfig,
        samples: List<AojSampleCase>,
        onCaseFinished: ((LocalCaseResult) -> Unit)? = null,
    ): LocalRunSummary {
        if (samples.isEmpty()) {
            return LocalRunSummary(compileSuccess = true, results = emptyList())
        }

        val buildDir = Files.createTempDirectory("aoj-companion-run-")
        val isWindows = System.getProperty("os.name", "").lowercase().contains("win")
        val binaryName = if (isWindows) "solution.exe" else "solution"
        val binaryPath = buildDir.resolve(binaryName)
        val envPath = ExecutableEnvironment.buildAugmentedPath(extraEntries = config.extraPathEntries)
        val placeholders = mapOf(
            "{file}" to config.sourceFile.absolutePathString(),
            "{bin}" to binaryPath.absolutePathString(),
            "{dir}" to config.sourceFile.parent.absolutePathString(),
            "{buildDir}" to buildDir.absolutePathString(),
        )

        try {
            var compileOutput = ""
            var compileElapsedMs = 0L

            if (config.compileCommand.isNotBlank()) {
                val compileTokens = expandTokens(config.compileCommand, placeholders)
                val compileStart = System.nanoTime()
                val compileExec = executeProcess(
                    command = compileTokens,
                    workingDir = config.sourceFile.parent.toFile(),
                    stdin = "",
                    timeoutMs = config.compileTimeoutMs,
                    augmentedPath = envPath,
                )
                compileElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - compileStart)
                compileOutput = buildString {
                    if (compileExec.stdout.isNotBlank()) append(compileExec.stdout)
                    if (compileExec.stderr.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append(compileExec.stderr)
                    }
                    if (compileExec.errorMessage.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append(compileExec.errorMessage)
                    }
                }.trim()

                if (compileExec.timedOut || compileExec.exitCode != 0) {
                    val ceResults = samples.map { sample ->
                        val res = LocalCaseResult(
                            sample = sample,
                            verdict = LocalVerdict.CE,
                            stderr = compileOutput.ifBlank { "Compilation failed." },
                            exitCode = compileExec.exitCode,
                            elapsedMs = compileElapsedMs,
                            message = if (compileExec.timedOut) "Compilation timed out" else "Compilation failed",
                        )
                        onCaseFinished?.invoke(res)
                        res
                    }
                    return LocalRunSummary(
                        compileSuccess = false,
                        compileOutput = compileOutput,
                        compileElapsedMs = compileElapsedMs,
                        results = ceResults,
                    )
                }
            }

            val runTokens = expandTokens(config.runCommand, placeholders)
            val runTimeoutMs = (config.timeLimitSec.coerceAtLeast(1) * 1000L + 500L).coerceAtLeast(1_500L)
            val results = mutableListOf<LocalCaseResult>()

            for (sample in samples) {
                val startNs = System.nanoTime()
                val exec = executeProcess(
                    command = runTokens,
                    workingDir = config.sourceFile.parent.toFile(),
                    stdin = sample.input,
                    timeoutMs = runTimeoutMs,
                    augmentedPath = envPath,
                )
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

                val caseResult = when {
                    exec.errorMessage.isNotBlank() -> LocalCaseResult(
                        sample = sample,
                        verdict = LocalVerdict.ERR,
                        actualOutput = exec.stdout,
                        stderr = exec.errorMessage,
                        elapsedMs = elapsedMs,
                        message = exec.errorMessage,
                    )
                    exec.timedOut -> LocalCaseResult(
                        sample = sample,
                        verdict = LocalVerdict.TLE,
                        actualOutput = exec.stdout,
                        stderr = exec.stderr,
                        elapsedMs = elapsedMs,
                        message = "Exceeded ${runTimeoutMs}ms limit",
                    )
                    exec.exitCode != 0 -> LocalCaseResult(
                        sample = sample,
                        verdict = LocalVerdict.RE,
                        actualOutput = exec.stdout,
                        stderr = exec.stderr,
                        exitCode = exec.exitCode,
                        elapsedMs = elapsedMs,
                        message = "Exited with code ${exec.exitCode}",
                    )
                    OutputComparator.matches(
                        expected = sample.output,
                        actual = exec.stdout,
                        ignoreTrailingWhitespace = config.ignoreTrailingWhitespace,
                        floatTolerance = config.floatTolerance,
                    ) -> LocalCaseResult(
                        sample = sample,
                        verdict = LocalVerdict.AC,
                        actualOutput = exec.stdout,
                        stderr = exec.stderr,
                        exitCode = 0,
                        elapsedMs = elapsedMs,
                        message = "Passed",
                    )
                    else -> LocalCaseResult(
                        sample = sample,
                        verdict = LocalVerdict.WA,
                        actualOutput = exec.stdout,
                        stderr = exec.stderr,
                        exitCode = 0,
                        elapsedMs = elapsedMs,
                        message = "Output mismatch",
                    )
                }

                results.add(caseResult)
                onCaseFinished?.invoke(caseResult)
            }

            return LocalRunSummary(
                compileSuccess = true,
                compileOutput = compileOutput,
                compileElapsedMs = compileElapsedMs,
                results = results,
            )
        } finally {
            runCatching { buildDir.toFile().deleteRecursively() }
        }
    }

    private fun expandTokens(command: String, placeholders: Map<String, String>): List<String> =
        ExecutableEnvironment.tokenizeCommand(command).map { token ->
            var expanded = token
            for ((key, value) in placeholders) {
                expanded = expanded.replace(key, value)
            }
            expanded
        }

    private data class ProcessExecutionResult(
        val exitCode: Int? = null,
        val stdout: String = "",
        val stderr: String = "",
        val timedOut: Boolean = false,
        val errorMessage: String = "",
    )

    private fun executeProcess(
        command: List<String>,
        workingDir: File,
        stdin: String,
        timeoutMs: Long,
        augmentedPath: String,
    ): ProcessExecutionResult {
        if (command.isEmpty()) {
            return ProcessExecutionResult(errorMessage = "Empty command")
        }

        val process = try {
            ProcessBuilder(command)
                .directory(workingDir)
                .apply {
                    environment()["PATH"] = augmentedPath
                }
                .start()
        } catch (e: Exception) {
            return ProcessExecutionResult(
                errorMessage = "Failed to start '${command.first()}': ${e.message}. Check your PATH or AOJ Companion Settings.",
            )
        }

        val stdoutBuf = ByteArrayOutputStream()
        val stderrBuf = ByteArrayOutputStream()

        val stdoutThread = Thread { readBounded(process.inputStream, stdoutBuf, MAX_OUTPUT_BYTES) }.apply {
            isDaemon = true
            start()
        }
        val stderrThread = Thread { readBounded(process.errorStream, stderrBuf, MAX_OUTPUT_BYTES) }.apply {
            isDaemon = true
            start()
        }

        val stdinThread = Thread {
            runCatching {
                process.outputStream.use { out ->
                    out.write(stdin.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            runCatching {
                process.descendants().forEach { it.destroyForcibly() }
            }
            process.destroyForcibly()
            process.waitFor(500, TimeUnit.MILLISECONDS)
        }

        stdoutThread.join(1_000)
        stderrThread.join(1_000)
        stdinThread.join(500)

        return ProcessExecutionResult(
            exitCode = if (finished) process.exitValue() else null,
            stdout = stdoutBuf.toString(StandardCharsets.UTF_8),
            stderr = stderrBuf.toString(StandardCharsets.UTF_8),
            timedOut = !finished,
        )
    }

    private fun readBounded(input: InputStream, output: ByteArrayOutputStream, maxBytes: Int) {
        val buffer = ByteArray(8192)
        var total = 0
        runCatching {
            input.use { stream ->
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    val remaining = maxBytes - total
                    if (remaining > 0) {
                        val toWrite = minOf(read, remaining)
                        output.write(buffer, 0, toWrite)
                        total += toWrite
                    }
                }
            }
        }
    }

    companion object {
        private const val MAX_OUTPUT_BYTES = 2 * 1024 * 1024
    }
}
