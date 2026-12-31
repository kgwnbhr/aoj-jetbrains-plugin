package com.github.kgwnbhr.aoj.ui

import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Loads bundled offline KaTeX assets (MIT License) from plugin resources and inlines
 * its WOFF2 font files as base64 data URIs so math rendering works offline inside JCEF
 * even when <base href="https://onlinejudge.u-aizu.ac.jp/" /> is set.
 */
internal object KaTeXAssets {
    private val fontFaceSrcRegex = Regex(
        """src:url\(fonts/([^)]+\.woff2)\) format\("woff2"\)(?:,url\(fonts/[^)]+\) format\("[^"]+"\))*""",
    )

    val katexJs: String by lazy { loadText("/katex/katex.min.js").orEmpty() }
    val autoRenderJs: String by lazy { loadText("/katex/auto-render.min.js").orEmpty() }

    val inlinedCss: String by lazy {
        val rawCss = loadText("/katex/katex.min.css") ?: return@lazy ""
        fontFaceSrcRegex.replace(rawCss) { match ->
            val fontFile = match.groupValues[1]
            val bytes = loadBytes("/katex/fonts/$fontFile")
            if (bytes != null) {
                val b64 = Base64.getEncoder().encodeToString(bytes)
                """src:url(data:font/woff2;base64,$b64) format("woff2")"""
            } else {
                match.value
            }
        }
    }

    val isAvailable: Boolean
        get() = katexJs.isNotEmpty() && autoRenderJs.isNotEmpty() && inlinedCss.isNotEmpty()

    private fun loadText(path: String): String? =
        loadBytes(path)?.toString(StandardCharsets.UTF_8)

    private fun loadBytes(path: String): ByteArray? =
        KaTeXAssets::class.java.getResourceAsStream(path)?.use { it.readBytes() }
}
