package com.github.kgwnbhr.aoj.settings

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.language.LanguageProfile
import com.github.kgwnbhr.aoj.language.LanguageProfiles
import com.github.kgwnbhr.aoj.ui.AojLoginDialog
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBColor
import com.intellij.ui.JBIntSpinner
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Rectangle
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable

class AojSettingsConfigurable : SearchableConfigurable {
    private var panel: JPanel? = null
    private lateinit var accountLabel: JBLabel
    private lateinit var accountStatusLabel: JBLabel
    private lateinit var authActionButton: JButton
    private lateinit var displayLangCombo: ComboBox<AojDisplayLanguage>
    private lateinit var languageCombo: ComboBox<LanguageProfile>
    private lateinit var problemFontSizeSpinner: JBIntSpinner
    private lateinit var uiFontSizeSpinner: JBIntSpinner
    private lateinit var workspaceDirField: JBTextField
    private lateinit var organizeByCategoryCheck: JBCheckBox
    private lateinit var autoCreateGoModCheck: JBCheckBox
    private lateinit var compileCmdField: JBTextField
    private lateinit var runCmdField: JBTextField
    private lateinit var extraPathField: JBTextField
    private lateinit var ignoreWhitespaceCheck: JBCheckBox
    private lateinit var floatToleranceField: JBTextField
    private lateinit var acCurrentLangOnlyCheck: JBCheckBox
    private lateinit var templateArea: JBTextArea

    private lateinit var displayLangLabel: JBLabel
    private lateinit var defaultLangLabel: JBLabel
    private lateinit var problemFontSizeLabel: JBLabel
    private lateinit var uiFontSizeLabel: JBLabel
    private lateinit var workspaceDirLabel: JBLabel
    private lateinit var compileCmdLabel: JBLabel
    private lateinit var runCmdLabel: JBLabel
    private lateinit var extraPathLabel: JBLabel
    private lateinit var floatToleranceLabel: JBLabel
    private lateinit var templateLabel: JBLabel
    private lateinit var templateHintLabel: JBLabel
    private lateinit var resetTemplateBtn: JButton

    override fun getId(): String = "com.github.kgwnbhr.aoj.settings"

    override fun getDisplayName(): String = AojBundle.message("settings.displayName")

    override fun createComponent(): JComponent {
        accountLabel = JBLabel()
        accountStatusLabel = JBLabel()
        authActionButton = JButton()
        val accountRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            add(accountStatusLabel)
            add(authActionButton)
        }

        displayLangCombo = ComboBox(AojDisplayLanguage.entries.toTypedArray())
        languageCombo = ComboBox(LanguageProfiles.ALL.toTypedArray())
        problemFontSizeSpinner = JBIntSpinner(
            AojSettingsState.DEFAULT_FONT_SIZE,
            AojSettingsState.MIN_FONT_SIZE,
            AojSettingsState.MAX_FONT_SIZE,
        )
        uiFontSizeSpinner = JBIntSpinner(
            AojSettingsState.DEFAULT_FONT_SIZE,
            AojSettingsState.MIN_FONT_SIZE,
            AojSettingsState.MAX_FONT_SIZE,
        )
        workspaceDirField = JBTextField(20)
        organizeByCategoryCheck = JBCheckBox()
        autoCreateGoModCheck = JBCheckBox()
        compileCmdField = JBTextField(20)
        runCmdField = JBTextField(20)
        extraPathField = JBTextField(20)
        ignoreWhitespaceCheck = JBCheckBox()
        floatToleranceField = JBTextField(20)
        acCurrentLangOnlyCheck = JBCheckBox()

        displayLangLabel = JBLabel()
        defaultLangLabel = JBLabel()
        problemFontSizeLabel = JBLabel()
        uiFontSizeLabel = JBLabel()
        workspaceDirLabel = JBLabel()
        compileCmdLabel = JBLabel()
        runCmdLabel = JBLabel()
        extraPathLabel = JBLabel()
        floatToleranceLabel = JBLabel()
        templateLabel = JBLabel()
        templateHintLabel = JBLabel().apply {
            foreground = JBColor.GRAY
            font = font?.deriveFont((font.size2D - 1f).coerceAtLeast(10f))
        }

