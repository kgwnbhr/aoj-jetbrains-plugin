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
import com.intellij.openapi.ui.ComboBox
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
    private var syncingLangCombo = false

    private val authStatusLabel = JBLabel()
    private val authButton = JButton()
    private val displayLangCombo = ComboBox(AojDisplayLanguage.entries.toTypedArray()).apply {
        selectedItem = currentLang
    }
    private val settingsButton = JButton()

    private val activeProblemLabel = JBLabel()
    private val openCodeButton = JButton().apply { isEnabled = false }
    private val runSamplesButton = JButton().apply { isEnabled = false }
    private val submitQuickButton = JButton().apply { isEnabled = false }

    private val tabs = JBTabbedPane()

    private val browserPanel: ProblemBrowserPanel
    private val viewerPanel: ProblemViewerPanel
    private val testRunnerPanel: TestRunnerPanel
    private val submissionPanel: SubmissionPanel

    private val authListener: (AojUser?) -> Unit = { user ->
        ApplicationManager.getApplication().invokeLater {
            updateAuthUi(user)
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
            onCreateOrOpenCode = { createOrOpenCode(it) },
            onDescriptionLoaded = { prob, desc -> testRunnerPanel.onHtmlLoaded(prob, desc.html) },
        )
        browserPanel = ProblemBrowserPanel(
            onProblemSelected = { selectProblem(it, switchToViewer = false) },
            onProblemActivated = { prob ->
                selectProblem(prob, switchToViewer = true)
                createOrOpenCode(prob)
            },
        )

        val topRow = JPanel(BorderLayout(6, 0)).apply {
            add(authStatusLabel, BorderLayout.WEST)
            val rightControls = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                add(displayLangCombo)
                add(authButton)
                add(settingsButton)
            }
            add(rightControls, BorderLayout.EAST)
        }

        val quickRow = JPanel(BorderLayout(6, 0)).apply {
            add(activeProblemLabel, BorderLayout.CENTER)
            val actions = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                add(openCodeButton)
                add(runSamplesButton)
                add(submitQuickButton)
            }
            add(actions, BorderLayout.EAST)
        }

        val header = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(6, 8, 4, 8)
            add(topRow, BorderLayout.NORTH)
            add(quickRow, BorderLayout.SOUTH)
        }

        tabs.addTab(AojBundle.t(currentLang, "main.tab.browse"), browserPanel)
        tabs.addTab(AojBundle.t(currentLang, "main.tab.problem"), viewerPanel)
        tabs.addTab(AojBundle.t(currentLang, "main.tab.test"), testRunnerPanel)
        tabs.addTab(AojBundle.t(currentLang, "main.tab.submit"), submissionPanel)

        authButton.addActionListener {
            if (AojAuthService.getInstance().isLoggedIn()) {
                val res = Messages.showYesNoCancelDialog(
                    project,
                    AojBundle.t(currentLang, "main.logout.message"),
                    AojBundle.t(currentLang, "main.logout.title"),
                    AojBundle.t(currentLang, "main.logout.confirm"),
                    AojBundle.t(currentLang, "main.logout.forget"),
                    AojBundle.t(currentLang, "main.logout.cancel"),
                    Messages.getQuestionIcon(),
                )
                if (res == Messages.YES || res == Messages.NO) {
                    val forget = (res == Messages.NO)
                    ApplicationManager.getApplication().executeOnPooledThread {
                        runCatching { AojAuthService.getInstance().logout(clearSavedCredentials = forget) }
                    }
                }
            } else {
                showLoginDialog()
            }
        }

        displayLangCombo.addActionListener {
            if (syncingLangCombo) return@addActionListener
            val lang = displayLangCombo.selectedItem as? AojDisplayLanguage ?: AojDisplayLanguage.JAPANESE
            AojSettingsState.getInstance().setDisplayLanguageAndNotify(lang)
        }

        settingsButton.addActionListener {
            ShowSettingsUtil.getInstance().showSettingsDialog(project, AojSettingsConfigurable::class.java)
        }

        openCodeButton.addActionListener { selectedProblem?.let { createOrOpenCode(it) } }
        runSamplesButton.addActionListener {
            tabs.selectedComponent = testRunnerPanel
            testRunnerPanel.triggerRunAll()
        }
        submitQuickButton.addActionListener {
            tabs.selectedComponent = submissionPanel
            submissionPanel.triggerSubmit()
        }

        add(header, BorderLayout.NORTH)
        add(tabs, BorderLayout.CENTER)

        AojApiService.getInstance().addAuthListener(authListener)
        AojSettingsState.getInstance().addDisplayLanguageListener(languageListener)
        AojSettingsState.getInstance().addSettingsChangedListener(settingsListener)
        applyLocale(currentLang)

        // Quietly restore saved session if user previously opted to save credentials in PasswordSafe
        if (!AojAuthService.getInstance().isLoggedIn()) {
            ApplicationManager.getApplication().executeOnPooledThread {
                AojAuthService.getInstance().tryRestoreSession()
            }
        }
    }

    fun applyLocale(lang: AojDisplayLanguage) {
        currentLang = lang
        syncingLangCombo = true
        try {
            if (displayLangCombo.selectedItem != lang) {
                displayLangCombo.selectedItem = lang
            }
        } finally {
            syncingLangCombo = false
        }

        settingsButton.text = AojBundle.t(lang, "main.btn.settings")
        openCodeButton.text = AojBundle.t(lang, "main.btn.openCode")
        runSamplesButton.text = AojBundle.t(lang, "main.btn.runSamples")
        submitQuickButton.text = AojBundle.t(lang, "main.btn.submit")

        tabs.setTitleAt(0, AojBundle.t(lang, "main.tab.browse"))
        tabs.setTitleAt(1, AojBundle.t(lang, "main.tab.problem"))
        tabs.setTitleAt(2, AojBundle.t(lang, "main.tab.test"))
        tabs.setTitleAt(3, AojBundle.t(lang, "main.tab.submit"))

        if (selectedProblem == null) {
            activeProblemLabel.text = AojBundle.t(lang, "main.problem.none")
        }
        updateAuthUi(AojAuthService.getInstance().currentUser)

        browserPanel.setDisplayLanguage(lang)
        viewerPanel.setDisplayLanguage(lang)
        testRunnerPanel.applyLocale(lang)
        submissionPanel.applyLocale(lang)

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
        runSamplesButton.isEnabled = true
        submitQuickButton.isEnabled = true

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

    private fun updateAuthUi(user: AojUser?) {
        if (user != null) {
            authStatusLabel.text = AojBundle.t(currentLang, "main.auth.loggedIn", user.id)
            authButton.text = AojBundle.t(currentLang, "main.btn.logout")
        } else {
            authStatusLabel.text = AojBundle.t(currentLang, "main.auth.loggedOut")
            authButton.text = AojBundle.t(currentLang, "main.btn.login")
        }
    }

    override fun dispose() {
        AojApiService.getInstance().removeAuthListener(authListener)
        AojSettingsState.getInstance().removeDisplayLanguageListener(languageListener)
        AojSettingsState.getInstance().removeSettingsChangedListener(settingsListener)
    }
}
