package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemDescription
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Disposer
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JEditorPane
import javax.swing.JPanel
import javax.swing.event.HyperlinkEvent

class ProblemViewerPanel(
    parentDisposable: Disposable,
    private val onCreateOrOpenCode: (AojProblemRef) -> Unit,
    private val onDescriptionLoaded: (AojProblemRef, AojProblemDescription) -> Unit,
) : JBPanel<ProblemViewerPanel>(BorderLayout()), Disposable {

    private val api get() = AojApiService.getInstance().client
    private var currentProblem: AojProblemRef? = null
    private var displayLanguage: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()

    private val titleLabel = JBLabel("Select a problem from Browse tab.")
    private val createCodeButton = JButton("Open / Create Code").apply { isEnabled = false }
    private val openWebButton = JButton("Open in Browser").apply { isEnabled = false }
    private val reloadButton = JButton("Reload").apply { isEnabled = false }

    private val cefBrowser: JBCefBrowser? = if (JBCefApp.isSupported()) {
        JBCefBrowser().also { Disposer.register(this, it) }
    } else {
        null
    }

    private val fallbackPane: JEditorPane? = if (cefBrowser == null) {
        JEditorPane("text/html", "").apply {
            isEditable = false
            addHyperlinkListener { e ->
                if (e.eventType == HyperlinkEvent.EventType.ACTIVATED && e.url != null) {
                    BrowserUtil.browse(e.url)
                }
            }
        }
    } else {
        null
    }

    init {
        Disposer.register(parentDisposable, this)

        val header = JPanel(BorderLayout(6, 4)).apply {
            border = JBUI.Borders.empty(6, 8)
            add(titleLabel, BorderLayout.CENTER)
            val actions = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                add(createCodeButton)
                add(openWebButton)
                add(reloadButton)
            }
            add(actions, BorderLayout.EAST)
        }

        createCodeButton.addActionListener {
            currentProblem?.let(onCreateOrOpenCode)
        }
        openWebButton.addActionListener {
            currentProblem?.let { BrowserUtil.browse(it.webUrl) }
        }
        reloadButton.addActionListener {
            currentProblem?.let { loadProblem(it, forceRefresh = true) }
        }

        add(header, BorderLayout.NORTH)
        if (cefBrowser != null) {
            add(cefBrowser.component, BorderLayout.CENTER)
        } else {
            add(JBScrollPane(fallbackPane!!), BorderLayout.CENTER)
        }

        renderPlaceholder("Select a problem in the Browse tab to view its statement.")
    }

    fun setDisplayLanguage(language: AojDisplayLanguage) {
        if (displayLanguage == language) return
        displayLanguage = language
        currentProblem?.let { loadProblem(it, forceRefresh = false) }
    }

    fun loadProblem(problem: AojProblemRef, forceRefresh: Boolean = false) {
        currentProblem = problem
        titleLabel.text = "${problem.effectiveProblemId}  ${problem.title}"
        createCodeButton.isEnabled = true
        openWebButton.isEnabled = true
        reloadButton.isEnabled = true

        renderPlaceholder("Loading problem statement for ${problem.effectiveProblemId}...")

        val lang = displayLanguage
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val desc = if (!problem.arenaId.isNullOrBlank() && !problem.arenaProblemId.isNullOrBlank() && problem.problemId.isBlank()) {
                    api.getArenaDescription(problem.arenaId, problem.arenaProblemId, lang, forceRefresh)
                } else {
                    runCatching {
                        api.getProblemDescription(problem.problemId, lang, forceRefresh)
                    }.getOrElse { err ->
                        if (!problem.arenaId.isNullOrBlank() && !problem.arenaProblemId.isNullOrBlank()) {
                            api.getArenaDescription(problem.arenaId, problem.arenaProblemId, lang, forceRefresh)
                        } else {
                            throw err
                        }
                    }
                }

                val darkTheme = !JBColor.isBright()
                val htmlDoc = ProblemHtmlRenderer.render(problem, desc.html, darkTheme)

                ApplicationManager.getApplication().invokeLater {
                    if (currentProblem?.effectiveProblemId == problem.effectiveProblemId) {
                        setHtml(htmlDoc)
                        onDescriptionLoaded(problem, desc)
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    renderPlaceholder("Failed to load problem statement: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun renderPlaceholder(message: String) {
        val darkTheme = !JBColor.isBright()
        val bg = if (darkTheme) "#1e1f22" else "#ffffff"
        val fg = if (darkTheme) "#9aa0a6" else "#57606a"
        setHtml(
            """
            <!DOCTYPE html>
            <html><body style="background:$bg;color:$fg;font-family:sans-serif;padding:16px;font-size:13px;">
            <p>$message</p>
            </body></html>
            """.trimIndent(),
        )
    }

    private fun setHtml(html: String) {
        if (cefBrowser != null) {
            cefBrowser.loadHTML(html)
        } else {
            fallbackPane?.text = html
            fallbackPane?.caretPosition = 0
        }
    }

    override fun dispose() = Unit
}
