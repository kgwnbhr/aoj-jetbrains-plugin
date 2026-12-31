package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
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

    private val titleLabel = JBLabel()
    private val createCodeButton = JButton().apply { isEnabled = false }
    private val openWebButton = JButton().apply { isEnabled = false }
    private val reloadButton = JButton().apply { isEnabled = false }

    private val jcefView: HtmlViewHandle? = JcefHtmlViewFactory.tryCreate(this)

    private val fallbackPane: JEditorPane? = if (jcefView == null) {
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
        if (jcefView != null) {
            add(jcefView.component, BorderLayout.CENTER)
        } else {
            add(JBScrollPane(fallbackPane!!), BorderLayout.CENTER)
        }

        applyLocaleTexts(displayLanguage)
        renderPlaceholder(AojBundle.t(displayLanguage, "viewer.placeholder.body"))
    }

    fun setDisplayLanguage(language: AojDisplayLanguage) {
        val changed = displayLanguage != language
        displayLanguage = language
        applyLocaleTexts(language)
        if (currentProblem == null) {
            renderPlaceholder(AojBundle.t(language, "viewer.placeholder.body"))
        } else if (changed) {
            currentProblem?.let { loadProblem(it, forceRefresh = false) }
        }
    }

    private fun applyLocaleTexts(language: AojDisplayLanguage) {
        createCodeButton.text = AojBundle.t(language, "viewer.btn.openCode")
        openWebButton.text = AojBundle.t(language, "viewer.btn.openWeb")
        reloadButton.text = AojBundle.t(language, "viewer.btn.reload")
        if (currentProblem == null) {
            titleLabel.text = AojBundle.t(language, "viewer.placeholder.initial")
        }
    }

    fun loadProblem(problem: AojProblemRef, forceRefresh: Boolean = false) {
        currentProblem = problem
        titleLabel.text = "${problem.effectiveProblemId}  ${problem.title}"
        createCodeButton.isEnabled = true
        openWebButton.isEnabled = true
        reloadButton.isEnabled = true

        val lang = displayLanguage
        renderPlaceholder(AojBundle.t(lang, "viewer.placeholder.loading", problem.effectiveProblemId))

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
                    renderPlaceholder(AojBundle.t(displayLanguage, "viewer.placeholder.failed", e.message ?: e.javaClass.simpleName))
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
        if (jcefView != null) {
            jcefView.loadHtml(html)
        } else {
            fallbackPane?.text = html
            fallbackPane?.caretPosition = 0
        }
    }

    override fun dispose() = Unit
}
