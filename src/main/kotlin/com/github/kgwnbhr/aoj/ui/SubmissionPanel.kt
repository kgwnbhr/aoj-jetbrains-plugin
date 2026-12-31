package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojApiClient
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojCaseVerdict
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojJudgeStatus
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojSubmissionRecord
import com.github.kgwnbhr.aoj.api.AojTestCaseHeader
import com.github.kgwnbhr.aoj.api.AojVerdict
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.github.kgwnbhr.aoj.workspace.ProblemWorkspaceService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBColor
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
import java.awt.Font
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer

class SubmissionPanel(
    private val project: Project,
    private val onAccepted: () -> Unit,
    private val onRequireLogin: () -> Boolean,
) : JBPanel<SubmissionPanel>(BorderLayout()) {
    private val api get() = AojApiService.getInstance().client
    private val submitting = AtomicBoolean(false)
    private val verdictLoadSeq = AtomicInteger(0)
    private val caseLoadSeq = AtomicInteger(0)

    private var currentLang: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()
    private var currentProblem: AojProblemRef? = null
    private var hasSubmittedOnce = false

    private var displayedProblemId: String? = null
    private var displayedJudgeId: Long? = null
    private var displayedRecord: AojSubmissionRecord? = null
    private var displayedVerdict: AojVerdict? = null
    private var displayedHeaders: Map<Int, AojTestCaseHeader> = emptyMap()
    private var suppressCaseSelection = false

    private val caseVerdicts = mutableListOf<AojCaseVerdict>()
    private val historyRecords = mutableListOf<AojSubmissionRecord>()

    private val targetLabel = JBLabel()
    private val submitButton = JButton()

    private val verdictSummaryLabel = JBLabel()
    private val caseDetailHeaderLabel = JBLabel()
    private val errorTitleLabel = JBLabel()
    private val caseInputTitleLabel = JBLabel()
    private val caseExpectedTitleLabel = JBLabel()
    private val historyTitleLabel = JBLabel()

    private val monoFont = Font(Font.MONOSPACED, Font.PLAIN, 12)
    private val errorOutputArea = JBTextArea(5, 40).apply {
        font = monoFont
        isEditable = false
    }
    private val caseInputArea = JBTextArea(6, 24).apply {
        font = monoFont
        isEditable = false
    }
    private val caseExpectedArea = JBTextArea(6, 24).apply {
        font = monoFont
        isEditable = false
    }

    private val errorBox = JPanel(BorderLayout(0, 2)).apply {
        add(errorTitleLabel, BorderLayout.NORTH)
        add(JBScrollPane(errorOutputArea), BorderLayout.CENTER)
        isVisible = false
    }

    private val ioSplitter = JBSplitter(false, 0.5f).apply {
        firstComponent = JPanel(BorderLayout(0, 2)).apply {
            add(caseInputTitleLabel, BorderLayout.NORTH)
            add(JBScrollPane(caseInputArea), BorderLayout.CENTER)
        }
        secondComponent = JPanel(BorderLayout(0, 2)).apply {
            add(caseExpectedTitleLabel, BorderLayout.NORTH)
            add(JBScrollPane(caseExpectedArea), BorderLayout.CENTER)
        }
    }

    private val detailBodySplitter = JBSplitter(true, 0.42f).apply {
        firstComponent = errorBox
        secondComponent = ioSplitter
    }

    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    private val caseTableModel = object : AbstractTableModel() {
        override fun getRowCount(): Int = caseVerdicts.size
        override fun getColumnCount(): Int = 5
        override fun getColumnName(column: Int): String = when (column) {
            0 -> AojBundle.t(currentLang, "submit.cases.col.index")
            1 -> AojBundle.t(currentLang, "submit.cases.col.name")
            2 -> AojBundle.t(currentLang, "submit.cases.col.status")
            3 -> AojBundle.t(currentLang, "submit.cases.col.cpu")
            4 -> AojBundle.t(currentLang, "submit.cases.col.memory")
            else -> ""
        }
        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val c = caseVerdicts[rowIndex]
            return when (columnIndex) {
                0 -> c.label.ifBlank { "#${c.serial}" }
                1 -> resolveCaseName(c) ?: "-"
                2 -> if (c.isExecuted) c.status else AojBundle.t(currentLang, "submit.cases.skipped")
                3 -> c.formattedCpuTime()
                4 -> c.formattedMemory()
                else -> ""
            }
        }
    }

    private val caseTable = JBTable(caseTableModel).apply {
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        setDefaultRenderer(Any::class.java, CaseStatusRenderer())
    }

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
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        setDefaultRenderer(Any::class.java, SubmissionStatusRenderer())
    }

    init {
        configureCaseColumnWidths()

        val topControls = JPanel(BorderLayout(8, 0)).apply {
            border = JBUI.Borders.empty(6, 8)
            add(targetLabel, BorderLayout.CENTER)
            add(submitButton, BorderLayout.EAST)
        }

        val caseDetailPanel = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(4, 0, 0, 0)
            add(caseDetailHeaderLabel, BorderLayout.NORTH)
            add(detailBodySplitter, BorderLayout.CENTER)
        }

        val verdictSplitter = JBSplitter(true, 0.44f).apply {
            firstComponent = JBScrollPane(caseTable)
            secondComponent = caseDetailPanel
        }

        val verdictBox = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(4, 8)
            add(verdictSummaryLabel, BorderLayout.NORTH)
            add(verdictSplitter, BorderLayout.CENTER)
        }

        val historyBox = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(4, 8, 6, 8)
            add(historyTitleLabel, BorderLayout.NORTH)
            add(JBScrollPane(historyTable), BorderLayout.CENTER)
        }

        val mainSplitter = JBSplitter(true, 0.68f).apply {
            firstComponent = verdictBox
            secondComponent = historyBox
        }

        submitButton.addActionListener { triggerSubmit() }

        caseTable.selectionModel.addListSelectionListener { e ->
            if (!e.valueIsAdjusting && !suppressCaseSelection) {
                onCaseRowSelected(caseTable.selectedRow)
            }
        }

        historyTable.selectionModel.addListSelectionListener { e ->
            if (!e.valueIsAdjusting) {
                val row = historyTable.selectedRow
                if (row in historyRecords.indices) {
                    loadHistoryVerdict(historyRecords[row])
                }
            }
        }

        add(topControls, BorderLayout.NORTH)
        add(mainSplitter, BorderLayout.CENTER)

        updateDetailVisibility(hasError = false, showIo = true)
        applyLocale(currentLang)
        applyFontSize(AojSettingsState.getInstance().effectiveUiFontSize())
    }

    fun applyFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val uiSize = clamped.toFloat()
        val monoSize = (clamped - 1).coerceAtLeast(AojSettingsState.MIN_FONT_SIZE)
        val mono = Font(Font.MONOSPACED, Font.PLAIN, monoSize)

        targetLabel.font = targetLabel.font?.deriveFont(uiSize)
        submitButton.font = submitButton.font?.deriveFont(uiSize)
        verdictSummaryLabel.font = verdictSummaryLabel.font?.deriveFont(uiSize)
        caseDetailHeaderLabel.font = caseDetailHeaderLabel.font?.deriveFont(uiSize)
        errorTitleLabel.font = errorTitleLabel.font?.deriveFont(uiSize)
        caseInputTitleLabel.font = caseInputTitleLabel.font?.deriveFont(uiSize)
        caseExpectedTitleLabel.font = caseExpectedTitleLabel.font?.deriveFont(uiSize)
        historyTitleLabel.font = historyTitleLabel.font?.deriveFont(uiSize)

        errorOutputArea.font = mono
        caseInputArea.font = mono
        caseExpectedArea.font = mono

        val caseFont = (caseTable.font ?: Font(Font.SANS_SERIF, Font.PLAIN, clamped)).deriveFont(uiSize)
        caseTable.font = caseFont
        caseTable.tableHeader?.font = caseFont
        caseTable.rowHeight = caseTable.getFontMetrics(caseFont).height + JBUI.scale(6)

        val histFont = (historyTable.font ?: Font(Font.SANS_SERIF, Font.PLAIN, clamped)).deriveFont(uiSize)
        historyTable.font = histFont
        historyTable.tableHeader?.font = histFont
        historyTable.rowHeight = historyTable.getFontMetrics(histFont).height + JBUI.scale(6)

        revalidate()
        repaint()
    }

    fun applyLocale(lang: AojDisplayLanguage) {
        currentLang = lang
        submitButton.text = AojBundle.t(lang, "submit.btn.submit")
        historyTitleLabel.text = AojBundle.t(lang, "submit.history.title")
        errorTitleLabel.text = AojBundle.t(lang, "submit.cases.box.error")
        caseInputTitleLabel.text = AojBundle.t(lang, "submit.cases.box.input")
        caseExpectedTitleLabel.text = AojBundle.t(lang, "submit.cases.box.expected")
        updateTargetLabel()

        val prevCaseRow = caseTable.selectedRow
        suppressCaseSelection = true
        try {
            caseTableModel.fireTableStructureChanged()
            configureCaseColumnWidths()
            if (prevCaseRow in caseVerdicts.indices) {
                caseTable.setRowSelectionInterval(prevCaseRow, prevCaseRow)
            }
        } finally {
            suppressCaseSelection = false
        }

        val prevHistRow = historyTable.selectedRow
        historyModel.fireTableStructureChanged()
        if (prevHistRow in historyRecords.indices) {
            historyTable.setRowSelectionInterval(prevHistRow, prevHistRow)
        }

        if (!hasSubmittedOnce) {
            verdictSummaryLabel.foreground = JBColor.foreground()
            verdictSummaryLabel.text = AojBundle.t(lang, "submit.status.initial")
            caseDetailHeaderLabel.text = AojBundle.t(lang, "submit.cases.header.none")
        } else {
            displayedRecord?.let { rec ->
                updateSummaryBanner(rec, displayedVerdict, timedOut = false)
            }
            if (prevCaseRow in caseVerdicts.indices) {
                updateSelectedCaseHeader(caseVerdicts[prevCaseRow])
            } else {
                caseDetailHeaderLabel.text = AojBundle.t(lang, "submit.cases.header.none")
            }
        }
    }

    fun setProblem(problem: AojProblemRef) {
        val changed = currentProblem?.effectiveProblemId != problem.effectiveProblemId
        currentProblem = problem
        updateTargetLabel()
        if (changed) {
            clearVerdictDisplay()
        }
        refreshHistory()
    }

    fun syncDefaultLanguage() {
        updateTargetLabel()
    }

    fun refreshHistory() {
        val user = AojAuthService.getInstance().currentUser
        val prob = currentProblem
        if (user == null || prob == null || prob.problemId.isBlank()) {
            historyRecords.clear()
            historyModel.fireTableDataChanged()
            return
        }

        val targetProblemId = prob.problemId
        ApplicationManager.getApplication().executeOnPooledThread {
            val records = runCatching {
                api.getUserSubmissions(user.id, targetProblemId, size = 20)
            }.getOrDefault(emptyList())
            ApplicationManager.getApplication().invokeLater {
                if (currentProblem?.problemId != targetProblemId) return@invokeLater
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
            verdictSummaryLabel.foreground = errorColor()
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

        val submitLang = activeFile.languageProfile.aojLanguageName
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
        clearCaseTableAndEditors()
        verdictSummaryLabel.foreground = JBColor.foreground()
        verdictSummaryLabel.text = AojBundle.t(
            currentLang,
            "submit.status.submitting",
            activeFile.path.fileName.toString(),
            targetDisplay,
            submitLang,
        )

        val seq = verdictLoadSeq.incrementAndGet()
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

                val resolvedProblemId = pollResult.record?.problemId?.takeIf { it.isNotBlank() }
                    ?: targetProblemId.orEmpty()
                val headers = if (resolvedProblemId.isNotBlank()) {
                    runCatching { api.getTestCaseHeaders(resolvedProblemId) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }

                ApplicationManager.getApplication().invokeLater {
                    if (seq == verdictLoadSeq.get()) {
                        renderVerdict(
                            record = pollResult.record,
                            verdict = pollResult.verdict,
                            headers = headers,
                            problemId = resolvedProblemId,
                            timedOut = pollResult.timedOut,
                        )
                    }
                    if (pollResult.record?.judgeStatus == AojJudgeStatus.ACCEPTED) {
                        onAccepted()
                    }
                    refreshHistory()
                    submitButton.isEnabled = true
                    submitting.set(false)
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    verdictSummaryLabel.foreground = errorColor()
                    verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.status.failed")
                    errorOutputArea.text = e.message ?: e.javaClass.simpleName
                    errorOutputArea.caretPosition = 0
                    updateDetailVisibility(hasError = true, showIo = false)
                    submitButton.isEnabled = true
                    submitting.set(false)
                }
            }
        }
    }

    private fun loadHistoryVerdict(record: AojSubmissionRecord) {
        if (record.judgeId <= 0L) return
        if (displayedJudgeId == record.judgeId && displayedVerdict != null && !record.judgeStatus.isPending) {
            return
        }

        hasSubmittedOnce = true
        val seq = verdictLoadSeq.incrementAndGet()
        val probId = record.problemId.ifBlank { currentProblem?.problemId.orEmpty() }
        verdictSummaryLabel.foreground = JBColor.foreground()
        verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.verdict.loading", record.judgeId)

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val verdict = api.getVerdict(record.judgeId, forceRefresh = record.judgeStatus.isPending)
                val headers = if (probId.isNotBlank()) {
                    runCatching { api.getTestCaseHeaders(probId) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                ApplicationManager.getApplication().invokeLater {
                    if (seq != verdictLoadSeq.get()) return@invokeLater
                    renderVerdict(
                        record = verdict.submissionRecord ?: record,
                        verdict = verdict,
                        headers = headers,
                        problemId = probId,
                        timedOut = false,
                    )
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    if (seq != verdictLoadSeq.get()) return@invokeLater
                    verdictSummaryLabel.foreground = errorColor()
                    verdictSummaryLabel.text = AojBundle.t(
                        currentLang,
                        "submit.verdict.loadFailed",
                        record.judgeId,
                        e.message ?: e.javaClass.simpleName,
                    )
                }
            }
        }
    }

    private fun renderVerdict(
        record: AojSubmissionRecord?,
        verdict: AojVerdict?,
        headers: List<AojTestCaseHeader>,
        problemId: String,
        timedOut: Boolean,
    ) {
        displayedProblemId = problemId.ifBlank { null }
        displayedRecord = record
        displayedJudgeId = record?.judgeId?.takeIf { it > 0L }
        displayedVerdict = verdict
        displayedHeaders = headers.associateBy { it.serial }

        if (record == null) {
            verdictSummaryLabel.foreground = JBColor.foreground()
            verdictSummaryLabel.text = if (timedOut) {
                AojBundle.t(currentLang, "submit.status.timeout")
            } else {
                AojBundle.t(currentLang, "submit.status.recorded")
            }
            clearCaseTableAndEditors()
            return
        }

        updateSummaryBanner(record, verdict, timedOut)

        val errorText = buildString {
            if (!verdict?.compileError.isNullOrBlank()) {
                append("=== Compile Error ===\n")
                append(verdict!!.compileError!!.trimEnd())
                append("\n\n")
            }
            if (!verdict?.runtimeError.isNullOrBlank()) {
                append("=== Runtime Error ===\n")
                append(verdict!!.runtimeError!!.trimEnd())
                append("\n\n")
            }
            if (!verdict?.userOutput.isNullOrBlank()) {
                append("=== ${AojBundle.t(currentLang, "submit.cases.box.userOutput")} ===\n")
                append(verdict!!.userOutput!!.trimEnd())
                append("\n")
            }
        }.trimEnd()

        errorOutputArea.text = errorText
        errorOutputArea.caretPosition = 0

        val cases = verdict?.caseVerdicts.orEmpty()
        suppressCaseSelection = true
        try {
            caseVerdicts.clear()
            caseVerdicts.addAll(cases)
            caseTableModel.fireTableDataChanged()
        } finally {
            suppressCaseSelection = false
        }

        val isCompileError = record.judgeStatus == AojJudgeStatus.COMPILE_ERROR && errorText.isNotBlank()
        updateDetailVisibility(hasError = errorText.isNotBlank(), showIo = !isCompileError)

        if (isCompileError || cases.isEmpty()) {
            caseDetailHeaderLabel.text = if (cases.isEmpty()) AojBundle.t(currentLang, "submit.cases.header.none") else ""
            caseInputArea.text = ""
            caseExpectedArea.text = ""
            return
        }

        val autoSelectIdx = cases.indexOfFirst { it.isFailed }.takeIf { it >= 0 } ?: 0
        caseTable.setRowSelectionInterval(autoSelectIdx, autoSelectIdx)
        caseTable.scrollRectToVisible(caseTable.getCellRect(autoSelectIdx, 0, true))
    }

    private fun updateSummaryBanner(record: AojSubmissionRecord, verdict: AojVerdict?, timedOut: Boolean) {
        val st = record.judgeStatus
        val cases = verdict?.caseVerdicts.orEmpty()
        val passedCount = cases.count { it.isAccepted }
        val firstFailed = cases.firstOrNull { it.isFailed }

        verdictSummaryLabel.foreground = when (st) {
            AojJudgeStatus.ACCEPTED -> Color(0x2E, 0xA0, 0x43)
            AojJudgeStatus.TIME_LIMIT_EXCEEDED, AojJudgeStatus.WAITING_JUDGE, AojJudgeStatus.RUNNING -> Color(0xD2, 0x99, 0x22)
            AojJudgeStatus.UNKNOWN -> JBColor.foreground()
            else -> errorColor()
        }

        verdictSummaryLabel.text = buildString {
            append("[${st.shortName}] ${st.displayName}")
            if (cases.isNotEmpty()) {
                append("  |  ")
                append(AojBundle.t(currentLang, "submit.verdict.passedSummary", passedCount, cases.size))
                if (firstFailed != null) {
                    val failLabel = buildCaseDisplayLabel(firstFailed)
                    append("  |  ")
                    append(AojBundle.t(currentLang, "submit.verdict.failedAt", failLabel, firstFailed.status))
                }
            } else if (!record.accuracy.isNullOrBlank()) {
                append("  |  ${record.accuracy}")
            }
            append("  |  #${record.judgeId}")
            append("  |  ${record.formattedCpuTime()}")
            append("  |  ${record.formattedMemory()}")
            if (timedOut) append("  (timeout)")
        }
    }

    private fun onCaseRowSelected(rowIndex: Int) {
        if (rowIndex !in caseVerdicts.indices) return
        val c = caseVerdicts[rowIndex]
        updateSelectedCaseHeader(c)

        val probId = displayedProblemId ?: currentProblem?.problemId?.takeIf { it.isNotBlank() }
        if (probId.isNullOrBlank() || c.serial <= 0) {
            caseInputArea.text = AojBundle.t(currentLang, "submit.cases.unavailable")
            caseExpectedArea.text = AojBundle.t(currentLang, "submit.cases.unavailable")
            return
        }

        updateDetailVisibility(hasError = errorOutputArea.text.isNotBlank(), showIo = true)

        val loadingText = AojBundle.t(currentLang, "submit.cases.loading", c.serial)
        caseInputArea.text = loadingText
        caseExpectedArea.text = loadingText
        val seq = caseLoadSeq.incrementAndGet()

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val data = api.getJudgeTestCase(probId, c.serial)
                ApplicationManager.getApplication().invokeLater {
                    if (seq != caseLoadSeq.get()) return@invokeLater
                    if (data.unavailable) {
                        val msg = AojBundle.t(currentLang, "submit.cases.unavailable")
                        caseInputArea.text = msg
                        caseExpectedArea.text = msg
                    } else {
                        val previewKb = AojApiClient.DEFAULT_TESTCASE_PREVIEW_BYTES / 1024
                        caseInputArea.text = formatPreview(data.input, data.inputTruncated, previewKb)
                        caseExpectedArea.text = formatPreview(data.output, data.outputTruncated, previewKb)
                    }
                    caseInputArea.caretPosition = 0
                    caseExpectedArea.caretPosition = 0
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    if (seq != caseLoadSeq.get()) return@invokeLater
                    val msg = AojBundle.t(currentLang, "submit.cases.loadFailed", e.message ?: e.javaClass.simpleName)
                    caseInputArea.text = msg
                    caseExpectedArea.text = msg
                }
            }
        }
    }

    private fun formatPreview(content: String?, truncated: Boolean, previewKb: Int): String {
        if (content == null) return AojBundle.t(currentLang, "submit.cases.unavailable")
        return if (truncated) {
            content + AojBundle.t(currentLang, "submit.cases.truncated", previewKb)
        } else {
            content
        }
    }

    private fun updateSelectedCaseHeader(c: AojCaseVerdict) {
        val indexLabel = c.label.ifBlank { "#${c.serial}" }
        val statusLabel = if (c.isExecuted) c.status else AojBundle.t(currentLang, "submit.cases.skipped")
        val caseName = resolveCaseName(c)
        caseDetailHeaderLabel.text = if (!caseName.isNullOrBlank()) {
            AojBundle.t(currentLang, "submit.cases.header.selected", indexLabel, caseName, statusLabel)
        } else {
            AojBundle.t(currentLang, "submit.cases.header.selectedNoName", indexLabel, statusLabel)
        }
    }

    private fun resolveCaseName(c: AojCaseVerdict): String? =
        c.caseName?.takeIf { it.isNotBlank() }
            ?: displayedHeaders[c.serial]?.name?.takeIf { it.isNotBlank() }

    private fun buildCaseDisplayLabel(c: AojCaseVerdict): String {
        val idx = c.label.ifBlank { "#${c.serial}" }.replace("# ", "#")
        val name = resolveCaseName(c)
        return if (!name.isNullOrBlank()) "$idx ($name)" else idx
    }

    private fun updateDetailVisibility(hasError: Boolean, showIo: Boolean) {
        errorBox.isVisible = hasError
        ioSplitter.isVisible = showIo
        detailBodySplitter.firstComponent = if (hasError) errorBox else null
        detailBodySplitter.secondComponent = if (showIo) ioSplitter else null
        detailBodySplitter.revalidate()
        detailBodySplitter.repaint()
    }

    private fun clearVerdictDisplay() {
        verdictLoadSeq.incrementAndGet()
        caseLoadSeq.incrementAndGet()
        hasSubmittedOnce = false
        displayedProblemId = null
        displayedJudgeId = null
        displayedRecord = null
        displayedVerdict = null
        displayedHeaders = emptyMap()
        verdictSummaryLabel.foreground = JBColor.foreground()
        verdictSummaryLabel.text = AojBundle.t(currentLang, "submit.status.initial")
        clearCaseTableAndEditors()
    }

    private fun clearCaseTableAndEditors() {
        suppressCaseSelection = true
        try {
            caseVerdicts.clear()
            caseTableModel.fireTableDataChanged()
        } finally {
            suppressCaseSelection = false
        }
        errorOutputArea.text = ""
        caseInputArea.text = ""
        caseExpectedArea.text = ""
        caseDetailHeaderLabel.text = AojBundle.t(currentLang, "submit.cases.header.none")
        updateDetailVisibility(hasError = false, showIo = true)
    }

    private fun configureCaseColumnWidths() {
        if (caseTable.columnModel.columnCount >= 5) {
            caseTable.columnModel.getColumn(0).preferredWidth = 48
            caseTable.columnModel.getColumn(1).preferredWidth = 110
            caseTable.columnModel.getColumn(2).preferredWidth = 68
            caseTable.columnModel.getColumn(3).preferredWidth = 72
            caseTable.columnModel.getColumn(4).preferredWidth = 84
        }
    }

    private fun updateTargetLabel() {
        val p = currentProblem
        val langName = AojSettingsState.getInstance().defaultLanguageProfile().displayName
        targetLabel.text = if (p == null) {
            AojBundle.t(currentLang, "submit.target.none")
        } else if (!p.arenaId.isNullOrBlank()) {
            AojBundle.t(currentLang, "submit.target.arena", p.arenaId, p.arenaProblemId.orEmpty(), p.problemId, p.title) + " [$langName]"
        } else {
            AojBundle.t(currentLang, "submit.target.problem", p.problemId, p.title) + " [$langName]"
        }
    }

    private fun errorColor(): Color = JBColor(Color(0xD9, 0x38, 0x3A), Color(0xF7, 0x54, 0x64))

    private class CaseStatusRenderer : DefaultTableCellRenderer() {
        override fun getTableCellRendererComponent(
            table: JTable?,
            value: Any?,
            isSelected: Boolean,
            hasFocus: Boolean,
            row: Int,
            column: Int,
        ): Component {
            val c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
            if (!isSelected && column == 2) {
                foreground = when (value?.toString()) {
                    "AC" -> Color(0x2E, 0xA0, 0x43)
                    "WA", "CE", "RE", "MLE", "OLE", "PE" -> JBColor(Color(0xD9, 0x38, 0x3A), Color(0xF7, 0x54, 0x64))
                    "TLE" -> Color(0xD2, 0x99, 0x22)
                    else -> JBColor.GRAY
                }
            } else if (!isSelected) {
                foreground = table?.foreground
            }
            return c
        }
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
                    "WA", "CE", "RE", "MLE", "OLE", "PE" -> JBColor(Color(0xD9, 0x38, 0x3A), Color(0xF7, 0x54, 0x64))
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
