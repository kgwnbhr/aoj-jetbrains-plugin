package com.github.kgwnbhr.aoj.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleHtmlParserTest {
    @Test
    fun extractsMultipleEnglishSamples() {
        val html = """
            <H1>x の 3 乗</H1>
            <H2>Sample Input 1</H2>
            <pre>
            2
            </pre>
            <H2>Sample Output 1</H2>
            <pre>
            8
            </pre>
            <H2>Sample Input 2</H2>
            <pre>
            3
            </pre>
            <H2>Sample Output 2</H2>
            <pre>
            27
            </pre>
        """.trimIndent()

        val samples = SampleHtmlParser.parse("ITP1_1_B", html)
        assertEquals(2, samples.size)
        assertEquals(1, samples[0].serial)
        assertEquals("2\n", samples[0].input)
        assertEquals("8\n", samples[0].output)
        assertEquals(2, samples[1].serial)
        assertEquals("3\n", samples[1].input)
        assertEquals("27\n", samples[1].output)
    }

    @Test
    fun extractsJapaneseHeadingsAndDecodesHtmlEntities() {
        val html = """
            <h3>入力例 1</h3>
            <pre>1 &lt; 2 &amp; 3 &gt; 0</pre>
            <h3>出力例 1</h3>
            <pre>&quot;YES&quot; &#39;ok&#39;</pre>
        """.trimIndent()

        val samples = SampleHtmlParser.parse("0001", html)
        assertEquals(1, samples.size)
        assertEquals("1 < 2 & 3 > 0\n", samples[0].input)
        assertEquals("\"YES\" 'ok'\n", samples[0].output)
    }

    @Test
    fun returnsEmptyListWhenNoSampleHeadingsExist() {
        val samples = SampleHtmlParser.parse("ITP1_1_A", "<h1>Hello World</h1><p>No sample input</p>")
        assertTrue(samples.isEmpty())
    }
}
