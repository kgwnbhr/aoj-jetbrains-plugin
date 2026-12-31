package com.github.kgwnbhr.aoj.auth

import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojUser
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.Credentials
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service

/**
 * Manages AOJ session authentication and stores credentials securely in IntelliJ PasswordSafe.
 */
@Service(Service.Level.APP)
class AojAuthService {
    private val credentialAttributes: CredentialAttributes by lazy {
        CredentialAttributes(generateServiceName("AOJ Companion", "AOJ Account"))
    }

    val currentUser: AojUser?
        get() = AojApiService.getInstance().client.currentUser

    fun isLoggedIn(): Boolean = currentUser != null

    fun login(userId: String, password: String, rememberCredentials: Boolean): AojUser {
        val apiService = AojApiService.getInstance()
        val user = apiService.client.login(userId.trim(), password)
        val settings = AojSettingsState.getInstance()
        settings.savedUsername = user.id

        if (rememberCredentials) {
            PasswordSafe.instance.set(credentialAttributes, Credentials(user.id, password))
        } else {
            PasswordSafe.instance.set(credentialAttributes, null)
        }

        apiService.notifyAuthChanged(user)
        return user
    }

    fun logout(clearSavedCredentials: Boolean = false) {
        val apiService = AojApiService.getInstance()
        try {
            apiService.client.logout()
        } finally {
            if (clearSavedCredentials) {
                PasswordSafe.instance.set(credentialAttributes, null)
            }
            apiService.notifyAuthChanged(null)
        }
    }

    fun loadSavedCredentials(): Pair<String, String>? {
        val creds = PasswordSafe.instance.get(credentialAttributes) ?: return null
        val user = creds.userName?.trim().orEmpty()
        val pass = creds.getPasswordAsString().orEmpty()
        if (user.isBlank() || pass.isBlank()) return null
        return user to pass
    }

    fun tryRestoreSession(): AojUser? {
        val apiService = AojApiService.getInstance()
        val existing = runCatching { apiService.client.getSelf() }.getOrNull()
        if (existing != null) {
            apiService.notifyAuthChanged(existing)
            return existing
        }
        val (userId, password) = loadSavedCredentials() ?: return null
        return runCatching {
            val user = apiService.client.login(userId, password)
            apiService.notifyAuthChanged(user)
            user
        }.getOrNull()
    }

    companion object {
        fun getInstance(): AojAuthService =
            ApplicationManager.getApplication().getService(AojAuthService::class.java)
    }
}
