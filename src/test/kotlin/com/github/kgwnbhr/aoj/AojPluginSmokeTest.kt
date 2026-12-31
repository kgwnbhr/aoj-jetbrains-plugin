package com.github.kgwnbhr.aoj

import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.github.kgwnbhr.aoj.ui.ProblemSequenceNavigator
import com.github.kgwnbhr.aoj.ui.StatusFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AojPluginSmokeTest {
    @Test
    fun bundleLoadsToolWindowTitle() {
        assertEquals("AOJ", AojBundle.message("toolwindow.title"))
    }

    @Test
    fun switchesButtonTextByConfiguredDisplayLanguage() {
        assertEquals("ログイン", AojBundle.t(AojDisplayLanguage.JAPANESE, "main.btn.login"))
        assertEquals("Log In", AojBundle.t(AojDisplayLanguage.ENGLISH, "main.btn.login"))
        assertEquals("すべて実行", AojBundle.t(AojDisplayLanguage.JAPANESE, "test.btn.runAll"))
        assertEquals("Run All", AojBundle.t(AojDisplayLanguage.ENGLISH, "test.btn.runAll"))
        assertEquals("問題文のフォントサイズ (px):", AojBundle.t(AojDisplayLanguage.JAPANESE, "settings.label.problemFontSize"))
        assertEquals("Problem statement font size (px):", AojBundle.t(AojDisplayLanguage.ENGLISH, "settings.label.problemFontSize"))
        assertEquals("コントロールのフォントサイズ (px):", AojBundle.t(AojDisplayLanguage.JAPANESE, "settings.label.uiFontSize"))
        assertEquals("UI / controls font size (px):", AojBundle.t(AojDisplayLanguage.ENGLISH, "settings.label.uiFontSize"))
        assertEquals("AOJ: alice", AojBundle.t(AojDisplayLanguage.JAPANESE, "main.auth.loggedIn", "alice"))
    }

    @Test
    fun clampsSeparateFontSizesMigratesLegacyAndNotifiesListeners() {
        val state = AojSettingsState()
        assertEquals(AojSettingsState.DEFAULT_FONT_SIZE, state.effectiveProblemFontSize())
        assertEquals(AojSettingsState.DEFAULT_FONT_SIZE, state.effectiveUiFontSize())

        var notifiedProb: Int? = null
        var notifiedUi: Int? = null
        val listener: (Int, Int) -> Unit = { p, u ->
            notifiedProb = p
            notifiedUi = u
        }
        state.addFontSizeListener(listener)

        state.problemFontSize = 20
        state.uiFontSize = 15
        state.notifyFontSizeChanged()
        assertEquals(20, notifiedProb)
        assertEquals(15, notifiedUi)

        state.problemFontSize = 100
        state.uiFontSize = 3
        assertEquals(AojSettingsState.MAX_FONT_SIZE, state.effectiveProblemFontSize())
        assertEquals(AojSettingsState.MIN_FONT_SIZE, state.effectiveUiFontSize())

        state.removeFontSizeListener(listener)

        // Legacy beta.9 single fontSize migration
        val migrated = AojSettingsState()
        val legacySource = AojSettingsState().apply { fontSize = 17 }
        migrated.loadState(legacySource)
        assertEquals(17, migrated.effectiveProblemFontSize())
        assertEquals(17, migrated.effectiveUiFontSize())
    }

    @Test
    fun navigatesAcrossProblemsAndRespectsStatusFilter() {
        val seq = listOf(
            AojProblemRef(problemId = "ITP1_1_A", title = "A", isSolved = true),
            AojProblemRef(problemId = "ITP1_1_B", title = "B", isSolved = false),
            AojProblemRef(problemId = "ITP1_1_C", title = "C", isSolved = true),
            AojProblemRef(problemId = "ITP1_1_D", title = "D", isSolved = false),
            AojProblemRef(problemId = "ITP1_2_A", title = "2A", isSolved = false),
        )

        // ALL filter walks seamlessly across topic boundary (ITP1_1_D -> ITP1_2_A)
        val atDAll = ProblemSequenceNavigator.neighbors(seq, "ITP1_1_D", StatusFilter.ALL)
        assertEquals("ITP1_1_C", atDAll.previous?.problemId)
        assertEquals("ITP1_2_A", atDAll.next?.problemId)

        // First / last bounds
        assertNull(ProblemSequenceNavigator.neighbors(seq, "ITP1_1_A", StatusFilter.ALL).previous)
        assertNull(ProblemSequenceNavigator.neighbors(seq, "ITP1_2_A", StatusFilter.ALL).next)

        // UNSOLVED filter skips already-solved C even if current B just became solved
        val seqAfterAc = seq.map { if (it.problemId == "ITP1_1_B") it.copy(isSolved = true) else it }
        val atBAfterAc = ProblemSequenceNavigator.neighbors(seqAfterAc, "ITP1_1_B", StatusFilter.UNSOLVED)
        assertNull(atBAfterAc.previous)
        assertEquals("ITP1_1_D", atBAfterAc.next?.problemId)
    }
}
