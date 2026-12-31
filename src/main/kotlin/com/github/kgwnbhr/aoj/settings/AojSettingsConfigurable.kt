package com.github.kgwnbhr.aoj.settings

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.language.LanguageProfile
import com.github.kgwnbhr.aoj.language.LanguageProfiles
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel

class AojSettingsConfigurable : SearchableConfigurable {
    private var panel: JPanel? = null
    private lateinit var displayLangCombo: ComboBox<AojDisplayLanguage>
    private lateinit var languageCombo: ComboBox<LanguageProfile>
    private lateinit var workspaceDirField: JBTextField
    private lateinit var organizeByCategoryCheck: JBCheckBox
    private lateinit var autoCreateGoModCheck: JBCheckBox
    private lateinit var compileCmdField: JBTextField
    private lateinit var runCmdField: JBTextField
    private lateinit var extraPathField: JBTextField
    private lateinit var ignoreWhitespaceCheck: JBCheckBox
    private lateinit var floatToleranceField: JBTextField
    private lateinit var confirmSubmitCheck: JBCheckBox
    private lateinit var templateArea: JBTextArea

    override fun getId(): String = "com.github.kgwnbhr.aoj.settings"

    override fun getDisplayName(): String = AojBundle.message("settings.displayName")

    override fun createComponent(): JComponent {
        displayLangCombo = ComboBox(AojDisplayLanguage.entries.toTypedArray()).apply {
            renderer = javax.swing.DefaultListCellRenderer().apply {
                // Uses enum label below via custom renderer
            }
            setRenderer { _, value, _, _, _ ->
                JBLabel(value?.label ?: "")
            }
        }
        languageCombo = ComboBox(LanguageProfiles.ALL.toTypedArray())
        workspaceDirField = JBTextField()
        organizeByCategoryCheck = JBCheckBox("Organize files by course/category (e.g. aoj/ITP1/ITP1_1_B/main.go)")
        autoCreateGoModCheck = JBCheckBox("Auto-create go.mod in project root when creating Go solutions")
        compileCmdField = JBTextField().apply {
            emptyText.text = "Leave blank to use preset (placeholders: {file}, {bin}, {dir}, {buildDir})"
        }
        runCmdField = JBTextField().apply {
            emptyText.text = "Leave blank to use preset (placeholders: {file}, {bin}, {dir}, {buildDir})"
        }
        extraPathField = JBTextField().apply {
            emptyText.text = "Optional extra PATH directories (e.g. /opt/homebrew/bin:/usr/local/go/bin)"
        }
        ignoreWhitespaceCheck = JBCheckBox("Ignore trailing whitespace and line-ending differences")
        floatToleranceField = JBTextField().apply {
            emptyText.text = "Optional float tolerance (e.g. 1e-6; blank = exact token match)"
        }
        confirmSubmitCheck = JBCheckBox("Ask for confirmation before submitting code to AOJ")

        templateArea = JBTextArea(12, 60).apply {
            font = Font(Font.MONOSPACED, Font.PLAIN, 12)
        }
        val resetTemplateBtn = JButton("Load Default Template").apply {
            addActionListener {
                val selected = languageCombo.selectedItem as? LanguageProfile ?: LanguageProfiles.GO
                templateArea.text = selected.defaultTemplate
            }
        }
        val templatePanel = JPanel(BorderLayout(0, 6)).apply {
            add(JBScrollPane(templateArea).apply { preferredSize = Dimension(520, 220) }, BorderLayout.CENTER)
            val footer = JPanel(BorderLayout()).apply {
                add(
                    JBLabel("Leave blank to use default preset. Placeholders: {{PROBLEM_ID}}, {{PROBLEM_TITLE}}, {{PROBLEM_URL}}"),
                    BorderLayout.WEST,
                )
                add(resetTemplateBtn, BorderLayout.EAST)
            }
            add(footer, BorderLayout.SOUTH)
        }

        val form = FormBuilder.createFormBuilder()
            .addLabeledComponent("Problem statement language:", displayLangCombo)
            .addLabeledComponent("Default programming language:", languageCombo)
            .addSeparator()
            .addLabeledComponent("Solution workspace directory:", workspaceDirField)
            .addComponent(organizeByCategoryCheck)
            .addComponent(autoCreateGoModCheck)
            .addSeparator()
            .addLabeledComponent("Custom compile command:", compileCmdField)
            .addLabeledComponent("Custom run command:", runCmdField)
            .addLabeledComponent("Extra PATH entries:", extraPathField)
            .addSeparator()
            .addComponent(ignoreWhitespaceCheck)
            .addLabeledComponent("Float comparison tolerance:", floatToleranceField)
            .addComponent(confirmSubmitCheck)
            .addSeparator()
            .addLabeledComponent("Custom code template:", templatePanel, true)
            .addComponentFillVertically(JPanel(), 0)
            .panel

        form.border = JBUI.Borders.empty(8)
        panel = form
        reset()
        return form
    }

