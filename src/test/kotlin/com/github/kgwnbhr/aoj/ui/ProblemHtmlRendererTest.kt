package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojProblemRef
import org.junit.Assert.assertTrue
import org.junit.Test

class ProblemHtmlRendererTest {
    @Test
    fun rewritesRelativeImageAndLinkUrlsToAojOrigin() {
        val raw = """<p><img src="IMAGE/sample.png" /><a href="/problems/0001">link</a><img src="https://example.com/a.png" /></p>"""
        val rewritten = ProblemHtmlRenderer.rewriteRelativeUrls(raw)
        assertTrue(rewritten.contains("""src="https://onlinejudge.u-aizu.ac.jp/IMAGE/sample.png""""))
        assertTrue(rewritten.contains("""href="https://onlinejudge.u-aizu.ac.jp/problems/0001""""))
        assertTrue(rewritten.contains("""src="https://example.com/a.png""""))
    }

    @Test
    fun rendersDarkAndLightThemeMetadataSafely() {
        val ref = AojProblemRef(
            problemId = "ITP1_1_B",
            title = "X <Cubic>",
            timeLimitSec = 2,
            memoryLimitKb = 131072,
            arenaId = "CONTEST_1",
            arenaProblemId = "A",
        )
        val dark = ProblemHtmlRenderer.render(ref, "<p>Body</p>", darkTheme = true)
        assertTrue(dark.contains("#1e1f22"))
        assertTrue(dark.contains("X &lt;Cubic&gt;"))
        assertTrue(dark.contains("Arena: CONTEST_1 (A)"))

        val light = ProblemHtmlRenderer.render(ref, "<p>Body</p>", darkTheme = false)
        assertTrue(light.contains("#ffffff"))
    }

    @Test
    fun scalesFontSizesFromConfiguredBaseSize() {
        val ref = AojProblemRef(
            problemId = "ITP1_1_B",
            title = "X Cubic",
            timeLimitSec = 1,
            memoryLimitKb = 131072,
        )
        val large = ProblemHtmlRenderer.render(ref, "<p>Body</p>", darkTheme = false, fontSize = 18)
        assertTrue(large.contains("font-size: 18px;"))
        assertTrue(large.contains("h1 { font-size: 25px; }"))
        assertTrue(large.contains("font-size: 17px;"))

        val clampedSmall = ProblemHtmlRenderer.render(ref, "<p>Body</p>", darkTheme = false, fontSize = 2)
        assertTrue(clampedSmall.contains("font-size: 9px;"))

        val clampedLarge = ProblemHtmlRenderer.render(ref, "<p>Body</p>", darkTheme = false, fontSize = 99)
        assertTrue(clampedLarge.contains("font-size: 36px;"))
    }
}
