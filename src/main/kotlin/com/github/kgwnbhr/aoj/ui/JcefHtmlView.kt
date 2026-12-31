package com.github.kgwnbhr.aoj.ui

import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.Logger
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
    private val log = Logger.getInstance(JcefHtmlViewFactory::class.java)

    fun tryCreate(parentDisposable: Disposable): HtmlViewHandle? =
        try {
            if (!JBCefApp.isSupported()) {
                log.info("JBCefApp is not supported in this runtime; falling back to Swing HTML viewer.")
                null
            } else {
                val browser = JBCefBrowser()
                Disposer.register(parentDisposable, browser)
                log.info("Initialized AOJ ProblemViewerPanel with JCEF browser.")
                object : HtmlViewHandle {
                    override val component: JComponent = browser.component
                    override fun loadHtml(html: String) {
                        browser.loadHTML(html)
                    }
                }
            }
        } catch (t: Throwable) {
            log.info("JCEF unavailable (${t.javaClass.simpleName}: ${t.message}); falling back to Swing HTML viewer.")
            null
        }
}
