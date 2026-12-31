package com.github.kgwnbhr.aoj

import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import org.junit.Assert.assertEquals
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
        assertEquals("フォントサイズ (px):", AojBundle.t(AojDisplayLanguage.JAPANESE, "settings.label.fontSize"))
        assertEquals("Font size (px):", AojBundle.t(AojDisplayLanguage.ENGLISH, "settings.label.fontSize"))
        assertEquals("AOJ: alice", AojBundle.t(AojDisplayLanguage.JAPANESE, "main.auth.loggedIn", "alice"))
    }

    @Test
    fun clampsFontSizeAndNotifiesListeners() {
        val state = AojSettingsState()
        assertEquals(AojSettingsState.DEFAULT_FONT_SIZE, state.effectiveFontSize())

        var notified: Int? = null
        val listener: (Int) -> Unit = { notified = it }
        state.addFontSizeListener(listener)

        state.fontSize = 20
        state.notifyFontSizeChanged()
        assertEquals(20, notified)

        state.fontSize = 100
        assertEquals(AojSettingsState.MAX_FONT_SIZE, state.effectiveFontSize())

        state.fontSize = 3
        assertEquals(AojSettingsState.MIN_FONT_SIZE, state.effectiveFontSize())

        state.removeFontSizeListener(listener)
    }
}