    override fun isModified(): Boolean {
        val s = AojSettingsState.getInstance()
        val selectedLang = languageCombo.selectedItem as? LanguageProfile ?: LanguageProfiles.GO
        val selectedDisplay = displayLangCombo.selectedItem as? AojDisplayLanguage ?: AojDisplayLanguage.JAPANESE
        return s.displayLanguageCode != selectedDisplay.code ||
            s.defaultLanguageId != selectedLang.id ||
            s.workspaceDir != workspaceDirField.text.trim() ||
            s.organizeByCategory != organizeByCategoryCheck.isSelected ||
            s.autoCreateGoMod != autoCreateGoModCheck.isSelected ||
            s.customCompileCommand != compileCmdField.text.trim() ||
            s.customRunCommand != runCmdField.text.trim() ||
            s.extraPathEntries != extraPathField.text.trim() ||
            s.ignoreTrailingWhitespace != ignoreWhitespaceCheck.isSelected ||
            s.floatTolerance != floatToleranceField.text.trim() ||
            s.confirmBeforeSubmit != confirmSubmitCheck.isSelected ||
            s.customTemplate != templateArea.text
    }

    override fun apply() {
        val s = AojSettingsState.getInstance()
        val selectedLang = languageCombo.selectedItem as? LanguageProfile ?: LanguageProfiles.GO
        val selectedDisplay = displayLangCombo.selectedItem as? AojDisplayLanguage ?: AojDisplayLanguage.JAPANESE
        s.displayLanguageCode = selectedDisplay.code
        s.defaultLanguageId = selectedLang.id
        s.workspaceDir = workspaceDirField.text.trim().ifBlank { "aoj" }
        s.organizeByCategory = organizeByCategoryCheck.isSelected
        s.autoCreateGoMod = autoCreateGoModCheck.isSelected
        s.customCompileCommand = compileCmdField.text.trim()
        s.customRunCommand = runCmdField.text.trim()
        s.extraPathEntries = extraPathField.text.trim()
        s.ignoreTrailingWhitespace = ignoreWhitespaceCheck.isSelected
        s.floatTolerance = floatToleranceField.text.trim()
        s.confirmBeforeSubmit = confirmSubmitCheck.isSelected
        s.customTemplate = templateArea.text
    }

    override fun reset() {
        val s = AojSettingsState.getInstance()
        displayLangCombo.selectedItem = s.displayLanguage()
        languageCombo.selectedItem = s.defaultLanguageProfile()
        workspaceDirField.text = s.workspaceDir
        organizeByCategoryCheck.isSelected = s.organizeByCategory
        autoCreateGoModCheck.isSelected = s.autoCreateGoMod
        compileCmdField.text = s.customCompileCommand
        runCmdField.text = s.customRunCommand
        extraPathField.text = s.extraPathEntries
        ignoreWhitespaceCheck.isSelected = s.ignoreTrailingWhitespace
        floatToleranceField.text = s.floatTolerance
        confirmSubmitCheck.isSelected = s.confirmBeforeSubmit
        templateArea.text = s.customTemplate
    }

    override fun disposeUIResources() {
        panel = null
    }
}
