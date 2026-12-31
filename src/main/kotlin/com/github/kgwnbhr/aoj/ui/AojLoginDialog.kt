package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojUser
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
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
    private val errorLabel = JBLabel("").apply { foreground = Color(0xD9, 0x38, 0x3A) }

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
            .addComponent(errorLabel)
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

        isOKActionEnabled = false
        errorLabel.text = "Authenticating..."

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val user = AojAuthService.getInstance().login(userId, password, remember)
                ApplicationManager.getApplication().invokeLater {
                    loggedInUser = user
                    super.doOKAction()
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    isOKActionEnabled = true
                    errorLabel.text = e.message ?: "Login failed. Please check your User ID and password."
                }
            }
        }
    }
}
