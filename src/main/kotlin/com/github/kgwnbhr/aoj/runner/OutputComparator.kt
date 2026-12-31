package com.github.kgwnbhr.aoj.runner

import kotlin.math.abs
import kotlin.math.max

object OutputComparator {
    fun matches(
        expected: String,
        actual: String,
        ignoreTrailingWhitespace: Boolean = true,
        floatTolerance: Double? = null,
    ): Boolean {
        if (floatTolerance != null) {
            return matchesWithFloatTolerance(expected, actual, floatTolerance)
        }
        val normExpected = normalize(expected, ignoreTrailingWhitespace)
        val normActual = normalize(actual, ignoreTrailingWhitespace)
        return normExpected == normActual
    }

    fun normalize(text: String, ignoreTrailingWhitespace: Boolean): String {
        val unified = text.replace("\r\n", "\n").replace("\r", "\n")
        if (!ignoreTrailingWhitespace) return unified
        val lines = unified.split("\n").map { it.trimEnd(' ', '\t') }.toMutableList()
        while (lines.isNotEmpty() && lines.last().isEmpty()) {
            lines.removeAt(lines.lastIndex)
        }
        return lines.joinToString("\n")
    }

    private fun matchesWithFloatTolerance(expected: String, actual: String, tolerance: Double): Boolean {
        val expectedTokens = expected.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val actualTokens = actual.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (expectedTokens.size != actualTokens.size) return false

        for (i in expectedTokens.indices) {
            val exp = expectedTokens[i]
            val act = actualTokens[i]
            if (exp == act) continue

            val expNum = exp.toDoubleOrNull()
            val actNum = act.toDoubleOrNull()
            if (expNum == null || actNum == null || expNum.isNaN() || actNum.isNaN()) {
                return false
            }
            val diff = abs(expNum - actNum)
            val threshold = tolerance * max(1.0, abs(expNum))
            if (diff > threshold) {
                return false
            }
        }
        return true
    }
}