        templateArea = JBTextArea(10, 20).apply {
            font = Font(Font.MONOSPACED, Font.PLAIN, 12)
        }
        resetTemplateBtn = JButton().apply {
            addActionListener {
                val selected = languageCombo.selectedItem as? LanguageProfile ?: LanguageProfiles.GO
                templateArea.text = selected.defaultTemplate
            }
        }
        val templateScroll = JBScrollPane(templateArea).apply {
            preferredSize = Dimension(100, 180)
            minimumSize = Dimension(100, 120)
        }
        val templateFooter = JPanel(BorderLayout(0, 4)).apply {
            add(templateHintLabel, BorderLayout.NORTH)
            val btnRow = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                add(resetTemplateBtn)
            }
            add(btnRow, BorderLayout.SOUTH)
        }
        val templatePanel = JPanel(BorderLayout(0, 6)).apply {
            add(templateScroll, BorderLayout.CENTER)
            add(templateFooter, BorderLayout.SOUTH)
        }

        authActionButton.addActionListener {
            val lang = selectedDisplayLanguage()
            val auth = AojAuthService.getInstance()
            if (auth.isLoggedIn()) {
                val parentComp = panel ?: authActionButton
                val res = Messages.showYesNoCancelDialog(
                    parentComp,
                    AojBundle.t(lang, "main.logout.message"),
                    AojBundle.t(lang, "main.logout.title"),
                    AojBundle.t(lang, "main.logout.confirm"),
                    AojBundle.t(lang, "main.logout.forget"),
                    AojBundle.t(lang, "main.logout.cancel"),
                    Messages.getQuestionIcon(),
                )
                if (res == Messages.YES || res == Messages.NO) {
                    val forget = (res == Messages.NO)
                    val modality = ModalityState.stateForComponent(parentComp)
                    authActionButton.isEnabled = false
                    ApplicationManager.getApplication().executeOnPooledThread {
                        runCatching { auth.logout(clearSavedCredentials = forget) }
                        ApplicationManager.getApplication().invokeLater({
                            authActionButton.isEnabled = true
                            refreshAccountStatus(selectedDisplayLanguage())
                        }, modality)
                    }
                }
            } else {
                val parentComp = panel ?: authActionButton
                val dialog = AojLoginDialog(parentComp, lang)
                if (dialog.showAndGet()) {
                    refreshAccountStatus(selectedDisplayLanguage())
                }
            }
        }

        displayLangCombo.addActionListener {
            applyLocaleTexts(selectedDisplayLanguage())
        }

        val form = FormBuilder.createFormBuilder()
            .addLabeledComponent(accountLabel, accountRow)
            .addSeparator()
            .addLabeledComponent(displayLangLabel, displayLangCombo)
            .addLabeledComponent(defaultLangLabel, languageCombo)
            .addLabeledComponent(problemFontSizeLabel, problemFontSizeSpinner)
            .addLabeledComponent(uiFontSizeLabel, uiFontSizeSpinner)
            .addSeparator()
            .addLabeledComponent(workspaceDirLabel, workspaceDirField)
            .addComponent(organizeByCategoryCheck)
            .addComponent(autoCreateGoModCheck)
            .addSeparator()
            .addLabeledComponent(compileCmdLabel, compileCmdField)
            .addLabeledComponent(runCmdLabel, runCmdField)
            .addLabeledComponent(extraPathLabel, extraPathField)
            .addSeparator()
            .addComponent(ignoreWhitespaceCheck)
            .addLabeledComponent(floatToleranceLabel, floatToleranceField)
            .addComponent(acCurrentLangOnlyCheck)
            .addSeparator()
            .addLabeledComponent(templateLabel, templatePanel, true)
            .addComponentFillVertically(JPanel(), 0)
            .panel

        form.border = JBUI.Borders.empty(8, 8, 8, 12)
        val root = ViewportWidthPanel(form)
        panel = root
        reset()
        return root
    }

    private class ViewportWidthPanel(content: JComponent) : JPanel(BorderLayout()), Scrollable {
        init {
            add(content, BorderLayout.NORTH)
        }

        override fun getPreferredScrollableViewportSize(): Dimension = preferredSize

        override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int =
            JBUI.scale(16)

        override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int =
            JBUI.scale(64)

        override fun getScrollableTracksViewportWidth(): Boolean = true

        override fun getScrollableTracksViewportHeight(): Boolean = false
    }

    private fun selectedDisplayLanguage(): AojDisplayLanguage =
        displayLangCombo.selectedItem as? AojDisplayLanguage ?: AojDisplayLanguage.JAPANESE

    private fun refreshAccountStatus(lang: AojDisplayLanguage) {
        val user = AojAuthService.getInstance().currentUser
        if (user != null) {
            accountStatusLabel.text = AojBundle.t(lang, "main.auth.loggedIn", user.id)
            authActionButton.text = AojBundle.t(lang, "main.btn.logout")
        } else {
            accountStatusLabel.text = AojBundle.t(lang, "main.auth.loggedOut")
            authActionButton.text = AojBundle.t(lang, "main.btn.login")
        }
    }

    private fun applyLocaleTexts(lang: AojDisplayLanguage) {
        accountLabel.text = AojBundle.t(lang, "settings.label.account")
        refreshAccountStatus(lang)
        displayLangLabel.text = AojBundle.t(lang, "settings.label.displayLang")
        defaultLangLabel.text = AojBundle.t(lang, "settings.label.defaultLang")
        problemFontSizeLabel.text = AojBundle.t(lang, "settings.label.problemFontSize")
        uiFontSizeLabel.text = AojBundle.t(lang, "settings.label.uiFontSize")
        workspaceDirLabel.text = AojBundle.t(lang, "settings.label.workspaceDir")
        organizeByCategoryCheck.text = AojBundle.t(lang, "settings.check.organizeByCategory")
        autoCreateGoModCheck.text = AojBundle.t(lang, "settings.check.autoCreateGoMod")
        compileCmdLabel.text = AojBundle.t(lang, "settings.label.compileCmd")
        runCmdLabel.text = AojBundle.t(lang, "settings.label.runCmd")
        extraPathLabel.text = AojBundle.t(lang, "settings.label.extraPath")
        compileCmdField.emptyText.text = AojBundle.t(lang, "settings.hint.command")
        runCmdField.emptyText.text = AojBundle.t(lang, "settings.hint.command")
        extraPathField.emptyText.text = AojBundle.t(lang, "settings.hint.extraPath")
        ignoreWhitespaceCheck.text = AojBundle.t(lang, "settings.check.ignoreWhitespace")
        floatToleranceLabel.text = AojBundle.t(lang, "settings.label.floatTolerance")
        floatToleranceField.emptyText.text = AojBundle.t(lang, "settings.hint.floatTolerance")
        acCurrentLangOnlyCheck.text = AojBundle.t(lang, "settings.check.acCurrentLangOnly")
        templateLabel.text = AojBundle.t(lang, "settings.label.template")
        templateHintLabel.text = AojBundle.t(lang, "settings.hint.template")
        resetTemplateBtn.text = AojBundle.t(lang, "settings.btn.loadDefaultTemplate")
    }

    override fun isModified(): Boolean {
        val s = AojSettingsState.getInstance()
        val selectedLang = languageCombo.selectedItem as? LanguageProfile ?: LanguageProfiles.GO
        val selectedDisplay = selectedDisplayLanguage()
        return s.displayLanguageCode != selectedDisplay.code ||
            s.defaultLanguageId != selectedLang.id ||
            s.effectiveProblemFontSize() != problemFontSizeSpinner.number ||
            s.effectiveUiFontSize() != uiFontSizeSpinner.number ||
            s.workspaceDir != workspaceDirField.text.trim() ||
            s.organizeByCategory != organizeByCategoryCheck.isSelected ||
            s.autoCreateGoMod != autoCreateGoModCheck.isSelected ||
            s.customCompileCommand != compileCmdField.text.trim() ||
            s.customRunCommand != runCmdField.text.trim() ||
            s.extraPathEntries != extraPathField.text.trim() ||
            s.ignoreTrailingWhitespace != ignoreWhitespaceCheck.isSelected ||
            s.floatTolerance != floatToleranceField.text.trim() ||
            s.trackAcByCurrentLanguageOnly != acCurrentLangOnlyCheck.isSelected ||
            s.customTemplate != templateArea.text
    }

    override fun apply() {
        val s = AojSettingsState.getInstance()
        val selectedLang = languageCombo.selectedItem as? LanguageProfile ?: LanguageProfiles.GO
        val selectedDisplay = selectedDisplayLanguage()
        val langChanged = s.displayLanguageCode != selectedDisplay.code
        val fontSizeChanged = s.effectiveProblemFontSize() != problemFontSizeSpinner.number ||
            s.effectiveUiFontSize() != uiFontSizeSpinner.number
        val acSettingChanged = s.defaultLanguageId != selectedLang.id ||
            s.trackAcByCurrentLanguageOnly != acCurrentLangOnlyCheck.isSelected
        s.defaultLanguageId = selectedLang.id
        s.problemFontSize = problemFontSizeSpinner.number
        s.uiFontSize = uiFontSizeSpinner.number
        s.fontSize = null
        s.workspaceDir = workspaceDirField.text.trim().ifBlank { "aoj" }
        s.organizeByCategory = organizeByCategoryCheck.isSelected
        s.autoCreateGoMod = autoCreateGoModCheck.isSelected
        s.customCompileCommand = compileCmdField.text.trim()
        s.customRunCommand = runCmdField.text.trim()
        s.extraPathEntries = extraPathField.text.trim()
        s.ignoreTrailingWhitespace = ignoreWhitespaceCheck.isSelected
        s.floatTolerance = floatToleranceField.text.trim()
        s.trackAcByCurrentLanguageOnly = acCurrentLangOnlyCheck.isSelected
        s.customTemplate = templateArea.text
        if (langChanged) {
            s.setDisplayLanguageAndNotify(selectedDisplay)
        }
        if (fontSizeChanged) {
            s.notifyFontSizeChanged()
        }
        if (acSettingChanged) {
            s.notifySettingsChanged()
        }
    }

    override fun reset() {
        val s = AojSettingsState.getInstance()
        val lang = s.displayLanguage()
        displayLangCombo.selectedItem = lang
        languageCombo.selectedItem = s.defaultLanguageProfile()
        problemFontSizeSpinner.number = s.effectiveProblemFontSize()
        uiFontSizeSpinner.number = s.effectiveUiFontSize()
        workspaceDirField.text = s.workspaceDir
        organizeByCategoryCheck.isSelected = s.organizeByCategory
        autoCreateGoModCheck.isSelected = s.autoCreateGoMod
        compileCmdField.text = s.customCompileCommand
        runCmdField.text = s.customRunCommand
        extraPathField.text = s.extraPathEntries
        ignoreWhitespaceCheck.isSelected = s.ignoreTrailingWhitespace
        floatToleranceField.text = s.floatTolerance
        acCurrentLangOnlyCheck.isSelected = s.trackAcByCurrentLanguageOnly
        templateArea.text = s.customTemplate
        applyLocaleTexts(lang)
    }

    override fun disposeUIResources() {
        panel = null
    }
}
