package com.github.kgwnbhr.aoj

import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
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
        assertEquals("AOJ: alice", AojBundle.t(AojDisplayLanguage.JAPANESE, "main.auth.loggedIn", "alice"))
    }
}
