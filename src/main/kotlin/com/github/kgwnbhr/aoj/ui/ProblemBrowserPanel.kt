package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.AojBundle
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojArena
import com.github.kgwnbhr.aoj.api.AojChallengeLargeCl
import com.github.kgwnbhr.aoj.api.AojChallengeMiddleCl
import com.github.kgwnbhr.aoj.api.AojCourse
import com.github.kgwnbhr.aoj.api.AojCourseTopic
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojProblemSummary
import com.github.kgwnbhr.aoj.api.AojTopicProblem
import com.github.kgwnbhr.aoj.auth.AojAuthService
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.Font
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTree
import javax.swing.UIManager
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeWillExpandListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

data class ProblemNavNeighbors(
    val previous: AojProblemRef? = null,
    val next: AojProblemRef? = null,
)

internal object ProblemSequenceNavigator {
    fun neighbors(
        sequence: List<AojProblemRef>,
        currentId: String,
        filter: StatusFilter = StatusFilter.ALL,
    ): ProblemNavNeighbors {
        val idx = sequence.indexOfFirst { it.effectiveProblemId == currentId }
        if (idx < 0) return ProblemNavNeighbors()

        fun matches(ref: AojProblemRef): Boolean = when (filter) {
            StatusFilter.ALL -> true
            StatusFilter.UNSOLVED -> !ref.isSolved
            StatusFilter.SOLVED -> ref.isSolved
        }

        val prev = (idx - 1 downTo 0).firstOrNull { matches(sequence[it]) }?.let { sequence[it] }
        val next = (idx + 1 until sequence.size).firstOrNull { matches(sequence[it]) }?.let { sequence[it] }
        return ProblemNavNeighbors(previous = prev, next = next)
    }
}

enum class BrowserMode(private val key: String) {
    COURSES("browser.mode.courses"),
    CHALLENGES("browser.mode.challenges"),
    ARENA("browser.mode.arena"),
    SEARCH("browser.mode.search"),
    ;

    override fun toString(): String = AojBundle.t(key)
}

enum class StatusFilter(private val key: String) {
    ALL("browser.filter.all"),
    UNSOLVED("browser.filter.unsolved"),
    SOLVED("browser.filter.solved"),
    ;

    override fun toString(): String = AojBundle.t(key)
}

enum class ArenaStateFilter(val apiState: String?, private val key: String) {
    ALL(null, "browser.arenaState.all"),
    RUNNING("Running", "browser.arenaState.running"),
    WAITING("Waiting", "browser.arenaState.waiting"),
    ENDED("Ended", "browser.arenaState.ended"),
    ;

    override fun toString(): String = AojBundle.t(key)
}

