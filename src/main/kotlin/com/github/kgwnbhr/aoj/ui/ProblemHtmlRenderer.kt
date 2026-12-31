package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import kotlin.math.roundToInt

/**
 * Wraps raw AOJ HTML fragments into a self-contained HTML document styled for
 * either light or dark JetBrains IDE themes, normalizing relative resource URLs.
 */
object ProblemHtmlRenderer {
    private const val AOJ_ORIGIN = "https://onlinejudge.u-aizu.ac.jp"
    private val relativeSrcRegex = Regex("""(src|href)\s*=\s*(["'])(?!https?://|data:|mailto:|#)([^"']+)\2""", RegexOption.IGNORE_CASE)

    fun render(
        problem: AojProblemRef,
        rawHtml: String,
        darkTheme: Boolean,
        fontSize: Int = AojSettingsState.DEFAULT_FONT_SIZE,
    ): String {
        val basePx = fontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val smallPx = (basePx - 1).coerceAtLeast(8)
        val monoPx = (basePx - 1).coerceAtLeast(8)
        val h1Px = (basePx * 1.38).roundToInt()
        val h2Px = (basePx * 1.15).roundToInt()
        val h3Px = (basePx * 1.08).roundToInt()

        val rewrittenBody = rewriteRelativeUrls(rawHtml)
        val bg = if (darkTheme) "#1e1f22" else "#ffffff"
        val fg = if (darkTheme) "#bcbec4" else "#1f2328"
        val heading = if (darkTheme) "#e6e8ec" else "#111827"
        val muted = if (darkTheme) "#8c919b" else "#57606a"
        val preBg = if (darkTheme) "#2b2d30" else "#f6f8fa"
        val border = if (darkTheme) "#393b40" else "#d0d7de"
        val link = if (darkTheme) "#589df6" else "#0969da"
        val metaBg = if (darkTheme) "#26282e" else "#f3f4f6"

        val metaHtml = buildString {
            append("""<div class="aoj-meta">""")
            append("""<span class="aoj-id">${escapeHtml(problem.effectiveProblemId)}</span> """)
            append("""<span class="aoj-title">${escapeHtml(problem.title)}</span>""")
            append("""<div class="aoj-limits">""")
            append("""Time Limit: ${problem.timeLimitSec} s &nbsp;|&nbsp; Memory Limit: ${problem.memoryLimitKb} KB""")
            if (!problem.arenaId.isNullOrBlank()) {
                append(""" &nbsp;|&nbsp; Arena: ${escapeHtml(problem.arenaId)} (${escapeHtml(problem.arenaProblemId.orEmpty())})""")
            }
            append("""</div></div>""")
        }

        return """
            <!DOCTYPE html>
            <html lang="ja">
            <head>
              <meta charset="UTF-8" />
              <base href="$AOJ_ORIGIN/" />
              <style>
                body {
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Hiragino Sans", "Noto Sans JP", sans-serif;
                  font-size: ${basePx}px;
                  line-height: 1.65;
                  color: $fg;
                  background-color: $bg;
                  margin: 0;
                  padding: 14px 16px 28px 16px;
                  word-wrap: break-word;
                }
                p, li, td, th {
                  font-size: ${basePx}px;
                }
                .aoj-meta {
                  background: $metaBg;
                  border: 1px solid $border;
                  border-radius: 6px;
                  padding: 10px 12px;
                  margin-bottom: 14px;
                }
                .aoj-id {
                  font-weight: 700;
                  color: $link;
                  margin-right: 6px;
                }
                .aoj-title {
                  font-weight: 600;
                  color: $heading;
                }
                .aoj-limits {
                  margin-top: 4px;
                  font-size: ${smallPx}px;
                  color: $muted;
                }
                h1, h2, h3, h4 {
                  color: $heading;
                  border-bottom: 1px solid $border;
                  padding-bottom: 4px;
                  margin-top: 18px;
                }
                h1 { font-size: ${h1Px}px; }
                h2 { font-size: ${h2Px}px; }
                h3 { font-size: ${h3Px}px; border-bottom: none; }
                a { color: $link; }
                pre {
                  background-color: $preBg;
                  border: 1px solid $border;
                  border-radius: 5px;
                  padding: 10px 12px;
                  overflow-x: auto;
                  font-family: "JetBrains Mono", Menlo, Monaco, Consolas, monospace;
                  font-size: ${monoPx}px;
                  line-height: 1.45;
                }
                code {
                  background-color: $preBg;
                  padding: 1px 4px;
                  border-radius: 3px;
                  font-family: "JetBrains Mono", Menlo, Monaco, Consolas, monospace;
                  font-size: ${monoPx}px;
                }
                table {
                  border-collapse: collapse;
                  margin: 10px 0;
                }
                th, td {
                  border: 1px solid $border;
                  padding: 6px 10px;
                }
                img {
                  max-width: 100%;
                  height: auto;
                  background: #ffffff;
                  border-radius: 4px;
                  padding: 2px;
                }
              </style>
            </head>
            <body>
              $metaHtml
              $rewrittenBody
            </body>
            </html>
        """.trimIndent()
    }

    internal fun rewriteRelativeUrls(html: String): String =
        relativeSrcRegex.replace(html) { m ->
            val attr = m.groupValues[1]
            val quote = m.groupValues[2]
            val path = m.groupValues[3]
            val resolved = when {
                path.startsWith("//") -> "https:$path"
                path.startsWith("/") -> "$AOJ_ORIGIN$path"
                else -> "$AOJ_ORIGIN/$path"
            }
            "$attr=$quote$resolved$quote"
        }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
