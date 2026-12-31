package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojSampleCase
import com.github.kgwnbhr.aoj.runner.LocalCaseResult
import com.github.kgwnbhr.aoj.runner.LocalRunConfig
import com.github.kgwnbhr.aoj.runner.LocalTestRunner
import com.github.kgwnbhr.aoj.runner.LocalVerdict
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.github.kgwnbhr.aoj.workspace.ProblemWorkspaceService
import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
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
import java.awt.GridLayout
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer

class TestRunnerPanel(private val project: Project) : JBPanel<TestRunnerPanel>(BorderLayout()) {
    private val api get() = AojApiService.getInstance().client
    private val runner = LocalTestRunner()
    private val running = AtomicBoolean(false)

    private var currentLang: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()
    private var currentProblem: AojProblemRef? = null

    private data class EditableTestRow(
        var serial: Int,
        var input: String,
        var expectedOutput: String,
        var isCustom: Boolean,
        var result: LocalCaseResult? = null,
    )

    private val rows = mutableListOf<EditableTestRow>()
    private val tableModel = object : AbstractTableModel() {
        override fun getRowCount(): Int = rows.size
        override fun getColumnCount(): Int = 4
        override fun getColumnName(column: Int): String = when (column) {
            0 -> AojBundle.t(currentLang, "test.col.index")
            1 -> AojBundle.t(currentLang, "test.col.type")
            2 -> AojBundle.t(currentLang, "test.col.result")
            3 -> AojBundle.t(currentLang, "test.col.time")
            else -> ""
        }
        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val row = rows[rowIndex]
            return when (columnIndex) {
                0 -> row.serial
                1 -> if (row.isCustom) AojBundle.t(currentLang, "test.type.custom") else AojBundle.t(currentLang, "test.type.sample")
                2 -> row.result?.verdict?.label ?: "-"
                3 -> row.result?.let { "${it.elapsedMs} ms" } ?: "-"
                else -> ""
            }
        }
    }

    private val table = JBTable(tableModel).apply {
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        setDefaultRenderer(Any::class.java, VerdictCellRenderer())
    }

    private val runAllButton = JButton()
    private val addCustomButton = JButton()
    private val deleteButton = JButton()
    private val diffButton = JButton()

    private val summaryLabel = JBLabel()

    private val inputTitleLabel = JBLabel()
    private val expectedTitleLabel = JBLabel()
    private val actualTitleLabel = JBLabel()
    private val stderrTitleLabel = JBLabel()

    private val monoFont = Font(Font.MONOSPACED, Font.PLAIN, 12)
    private val inputArea = JBTextArea(5, 30).apply { font = monoFont }
    private val expectedArea = JBTextArea(5, 30).apply { font = monoFont }
    private val actualArea = JBTextArea(5, 30).apply {
        font = monoFont
        isEditable = false
    }
    private val stderrArea = JBTextArea(4, 30).apply {
        font = monoFont
        isEditable = false
    }

    private var updatingEditorFields = false

    init {
        configureColumnWidths()

        val toolbar = JPanel(BorderLayout(4, 4)).apply {
            border = JBUI.Borders.empty(6, 6, 4, 6)
            val buttons = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                add(runAllButton)
                add(addCustomButton)
                add(deleteButton)
                add(diffButton)
            }
            add(buttons, BorderLayout.NORTH)
            add(summaryLabel, BorderLayout.SOUTH)
        }

        val detailGrid = JPanel(GridLayout(4, 1, 0, 6)).apply {
            border = JBUI.Borders.empty(4, 6, 6, 6)
            add(titledBox(inputTitleLabel, inputArea))
            add(titledBox(expectedTitleLabel, expectedArea))
            add(titledBox(actualTitleLabel, actualArea))
            add(titledBox(stderrTitleLabel, stderrArea))
        }

        val splitter = JBSplitter(false, 0.36f).apply {
            firstComponent = JBScrollPane(table)
            secondComponent = detailGrid
        }

        table.selectionModel.addListSelectionListener {
            if (!it.valueIsAdjusting) {
                loadSelectedRowIntoEditors()
            }
        }

        val syncListener = object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = saveEditorsToSelectedRow()
            override fun removeUpdate(e: DocumentEvent?) = saveEditorsToSelectedRow()
            override fun changedUpdate(e: DocumentEvent?) = saveEditorsToSelectedRow()
        }
        inputArea.document.addDocumentListener(syncListener)
        expectedArea.document.addDocumentListener(syncListener)

        runAllButton.addActionListener { runAllTests() }
        addCustomButton.addActionListener { addCustomCase() }
        deleteButton.addActionListener { deleteSelectedCase() }
        diffButton.addActionListener { showDiffForSelectedCase() }

        add(toolbar, BorderLayout.NORTH)
        add(splitter, BorderLayout.CENTER)

        applyLocale(currentLang)
        applyFontSize(AojSettingsState.getInstance().effectiveUiFontSize())
    }

    fun applyFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val uiSize = clamped.toFloat()
        val monoSize = (clamped - 1).coerceAtLeast(AojSettingsState.MIN_FONT_SIZE)
        val mono = Font(Font.MONOSPACED, Font.PLAIN, monoSize)

        runAllButton.font = runAllButton.font?.deriveFont(uiSize)
        addCustomButton.font = addCustomButton.font?.deriveFont(uiSize)
        deleteButton.font = deleteButton.font?.deriveFont(uiSize)
        diffButton.font = diffButton.font?.deriveFont(uiSize)

        summaryLabel.font = summaryLabel.font?.deriveFont(uiSize)
        inputTitleLabel.font = inputTitleLabel.font?.deriveFont(uiSize)
        expectedTitleLabel.font = expectedTitleLabel.font?.deriveFont(uiSize)
        actualTitleLabel.font = actualTitleLabel.font?.deriveFont(uiSize)
        stderrTitleLabel.font = stderrTitleLabel.font?.deriveFont(uiSize)

        inputArea.font = mono
        expectedArea.font = mono
        actualArea.font = mono
        stderrArea.font = mono

        val tableFont = (table.font ?: Font(Font.SANS_SERIF, Font.PLAIN, clamped)).deriveFont(uiSize)
        table.font = tableFont
        table.tableHeader?.font = tableFont
        table.rowHeight = table.getFontMetrics(tableFont).height + JBUI.scale(6)

        revalidate()
        repaint()
    }

    fun applyLocale(lang: AojDisplayLanguage) {
        currentLang = lang
        runAllButton.text = AojBundle.t(lang, "test.btn.runAll")
        addCustomButton.text = AojBundle.t(lang, "test.btn.addCustom")
        deleteButton.text = AojBundle.t(lang, "test.btn.delete")
        diffButton.text = AojBundle.t(lang, "test.btn.diff")

        inputTitleLabel.text = AojBundle.t(lang, "test.box.input")
        expectedTitleLabel.text = AojBundle.t(lang, "test.box.expected")
        actualTitleLabel.text = AojBundle.t(lang, "test.box.actual")
        stderrTitleLabel.text = AojBundle.t(lang, "test.box.stderr")

        if (currentProblem == null) {
            summaryLabel.text = AojBundle.t(lang, "test.status.initial")
        }

        val prevSelected = table.selectedRow
        tableModel.fireTableStructureChanged()
        configureColumnWidths()
        if (prevSelected in rows.indices) {
            table.setRowSelectionInterval(prevSelected, prevSelected)
        }
    }

    private fun configureColumnWidths() {
        if (table.columnModel.columnCount >= 4) {
            table.columnModel.getColumn(0).preferredWidth = 36
            table.columnModel.getColumn(1).preferredWidth = 72
            table.columnModel.getColumn(2).preferredWidth = 58
            table.columnModel.getColumn(3).preferredWidth = 68
        }
    }

    fun setProblem(problem: AojProblemRef, htmlFallback: String? = null) {
        val changed = currentProblem?.effectiveProblemId != problem.effectiveProblemId
        currentProblem = problem
        if (changed) {
            fetchSamples(problem, htmlFallback, forceRefresh = false)
        } else if (rows.isEmpty() && !htmlFallback.isNullOrBlank()) {
            fetchSamples(problem, htmlFallback, forceRefresh = true)
        }
    }

    fun onHtmlLoaded(problem: AojProblemRef, html: String) {
        if (currentProblem?.effectiveProblemId != problem.effectiveProblemId) return
        if (rows.isEmpty()) {
            fetchSamples(problem, html, forceRefresh = true)
        }
    }

    fun triggerRunAll() {
        runAllTests()
    }

    private fun fetchSamples(problem: AojProblemRef, fallbackHtml: String?, forceRefresh: Boolean) {
        val targetId = problem.problemId.ifBlank { problem.effectiveProblemId }
        summaryLabel.text = AojBundle.t(currentLang, "test.status.fetching", targetId)
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val samples = api.getSampleTestCases(targetId, fallbackHtml = fallbackHtml, forceRefresh = forceRefresh)
                ApplicationManager.getApplication().invokeLater {
                    if (currentProblem?.effectiveProblemId != problem.effectiveProblemId) return@invokeLater
                    val customRows = rows.filter { it.isCustom }
                    rows.clear()
                    samples.forEachIndexed { idx, s ->
                        rows.add(
                            EditableTestRow(
                                serial = idx + 1,
                                input = s.input,
                                expectedOutput = s.output,
                                isCustom = false,
                            ),
                        )
                    }
                    customRows.forEach { c ->
                        rows.add(c.copy(serial = rows.size + 1, result = null))
                    }
                    tableModel.fireTableDataChanged()
                    if (rows.isNotEmpty()) {
                        table.setRowSelectionInterval(0, 0)
                        summaryLabel.text = AojBundle.t(currentLang, "test.status.loaded", samples.size, targetId)
                    } else {
                        clearEditors()
                        summaryLabel.text = AojBundle.t(currentLang, "test.status.empty", targetId)
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    summaryLabel.text = AojBundle.t(currentLang, "test.status.fetchFailed", e.message ?: "")
                }
            }
        }
    }

    private fun addCustomCase() {
        val row = EditableTestRow(
            serial = rows.size + 1,
            input = "",
            expectedOutput = "",
            isCustom = true,
        )
        rows.add(row)
        val idx = rows.lastIndex
        tableModel.fireTableRowsInserted(idx, idx)
        table.setRowSelectionInterval(idx, idx)
        inputArea.requestFocusInWindow()
    }

    private fun deleteSelectedCase() {
        val idx = table.selectedRow
        if (idx !in rows.indices) return
        rows.removeAt(idx)
        rows.forEachIndexed { i, r -> r.serial = i + 1 }
        tableModel.fireTableDataChanged()
        if (rows.isNotEmpty()) {
            val next = minOf(idx, rows.lastIndex)
            table.setRowSelectionInterval(next, next)
        } else {
            clearEditors()
        }
    }

    private fun runAllTests() {
        if (!running.compareAndSet(false, true)) return
        saveEditorsToSelectedRow()

        val targetIndices = rows.indices.toList()
        if (targetIndices.isEmpty()) {
            running.set(false)
            summaryLabel.text = AojBundle.t(currentLang, "test.status.noCases")
            return
        }

        val targetProblemId = currentProblem?.effectiveProblemId ?: "custom"
        val selectedSamples = targetIndices.map { idx ->
            val r = rows[idx]
            r.result = null
            AojSampleCase(
                problemId = targetProblemId,
                serial = r.serial,
                input = r.input,
                output = r.expectedOutput,
                isCustom = r.isCustom,
            )
        }
        val previousSelected = table.selectedRow.takeIf { it in rows.indices } ?: if (rows.isNotEmpty()) 0 else -1
        tableModel.fireTableDataChanged()
        if (previousSelected in rows.indices) {
            table.setRowSelectionInterval(previousSelected, previousSelected)
        }
        setButtonsEnabled(false)
        summaryLabel.text = AojBundle.t(currentLang, "test.status.running", selectedSamples.size)

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val activeFile = ProblemWorkspaceService.getInstance(project).getActiveSolutionFile(currentProblem)
                if (activeFile == null) {
                    ApplicationManager.getApplication().invokeLater {
                        summaryLabel.text = AojBundle.t(currentLang, "test.status.noFile")
                        setButtonsEnabled(true)
                        running.set(false)
                    }
                    return@executeOnPooledThread
                }

                val settings = AojSettingsState.getInstance()
                val profile = activeFile.languageProfile
                val config = LocalRunConfig(
                    sourceFile = activeFile.path,
                    compileCommand = settings.effectiveCompileCommand(profile),
                    runCommand = settings.effectiveRunCommand(profile),
                    timeLimitSec = currentProblem?.timeLimitSec ?: 2,
                    ignoreTrailingWhitespace = settings.ignoreTrailingWhitespace,
                    floatTolerance = settings.parsedFloatTolerance(),
                    extraPathEntries = settings.extraPathEntries,
                )

                val summary = runner.runAll(config, selectedSamples) { caseRes ->
                    ApplicationManager.getApplication().invokeLater {
                        val listPos = selectedSamples.indexOfFirst { it.serial == caseRes.sample.serial }
                        if (listPos in targetIndices.indices) {
                            val rowIndex = targetIndices[listPos]
                            if (rowIndex in rows.indices) {
                                rows[rowIndex].result = caseRes
                                tableModel.fireTableRowsUpdated(rowIndex, rowIndex)
                                if (table.selectedRow == rowIndex) {
                                    loadSelectedRowIntoEditors()
                                }
                            }
                        }
                    }
                }

                ApplicationManager.getApplication().invokeLater {
                    val passed = summary.results.count { it.verdict == LocalVerdict.AC }
                    val fileName = activeFile.path.fileName.toString()
                    summaryLabel.text = if (!summary.compileSuccess) {
                        AojBundle.t(currentLang, "test.status.compileError", fileName, summary.compileElapsedMs)
                    } else {
                        AojBundle.t(
                            currentLang,
                            "test.status.summary",
                            passed,
                            summary.results.size,
                            fileName,
                            summary.compileElapsedMs,
                        )
                    }
                    if (table.selectedRow !in rows.indices && rows.isNotEmpty()) {
                        table.setRowSelectionInterval(0, 0)
                    }
                    if (table.selectedRow in rows.indices) {
                        loadSelectedRowIntoEditors()
                    }
                    setButtonsEnabled(true)
                    running.set(false)
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    summaryLabel.text = AojBundle.t(currentLang, "test.status.execError", e.message ?: "")
                    setButtonsEnabled(true)
                    running.set(false)
                }
            }
        }
    }

    private fun showDiffForSelectedCase() {
        val idx = table.selectedRow
        if (idx !in rows.indices) return
        val row = rows[idx]
        val expected = row.expectedOutput
        val actual = row.result?.actualOutput ?: ""
        val factory = DiffContentFactory.getInstance()
        val request = SimpleDiffRequest(
            AojBundle.t(currentLang, "test.diff.title", row.serial),
            factory.create(project, expected),
            factory.create(project, actual),
            AojBundle.t(currentLang, "test.diff.expected"),
            AojBundle.t(currentLang, "test.diff.actual"),
        )
        DiffManager.getInstance().showDiff(project, request)
    }

    private fun loadSelectedRowIntoEditors() {
        val idx = table.selectedRow
        if (idx !in rows.indices) {
            clearEditors()
            return
        }
        val row = rows[idx]
        updatingEditorFields = true
        try {
            inputArea.text = row.input
            expectedArea.text = row.expectedOutput
            actualArea.text = row.result?.actualOutput.orEmpty()
            stderrArea.text = buildString {
                val res = row.result
                if (res != null) {
                    if (res.message.isNotBlank() && res.verdict != LocalVerdict.AC) {
                        append("[${res.verdict.label}] ${res.message}\n")
                    }
                    if (res.stderr.isNotBlank()) {
                        append(res.stderr)
                    }
                }
            }
            inputArea.caretPosition = 0
            expectedArea.caretPosition = 0
            actualArea.caretPosition = 0
            stderrArea.caretPosition = 0
        } finally {
            updatingEditorFields = false
        }
    }

    private fun saveEditorsToSelectedRow() {
        if (updatingEditorFields) return
        val idx = table.selectedRow
        if (idx !in rows.indices) return
        rows[idx].input = inputArea.text
        rows[idx].expectedOutput = expectedArea.text
    }

    private fun clearEditors() {
        updatingEditorFields = true
        try {
            inputArea.text = ""
            expectedArea.text = ""
            actualArea.text = ""
            stderrArea.text = ""
        } finally {
            updatingEditorFields = false
        }
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        runAllButton.isEnabled = enabled
        addCustomButton.isEnabled = enabled
        deleteButton.isEnabled = enabled
    }

    private fun titledBox(titleLabel: JBLabel, area: JBTextArea): JPanel =
        JPanel(BorderLayout(0, 2)).apply {
            add(titleLabel, BorderLayout.NORTH)
            add(JBScrollPane(area), BorderLayout.CENTER)
        }

    private class VerdictCellRenderer : DefaultTableCellRenderer() {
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
                    "WA", "RE", "CE", "ERR" -> Color(0xD9, 0x38, 0x3A)
                    "TLE" -> Color(0xD2, 0x99, 0x22)
                    else -> table?.foreground
                }
            } else if (!isSelected) {
                foreground = table?.foreground
            }
            return c
        }
    }
}
