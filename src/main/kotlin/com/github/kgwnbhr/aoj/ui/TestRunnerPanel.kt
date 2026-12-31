package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojApiService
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

    private var currentProblem: AojProblemRef? = null
    private var lastLoadedHtml: String? = null

    private data class EditableTestRow(
        var serial: Int,
        var input: String,
        var expectedOutput: String,
        var isCustom: Boolean,
        var result: LocalCaseResult? = null,
    )

    private val rows = mutableListOf<EditableTestRow>()
    private val tableModel = object : AbstractTableModel() {
        private val cols = arrayOf("#", "Type", "Result", "Time")
        override fun getRowCount(): Int = rows.size
        override fun getColumnCount(): Int = cols.size
        override fun getColumnName(column: Int): String = cols[column]
        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val row = rows[rowIndex]
            return when (columnIndex) {
                0 -> row.serial
                1 -> if (row.isCustom) "Custom" else "Sample"
                2 -> row.result?.verdict?.label ?: "-"
                3 -> row.result?.let { "${it.elapsedMs} ms" } ?: "-"
                else -> ""
            }
        }
    }

    private val table = JBTable(tableModel).apply {
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        columnModel.getColumn(0).preferredWidth = 36
        columnModel.getColumn(1).preferredWidth = 64
        columnModel.getColumn(2).preferredWidth = 58
        columnModel.getColumn(3).preferredWidth = 68
        setDefaultRenderer(Any::class.java, VerdictCellRenderer())
    }

    private val runAllButton = JButton("Run All")
    private val runSelectedButton = JButton("Run Selected")
    private val fetchButton = JButton("Fetch Samples")
    private val addCustomButton = JButton("+ Custom")
    private val deleteButton = JButton("Delete")
    private val diffButton = JButton("Diff")

    private val summaryLabel = JBLabel("Select a problem to load sample test cases.")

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
        val toolbar = JPanel(BorderLayout(4, 4)).apply {
            border = JBUI.Borders.empty(6, 6, 4, 6)
            val buttons = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                add(runAllButton)
                add(runSelectedButton)
                add(fetchButton)
                add(addCustomButton)
                add(deleteButton)
                add(diffButton)
            }
            add(buttons, BorderLayout.NORTH)
            add(summaryLabel, BorderLayout.SOUTH)
        }

        val detailGrid = JPanel(GridLayout(4, 1, 0, 6)).apply {
            border = JBUI.Borders.empty(4, 6, 6, 6)
            add(titledBox("Input (editable)", inputArea))
            add(titledBox("Expected Output (editable)", expectedArea))
            add(titledBox("Actual Output", actualArea))
            add(titledBox("Stderr / Compile Output", stderrArea))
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

        runAllButton.addActionListener { runTests(onlySelected = false) }
        runSelectedButton.addActionListener { runTests(onlySelected = true) }
        fetchButton.addActionListener { currentProblem?.let { fetchSamples(it, lastLoadedHtml, forceRefresh = true) } }
        addCustomButton.addActionListener { addCustomCase() }
        deleteButton.addActionListener { deleteSelectedCase() }
        diffButton.addActionListener { showDiffForSelectedCase() }

        add(toolbar, BorderLayout.NORTH)
        add(splitter, BorderLayout.CENTER)
    }

    fun setProblem(problem: AojProblemRef, htmlFallback: String? = null) {
        val changed = currentProblem?.effectiveProblemId != problem.effectiveProblemId
        currentProblem = problem
        if (htmlFallback != null) {
            lastLoadedHtml = htmlFallback
        }
        if (changed) {
            fetchSamples(problem, htmlFallback, forceRefresh = false)
        } else if (rows.isEmpty() && !htmlFallback.isNullOrBlank()) {
            fetchSamples(problem, htmlFallback, forceRefresh = true)
        }
    }

    fun onHtmlLoaded(problem: AojProblemRef, html: String) {
        if (currentProblem?.effectiveProblemId != problem.effectiveProblemId) return
        lastLoadedHtml = html
        if (rows.isEmpty()) {
            fetchSamples(problem, html, forceRefresh = true)
        }
    }

    fun triggerRunAll() {
        runTests(onlySelected = false)
    }

    private fun fetchSamples(problem: AojProblemRef, fallbackHtml: String?, forceRefresh: Boolean) {
        val targetId = problem.problemId.ifBlank { problem.effectiveProblemId }
        summaryLabel.text = "Fetching sample test cases for $targetId..."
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
                        summaryLabel.text = "Loaded ${samples.size} sample(s) for $targetId."
                    } else {
                        clearEditors()
                        summaryLabel.text = "No sample cases found for $targetId. You can add custom cases with '+ Custom'."
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    summaryLabel.text = "Failed to fetch samples: ${e.message}"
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

    private fun runTests(onlySelected: Boolean) {
        if (!running.compareAndSet(false, true)) return
        saveEditorsToSelectedRow()

        val targetIndices = if (onlySelected) {
            val idx = table.selectedRow
            if (idx !in rows.indices) {
                running.set(false)
                summaryLabel.text = "Select a test case first."
                return
            }
            listOf(idx)
        } else {
            rows.indices.toList()
        }

        if (targetIndices.isEmpty()) {
            running.set(false)
            summaryLabel.text = "No test cases to run. Fetch samples or click '+ Custom'."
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
        summaryLabel.text = "Building & running ${selectedSamples.size} case(s)..."

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val activeFile = ProblemWorkspaceService.getInstance(project).getActiveSolutionFile(currentProblem)
                if (activeFile == null) {
                    ApplicationManager.getApplication().invokeLater {
                        summaryLabel.text = "No open solution file. Open or create a code file first."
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
                        "Compile Error ($fileName, ${summary.compileElapsedMs} ms)"
                    } else {
                        "$passed / ${summary.results.size} Passed ($fileName, compile ${summary.compileElapsedMs} ms)"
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
                    summaryLabel.text = "Execution error: ${e.message}"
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
            "AOJ Case #${row.serial}: Expected vs Actual",
            factory.create(project, expected),
            factory.create(project, actual),
            "Expected Output",
            "Actual Output",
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
        runSelectedButton.isEnabled = enabled
        fetchButton.isEnabled = enabled
        addCustomButton.isEnabled = enabled
        deleteButton.isEnabled = enabled
    }

    private fun titledBox(title: String, area: JBTextArea): JPanel =
        JPanel(BorderLayout(0, 2)).apply {
            add(JBLabel(title), BorderLayout.NORTH)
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
