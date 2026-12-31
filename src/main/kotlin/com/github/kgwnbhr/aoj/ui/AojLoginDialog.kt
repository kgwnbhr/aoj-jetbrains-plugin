package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojUser
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Component
import javax.swing.JComponent

class AojLoginDialog : DialogWrapper {
    private val lang: AojDisplayLanguage
    private val userIdField = JBTextField(24)
    private val passwordField = JBPasswordField().apply { columns = 24 }
    private val rememberCheck = JBCheckBox("", true)
    private val statusLabel = JBLabel(" ")

    private val errorColor = JBColor(Color(0xD9, 0x38, 0x3A), Color(0xF7, 0x54, 0x64))

    var loggedInUser: AojUser? = null
        private set

    constructor(
        project: Project?,
        displayLanguage: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage(),
    ) : super(project, true) {
        this.lang = displayLanguage
        initDialog()
    }

    constructor(
        parent: Component,
        displayLanguage: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage(),
    ) : super(parent, true) {
        this.lang = displayLanguage
        initDialog()
    }

    private fun initDialog() {
        title = AojBundle.t(lang, "login.title")
        setOKButtonText(AojBundle.t(lang, "login.btn.ok"))
        rememberCheck.text = AojBundle.t(lang, "login.check.remember")
        val savedUser = AojSettingsState.getInstance().savedUsername
        if (savedUser.isNotBlank()) {
            userIdField.text = savedUser
        }
        init()
    }

    override fun createCenterPanel(): JComponent {
        val note = JBLabel(AojBundle.t(lang, "login.note"))
        return FormBuilder.createFormBuilder()
            .addLabeledComponent(AojBundle.t(lang, "login.label.userId"), userIdField)
            .addLabeledComponent(AojBundle.t(lang, "login.label.password"), passwordField)
            .addComponent(rememberCheck)
            .addComponent(note)
            .addComponent(statusLabel)
            .panel.apply {
                border = JBUI.Borders.empty(6)
            }
    }

    override fun getPreferredFocusedComponent(): JComponent =
        if (userIdField.text.isBlank()) userIdField else passwordField

    override fun doValidate(): ValidationInfo? {
        if (userIdField.text.trim().isEmpty()) {
            return ValidationInfo(AojBundle.t(lang, "login.validate.userId"), userIdField)
        }
        if (passwordField.password.isEmpty()) {
            return ValidationInfo(AojBundle.t(lang, "login.validate.password"), passwordField)
        }
        return null
    }

    override fun doOKAction() {
        val userId = userIdField.text.trim()
        val password = String(passwordField.password)
        val remember = rememberCheck.isSelected
        val modality = ModalityState.stateForComponent(contentPane)

        isOKActionEnabled = false
        userIdField.isEnabled = false
        passwordField.isEnabled = false
        statusLabel.foreground = JBColor.GRAY
        statusLabel.text = AojBundle.t(lang, "login.status.authenticating")

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val user = AojAuthService.getInstance().login(userId, password, remember)
                ApplicationManager.getApplication().invokeLater({
                    if (!isShowing) return@invokeLater
                    loggedInUser = user
                    close(OK_EXIT_CODE)
                }, modality)
            } catch (e: Throwable) {
                val msg = e.message?.takeIf { it.isNotBlank() }
                    ?: AojBundle.t(lang, "login.error.failed")
                ApplicationManager.getApplication().invokeLater({
                    if (!isShowing) return@invokeLater
                    isOKActionEnabled = true
                    userIdField.isEnabled = true
                    passwordField.isEnabled = true
                    statusLabel.foreground = errorColor
                    statusLabel.text = "<html><body style='width:320px'>${escapeHtml(msg)}</body></html>"
                    pack()
                }, modality)
            }
        }
    }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}
