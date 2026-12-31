package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojJudgeStatus
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojSubmissionRecord
import com.github.kgwnbhr.aoj.api.AojVerdict
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.language.LanguageProfile
import com.github.kgwnbhr.aoj.language.LanguageProfiles
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.github.kgwnbhr.aoj.workspace.ProblemWorkspaceService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.FlowLayout
import java.awt.Font
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer

class SubmissionPanel(
    private val project: Project,
    private val onAccepted: () -> Unit,
    private val onRequireLogin: () -> Boolean,
) : JBPanel<SubmissionPanel>(BorderLayout()) {
    private val api get() = AojApiService.getInstance().client
    private val submitting = AtomicBoolean(false)

    private var currentLang: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()
    private var currentProblem: AojProblemRef? = null
    private var hasSubmittedOnce = false
    private val historyRecords = mutableListOf<AojSubmissionRecord>()

    private val targetLabel = JBLabel()
    private val languageLabel = JBLabel()
    private val languageCombo = ComboBox(LanguageProfiles.ALL.toTypedArray()).apply {
        selectedItem = AojSettingsState.getInstance().defaultLanguageProfile()
    }
    private val detectButton = JButton()
    private val submitButton = JButton()
    private val refreshHistoryButton = JButton()

    private val verdictSummaryLabel = JBLabel()
    private val verdictDetailsArea = JBTextArea(8, 40).apply {
        font = Font(Font.MONOSPACED, Font.PLAIN, 12)
        isEditable = false
    }
    private val historyTitleLabel = JBLabel()

    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    private val historyModel = object : AbstractTableModel() {
        override fun getRowCount(): Int = historyRecords.size
        override fun getColumnCount(): Int = 7
        override fun getColumnName(column: Int): String = when (column) {
            0 -> AojBundle.t(currentLang, "submit.col.judgeId")
            1 -> AojBundle.t(currentLang, "submit.col.status")
            2 -> AojBundle.t(currentLang, "submit.col.lang")
            3 -> AojBundle.t(currentLang, "submit.col.cpu")
            4 -> AojBundle.t(currentLang, "submit.col.memory")
            5 -> AojBundle.t(currentLang, "submit.col.accuracy")
            6 -> AojBundle.t(currentLang, "submit.col.submitted")
            else -> ""
        }
        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val r = historyRecords[rowIndex]
            return when (columnIndex) {
                0 -> r.judgeId
                1 -> r.judgeStatus.shortName
                2 -> r.language
                3 -> r.formattedCpuTime()
                4 -> r.formattedMemory()
                5 -> r.accuracy ?: "-"
                6 -> if (r.submissionDate > 0) timeFormatter.format(Instant.ofEpochMilli(r.submissionDate)) else "-"
                else -> ""
            }
        }
    }

    private val historyTable = JBTable(historyModel).apply {
        setDefaultRenderer(Any::class.java, SubmissionStatusRenderer())
    }

    init {
        val topControls = JPanel(BorderLayout(4, 6)).apply {
            border = JBUI.Borders.empty(6, 8)
            add(targetLabel, BorderLayout.NORTH)
            val row = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                add(languageLabel)
                add(languageCombo)
                add(detectButton)
                add(submitButton)
                add(refreshHistoryButton)
            }
            add(row, BorderLayout.SOUTH)
        }

        val verdictBox = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(4, 8)
            add(verdictSummaryLabel, BorderLayout.NORTH)
            add(JBScrollPane(verdictDetailsArea), BorderLayout.CENTER)
        }

        val historyBox = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(4, 8, 6, 8)
            add(historyTitleLabel, BorderLayout.NORTH)
            add(JBScrollPane(historyTable), BorderLayout.CENTER)
        }

        val splitter = JBSplitter(true, 0.45f).apply {
            firstComponent = verdictBox
            secondComponent = historyBox
        }

        detectButton.addActionListener { detectFromActiveEditor() }
        submitButton.addActionListener { triggerSubmit() }
        refreshHistoryButton.addActionListener { refreshHistory() }

        add(topControls, BorderLayout.NORTH)
        add(splitter, BorderLayout.CENTER)

        applyLocale(currentLang)
    }

    fun applyLocale(lang: AojDisplayLanguage) {
        currentLang = lang
        languageLabel.text = AojBundle.t(lang, "submit.label.language")
        detectButton.text = AojBundle.t(lang, "submit.btn.detect")
        submitButton.text = AojBundle.t(lang, "submit.btn.submit")
        refreshHistoryButton.text = AojBundle.t(lang, "submit.btn.refresh")
        historyTitleLabel.text = AojBundle.t(lang, "submit.history.title")
        updateTargetLabel()
        if (!hasSubmittedOnce) {
            verdictSummaryLabel.text = AojBundle.t(lang, "submit.status.initial")
        }
        historyModel.fireTableStructureChanged()
    }

    fun setProblem(problem: AojProblemRef) {
        currentProblem = problem
        updateTargetLabel()
        refreshHistory()
    }

    fun syncDefaultLanguage() {
        languageCombo.selectedItem = AojSettingsState.getInstance().defaultLanguageProfile()
    }

    fun refreshHistory() {
        val user = AojAuthService.getInstance().currentUser
        val prob = currentProblem
        if (user == null || prob == null || prob.problemId.isBlank()) {
            historyRecords.clear()
            historyModel.fireTableDataChanged()
            return
        }

        ApplicationManager.getApplication().executeOnPooledThread {
            val records = runCatching {
                api.getUserSubmissions(user.id, prob.problemId, size = 20)
            }.getOrDefault(emptyList())
            ApplicationManager.getApplication().invokeLater {
                historyRecords.clear()
                historyRecords.addAll(records)
                historyModel.fireTableDataChanged()
            }
        }
    }

    fun triggerSubmit() {
        if (!submitting.compareAndSet(false, true)) return

        val auth = AojAuthService.getInstance()
        if (!auth.isLoggedIn()) {
            val loggedIn = onRequireLogin()
            if (!loggedIn || !auth.isLoggedIn()) {
                submitting.set(false)
                return
            }
        }

        val activeFile = try {
            ProblemWorkspaceService.getInstance(project).getActiveSolutionFile(currentProblem)
        } catch (e: Exception) {
            verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.status.readError", e.message ?: "")
            submitting.set(false)
            return
        }

        if (activeFile == null) {
            Messages.showWarningDialog(
                project,
                AojBundle.t(currentLang, "submit.warn.noFile"),
                AojBundle.message("settings.displayName"),
            )
            submitting.set(false)
            return
        }

        if (activeFile.content.isBlank()) {
            Messages.showWarningDialog(
                project,
                AojBundle.t(currentLang, "submit.warn.emptyFile"),
                AojBundle.message("settings.displayName"),
            )
            submitting.set(false)
            return
        }

        val detected = activeFile.detectedProblem
        val targetProblemId = currentProblem?.problemId?.takeIf { it.isNotBlank() }
            ?: detected?.problemId
        val targetArenaId = currentProblem?.arenaId ?: detected?.arenaId
        val targetArenaProblemId = currentProblem?.arenaProblemId ?: detected?.arenaProblemId

        if (targetProblemId.isNullOrBlank() && (targetArenaId.isNullOrBlank() || targetArenaProblemId.isNullOrBlank())) {
            Messages.showWarningDialog(
                project,
                AojBundle.t(currentLang, "submit.warn.noProblem"),
                AojBundle.message("settings.displayName"),
            )
            submitting.set(false)
            return
        }

        val selectedProfile = languageCombo.selectedItem as? LanguageProfile ?: activeFile.languageProfile
        val submitLang = selectedProfile.aojLanguageName
        val isArenaSubmit = !targetArenaId.isNullOrBlank() && !targetArenaProblemId.isNullOrBlank()
        val targetDisplay = if (isArenaSubmit) {
            "Arena $targetArenaId / $targetArenaProblemId" +
                if (!targetProblemId.isNullOrBlank()) " (AOJ $targetProblemId)" else ""
        } else {
            targetProblemId!!
        }

        if (AojSettingsState.getInstance().confirmBeforeSubmit) {
            val answer = Messages.showYesNoDialog(
                project,
                AojBundle.t(currentLang, "submit.confirm.message", activeFile.path.fileName.toString(), targetDisplay, submitLang),
                AojBundle.t(currentLang, "submit.confirm.title"),
                AojBundle.t(currentLang, "submit.confirm.ok"),
                AojBundle.t(currentLang, "submit.confirm.cancel"),
                Messages.getQuestionIcon(),
            )
            if (answer != Messages.YES) {
                submitting.set(false)
                return
            }
        }

        hasSubmittedOnce = true
        submitButton.isEnabled = false
        verdictSummaryLabel.text = AojBundle.t(
            currentLang,
            "submit.status.submitting",
            activeFile.path.fileName.toString(),
            targetDisplay,
            submitLang,
        )
        verdictDetailsArea.text = ""

        val submittedAtMs = System.currentTimeMillis()
        val userId = auth.currentUser?.id

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val submitResp = if (isArenaSubmit) {
                    api.submitArenaSolution(
                        arenaId = targetArenaId!!,
                        arenaProblemId = targetArenaProblemId!!,
                        language = submitLang,
                        sourceCode = activeFile.content,
                    )
                } else {
                    api.submitSolution(
                        problemId = targetProblemId!!,
                        language = submitLang,
                        sourceCode = activeFile.content,
                    )
                }

                ApplicationManager.getApplication().invokeLater {
                    verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.status.waiting")
                }

                val pollProblemId = targetProblemId ?: targetArenaProblemId.orEmpty()
                val pollResult = api.pollSubmissionResult(
                    token = submitResp.token,
                    userId = userId,
                    problemId = pollProblemId,
                    submittedAfterMs = submittedAtMs - 5_000L,
                ) { intermediate ->
                    ApplicationManager.getApplication().invokeLater {
                        verdictSummaryLabel.text = AojBundle.t(
                            currentLang,
                            "submit.status.polling",
                            intermediate.judgeId,
                            intermediate.judgeStatus.displayName,
                        )
                    }
                }

                ApplicationManager.getApplication().invokeLater {
                    renderPollResult(pollResult.record, pollResult.verdict, pollResult.timedOut)
                    if (pollResult.record?.judgeStatus == AojJudgeStatus.ACCEPTED) {
                        onAccepted()
                    }
                    refreshHistory()
                    submitButton.isEnabled = true
                    submitting.set(false)
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.status.failed")
                    verdictDetailsArea.text = e.message ?: e.javaClass.simpleName
                    submitButton.isEnabled = true
                    submitting.set(false)
                }
            }
        }
    }

    private fun detectFromActiveEditor() {
        val active = ProblemWorkspaceService.getInstance(project).getActiveSolutionFile(currentProblem)
        if (active == null) {
            verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.status.noEditor")
            return
        }
        languageCombo.selectedItem = active.languageProfile
        val det = active.detectedProblem
        if (det != null) {
            currentProblem = AojProblemRef(
                problemId = det.problemId,
                title = currentProblem?.takeIf { it.problemId == det.problemId }?.title ?: det.problemId,
                arenaId = det.arenaId,
                arenaProblemId = det.arenaProblemId,
            )
            updateTargetLabel()
            refreshHistory()
            verdictSummaryLabel.text = AojBundle.t(
                currentLang,
                "submit.status.detected",
                det.problemId,
                active.languageProfile.displayName,
                active.path.fileName.toString(),
            )
        } else {
            verdictSummaryLabel.text = AojBundle.t(
                currentLang,
                "submit.status.detectFailed",
                active.path.fileName.toString(),
            )
        }
    }

    private fun updateTargetLabel() {
        val p = currentProblem
        targetLabel.text = if (p == null) {
            AojBundle.t(currentLang, "submit.target.none")
        } else if (!p.arenaId.isNullOrBlank()) {
            AojBundle.t(currentLang, "submit.target.arena", p.arenaId, p.arenaProblemId.orEmpty(), p.problemId, p.title)
        } else {
            AojBundle.t(currentLang, "submit.target.problem", p.problemId, p.title)
        }
    }

    private fun renderPollResult(record: AojSubmissionRecord?, verdict: AojVerdict?, timedOut: Boolean) {
        if (record == null) {
            verdictSummaryLabel.text = if (timedOut) {
                AojBundle.t(currentLang, "submit.status.timeout")
            } else {
                AojBundle.t(currentLang, "submit.status.recorded")
            }
            return
        }

        val st = record.judgeStatus
        verdictSummaryLabel.text = buildString {
            append("[${st.shortName}] ${st.displayName}")
            append("  |  Judge #${record.judgeId}")
            append("  |  CPU: ${record.formattedCpuTime()}")
            append("  |  Mem: ${record.formattedMemory()}")
            if (!record.accuracy.isNullOrBlank()) {
                append("  |  Accuracy: ${record.accuracy}")
            }
            if (timedOut) append("  (timeout)")
        }

        verdictDetailsArea.text = buildString {
            if (!verdict?.compileError.isNullOrBlank()) {
                append("=== Compile Error ===\n")
                append(verdict!!.compileError)
                append("\n\n")
            }
            if (!verdict?.runtimeError.isNullOrBlank()) {
                append("=== Runtime Error ===\n")
                append(verdict!!.runtimeError)
                append("\n\n")
            }
            val cases = verdict?.caseVerdicts.orEmpty()
            if (cases.isNotEmpty()) {
                append("=== Judge Case Verdicts (${cases.size}) ===\n")
                for (c in cases) {
                    val label = c.label.ifBlank { "#${c.serial}" }
                    val cpu = String.format("%.2fs", c.cpuTime / 100.0)
                    append(String.format("%-10s %-5s %7s %8d KB\n", label, c.status, cpu, c.memory))
                }
            }
        }
        verdictDetailsArea.caretPosition = 0
    }

    private class SubmissionStatusRenderer : DefaultTableCellRenderer() {
        override fun getTableCellRendererComponent(
            table: JTable?,
            value: Any?,
            isSelected: Boolean,
            hasFocus: Boolean,
            row: Int,
            column: Int,
        ): Component {
            val c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
            if (!isSelected && column == 1) {
                foreground = when (value?.toString()) {
                    "AC" -> Color(0x2E, 0xA0, 0x43)
                    "WA", "CE", "RE", "MLE", "OLE", "PE" -> Color(0xD9, 0x38, 0x3A)
                    "TLE", "WJ", "RUN" -> Color(0xD2, 0x99, 0x22)
                    else -> table?.foreground
                }
            } else if (!isSelected) {
                foreground = table?.foreground
            }
            return c
        }
    }
}
