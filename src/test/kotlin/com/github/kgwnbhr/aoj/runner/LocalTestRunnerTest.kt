package com.github.kgwnbhr.aoj.runner

import com.github.kgwnbhr.aoj.api.AojSampleCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class LocalTestRunnerTest {
    private val runner = LocalTestRunner()

    @Test
    fun runsSamplesAndDetectsAcAndWa() {
        val dir = Files.createTempDirectory("aoj-runner-test-")
        try {
            val script = dir.resolve("solve.py")
            Files.writeString(
                script,
                """
                import sys
                x = int(sys.stdin.read().strip())
                print(x ** 3)
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8,
            )

            val summary = runner.runAll(
                config = LocalRunConfig(
                    sourceFile = script,
                    compileCommand = "",
                    runCommand = "python3 {file}",
                    timeLimitSec = 2,
                ),
                samples = listOf(
                    AojSampleCase("ITP1_1_B", 1, "2\n", "8\n"),
                    AojSampleCase("ITP1_1_B", 2, "3\n", "999\n"),
                ),
            )

            assertTrue(summary.compileSuccess)
            assertEquals(2, summary.results.size)
            assertEquals(LocalVerdict.AC, summary.results[0].verdict)
            assertEquals(LocalVerdict.WA, summary.results[1].verdict)
            assertEquals("27\n", summary.results[1].actualOutput)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun detectsRuntimeErrorAndTimeout() {
        val dir = Files.createTempDirectory("aoj-runner-err-test-")
        try {
            val reScript = dir.resolve("re.py")
            Files.writeString(reScript, "import sys\nsys.exit(2)\n", StandardCharsets.UTF_8)

            val reSummary = runner.runAll(
                config = LocalRunConfig(sourceFile = reScript, compileCommand = "", runCommand = "python3 {file}", timeLimitSec = 1),
                samples = listOf(AojSampleCase("P1", 1, "", "")),
            )
            assertEquals(LocalVerdict.RE, reSummary.results[0].verdict)
            assertEquals(2, reSummary.results[0].exitCode)

            val tleScript = dir.resolve("tle.py")
            Files.writeString(tleScript, "import time\ntime.sleep(10)\n", StandardCharsets.UTF_8)

            val tleSummary = runner.runAll(
                config = LocalRunConfig(sourceFile = tleScript, compileCommand = "", runCommand = "python3 {file}", timeLimitSec = 1),
                samples = listOf(AojSampleCase("P1", 1, "", "")),
            )
            assertEquals(LocalVerdict.TLE, tleSummary.results[0].verdict)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun reportsCompileErrorWithoutRunningSamples() {
        val dir = Files.createTempDirectory("aoj-runner-ce-test-")
        try {
            val src = dir.resolve("bad.py")
            Files.writeString(src, "def broken(:\n", StandardCharsets.UTF_8)

            val summary = runner.runAll(
                config = LocalRunConfig(
                    sourceFile = src,
                    compileCommand = "python3 -m py_compile {file}",
                    runCommand = "python3 {file}",
                    timeLimitSec = 1,
                ),
                samples = listOf(AojSampleCase("P1", 1, "1\n", "1\n")),
            )
            assertFalse(summary.compileSuccess)
            assertEquals(LocalVerdict.CE, summary.results[0].verdict)
            assertTrue(summary.compileOutput.isNotBlank())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
