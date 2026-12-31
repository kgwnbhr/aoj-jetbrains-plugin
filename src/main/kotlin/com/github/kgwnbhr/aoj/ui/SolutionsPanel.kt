package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojJudgeStatus
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojSolutionSummary
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.editor.highlighter.EditorHighlighterFactory
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.JBColor
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Font
import java.awt.GridBagLayout
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.SwingConstants
import javax.swing.table.AbstractTableModel

enum class SolutionSortOrder(private val key: String) {
    RATING("solutions.sort.rating"),
    CPU_TIME("solutions.sort.cpu"),
    CODE_SIZE("solutions.sort.codeSize"),
    MEMORY("solutions.sort.memory"),
    ;

    override fun toString(): String = AojBundle.t(key)
}

class SolutionsPanel(
    private val project: Project,
    parentDisposable: Disposable,
) : JBPanel<SolutionsPanel>(BorderLayout()), Disposable {

    private val api get() = AojApiService.getInstance().client
    private val listLoadSeq = AtomicInteger(0)
    private val codeLoadSeq = AtomicInteger(0)

    private var currentLang: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()
    private var currentProblem: AojProblemRef? = null
    private var tabActive: Boolean = false
    private var needsReload: Boolean = true
    private var unlocked: Boolean = false
    private var suppressRowSelection: Boolean = false

    private val solutions = mutableListOf<AojSolutionSummary>()
    private var selectedSolution: AojSolutionSummary? = null

    private val statusInfoLabel = JBLabel()
    private val sortCombo = ComboBox(SolutionSortOrder.entries.toTypedArray()).apply {
        isVisible = false
    }

    private val cardLayout = CardLayout()
    private val bodyPanel = JPanel(cardLayout)
    private val lockedLabel = JBLabel("", SwingConstants.CENTER).apply {
        foreground = JBColor.GRAY
    }

    private val codeHeaderLabel = JBLabel()
    private val codeDocument: Document = EditorFactory.getInstance().createDocument("").apply {
        setReadOnly(true)
    }
    private val codeEditor: Editor = EditorFactory.getInstance().createViewer(codeDocument, project).apply {
        settings.isLineNumbersShown = true
        settings.isFoldingOutlineShown = false
        settings.isRightMarginShown = false
        settings.isLineMarkerAreaShown = false
        settings.additionalLinesCount = 0
        settings.additionalColumnsCount = 2
    }

    private val tableModel = object : AbstractTableModel() {
        override fun getRowCount(): Int = solutions.size
        override fun getColumnCount(): Int = 6
        override fun getColumnName(column: Int): String = when (column) {
            0 -> AojBundle.t(currentLang, "solutions.col.user")
            1 -> AojBundle.t(currentLang, "solutions.col.cpu")
            2 -> AojBundle.t(currentLang, "solutions.col.memory")
            3 -> AojBundle.t(currentLang, "solutions.col.size")
            4 -> AojBundle.t(currentLang, "solutions.col.rating")
            5 -> AojBundle.t(currentLang, "solutions.col.version")
            else -> ""
        }

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val s = solutions[rowIndex]
            return when (columnIndex) {
                0 -> s.userId
                1 -> s.formattedCpuTime()
                2 -> s.formattedMemory()
                3 -> s.formattedCodeSize()
                4 -> s.formattedRating()
                5 -> s.version.ifBlank { s.language }
                else -> ""
            }
        }
    }

    private val solutionsTable = JBTable(tableModel).apply {
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
    }

    init {
        Disposer.register(parentDisposable, this)
        configureColumnWidths()

        val topBar = JPanel(BorderLayout(8, 0)).apply {
            border = JBUI.Borders.empty(6, 8, 4, 8)
            add(statusInfoLabel, BorderLayout.CENTER)
            add(sortCombo, BorderLayout.EAST)
        }

        val lockedPanel = JPanel(GridBagLayout()).apply {
            border = JBUI.Borders.empty(16)
            add(lockedLabel)
        }

        val codeBox = JPanel(BorderLayout(0, 4)).apply {
            border = JBUI.Borders.empty(4, 0, 0, 0)
            add(codeHeaderLabel, BorderLayout.NORTH)
            add(codeEditor.component, BorderLayout.CENTER)
        }

        val contentSplitter = JBSplitter(true, 0.38f).apply {
            border = JBUI.Borders.empty(4, 8, 6, 8)
            firstComponent = JBScrollPane(solutionsTable)
            secondComponent = codeBox
        }

        bodyPanel.add(lockedPanel, CARD_LOCKED)
        bodyPanel.add(contentSplitter, CARD_CONTENT)

        sortCombo.addActionListener {
            if (unlocked && tabActive) {
                loadSolutionsIfSolved()
            }
        }

        solutionsTable.selectionModel.addListSelectionListener { e ->
            if (!e.valueIsAdjusting && !suppressRowSelection) {
                onSolutionSelected(solutionsTable.selectedRow)
            }
        }

        add(topBar, BorderLayout.NORTH)
        add(bodyPanel, BorderLayout.CENTER)

        applyLocale(currentLang)
        applyFontSize(AojSettingsState.getInstance().effectiveUiFontSize())
        showLocked(AojBundle.t(currentLang, "solutions.lock.noProblem"))
    }

    fun setProblem(problem: AojProblemRef) {
        val changed = currentProblem?.effectiveProblemId != problem.effectiveProblemId
        currentProblem = problem
        if (changed) {
            clearData()
            needsReload = true
            if (tabActive) {
                loadSolutionsIfSolved()
            } else {
                showLocked(AojBundle.t(currentLang, "solutions.status.checking", problem.effectiveProblemId))
            }
        }
    }

    fun onTabActivated() {
        tabActive = true
        if (needsReload) {
            loadSolutionsIfSolved()
        }
    }

    fun onTabDeactivated() {
        tabActive = false
    }

    fun onStateChanged() {
        needsReload = true
        if (tabActive) {
            loadSolutionsIfSolved()
        }
    }

    fun applyLocale(lang: AojDisplayLanguage) {
        currentLang = lang
        sortCombo.repaint()

        val prevRow = solutionsTable.selectedRow
        suppressRowSelection = true
        try {
            tableModel.fireTableStructureChanged()
            configureColumnWidths()
            if (prevRow in solutions.indices) {
                solutionsTable.setRowSelectionInterval(prevRow, prevRow)
            }
        } finally {
            suppressRowSelection = false
        }

        if (!unlocked) {
            if (tabActive) {
                loadSolutionsIfSolved()
            } else if (currentProblem == null) {
                showLocked(AojBundle.t(lang, "solutions.lock.noProblem"))
            }
        } else {
            val prob = currentProblem
            val langName = AojSettingsState.getInstance().defaultLanguageProfile().aojLanguageName
            if (prob != null) {
                statusInfoLabel.text = if (solutions.isEmpty()) {
                    AojBundle.t(lang, "solutions.status.empty", prob.problemId, langName)
                } else {
                    AojBundle.t(lang, "solutions.status.loaded", prob.problemId, langName, solutions.size)
                }
            }
            selectedSolution?.let { updateCodeHeader(it) }
                ?: run { codeHeaderLabel.text = AojBundle.t(lang, "solutions.code.selectHint") }
        }
    }

    fun applyFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val uiSize = clamped.toFloat()
        val monoSize = (clamped - 1).coerceAtLeast(AojSettingsState.MIN_FONT_SIZE)

        statusInfoLabel.font = statusInfoLabel.font?.deriveFont(uiSize)
        sortCombo.font = sortCombo.font?.deriveFont(uiSize)
        lockedLabel.font = lockedLabel.font?.deriveFont(uiSize)
        codeHeaderLabel.font = codeHeaderLabel.font?.deriveFont(uiSize)

        val tableFont = (solutionsTable.font ?: Font(Font.SANS_SERIF, Font.PLAIN, clamped)).deriveFont(uiSize)
        solutionsTable.font = tableFont
        solutionsTable.tableHeader?.font = tableFont
        solutionsTable.rowHeight = solutionsTable.getFontMetrics(tableFont).height + JBUI.scale(6)

        if (!codeEditor.isDisposed) {
            WriteIntentReadAction.run {
                codeEditor.colorsScheme.editorFontSize = monoSize
                (codeEditor as? EditorEx)?.reinitSettings()
            }
        }

        revalidate()
        repaint()
    }

    private fun loadSolutionsIfSolved() {
        val seq = listLoadSeq.incrementAndGet()
        codeLoadSeq.incrementAndGet()
        needsReload = false

        val problem = currentProblem
        if (problem == null || problem.problemId.isBlank()) {
            showLocked(AojBundle.t(currentLang, "solutions.lock.noProblem"))
            return
        }

        if (!problem.arenaId.isNullOrBlank()) {
            showLocked(AojBundle.t(currentLang, "solutions.lock.arena"))
            return
        }

        val user = AojAuthService.getInstance().currentUser
        if (user == null) {
            showLocked(AojBundle.t(currentLang, "solutions.lock.notLoggedIn"))
            return
        }

        val settings = AojSettingsState.getInstance()
        val profile = settings.defaultLanguageProfile()
        val langName = profile.aojLanguageName
        val currentLangOnly = settings.trackAcByCurrentLanguageOnly
        val sortOrder = sortCombo.selectedItem as? SolutionSortOrder ?: SolutionSortOrder.RATING

        statusInfoLabel.text = AojBundle.t(currentLang, "solutions.status.checking", problem.problemId)

        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val solved = if (currentLangOnly) {
                    val solvedIds = runCatching {
                        api.getSolvedProblemIdsForLanguage(user.id, langName)
                    }.getOrDefault(emptySet())
                    problem.problemId in solvedIds
                } else {
                    problem.isSolved || runCatching {
                        api.getUserSubmissions(user.id, problem.problemId, size = 20)
                            .any { it.judgeStatus == AojJudgeStatus.ACCEPTED }
                    }.getOrDefault(false)
                }

                if (!solved) {
                    ApplicationManager.getApplication().invokeLater {
                        if (seq != listLoadSeq.get()) return@invokeLater
                        val msg = if (currentLangOnly) {
                            AojBundle.t(currentLang, "solutions.lock.unsolvedLang", problem.problemId, langName)
                        } else {
                            AojBundle.t(currentLang, "solutions.lock.unsolvedAny", problem.problemId)
                        }
                        showLocked(msg)
                    }
                    return@executeOnPooledThread
                }

                ApplicationManager.getApplication().invokeLater {
                    if (seq != listLoadSeq.get()) return@invokeLater
                    statusInfoLabel.text = AojBundle.t(currentLang, "solutions.status.loading", problem.problemId, langName)
                }

                val byRating = (sortOrder == SolutionSortOrder.RATING)
                var fetched = api.getPublicSolutions(problem.problemId, langName, byRating = byRating, size = 50)
                if (byRating && fetched.isEmpty()) {
                    fetched = api.getPublicSolutions(problem.problemId, langName, byRating = false, size = 50)
                }

                val sorted = sortSolutions(fetched, sortOrder)

                ApplicationManager.getApplication().invokeLater {
                    if (seq != listLoadSeq.get()) return@invokeLater
                    unlocked = true
                    sortCombo.isVisible = true
                    cardLayout.show(bodyPanel, CARD_CONTENT)
                    updateEditorHighlighter(profile.fileExtension)

                    suppressRowSelection = true
                    try {
                        solutions.clear()
                        solutions.addAll(sorted)
                        tableModel.fireTableDataChanged()
                    } finally {
                        suppressRowSelection = false
                    }

                    if (sorted.isEmpty()) {
                        statusInfoLabel.text = AojBundle.t(currentLang, "solutions.status.empty", problem.problemId, langName)
                        selectedSolution = null
                        codeHeaderLabel.text = AojBundle.t(currentLang, "solutions.code.selectHint")
                        setCodeText("")
                    } else {
                        statusInfoLabel.text = AojBundle.t(currentLang, "solutions.status.loaded", problem.problemId, langName, sorted.size)
                        solutionsTable.setRowSelectionInterval(0, 0)
                        solutionsTable.scrollRectToVisible(solutionsTable.getCellRect(0, 0, true))
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    if (seq != listLoadSeq.get()) return@invokeLater
                    statusInfoLabel.text = AojBundle.t(currentLang, "solutions.status.error", e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    private fun onSolutionSelected(rowIndex: Int) {
        if (rowIndex !in solutions.indices) return
        val sol = solutions[rowIndex]
        selectedSolution = sol
        updateCodeHeader(sol)
        setCodeText(AojBundle.t(currentLang, "solutions.code.loading", sol.judgeId.toString()))

        val seq = codeLoadSeq.incrementAndGet()
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val review = api.getSolutionReview(sol.judgeId)
                ApplicationManager.getApplication().invokeLater {
                    if (seq != codeLoadSeq.get() || codeEditor.isDisposed) return@invokeLater
                    if (!review.isPublic || review.sourceCode == PRIVATE_CODE_SENTINEL) {
                        setCodeText(AojBundle.t(currentLang, "solutions.code.private"))
                    } else {
                        setCodeText(review.sourceCode)
                    }
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    if (seq != codeLoadSeq.get() || codeEditor.isDisposed) return@invokeLater
                    setCodeText(AojBundle.t(currentLang, "solutions.code.loadFailed", e.message ?: e.javaClass.simpleName))
                }
            }
        }
    }

    private fun updateCodeHeader(s: AojSolutionSummary) {
        codeHeaderLabel.text = AojBundle.t(
            currentLang,
            "solutions.code.header",
            s.userId,
            s.judgeId.toString(),
            s.formattedCpuTime(),
            s.formattedMemory(),
            s.formattedCodeSize(),
            s.version.ifBlank { s.language },
        )
    }

    private fun showLocked(message: String) {
        unlocked = false
        sortCombo.isVisible = false
        statusInfoLabel.text = ""
        clearData()
        lockedLabel.text = "<html><div style='text-align:center;width:300px;'>${escapeHtml(message)}</div></html>"
        cardLayout.show(bodyPanel, CARD_LOCKED)
    }

    private fun clearData() {
        suppressRowSelection = true
        try {
            solutions.clear()
            tableModel.fireTableDataChanged()
        } finally {
            suppressRowSelection = false
        }
        selectedSolution = null
        codeHeaderLabel.text = AojBundle.t(currentLang, "solutions.code.selectHint")
        setCodeText("")
    }

    private fun setCodeText(text: String) {
        if (codeEditor.isDisposed) return
        val normalized = StringUtil.convertLineSeparators(text)
        WriteIntentReadAction.run {
            if (codeDocument.text != normalized) {
                ApplicationManager.getApplication().runWriteAction {
                    codeDocument.setReadOnly(false)
                    codeDocument.setText(normalized)
                    codeDocument.setReadOnly(true)
                }
            }
            codeEditor.caretModel.moveToOffset(0)
            codeEditor.scrollingModel.scrollVertically(0)
        }
    }

    private fun updateEditorHighlighter(fileExtension: String) {
        val editorEx = codeEditor as? EditorEx ?: return
        if (editorEx.isDisposed) return
        WriteIntentReadAction.run {
            val fileType = FileTypeManager.getInstance().getFileTypeByExtension(fileExtension)
            editorEx.highlighter = EditorHighlighterFactory.getInstance().createEditorHighlighter(project, fileType)
        }
    }

    private fun configureColumnWidths() {
        if (solutionsTable.columnModel.columnCount >= 6) {
            solutionsTable.columnModel.getColumn(0).preferredWidth = 110
            solutionsTable.columnModel.getColumn(1).preferredWidth = 64
            solutionsTable.columnModel.getColumn(2).preferredWidth = 76
            solutionsTable.columnModel.getColumn(3).preferredWidth = 64
            solutionsTable.columnModel.getColumn(4).preferredWidth = 56
            solutionsTable.columnModel.getColumn(5).preferredWidth = 68
        }
    }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    override fun dispose() {
        if (codeEditor.isDisposed) return
        val release = {
            if (!codeEditor.isDisposed) {
                WriteIntentReadAction.run {
                    EditorFactory.getInstance().releaseEditor(codeEditor)
                }
            }
        }
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) {
            release()
        } else {
            app.invokeLater(release)
        }
    }

    companion object {
        private const val CARD_LOCKED = "LOCKED"
        private const val CARD_CONTENT = "CONTENT"
        private const val PRIVATE_CODE_SENTINEL = "You are not allowed to see this code."

        internal fun sortSolutions(
            items: List<AojSolutionSummary>,
            order: SolutionSortOrder,
        ): List<AojSolutionSummary> = when (order) {
            SolutionSortOrder.RATING -> items.sortedWith(
                compareByDescending<AojSolutionSummary> { it.rating }
                    .thenBy { it.cpuTime }
                    .thenBy { it.codeSize },
            )
            SolutionSortOrder.CPU_TIME -> items.sortedWith(
                compareBy<AojSolutionSummary> { it.cpuTime }
                    .thenBy { it.memory }
                    .thenBy { it.codeSize },
            )
            SolutionSortOrder.CODE_SIZE -> items.sortedWith(
                compareBy<AojSolutionSummary> { it.codeSize }
                    .thenBy { it.cpuTime }
                    .thenBy { it.memory },
            )
            SolutionSortOrder.MEMORY -> items.sortedWith(
                compareBy<AojSolutionSummary> { it.memory }
                    .thenBy { it.cpuTime }
                    .thenBy { it.codeSize },
            )
        }
    }
}
