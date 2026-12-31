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
        assertEquals("サンプル実行", AojBundle.t(AojDisplayLanguage.JAPANESE, "main.btn.runSamples"))
        assertEquals("Run Samples", AojBundle.t(AojDisplayLanguage.ENGLISH, "main.btn.runSamples"))
        assertEquals("AOJ: alice", AojBundle.t(AojDisplayLanguage.JAPANESE, "main.auth.loggedIn", "alice"))
    }
}
