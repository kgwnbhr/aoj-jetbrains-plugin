package com.github.kgwnbhr.aoj.api

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import java.util.concurrent.CopyOnWriteArrayList

@Service(Service.Level.APP)
class AojApiService : Disposable {
    @Volatile
    var client: AojApiClient = AojApiClient()

    private val authListeners = CopyOnWriteArrayList<(AojUser?) -> Unit>()

    fun addAuthListener(listener: (AojUser?) -> Unit) {
        authListeners.add(listener)
    }

    fun removeAuthListener(listener: (AojUser?) -> Unit) {
        authListeners.remove(listener)
    }

    fun notifyAuthChanged(user: AojUser?) {
        authListeners.forEach { it(user) }
    }

    override fun dispose() {
        authListeners.clear()
        runCatching { client.close() }
    }

    companion object {
        fun getInstance(): AojApiService =
            ApplicationManager.getApplication().getService(AojApiService::class.java)
    }
}