class ProblemBrowserPanel(
    private val onProblemSelected: (AojProblemRef) -> Unit,
    private val onProblemActivated: (AojProblemRef) -> Unit,
    private val onNavigationContextChanged: () -> Unit = {},
) : JBPanel<ProblemBrowserPanel>(BorderLayout()) {
    private val api get() = AojApiService.getInstance().client
    private var displayLanguage: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()

    private val modeCombo = ComboBox(BrowserMode.entries.toTypedArray())
    private val statusFilterCombo = ComboBox(StatusFilter.entries.toTypedArray())
    private val refreshButton = JButton()

    private val secondaryBar = JPanel(BorderLayout(6, 0))
    private val searchField = JBTextField()
    private val searchButton = JButton()
    private val orBrowseLabel = JBLabel()
    private val volumeCombo = ComboBox((0..36).map { "Volume $it" }.toTypedArray())
    private val loadVolumeButton = JButton()

    private val arenaIdField = JBTextField()
    private val loadArenaButton = JButton()
    private val arenaStateLabel = JBLabel()
    private val arenaStateCombo = ComboBox(ArenaStateFilter.entries.toTypedArray())

    private val statusLabel = JBLabel()

    private val rootNode = DefaultMutableTreeNode("AOJ")
    private val treeModel = DefaultTreeModel(rootNode)
    private val tree = Tree(treeModel)

    private val courseProblemCache = mutableMapOf<String, Map<String, AojProblemSummary>>()
    private val topicProblemTitles = mutableMapOf<String, AojTopicProblem>()
    private var activeNavCourseId: String? = null
    private var activeNavSequence: List<AojProblemRef> = emptyList()
    private var suppressTreeSelection: Boolean = false

    sealed class NodeData {
        data class Message(val text: String) : NodeData()
        data class CourseNode(val course: AojCourse, var loaded: Boolean = false) : NodeData()
        data class TopicNode(val courseId: String, val topic: AojCourseTopic, var loaded: Boolean = false) : NodeData()
        data class LargeClNode(val largeCl: AojChallengeLargeCl) : NodeData()
        data class MiddleClNode(
            val largeClId: String,
            val middleCl: AojChallengeMiddleCl,
            var loaded: Boolean = false,
        ) : NodeData()
        data class ContestGroupNode(val title: String, val solved: Int, val total: Int) : NodeData()
        data class ArenaNode(val arena: AojArena, var loaded: Boolean = false) : NodeData()
        data class ProblemNode(val ref: AojProblemRef) : NodeData()
    }

    init {
        val topBar = JPanel(BorderLayout(6, 6)).apply {
            border = JBUI.Borders.empty(6, 6, 4, 6)
            val controls = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                add(modeCombo)
                add(statusFilterCombo)
                add(refreshButton)
            }
            add(controls, BorderLayout.NORTH)
            add(secondaryBar, BorderLayout.SOUTH)
        }

        tree.isRootVisible = false
        tree.showsRootHandles = true
        tree.cellRenderer = object : ColoredTreeCellRenderer() {
            override fun customizeCellRenderer(
                tree: JTree,
                value: Any?,
                selected: Boolean,
                expanded: Boolean,
                leaf: Boolean,
                row: Int,
                hasFocus: Boolean,
            ) {
                val data = (value as? DefaultMutableTreeNode)?.userObject
                when (data) {
                    is NodeData.CourseNode -> {
                        append(data.course.courseId, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append("  ${data.course.localizedName(displayLanguage)}", SimpleTextAttributes.REGULAR_ATTRIBUTES)
                        append(" (${data.course.problemCount})", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    }
                    is NodeData.TopicNode -> {
                        append(data.topic.topicId, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append("  ${data.topic.localizedName(displayLanguage)}", SimpleTextAttributes.REGULAR_ATTRIBUTES)
                    }
                    is NodeData.LargeClNode -> {
                        append(data.largeCl.id, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append("  ${data.largeCl.title}", SimpleTextAttributes.REGULAR_ATTRIBUTES)
                    }
                    is NodeData.MiddleClNode -> {
                        append(data.middleCl.id, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append(
                            " (${data.middleCl.numberOfSolved}/${data.middleCl.numberOfProblems})",
                            SimpleTextAttributes.GRAYED_ATTRIBUTES,
                        )
                    }
                    is NodeData.ContestGroupNode -> {
                        append(data.title, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append(" (${data.solved}/${data.total})", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    }
                    is NodeData.ArenaNode -> {
                        val badge = data.arena.validState.ifBlank { data.arena.type }
                        append("[$badge] ", SimpleTextAttributes.GRAYED_BOLD_ATTRIBUTES)
                        append(data.arena.title.ifBlank { data.arena.id }, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append("  (${data.arena.id})", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    }
                    is NodeData.ProblemNode -> {
                        if (data.ref.isSolved) {
                            append("[AC] ", SimpleTextAttributes(SimpleTextAttributes.STYLE_BOLD, java.awt.Color(0x2E, 0xA0, 0x43)))
                        } else {
                            append("     ", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                        }
                        val idText = if (!data.ref.arenaProblemId.isNullOrBlank()) {
                            "${data.ref.arenaProblemId} (${data.ref.problemId})"
                        } else {
                            data.ref.problemId
                        }
                        append(idText, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
                        append("  ${data.ref.title}", SimpleTextAttributes.REGULAR_ATTRIBUTES)
                    }
                    is NodeData.Message -> {
                        append(data.text, SimpleTextAttributes.GRAYED_ITALIC_ATTRIBUTES)
                    }
                    else -> append(value?.toString() ?: "")
                }
            }
        }

        tree.addTreeWillExpandListener(object : TreeWillExpandListener {
            override fun treeWillExpand(event: TreeExpansionEvent) {
                val node = event.path.lastPathComponent as? DefaultMutableTreeNode ?: return
                onNodeExpanding(node)
            }

            override fun treeWillCollapse(event: TreeExpansionEvent) = Unit
        })

        tree.addTreeSelectionListener {
            if (suppressTreeSelection) return@addTreeSelectionListener
            val node = tree.lastSelectedPathComponent as? DefaultMutableTreeNode
            val data = node?.userObject
            if (data is NodeData.ProblemNode) {
                captureNavigationSequenceForNode(node)
                onProblemSelected(data.ref)
            }
        }

        tree.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    val path = tree.getPathForLocation(e.x, e.y) ?: return
                    val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return
                    val data = node.userObject
                    if (data is NodeData.ProblemNode) {
                        captureNavigationSequenceForNode(node)
                        onProblemActivated(data.ref)
                    }
                }
            }
        })

        modeCombo.addActionListener {
            updateSecondaryBar()
            loadCurrentMode(forceRefresh = false)
        }
        statusFilterCombo.addActionListener {
            loadCurrentMode(forceRefresh = false)
            onNavigationContextChanged()
        }
        refreshButton.addActionListener {
            api.invalidateProblemCache()
            courseProblemCache.clear()
            loadCurrentMode(forceRefresh = true)
        }

        searchField.addActionListener { runSearch() }
        searchButton.addActionListener { runSearch() }
        loadVolumeButton.addActionListener { loadSelectedVolume() }
        arenaIdField.addActionListener { openDirectArena() }
        loadArenaButton.addActionListener { openDirectArena() }
        arenaStateCombo.addActionListener {
            if (modeCombo.selectedItem == BrowserMode.ARENA) {
                loadArenas(forceRefresh = false)
            }
        }

        val footer = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4, 8)
            add(statusLabel, BorderLayout.WEST)
        }

        add(topBar, BorderLayout.NORTH)
        add(JBScrollPane(tree), BorderLayout.CENTER)
        add(footer, BorderLayout.SOUTH)

        applyLocaleTexts(displayLanguage)
        applyFontSize(AojSettingsState.getInstance().effectiveUiFontSize())
        updateSecondaryBar()
        loadCurrentMode(forceRefresh = false)
    }

    fun applyFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(AojSettingsState.MIN_FONT_SIZE, AojSettingsState.MAX_FONT_SIZE)
        val f = clamped.toFloat()

        modeCombo.font = modeCombo.font?.deriveFont(f)
        statusFilterCombo.font = statusFilterCombo.font?.deriveFont(f)
        refreshButton.font = refreshButton.font?.deriveFont(f)
        searchField.font = searchField.font?.deriveFont(f)
        searchButton.font = searchButton.font?.deriveFont(f)
        orBrowseLabel.font = orBrowseLabel.font?.deriveFont(f)
        volumeCombo.font = volumeCombo.font?.deriveFont(f)
        loadVolumeButton.font = loadVolumeButton.font?.deriveFont(f)
        arenaIdField.font = arenaIdField.font?.deriveFont(f)
        loadArenaButton.font = loadArenaButton.font?.deriveFont(f)
        arenaStateLabel.font = arenaStateLabel.font?.deriveFont(f)
        arenaStateCombo.font = arenaStateCombo.font?.deriveFont(f)

        val baseTreeFont = tree.font ?: UIManager.getFont("Tree.font") ?: Font(Font.SANS_SERIF, Font.PLAIN, clamped)
        val derivedTreeFont = baseTreeFont.deriveFont(f)
        tree.font = derivedTreeFont
        tree.rowHeight = tree.getFontMetrics(derivedTreeFont).height + JBUI.scale(6)
        statusLabel.font = statusLabel.font?.deriveFont(f)

        tree.revalidate()
        tree.repaint()
        revalidate()
        repaint()
    }

    fun setDisplayLanguage(lang: AojDisplayLanguage) {
        displayLanguage = lang
        applyLocaleTexts(lang)
        tree.repaint()
    }

    private fun applyLocaleTexts(lang: AojDisplayLanguage) {
        refreshButton.text = AojBundle.t(lang, "browser.btn.refresh")
        searchButton.text = AojBundle.t(lang, "browser.btn.search")
        orBrowseLabel.text = AojBundle.t(lang, "browser.label.orBrowse")
        loadVolumeButton.text = AojBundle.t(lang, "browser.btn.load")
        loadArenaButton.text = AojBundle.t(lang, "browser.btn.openArena")
        arenaStateLabel.text = AojBundle.t(lang, "browser.label.state")
        searchField.emptyText.text = AojBundle.t(lang, "browser.hint.search")
        arenaIdField.emptyText.text = AojBundle.t(lang, "browser.hint.arenaId")
        if (statusLabel.text.isNullOrBlank()) {
            statusLabel.text = AojBundle.t(lang, "browser.status.initial")
        }
        modeCombo.repaint()
        statusFilterCombo.repaint()
        arenaStateCombo.repaint()
        revalidate()
        repaint()
    }

    fun refreshAfterAuthOrAc() {
        api.invalidateProblemCache()
        courseProblemCache.clear()
        loadCurrentMode(forceRefresh = true)
    }

    fun markProblemSolvedInNavigation(problemId: String) {
        if (problemId.isBlank()) return
        activeNavSequence = activeNavSequence.map { ref ->
            if (ref.problemId == problemId) ref.copy(isSolved = true) else ref
        }
    }

    fun getNavigationNeighbors(current: AojProblemRef?): ProblemNavNeighbors {
        if (current == null) return ProblemNavNeighbors()
        val filter = statusFilterCombo.selectedItem as? StatusFilter ?: StatusFilter.ALL
        val localizedSequence = activeNavSequence.map { ref ->
            val localizedTitle = topicProblemTitles[ref.problemId]?.localizedName(displayLanguage)
            if (!localizedTitle.isNullOrBlank() && localizedTitle != ref.title) {
                ref.copy(title = localizedTitle)
            } else {
                ref
            }
        }
        return ProblemSequenceNavigator.neighbors(localizedSequence, current.effectiveProblemId, filter)
    }

    fun selectProblemInTreeIfVisible(target: AojProblemRef) {
        val found = findProblemNode(rootNode, target.effectiveProblemId) ?: return
        suppressTreeSelection = true
        try {
            val path = TreePath(found.path)
            tree.selectionPath = path
            tree.scrollPathToVisible(path)
        } finally {
            suppressTreeSelection = false
        }
    }

    private fun captureNavigationSequenceForNode(node: DefaultMutableTreeNode) {
        var ancestor = node.parent as? DefaultMutableTreeNode
        var courseNode: NodeData.CourseNode? = null
        var scopeRoot: DefaultMutableTreeNode = rootNode

        while (ancestor != null) {
            when (val uo = ancestor.userObject) {
                is NodeData.CourseNode -> {
                    courseNode = uo
                    scopeRoot = ancestor
                    break
                }
                is NodeData.MiddleClNode, is NodeData.ArenaNode -> {
                    scopeRoot = ancestor
                    break
                }
            }
            ancestor = ancestor.parent as? DefaultMutableTreeNode
        }

        if (courseNode != null) {
            val courseId = courseNode.course.courseId
            activeNavCourseId = courseId
            val orderedMeta = courseProblemCache[courseId]?.values?.toList().orEmpty()
            activeNavSequence = if (orderedMeta.isNotEmpty()) {
                orderedMeta.map { p ->
                    val localizedTitle = topicProblemTitles[p.id]?.localizedName(displayLanguage) ?: p.name
                    AojProblemRef(
                        problemId = p.id,
                        title = localizedTitle,
                        categoryGroup = courseId,
                        timeLimitSec = p.problemTimeLimit,
                        memoryLimitKb = p.problemMemoryLimit,
                        isSolved = p.isSolved,
                    )
                }
            } else {
                collectProblemRefs(scopeRoot)
            }
        } else {
            activeNavCourseId = null
            activeNavSequence = collectProblemRefs(scopeRoot)
        }
    }

    private fun collectProblemRefs(root: DefaultMutableTreeNode): List<AojProblemRef> {
        val result = mutableListOf<AojProblemRef>()
        fun walk(n: DefaultMutableTreeNode) {
            val uo = n.userObject
            if (uo is NodeData.ProblemNode) {
                result.add(uo.ref)
            }
            for (i in 0 until n.childCount) {
                val child = n.getChildAt(i) as? DefaultMutableTreeNode ?: continue
                walk(child)
            }
        }
        walk(root)
        return result
    }

    private fun findProblemNode(root: DefaultMutableTreeNode, effectiveProblemId: String): DefaultMutableTreeNode? {
        val uo = root.userObject
        if (uo is NodeData.ProblemNode && uo.ref.effectiveProblemId == effectiveProblemId) {
            return root
        }
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) as? DefaultMutableTreeNode ?: continue
            val hit = findProblemNode(child, effectiveProblemId)
            if (hit != null) return hit
        }
        return null
    }

    private fun fetchLanguageSolvedIds(forceRefresh: Boolean = false): Pair<String?, Set<String>?> {
        val settings = AojSettingsState.getInstance()
        if (!settings.trackAcByCurrentLanguageOnly) return null to null
        val langName = settings.defaultLanguageProfile().aojLanguageName
        val user = AojAuthService.getInstance().currentUser ?: return langName to emptySet()
        val solved = runCatching {
            api.getSolvedProblemIdsForLanguage(user.id, langName, forceRefresh)
        }.getOrDefault(emptySet())
        return langName to solved
    }

    private fun isSolvedForDisplay(problemId: String, apiIsSolved: Boolean, langSolvedIds: Set<String>?): Boolean =
        if (langSolvedIds != null) problemId in langSolvedIds else apiIsSolved

    private fun updateSecondaryBar() {
        secondaryBar.removeAll()
        when (modeCombo.selectedItem as? BrowserMode ?: BrowserMode.COURSES) {
            BrowserMode.SEARCH -> {
                val searchRow = JPanel(BorderLayout(4, 0)).apply {
                    add(searchField, BorderLayout.CENTER)
                    add(searchButton, BorderLayout.EAST)
                }
                val volRow = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply {
                    add(orBrowseLabel)
                    add(volumeCombo)
                    add(loadVolumeButton)
                }
                secondaryBar.add(searchRow, BorderLayout.NORTH)
                secondaryBar.add(volRow, BorderLayout.SOUTH)
            }
            BrowserMode.ARENA -> {
                val arenaRow = JPanel(BorderLayout(4, 0)).apply {
                    add(arenaIdField, BorderLayout.CENTER)
                    add(loadArenaButton, BorderLayout.EAST)
                }
                val filterRow = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply {
                    add(arenaStateLabel)
                    add(arenaStateCombo)
                }
                secondaryBar.add(arenaRow, BorderLayout.NORTH)
                secondaryBar.add(filterRow, BorderLayout.SOUTH)
            }
            else -> Unit
        }
        secondaryBar.revalidate()
        secondaryBar.repaint()
    }

    private fun loadCurrentMode(forceRefresh: Boolean) {
        when (modeCombo.selectedItem as? BrowserMode ?: BrowserMode.COURSES) {
            BrowserMode.COURSES -> loadCourses(forceRefresh)
            BrowserMode.CHALLENGES -> loadChallenges(forceRefresh)
            BrowserMode.ARENA -> loadArenas(forceRefresh)
            BrowserMode.SEARCH -> {
                if (searchField.text.isNotBlank()) {
                    runSearch()
                } else {
                    setTreeMessage(AojBundle.t(displayLanguage, "browser.msg.searchHint"))
                }
            }
        }
    }

    private fun loadCourses(forceRefresh: Boolean) {
        setTreeMessage(AojBundle.t(displayLanguage, "browser.msg.loadingCourses"))
        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadingCourses")
        runAsync(
            work = { api.getCourses(forceRefresh) },
            onSuccess = { courses ->
                rootNode.removeAllChildren()
                for (course in courses) {
                    val node = DefaultMutableTreeNode(NodeData.CourseNode(course))
                    node.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.loadingTopics"))))
                    rootNode.add(node)
                }
                treeModel.reload()
                statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadedCourses", courses.size)
            },
        )
    }

    private fun loadChallenges(forceRefresh: Boolean) {
        setTreeMessage(AojBundle.t(displayLanguage, "browser.msg.loadingChallenges"))
        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadingChallenges")
        runAsync(
            work = { api.getChallenges(forceRefresh) },
            onSuccess = { largeCls ->
                rootNode.removeAllChildren()
                for (large in largeCls) {
                    val largeNode = DefaultMutableTreeNode(NodeData.LargeClNode(large))
                    for (mid in large.middleCls) {
                        val midNode = DefaultMutableTreeNode(NodeData.MiddleClNode(large.id, mid))
                        midNode.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.loadingContests"))))
                        largeNode.add(midNode)
                    }
                    rootNode.add(largeNode)
                }
                treeModel.reload()
                statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadedChallenges", largeCls.size)
            },
        )
    }

    private fun loadArenas(forceRefresh: Boolean) {
        setTreeMessage(AojBundle.t(displayLanguage, "browser.msg.loadingArenas"))
        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadingArenas")
        val stateFilter = arenaStateCombo.selectedItem as? ArenaStateFilter ?: ArenaStateFilter.ALL
        runAsync(
            work = { api.getArenas(page = 0, size = 40, forceRefresh = forceRefresh) },
            onSuccess = { arenas ->
                val filtered = if (stateFilter.apiState == null) {
                    arenas
                } else {
                    arenas.filter { it.validState.equals(stateFilter.apiState, ignoreCase = true) }
                }
                rootNode.removeAllChildren()
                if (filtered.isEmpty()) {
                    rootNode.add(
                        DefaultMutableTreeNode(
                            NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.noArenas", stateFilter.toString())),
                        ),
                    )
                } else {
                    for (arena in filtered) {
                        val node = DefaultMutableTreeNode(NodeData.ArenaNode(arena))
                        node.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.loadingArenaProblems"))))
                        rootNode.add(node)
                    }
                }
                treeModel.reload()
                statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadedArenas", filtered.size)
            },
        )
    }

    private fun openDirectArena() {
        val arenaId = arenaIdField.text.trim()
        if (arenaId.isEmpty()) return
        setTreeMessage(AojBundle.t(displayLanguage, "browser.status.loadingArenaDirect", arenaId))
        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadingArenaDirect", arenaId)
        runAsync(
            work = {
                val problems = api.getArenaProblems(arenaId, forceRefresh = true)
                val (_, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                problems to langSolvedIds
            },
            onSuccess = { (problems, langSolvedIds) ->
                rootNode.removeAllChildren()
                val arenaNode = DefaultMutableTreeNode(
                    NodeData.ArenaNode(AojArena(id = arenaId, title = arenaId, validState = "Direct"), loaded = true),
                )
                for (p in problems.sortedBy { it.serial }) {
                    val isSolved = p.problemId.isNotBlank() && isSolvedForDisplay(p.problemId, false, langSolvedIds)
                    val ref = AojProblemRef(
                        problemId = p.problemId,
                        title = p.name,
                        categoryGroup = "arena/$arenaId",
                        timeLimitSec = p.problemTimeLimit,
                        memoryLimitKb = p.problemMemoryLimit,
                        isSolved = isSolved,
                        arenaId = arenaId,
                        arenaProblemId = p.id,
                    )
                    arenaNode.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                }
                rootNode.add(arenaNode)
                treeModel.reload()
                tree.expandRow(0)
                statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadedArenaDirect", problems.size, arenaId)
            },
        )
    }

    private fun runSearch() {
        val query = searchField.text.trim()
        if (query.isEmpty()) return
        setTreeMessage(AojBundle.t(displayLanguage, "browser.status.searching"))
        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.searching")
        runAsync(
            work = {
                val byId = runCatching { api.searchProblemsById(query) }.getOrDefault(emptyList())
                val byTitle = runCatching { api.searchProblemsByTitle(query) }.getOrDefault(emptyList())
                val (_, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                val merged = (byId + byTitle).distinctBy { it.id }.map { p ->
                    p.copy(isSolved = isSolvedForDisplay(p.id, p.isSolved, langSolvedIds))
                }
                merged
            },
            onSuccess = { results ->
                val filtered = applyStatusFilter(results)
                rootNode.removeAllChildren()
                if (filtered.isEmpty()) {
                    rootNode.add(
                        DefaultMutableTreeNode(
                            NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.noProblemsFound", query)),
                        ),
                    )
                } else {
                    for (p in filtered) {
                        val ref = AojProblemRef(
                            problemId = p.id,
                            title = p.name,
                            categoryGroup = inferGroup(p.id),
                            timeLimitSec = p.problemTimeLimit,
                            memoryLimitKb = p.problemMemoryLimit,
                            isSolved = p.isSolved,
                        )
                        rootNode.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                    }
                }
                treeModel.reload()
                statusLabel.text = AojBundle.t(displayLanguage, "browser.status.foundProblems", filtered.size)
            },
        )
    }

    private fun loadSelectedVolume() {
        val vol = volumeCombo.selectedIndex.coerceAtLeast(0)
        setTreeMessage(AojBundle.t(displayLanguage, "browser.status.loadingVolume", vol))
        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadingVolume", vol)
        runAsync(
            work = {
                val resp = api.getVolumeProblems(vol)
                val (_, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                val adjusted = resp.problems.map { p ->
                    p.copy(isSolved = isSolvedForDisplay(p.id, p.isSolved, langSolvedIds))
                }
                val solvedCount = if (langSolvedIds != null) adjusted.count { it.isSolved } else resp.numberOfSolved
                Triple(adjusted, solvedCount, resp.numberOfProblems)
            },
            onSuccess = { (problems, solvedCount, totalCount) ->
                val filtered = applyStatusFilter(problems)
                rootNode.removeAllChildren()
                for (p in filtered) {
                    val ref = AojProblemRef(
                        problemId = p.id,
                        title = p.name,
                        categoryGroup = "volume_$vol",
                        timeLimitSec = p.problemTimeLimit,
                        memoryLimitKb = p.problemMemoryLimit,
                        isSolved = p.isSolved,
                    )
                    rootNode.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                }
                treeModel.reload()
                statusLabel.text = AojBundle.t(
                    displayLanguage,
                    "browser.status.loadedVolume",
                    vol,
                    solvedCount,
                    totalCount,
                    filtered.size,
                )
            },
        )
    }

    private fun onNodeExpanding(node: DefaultMutableTreeNode) {
        when (val data = node.userObject) {
            is NodeData.CourseNode -> {
                if (data.loaded) return
                data.loaded = true
                val courseId = data.course.courseId
                runAsync(
                    work = {
                        val topics = api.getCourseTopics(courseId)
                        val meta = runCatching { api.getCourseProblems(courseId) }.getOrNull()
                        val (acLang, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                        Triple(topics, meta, acLang to langSolvedIds)
                    },
                    onSuccess = { (topics, meta, langAcPair) ->
                        val (acLang, langSolvedIds) = langAcPair
                        if (meta != null) {
                            courseProblemCache[courseId] = meta.problems.associate { p ->
                                p.id to p.copy(isSolved = isSolvedForDisplay(p.id, p.isSolved, langSolvedIds))
                            }
                        }
                        node.removeAllChildren()
                        for (topic in topics) {
                            val topicNode = DefaultMutableTreeNode(NodeData.TopicNode(courseId, topic))
                            topicNode.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.loadingProblems"))))
                            node.add(topicNode)
                        }
                        treeModel.nodeStructureChanged(node)
                        val solvedInfo = meta?.let { m ->
                            if (langSolvedIds != null && acLang != null) {
                                val langSolvedCount = m.problems.count { it.id in langSolvedIds }
                                " ($langSolvedCount/${m.numberOfProblems} $acLang AC)"
                            } else {
                                " (${m.numberOfSolved}/${m.numberOfProblems} AC)"
                            }
                        }.orEmpty()
                        statusLabel.text = AojBundle.t(displayLanguage, "browser.status.loadedTopics", topics.size, courseId, solvedInfo)
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, AojBundle.t(displayLanguage, "browser.msg.loadFailed", it.message ?: ""))
                    },
                )
            }

            is NodeData.TopicNode -> {
                if (data.loaded) return
                data.loaded = true
                runAsync(
                    work = {
                        val problems = api.getTopicProblems(data.courseId, data.topic.topicId)
                        val (_, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                        problems to langSolvedIds
                    },
                    onSuccess = { (problems, langSolvedIds) ->
                        val metaMap = courseProblemCache[data.courseId].orEmpty()
                        node.removeAllChildren()
                        var added = 0
                        for (tp in problems) {
                            topicProblemTitles[tp.problemId] = tp
                            val meta = metaMap[tp.problemId]
                            val isSolved = isSolvedForDisplay(tp.problemId, meta?.isSolved ?: false, langSolvedIds)
                            if (!matchesStatusFilter(isSolved)) continue
                            val ref = AojProblemRef(
                                problemId = tp.problemId,
                                title = tp.localizedName(displayLanguage),
                                categoryGroup = data.courseId,
                                timeLimitSec = meta?.problemTimeLimit ?: 1,
                                memoryLimitKb = meta?.problemMemoryLimit ?: 131072,
                                isSolved = isSolved,
                            )
                            node.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                            added++
                        }
                        if (added == 0) {
                            node.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.noFilterMatch"))))
                        }
                        treeModel.nodeStructureChanged(node)
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, AojBundle.t(displayLanguage, "browser.msg.loadFailed", it.message ?: ""))
                    },
                )
            }

            is NodeData.MiddleClNode -> {
                if (data.loaded) return
                data.loaded = true
                runAsync(
                    work = {
                        val contests = api.getChallengeContests(data.largeClId, data.middleCl.id)
                        val (_, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                        contests to langSolvedIds
                    },
                    onSuccess = { (contests, langSolvedIds) ->
                        node.removeAllChildren()
                        for (contest in contests) {
                            for (day in contest.days) {
                                val adjusted = day.problems.map { p ->
                                    p.copy(isSolved = isSolvedForDisplay(p.id, p.isSolved, langSolvedIds))
                                }
                                val matching = applyStatusFilter(adjusted)
                                if (matching.isEmpty()) continue
                                val title = day.title.ifBlank { "${contest.abbr} Day ${day.day}" }
                                val solvedCount = if (langSolvedIds != null) adjusted.count { it.isSolved } else day.numberOfSolved
                                val groupNode = DefaultMutableTreeNode(
                                    NodeData.ContestGroupNode(title, solvedCount, day.numberOfProblems),
                                )
                                for (p in matching) {
                                    val ref = AojProblemRef(
                                        problemId = p.id,
                                        title = p.name,
                                        categoryGroup = "${data.largeClId}_${data.middleCl.id}",
                                        timeLimitSec = p.problemTimeLimit,
                                        memoryLimitKb = p.problemMemoryLimit,
                                        isSolved = p.isSolved,
                                    )
                                    groupNode.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                                }
                                node.add(groupNode)
                            }
                        }
                        if (node.childCount == 0) {
                            node.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.noContestMatch"))))
                        }
                        treeModel.nodeStructureChanged(node)
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, AojBundle.t(displayLanguage, "browser.msg.loadFailed", it.message ?: ""))
                    },
                )
            }

            is NodeData.ArenaNode -> {
                if (data.loaded) return
                data.loaded = true
                runAsync(
                    work = {
                        val problems = api.getArenaProblems(data.arena.id)
                        val (_, langSolvedIds) = fetchLanguageSolvedIds(forceRefresh = false)
                        problems to langSolvedIds
                    },
                    onSuccess = { (problems, langSolvedIds) ->
                        node.removeAllChildren()
                        if (problems.isEmpty()) {
                            node.add(DefaultMutableTreeNode(NodeData.Message(AojBundle.t(displayLanguage, "browser.msg.noArenaProblems"))))
                        } else {
                            for (p in problems.sortedBy { it.serial }) {
                                val isSolved = p.problemId.isNotBlank() && isSolvedForDisplay(p.problemId, false, langSolvedIds)
                                val ref = AojProblemRef(
                                    problemId = p.problemId,
                                    title = p.name,
                                    categoryGroup = "arena_${data.arena.id}",
                                    timeLimitSec = p.problemTimeLimit,
                                    memoryLimitKb = p.problemMemoryLimit,
                                    isSolved = isSolved,
                                    arenaId = data.arena.id,
                                    arenaProblemId = p.id,
                                )
                                node.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                            }
                        }
                        treeModel.nodeStructureChanged(node)
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, AojBundle.t(displayLanguage, "browser.msg.loadFailed", it.message ?: ""))
                    },
                )
            }

            else -> Unit
        }
    }

    private fun applyStatusFilter(problems: List<AojProblemSummary>): List<AojProblemSummary> =
        problems.filter { matchesStatusFilter(it.isSolved) }

    private fun matchesStatusFilter(isSolved: Boolean): Boolean =
        when (statusFilterCombo.selectedItem as? StatusFilter ?: StatusFilter.ALL) {
            StatusFilter.ALL -> true
            StatusFilter.UNSOLVED -> !isSolved
            StatusFilter.SOLVED -> isSolved
        }

    private fun inferGroup(problemId: String): String =
        if (problemId.contains("_")) problemId.substringBefore("_") else "problems"

    private fun setTreeMessage(text: String) {
        rootNode.removeAllChildren()
        rootNode.add(DefaultMutableTreeNode(NodeData.Message(text)))
        treeModel.reload()
    }

    private fun setChildMessage(node: DefaultMutableTreeNode, text: String) {
        node.removeAllChildren()
        node.add(DefaultMutableTreeNode(NodeData.Message(text)))
        treeModel.nodeStructureChanged(node)
    }

    private fun <T> runAsync(
        work: () -> T,
        onSuccess: (T) -> Unit,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val result = work()
                ApplicationManager.getApplication().invokeLater { onSuccess(result) }
            } catch (e: Throwable) {
                ApplicationManager.getApplication().invokeLater {
                    val errText = AojBundle.t(displayLanguage, "browser.msg.error", e.message ?: e.javaClass.simpleName)
                    statusLabel.text = errText
                    if (onError != null) {
                        onError(e)
                    } else {
                        setTreeMessage(errText)
                    }
                }
            }
        }
    }
}
