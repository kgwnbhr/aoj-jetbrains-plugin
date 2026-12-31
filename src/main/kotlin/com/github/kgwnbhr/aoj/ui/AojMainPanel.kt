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
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JPanel

class AojMainPanel(
    private val project: Project,
    parentDisposable: Disposable,
) : JBPanel<AojMainPanel>(BorderLayout()), Disposable {

    private var selectedProblem: AojProblemRef? = null
    private var currentLang: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()

    private val prevProblemButton = JButton("←").apply {
        isEnabled = false
        margin = JBUI.insets(2, 6)
    }
    private val nextProblemButton = JButton("→").apply {
        isEnabled = false
        margin = JBUI.insets(2, 6)
    }
    private val activeProblemLabel = JBLabel()
    private val openCodeButton = JButton().apply { isEnabled = false }
    private val settingsButton = JButton()

    private val tabs = JBTabbedPane()

    private val browserPanel: ProblemBrowserPanel
    private val viewerPanel: ProblemViewerPanel
    private val testRunnerPanel: TestRunnerPanel
    private val submissionPanel: SubmissionPanel
    private val solutionsPanel: SolutionsPanel

    private val authListener: (AojUser?) -> Unit = { _ ->
        ApplicationManager.getApplication().invokeLater {
            browserPanel.refreshAfterAuthOrAc()
            submissionPanel.refreshHistory()
            solutionsPanel.onStateChanged()
            updateNavigationButtons()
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
            solutionsPanel.onStateChanged()
            updateNavigationButtons()
        }
    }

    private val fontSizeListener: (Int, Int) -> Unit = { problemSize, uiSize ->
        ApplicationManager.getApplication().invokeLater {
            applyFontSizes(problemSize, uiSize)
        }
    }

    init {
        Disposer.register(parentDisposable, this)

        testRunnerPanel = TestRunnerPanel(project)
        solutionsPanel = SolutionsPanel(project, parentDisposable = this)
        submissionPanel = SubmissionPanel(
            project = project,
            onAccepted = {
                selectedProblem?.problemId?.let { browserPanel.markProblemSolvedInNavigation(it) }
                browserPanel.refreshAfterAuthOrAc()
                solutionsPanel.onStateChanged()
                updateNavigationButtons()
            },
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
            onNavigationContextChanged = { updateNavigationButtons() },
        )

        val header = JPanel(BorderLayout(6, 0)).apply {
            border = JBUI.Borders.empty(6, 8, 4, 8)
            val navButtons = JPanel(FlowLayout(FlowLayout.LEFT, 2, 0)).apply {
                add(prevProblemButton)
                add(nextProblemButton)
            }
            add(navButtons, BorderLayout.WEST)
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
        tabs.addTab(AojBundle.t(currentLang, "main.tab.solutions"), solutionsPanel)

        tabs.addChangeListener {
            if (tabs.selectedComponent === solutionsPanel) {
                solutionsPanel.onTabActivated()
            } else {
                solutionsPanel.onTabDeactivated()
            }
        }

        prevProblemButton.addActionListener { navigateRelative(forward = false) }
        nextProblemButton.addActionListener { navigateRelative(forward = true) }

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
        val settings = AojSettingsState.getInstance()
        applyFontSizes(settings.effectiveProblemFontSize(), settings.effectiveUiFontSize())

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
        tabs.setTitleAt(4, AojBundle.t(lang, "main.tab.solutions"))

        if (selectedProblem == null) {
            activeProblemLabel.text = AojBundle.t(lang, "main.problem.none")
        }

        browserPanel.setDisplayLanguage(lang)
        viewerPanel.setDisplayLanguage(lang)
        testRunnerPanel.applyLocale(lang)
        submissionPanel.applyLocale(lang)
        solutionsPanel.applyLocale(lang)
        updateNavigationButtons()

        revalidate()
        repaint()
    }

    fun applyFontSizes(problemFontSize: Int, uiFontSize: Int) {
        val probClamped = problemFontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val uiClamped = uiFontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val uiF = uiClamped.toFloat()

        prevProblemButton.font = prevProblemButton.font?.deriveFont(uiF)
        nextProblemButton.font = nextProblemButton.font?.deriveFont(uiF)
        updateNavButtonSize(prevProblemButton)
        updateNavButtonSize(nextProblemButton)
        activeProblemLabel.font = activeProblemLabel.font?.deriveFont(uiF)
        openCodeButton.font = openCodeButton.font?.deriveFont(uiF)
        settingsButton.font = settingsButton.font?.deriveFont(uiF)
        tabs.font = tabs.font?.deriveFont(uiF)

        browserPanel.applyFontSize(uiClamped)
        viewerPanel.applyFontSize(probClamped)
        testRunnerPanel.applyFontSize(uiClamped)
        submissionPanel.applyFontSize(uiClamped)
        solutionsPanel.applyFontSize(uiClamped)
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
        solutionsPanel.setProblem(problem)
        updateNavigationButtons()

        if (switchToViewer) {
            tabs.selectedComponent = viewerPanel
        }
    }

    private fun navigateRelative(forward: Boolean) {
        val neighbors = browserPanel.getNavigationNeighbors(selectedProblem)
        val target = (if (forward) neighbors.next else neighbors.previous) ?: return
        browserPanel.selectProblemInTreeIfVisible(target)
        selectProblem(target, switchToViewer = true)
    }

    private fun updateNavButtonSize(btn: JButton) {
        btn.preferredSize = null
        val pref = btn.preferredSize
        val textW = btn.getFontMetrics(btn.font).stringWidth(btn.text)
        val w = (textW + JBUI.scale(18)).coerceAtLeast(JBUI.scale(30))
        btn.preferredSize = Dimension(w, pref.height)
    }

    private fun updateNavigationButtons() {
        val neighbors = browserPanel.getNavigationNeighbors(selectedProblem)
        val prev = neighbors.previous
        val next = neighbors.next
        prevProblemButton.isEnabled = prev != null
        nextProblemButton.isEnabled = next != null
        prevProblemButton.toolTipText = if (prev != null) {
            AojBundle.t(currentLang, "main.nav.prev", prev.effectiveProblemId, prev.title)
        } else {
            AojBundle.t(currentLang, "main.nav.prevNone")
        }
        nextProblemButton.toolTipText = if (next != null) {
            AojBundle.t(currentLang, "main.nav.next", next.effectiveProblemId, next.title)
        } else {
            AojBundle.t(currentLang, "main.nav.nextNone")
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
