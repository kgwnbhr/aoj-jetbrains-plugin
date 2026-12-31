package com.github.kgwnbhr.aoj

import org.junit.Assert.assertEquals
import org.junit.Test

class AojPluginSmokeTest {
    @Test
    fun bundleLoadsToolWindowTitle() {
        assertEquals("AOJ", AojBundle.message("toolwindow.title"))
    }
}
