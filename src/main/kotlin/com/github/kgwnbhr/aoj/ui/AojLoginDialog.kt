package com.github.kgwnbhr.aoj.ui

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
import javax.swing.JComponent

class AojLoginDialog(project: Project?) : DialogWrapper(project, true) {
    private val userIdField = JBTextField(24)
    private val passwordField = JBPasswordField().apply { columns = 24 }
    private val rememberCheck = JBCheckBox("Save credentials securely in IDE PasswordSafe", true)
    private val statusLabel = JBLabel(" ")

    private val errorColor = JBColor(Color(0xD9, 0x38, 0x3A), Color(0xF7, 0x54, 0x64))

    var loggedInUser: AojUser? = null
        private set

    init {
        title = "Log in to Aizu Online Judge"
        setOKButtonText("Log In")
        val savedUser = AojSettingsState.getInstance().savedUsername
        if (savedUser.isNotBlank()) {
            userIdField.text = savedUser
        }
        init()
    }

    override fun createCenterPanel(): JComponent {
        val note = JBLabel(
            "<html><small>Uses HTTPS session authentication against AOJ API.<br/>" +
                "Passwords are never stored in project files.</small></html>",
        )
        return FormBuilder.createFormBuilder()
            .addLabeledComponent("AOJ User ID:", userIdField)
            .addLabeledComponent("Password:", passwordField)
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
            return ValidationInfo("Please enter your AOJ User ID.", userIdField)
        }
        if (passwordField.password.isEmpty()) {
            return ValidationInfo("Please enter your password.", passwordField)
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
        statusLabel.text = "Authenticating..."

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
                    ?: "Login failed. Please check your User ID and password."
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
