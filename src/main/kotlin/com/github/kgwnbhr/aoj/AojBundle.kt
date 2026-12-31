package com.github.kgwnbhr.aoj

import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.DynamicBundle
import com.intellij.openapi.application.ApplicationManager
import org.jetbrains.annotations.NonNls
import org.jetbrains.annotations.PropertyKey
import java.text.MessageFormat
import java.util.Locale
import java.util.ResourceBundle

@NonNls
private const val BUNDLE = "messages.AojBundle"

object AojBundle : DynamicBundle(AojBundle::class.java, BUNDLE) {
    private val enBundle: ResourceBundle by lazy {
        ResourceBundle.getBundle(BUNDLE, Locale.ROOT, AojBundle::class.java.classLoader)
    }
    private val jaBundle: ResourceBundle by lazy {
        ResourceBundle.getBundle(BUNDLE, Locale.JAPANESE, AojBundle::class.java.classLoader)
    }

    @JvmStatic
    fun message(@PropertyKey(resourceBundle = BUNDLE) key: String, vararg params: Any): String =
        getMessage(key, *params)

    @JvmStatic
    fun t(@PropertyKey(resourceBundle = BUNDLE) key: String, vararg params: Any): String =
        t(currentDisplayLanguage(), key, *params)

    @JvmStatic
    fun t(
        language: AojDisplayLanguage,
        @PropertyKey(resourceBundle = BUNDLE) key: String,
        vararg params: Any,
    ): String {
        val bundle = when (language) {
            AojDisplayLanguage.JAPANESE -> jaBundle
            AojDisplayLanguage.ENGLISH -> enBundle
        }
        val pattern = if (bundle.containsKey(key)) bundle.getString(key) else enBundle.getString(key)
        return if (params.isEmpty()) pattern else MessageFormat.format(pattern, *params)
    }

    fun currentDisplayLanguage(): AojDisplayLanguage {
        val app = ApplicationManager.getApplication() ?: return AojDisplayLanguage.JAPANESE
        return runCatching { AojSettingsState.getInstance().displayLanguage() }
            .getOrDefault(AojDisplayLanguage.JAPANESE)
    }
}
