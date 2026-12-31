package com.github.kgwnbhr.aoj.runner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputComparatorTest {
    @Test
    fun ignoresTrailingSpacesAndBlankLinesWhenEnabled() {
        assertTrue(OutputComparator.matches("8\n", "8  \r\n\r\n", ignoreTrailingWhitespace = true))
        assertFalse(OutputComparator.matches("8\n", "8  \n", ignoreTrailingWhitespace = false))
    }

    @Test
    fun supportsFloatToleranceComparison() {
        assertTrue(OutputComparator.matches("3.141593\n", "3.14159265\n", floatTolerance = 1e-6))
        assertFalse(OutputComparator.matches("3.141593\n", "3.142\n", floatTolerance = 1e-6))
        assertTrue(OutputComparator.matches("Case 1: 1000.0001\n", "Case 1: 1000.0002\n", floatTolerance = 1e-6))
        assertFalse(OutputComparator.matches("Case 1: 10.0\n", "Case 2: 10.0\n", floatTolerance = 1e-6))
    }
}
