package com.github.kgwnbhr.aoj.api

/**
 * Fallback parser for extracting sample input/output pairs from AOJ problem HTML
 * when the Data API returns an empty list (common for older or contest problems).
 */
object SampleHtmlParser {
    private val headingAndPreRegex = Regex(
        pattern = """<h[1-6][^>]*>(.*?)</h[1-6]>\s*(?:<p[^>]*>.*?</p>\s*)*<pre[^>]*>(.*?)</pre>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private val inputHeadingRegex = Regex(
        pattern = """sample\s+input|input\s+example|入力例""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val outputHeadingRegex = Regex(
        pattern = """sample\s+output|output\s+example|出力例""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val htmlTagRegex = Regex("<[^>]+>")
    private val numericEntityRegex = Regex("&#(x?[0-9a-fA-F]+);")

    fun parse(problemId: String, html: String): List<AojSampleCase> {
        if (html.isBlank()) return emptyList()

        val inputs = mutableListOf<String>()
        val outputs = mutableListOf<String>()

        for (match in headingAndPreRegex.findAll(html)) {
            val rawHeading = decodeHtml(htmlTagRegex.replace(match.groupValues[1], "")).trim()
            val rawPre = normalizePreContent(decodeHtml(htmlTagRegex.replace(match.groupValues[2], "")))

            when {
                inputHeadingRegex.containsMatchIn(rawHeading) -> inputs.add(rawPre)
                outputHeadingRegex.containsMatchIn(rawHeading) -> outputs.add(rawPre)
            }
        }

        val count = minOf(inputs.size, outputs.size)
        return (0 until count).map { idx ->
            AojSampleCase(
                problemId = problemId,
                serial = idx + 1,
                input = inputs[idx],
                output = outputs[idx],
            )
        }
    }

    private fun normalizePreContent(raw: String): String {
        val unified = raw.replace("\r\n", "\n").replace("\r", "\n")
        val trimmedLeading = unified.removePrefix("\n")
        return if (trimmedLeading.isEmpty() || trimmedLeading.endsWith("\n")) {
            trimmedLeading
        } else {
            "$trimmedLeading\n"
        }
    }

    internal fun decodeHtml(text: String): String {
        val decodedNamed = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        return numericEntityRegex.replace(decodedNamed) { match ->
            val raw = match.groupValues[1]
            val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                match.value
            }
        }
    }
}
