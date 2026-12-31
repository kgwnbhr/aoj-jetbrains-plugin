package com.github.kgwnbhr.aoj.settings

import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.language.LanguageProfile
import com.github.kgwnbhr.aoj.language.LanguageProfiles
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Application-level plugin settings.
 * Credentials (passwords) are NEVER stored here; they are managed exclusively via PasswordSafe.
 */
@Service(Service.Level.APP)
@State(
    name = "AojCompanionSettings",
    storages = [Storage("aojCompanion.xml")],
)
class AojSettingsState : PersistentStateComponent<AojSettingsState> {
    var displayLanguageCode: String = AojDisplayLanguage.JAPANESE.code
    var defaultLanguageId: String = LanguageProfiles.GO.id
    var problemFontSize: Int = DEFAULT_FONT_SIZE
    var uiFontSize: Int = DEFAULT_FONT_SIZE
    /** Legacy single font size from v0.1.0-beta.9, migrated on load if present. */
    var fontSize: Int? = null
    var workspaceDir: String = "aoj"
    var organizeByCategory: Boolean = true
    var autoCreateGoMod: Boolean = true
    var customCompileCommand: String = ""
    var customRunCommand: String = ""
    var customTemplate: String = ""
    var ignoreTrailingWhitespace: Boolean = true
    var floatTolerance: String = ""
    var confirmBeforeSubmit: Boolean = true
    var trackAcByCurrentLanguageOnly: Boolean = true
    var savedUsername: String = ""
    var extraPathEntries: String = ""

    @Transient
    private val displayLanguageListeners = CopyOnWriteArrayList<(AojDisplayLanguage) -> Unit>()

    @Transient
    private val settingsChangedListeners = CopyOnWriteArrayList<() -> Unit>()

    @Transient
    private val fontSizeListeners = CopyOnWriteArrayList<(Int, Int) -> Unit>()

    fun addDisplayLanguageListener(listener: (AojDisplayLanguage) -> Unit) {
        displayLanguageListeners.add(listener)
    }

    fun removeDisplayLanguageListener(listener: (AojDisplayLanguage) -> Unit) {
        displayLanguageListeners.remove(listener)
    }

    fun setDisplayLanguageAndNotify(language: AojDisplayLanguage) {
        if (displayLanguageCode != language.code) {
            displayLanguageCode = language.code
        }
        displayLanguageListeners.forEach { it(language) }
    }

    fun addSettingsChangedListener(listener: () -> Unit) {
        settingsChangedListeners.add(listener)
    }

    fun removeSettingsChangedListener(listener: () -> Unit) {
        settingsChangedListeners.remove(listener)
    }

    fun notifySettingsChanged() {
        settingsChangedListeners.forEach { it() }
    }

    fun addFontSizeListener(listener: (problemFontSize: Int, uiFontSize: Int) -> Unit) {
        fontSizeListeners.add(listener)
    }

    fun removeFontSizeListener(listener: (problemFontSize: Int, uiFontSize: Int) -> Unit) {
        fontSizeListeners.remove(listener)
    }

    fun notifyFontSizeChanged() {
        val prob = effectiveProblemFontSize()
        val ui = effectiveUiFontSize()
        fontSizeListeners.forEach { it(prob, ui) }
    }

    override fun getState(): AojSettingsState = this

    override fun loadState(state: AojSettingsState) {
        XmlSerializerUtil.copyBean(state, this)
        val legacy = fontSize
        if (legacy != null) {
            if (problemFontSize == DEFAULT_FONT_SIZE && uiFontSize == DEFAULT_FONT_SIZE) {
                problemFontSize = legacy.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
                uiFontSize = legacy.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
            }
            fontSize = null
        }
    }

    fun displayLanguage(): AojDisplayLanguage = AojDisplayLanguage.fromCode(displayLanguageCode)

    fun defaultLanguageProfile(): LanguageProfile = LanguageProfiles.findById(defaultLanguageId)

    fun effectiveCompileCommand(profile: LanguageProfile): String =
        if (profile.id == defaultLanguageId && customCompileCommand.isNotBlank()) {
            customCompileCommand.trim()
        } else {
            profile.compileCommand
        }

    fun effectiveRunCommand(profile: LanguageProfile): String =
        if (profile.id == defaultLanguageId && customRunCommand.isNotBlank()) {
            customRunCommand.trim()
        } else {
            profile.runCommand
        }

    fun effectiveTemplate(profile: LanguageProfile): String =
        if (profile.id == defaultLanguageId && customTemplate.isNotBlank()) {
            customTemplate
        } else {
            profile.defaultTemplate
        }

    fun effectiveProblemFontSize(): Int = problemFontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)

    fun effectiveUiFontSize(): Int = uiFontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)

    fun parsedFloatTolerance(): Double? = floatTolerance.trim().toDoubleOrNull()?.takeIf { it >= 0.0 }

    companion object {
        const val DEFAULT_FONT_SIZE = 13
        const val MIN_FONT_SIZE = 9
        const val MAX_FONT_SIZE = 36

        fun getInstance(): AojSettingsState =
            ApplicationManager.getApplication().getService(AojSettingsState::class.java)
    }
}
