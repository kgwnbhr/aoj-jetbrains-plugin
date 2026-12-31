package com.github.kgwnbhr.aoj.ui

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import javax.swing.JComponent

internal interface HtmlViewHandle {
    val component: JComponent
    fun loadHtml(html: String)
}

/**
 * Isolates all references to JCEF classes so ProblemViewerPanel never fails with
 * NoClassDefFoundError when com.intellij.modules.jcef is unavailable or disabled.
 */
internal object JcefHtmlViewFactory {
    fun tryCreate(parentDisposable: Disposable): HtmlViewHandle? =
        try {
            if (!JBCefApp.isSupported()) {
                null
            } else {
                val browser = JBCefBrowser()
                Disposer.register(parentDisposable, browser)
                object : HtmlViewHandle {
                    override val component: JComponent = browser.component
                    override fun loadHtml(html: String) {
                        browser.loadHTML(html)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
}
