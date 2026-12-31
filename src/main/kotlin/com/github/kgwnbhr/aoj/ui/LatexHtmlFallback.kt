package com.github.kgwnbhr.aoj.ui

/**
 * Lightweight LaTeX-to-HTML converter used when ProblemViewerPanel falls back to
 * Swing JEditorPane (which cannot execute JavaScript / KaTeX).
 */
internal object LatexHtmlFallback {
    private val displayMathRegex = Regex("""\$\$(.+?)\$\$|\\\[(.+?)\\\]""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val parenInlineRegex = Regex("""\\\((.+?)\\\)""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val dollarInlineRegex = Regex("""(?<!\\)\$(?!\$)([^$\n]+?)(?<!\\)\$""")

    private val symbols: List<Pair<Regex, String>> = listOf(
        Regex("""\\leq(?![a-zA-Z])|\\le(?![a-zA-Z])""") to "&le;",
        Regex("""\\geq(?![a-zA-Z])|\\ge(?![a-zA-Z])""") to "&ge;",
        Regex("""\\neq(?![a-zA-Z])|\\ne(?![a-zA-Z])""") to "&ne;",
        Regex("""\\times(?![a-zA-Z])""") to "&times;",
        Regex("""\\div(?![a-zA-Z])""") to "&divide;",
        Regex("""\\cdot(?![a-zA-Z])""") to "&middot;",
        Regex("""\\cdots(?![a-zA-Z])|\\ldots(?![a-zA-Z])|\\dots[a-z]*(?![a-zA-Z])""") to "&hellip;",
        Regex("""\\pm(?![a-zA-Z])""") to "&plusmn;",
        Regex("""\\mp(?![a-zA-Z])""") to "&#8723;",
        Regex("""\\infty(?![a-zA-Z])""") to "&infin;",
        Regex("""\\sum(?![a-zA-Z])""") to "&sum;",
        Regex("""\\prod(?![a-zA-Z])""") to "&prod;",
        Regex("""\\lfloor(?![a-zA-Z])""") to "&lfloor;",
        Regex("""\\rfloor(?![a-zA-Z])""") to "&rfloor;",
        Regex("""\\lceil(?![a-zA-Z])""") to "&lceil;",
        Regex("""\\rceil(?![a-zA-Z])""") to "&rceil;",
        Regex("""\\rightarrow(?![a-zA-Z])|\\to(?![a-zA-Z])""") to "&rarr;",
        Regex("""\\leftarrow(?![a-zA-Z])""") to "&larr;",
        Regex("""\\leftrightarrow(?![a-zA-Z])""") to "&harr;",
        Regex("""\\Rightarrow(?![a-zA-Z])""") to "&rArr;",
        Regex("""\\Leftarrow(?![a-zA-Z])""") to "&lArr;",
        Regex("""\\Leftrightarrow(?![a-zA-Z])""") to "&hArr;",
        Regex("""\\in(?![a-zA-Z])""") to "&isin;",
        Regex("""\\notin(?![a-zA-Z])""") to "&notin;",
        Regex("""\\subseteq(?![a-zA-Z])""") to "&sube;",
        Regex("""\\subset(?![a-zA-Z])""") to "&sub;",
        Regex("""\\cup(?![a-zA-Z])""") to "&cup;",
        Regex("""\\cap(?![a-zA-Z])""") to "&cap;",
        Regex("""\\emptyset(?![a-zA-Z])|\\varnothing(?![a-zA-Z])""") to "&empty;",
        Regex("""\\forall(?![a-zA-Z])""") to "&forall;",
        Regex("""\\exists(?![a-zA-Z])""") to "&exist;",
        Regex("""\\approx(?![a-zA-Z])""") to "&asymp;",
        Regex("""\\equiv(?![a-zA-Z])""") to "&equiv;",
        Regex("""\\sim(?![a-zA-Z])""") to "&sim;",
        Regex("""\\bmod(?![a-zA-Z])|\\mod(?![a-zA-Z])""") to " mod ",
        Regex("""\\alpha(?![a-zA-Z])""") to "&alpha;",
        Regex("""\\beta(?![a-zA-Z])""") to "&beta;",
        Regex("""\\gamma(?![a-zA-Z])""") to "&gamma;",
        Regex("""\\delta(?![a-zA-Z])""") to "&delta;",
        Regex("""\\epsilon(?![a-zA-Z])|\\varepsilon(?![a-zA-Z])""") to "&epsilon;",
        Regex("""\\theta(?![a-zA-Z])""") to "&theta;",
        Regex("""\\lambda(?![a-zA-Z])""") to "&lambda;",
        Regex("""\\mu(?![a-zA-Z])""") to "&mu;",
        Regex("""\\pi(?![a-zA-Z])""") to "&pi;",
        Regex("""\\sigma(?![a-zA-Z])""") to "&sigma;",
        Regex("""\\tau(?![a-zA-Z])""") to "&tau;",
        Regex("""\\phi(?![a-zA-Z])|\\varphi(?![a-zA-Z])""") to "&phi;",
        Regex("""\\omega(?![a-zA-Z])""") to "&omega;",
        Regex("""\\Delta(?![a-zA-Z])""") to "&Delta;",
        Regex("""\\Sigma(?![a-zA-Z])""") to "&Sigma;",
        Regex("""\\Pi(?![a-zA-Z])""") to "&Pi;",
        Regex("""\\Omega(?![a-zA-Z])""") to "&Omega;",
        Regex("""\\left(?=[(\[{|.\\])|\\right(?=[)\]}|.\\])""") to "",
        Regex("""\\\{""") to "{",
        Regex("""\\\}""") to "}",
        Regex("""\\(?:quad|qquad|,|;|!| )""") to " ",
    )

    private val fracRegex = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val sqrtRegex = Regex("""\\sqrt\{([^{}]+)\}""")
    private val textCmdRegex = Regex("""\\(?:text|mathrm|mathbf|mathit|mathcal|mathbb|operatorname)\{([^{}]+)\}""")
    private val supBraceRegex = Regex("""\^\{([^{}]+)\}""")
    private val subBraceRegex = Regex("""_\{([^{}]+)\}""")
    private val supCharRegex = Regex("""\^([A-Za-z0-9])""")
    private val subCharRegex = Regex("""_([A-Za-z0-9])""")
    private val escapedDollarRegex = Regex("""\\\$""")

    fun convert(html: String): String {
        var out = displayMathRegex.replace(html) { m ->
            val expr = m.groupValues[1].ifEmpty { m.groupValues[2] }
            """<div class="aoj-math-block">${renderExpr(expr)}</div>"""
        }
        out = parenInlineRegex.replace(out) { m ->
            """<span class="aoj-math">${renderExpr(m.groupValues[1])}</span>"""
        }
        out = dollarInlineRegex.replace(out) { m ->
            val expr = m.groupValues[1]
            // Avoid accidentally converting HTML block tag spans
            if (expr.contains("</p>") || expr.contains("</li>") || expr.contains("</td>") || expr.contains("</pre>")) {
                m.value
            } else {
                """<span class="aoj-math">${renderExpr(expr)}</span>"""
            }
        }
        return escapedDollarRegex.replace(out, "$")
    }

    internal fun renderExpr(raw: String): String {
        var s = raw.trim()
        // Escape bare < and > that aren't already entities
        s = s.replace("&lt;", "\u0001LT\u0001")
            .replace("&gt;", "\u0001GT\u0001")
            .replace("&amp;", "\u0001AMP\u0001")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\u0001LT\u0001", "&lt;")
            .replace("\u0001GT\u0001", "&gt;")
            .replace("\u0001AMP\u0001", "&amp;")

        // Repeatedly expand nested \frac, \sqrt, and text wrappers
        repeat(3) {
            s = fracRegex.replace(s) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
            s = sqrtRegex.replace(s) { "&radic;(${it.groupValues[1]})" }
            s = textCmdRegex.replace(s) { it.groupValues[1] }
        }

        for ((pattern, replacement) in symbols) {
            s = pattern.replace(s, replacement)
        }

        // Convert superscripts and subscripts
        repeat(2) {
            s = supBraceRegex.replace(s) { "<sup>${it.groupValues[1]}</sup>" }
            s = subBraceRegex.replace(s) { "<sub>${it.groupValues[1]}</sub>" }
        }
        s = supCharRegex.replace(s) { "<sup>${it.groupValues[1]}</sup>" }
        s = subCharRegex.replace(s) { "<sub>${it.groupValues[1]}</sub>" }

        // Remove leftover bare grouping braces only if they weren't escaped (already replaced above)
        return s.trim()
    }
}
