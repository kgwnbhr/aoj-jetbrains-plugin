package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojUser
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.settings.AojSettingsConfigurable
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.github.kgwnbhr.aoj.workspace.ProblemWorkspaceService
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.Disposer
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JPanel

class AojMainPanel(
    private val project: Project,
    parentDisposable: Disposable,
) : JBPanel<AojMainPanel>(BorderLayout()), Disposable {

    private var selectedProblem: AojProblemRef? = null
    private var currentLang: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()

    private val activeProblemLabel = JBLabel()
    private val openCodeButton = JButton().apply { isEnabled = false }
    private val settingsButton = JButton()

    private val tabs = JBTabbedPane()

    private val browserPanel: ProblemBrowserPanel
    private val viewerPanel: ProblemViewerPanel
    private val testRunnerPanel: TestRunnerPanel
    private val submissionPanel: SubmissionPanel

    private val authListener: (AojUser?) -> Unit = { _ ->
        ApplicationManager.getApplication().invokeLater {
            browserPanel.refreshAfterAuthOrAc()
            submissionPanel.refreshHistory()
        }
    }

    private val languageListener: (AojDisplayLanguage) -> Unit = { lang ->
        ApplicationManager.getApplication().invokeLater {
            applyLocale(lang)
        }
    }

    private val settingsListener: () -> Unit = {
        ApplicationManager.getApplication().invokeLater {
            submissionPanel.syncDefaultLanguage()
            browserPanel.refreshAfterAuthOrAc()
        }
    }

    private val fontSizeListener: (Int) -> Unit = { size ->
        ApplicationManager.getApplication().invokeLater {
            applyFontSize(size)
        }
    }

    init {
        Disposer.register(parentDisposable, this)

        testRunnerPanel = TestRunnerPanel(project)
        submissionPanel = SubmissionPanel(
            project = project,
            onAccepted = { browserPanel.refreshAfterAuthOrAc() },
            onRequireLogin = { showLoginDialog() },
        )
        viewerPanel = ProblemViewerPanel(
            parentDisposable = this,
            onDescriptionLoaded = { prob, desc -> testRunnerPanel.onHtmlLoaded(prob, desc.html) },
        )
        browserPanel = ProblemBrowserPanel(
            onProblemSelected = { selectProblem(it, switchToViewer = false) },
            onProblemActivated = { prob ->
                selectProblem(prob, switchToViewer = true)
                createOrOpenCode(prob)
            },
        )

        val header = JPanel(BorderLayout(6, 0)).apply {
            border = JBUI.Borders.empty(6, 8, 4, 8)
            add(activeProblemLabel, BorderLayout.CENTER)
            val rightButtons = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                add(openCodeButton)
                add(settingsButton)
            }
            add(rightButtons, BorderLayout.EAST)
        }

        tabs.addTab(AojBundle.t(currentLang, "main.tab.browse"), browserPanel)
        tabs.addTab(AojBundle.t(currentLang, "main.tab.problem"), viewerPanel)
        tabs.addTab(AojBundle.t(currentLang, "main.tab.test"), testRunnerPanel)
        tabs.addTab(AojBundle.t(currentLang, "main.tab.submit"), submissionPanel)

        settingsButton.addActionListener {
            ShowSettingsUtil.getInstance().showSettingsDialog(project, AojSettingsConfigurable::class.java)
        }

        openCodeButton.addActionListener { selectedProblem?.let { createOrOpenCode(it) } }

        add(header, BorderLayout.NORTH)
        add(tabs, BorderLayout.CENTER)

        AojApiService.getInstance().addAuthListener(authListener)
        AojSettingsState.getInstance().addDisplayLanguageListener(languageListener)
        AojSettingsState.getInstance().addSettingsChangedListener(settingsListener)
        AojSettingsState.getInstance().addFontSizeListener(fontSizeListener)
        applyLocale(currentLang)
        applyFontSize(AojSettingsState.getInstance().effectiveFontSize())

        if (!AojAuthService.getInstance().isLoggedIn()) {
            ApplicationManager.getApplication().executeOnPooledThread {
                AojAuthService.getInstance().tryRestoreSession()
            }
        }
    }

    fun applyLocale(lang: AojDisplayLanguage) {
        currentLang = lang

        settingsButton.text = AojBundle.t(lang, "main.btn.settings")
        openCodeButton.text = AojBundle.t(lang, "main.btn.openCode")

        tabs.setTitleAt(0, AojBundle.t(lang, "main.tab.browse"))
        tabs.setTitleAt(1, AojBundle.t(lang, "main.tab.problem"))
        tabs.setTitleAt(2, AojBundle.t(lang, "main.tab.test"))
        tabs.setTitleAt(3, AojBundle.t(lang, "main.tab.submit"))

        if (selectedProblem == null) {
            activeProblemLabel.text = AojBundle.t(lang, "main.problem.none")
        }

        browserPanel.setDisplayLanguage(lang)
        viewerPanel.setDisplayLanguage(lang)
        testRunnerPanel.applyLocale(lang)
        submissionPanel.applyLocale(lang)

        revalidate()
        repaint()
    }

    fun applyFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        activeProblemLabel.font = activeProblemLabel.font?.deriveFont(clamped.toFloat())
        browserPanel.applyFontSize(clamped)
        viewerPanel.applyFontSize(clamped)
        testRunnerPanel.applyFontSize(clamped)
        submissionPanel.applyFontSize(clamped)
        revalidate()
        repaint()
    }

    fun triggerRunSamplesFromAction() {
        tabs.selectedComponent = testRunnerPanel
        testRunnerPanel.triggerRunAll()
    }

    fun triggerSubmitFromAction() {
        tabs.selectedComponent = submissionPanel
        submissionPanel.triggerSubmit()
    }

    private fun selectProblem(problem: AojProblemRef, switchToViewer: Boolean) {
        selectedProblem = problem
        activeProblemLabel.text = "${problem.effectiveProblemId} — ${problem.title}"
        openCodeButton.isEnabled = true

        viewerPanel.loadProblem(problem)
        testRunnerPanel.setProblem(problem)
        submissionPanel.setProblem(problem)

        if (switchToViewer) {
            tabs.selectedComponent = viewerPanel
        }
    }

    private fun createOrOpenCode(problem: AojProblemRef) {
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                ProblemWorkspaceService.getInstance(project).createOrOpenSolution(problem)
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    Messages.showErrorDialog(
                        project,
                        AojBundle.t(currentLang, "main.error.openCode", e.message ?: e.javaClass.simpleName),
                        AojBundle.message("settings.displayName"),
                    )
                }
            }
        }
    }

    private fun showLoginDialog(): Boolean {
        val dialog = AojLoginDialog(project)
        return dialog.showAndGet() && dialog.loggedInUser != null
    }

    override fun dispose() {
        AojApiService.getInstance().removeAuthListener(authListener)
        AojSettingsState.getInstance().removeDisplayLanguageListener(languageListener)
        AojSettingsState.getInstance().removeSettingsChangedListener(settingsListener)
        AojSettingsState.getInstance().removeFontSizeListener(fontSizeListener)
    }
}
