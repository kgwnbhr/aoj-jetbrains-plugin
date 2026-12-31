package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojArena
import com.github.kgwnbhr.aoj.api.AojChallengeLargeCl
import com.github.kgwnbhr.aoj.api.AojChallengeMiddleCl
import com.github.kgwnbhr.aoj.api.AojCourse
import com.github.kgwnbhr.aoj.api.AojCourseTopic
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.api.AojProblemSummary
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
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTree
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeWillExpandListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

enum class BrowserMode(val label: String) {
    COURSES("Courses"),
    CHALLENGES("Challenges"),
    ARENA("Arena (Contests)"),
    SEARCH("Search / Volumes"),
    ;

    override fun toString(): String = label
}

enum class StatusFilter(val label: String) {
    ALL("All"),
    UNSOLVED("Unsolved"),
    SOLVED("Solved"),
    ;

    override fun toString(): String = label
}

class ProblemBrowserPanel(
    private val onProblemSelected: (AojProblemRef) -> Unit,
    private val onProblemActivated: (AojProblemRef) -> Unit,
) : JBPanel<ProblemBrowserPanel>(BorderLayout()) {
    private val api get() = AojApiService.getInstance().client
    private var displayLanguage: AojDisplayLanguage = AojSettingsState.getInstance().displayLanguage()

    private val modeCombo = ComboBox(BrowserMode.entries.toTypedArray())
    private val statusFilterCombo = ComboBox(StatusFilter.entries.toTypedArray())
    private val refreshButton = JButton("Refresh")

    private val secondaryBar = JPanel(BorderLayout(6, 0))
    private val searchField = JBTextField().apply {
        emptyText.text = "Problem ID (e.g. ITP1_1_B, 0001) or title keyword"
    }
    private val searchButton = JButton("Search")
    private val volumeCombo = ComboBox((0..36).map { "Volume $it" }.toTypedArray())
    private val loadVolumeButton = JButton("Load")

    private val arenaIdField = JBTextField().apply {
        emptyText.text = "Arena ID (e.g. ICPC_2026_yokohama_virtual)"
    }
    private val loadArenaButton = JButton("Open Arena")
    private val arenaStateCombo = ComboBox(arrayOf("All States", "Running", "Waiting", "Ended"))

    private val statusLabel = JBLabel("Select a mode or click Refresh to browse AOJ.")

    private val rootNode = DefaultMutableTreeNode("AOJ")
    private val treeModel = DefaultTreeModel(rootNode)
    private val tree = Tree(treeModel)

    // Cached course problem summaries for solved status & limits
    private val courseProblemCache = mutableMapOf<String, Map<String, AojProblemSummary>>()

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
            val node = tree.lastSelectedPathComponent as? DefaultMutableTreeNode
            val data = node?.userObject
            if (data is NodeData.ProblemNode) {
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
        }
        refreshButton.addActionListener {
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

        updateSecondaryBar()
        loadCurrentMode(forceRefresh = false)
    }

    fun setDisplayLanguage(lang: AojDisplayLanguage) {
        displayLanguage = lang
        tree.repaint()
    }

    fun refreshAfterAuthOrAc() {
        courseProblemCache.clear()
        loadCurrentMode(forceRefresh = true)
    }

    private fun updateSecondaryBar() {
        secondaryBar.removeAll()
        when (modeCombo.selectedItem as? BrowserMode ?: BrowserMode.COURSES) {
            BrowserMode.SEARCH -> {
                val searchRow = JPanel(BorderLayout(4, 0)).apply {
                    add(searchField, BorderLayout.CENTER)
                    add(searchButton, BorderLayout.EAST)
                }
                val volRow = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply {
                    add(JBLabel("Or browse:"))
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
                    add(JBLabel("State:"))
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
                    setTreeMessage("Enter a problem ID / keyword above, or choose a Volume.")
                }
            }
        }
    }

    private fun loadCourses(forceRefresh: Boolean) {
        setTreeMessage("Loading AOJ courses...")
        statusLabel.text = "Fetching courses..."
        runAsync(
            work = { api.getCourses(forceRefresh) },
            onSuccess = { courses ->
                rootNode.removeAllChildren()
                for (course in courses) {
                    val node = DefaultMutableTreeNode(NodeData.CourseNode(course))
                    node.add(DefaultMutableTreeNode(NodeData.Message("Loading topics...")))
                    rootNode.add(node)
                }
                treeModel.reload()
                statusLabel.text = "Loaded ${courses.size} courses. Double-click a problem to open/create code."
            },
        )
    }

    private fun loadChallenges(forceRefresh: Boolean) {
        setTreeMessage("Loading AOJ challenges...")
        statusLabel.text = "Fetching challenges..."
        runAsync(
            work = { api.getChallenges(forceRefresh) },
            onSuccess = { largeCls ->
                rootNode.removeAllChildren()
                for (large in largeCls) {
                    val largeNode = DefaultMutableTreeNode(NodeData.LargeClNode(large))
                    for (mid in large.middleCls) {
                        val midNode = DefaultMutableTreeNode(NodeData.MiddleClNode(large.id, mid))
                        midNode.add(DefaultMutableTreeNode(NodeData.Message("Loading contests...")))
                        largeNode.add(midNode)
                    }
                    rootNode.add(largeNode)
                }
                treeModel.reload()
                statusLabel.text = "Loaded ${largeCls.size} challenge categories."
            },
        )
    }

    private fun loadArenas(forceRefresh: Boolean) {
        setTreeMessage("Loading AOJ arenas...")
        statusLabel.text = "Fetching recent arenas..."
        val stateFilter = arenaStateCombo.selectedItem?.toString() ?: "All States"
        runAsync(
            work = { api.getArenas(page = 0, size = 40, forceRefresh = forceRefresh) },
            onSuccess = { arenas ->
                val filtered = if (stateFilter == "All States") {
                    arenas
                } else {
                    arenas.filter { it.validState.equals(stateFilter, ignoreCase = true) }
                }
                rootNode.removeAllChildren()
                if (filtered.isEmpty()) {
                    rootNode.add(DefaultMutableTreeNode(NodeData.Message("No arenas matched ($stateFilter). Enter an Arena ID directly above.")))
                } else {
                    for (arena in filtered) {
                        val node = DefaultMutableTreeNode(NodeData.ArenaNode(arena))
                        node.add(DefaultMutableTreeNode(NodeData.Message("Loading arena problems...")))
                        rootNode.add(node)
                    }
                }
                treeModel.reload()
                statusLabel.text = "Loaded ${filtered.size} arenas."
            },
        )
    }

    private fun openDirectArena() {
        val arenaId = arenaIdField.text.trim()
        if (arenaId.isEmpty()) return
        setTreeMessage("Loading arena '$arenaId'...")
        statusLabel.text = "Fetching arena $arenaId..."
        runAsync(
            work = { api.getArenaProblems(arenaId, forceRefresh = true) },
            onSuccess = { problems ->
                rootNode.removeAllChildren()
                val arenaNode = DefaultMutableTreeNode(
                    NodeData.ArenaNode(AojArena(id = arenaId, title = arenaId, validState = "Direct"), loaded = true),
                )
                for (p in problems.sortedBy { it.serial }) {
                    val ref = AojProblemRef(
                        problemId = p.problemId,
                        title = p.name,
                        categoryGroup = "arena/$arenaId",
                        timeLimitSec = p.problemTimeLimit,
                        memoryLimitKb = p.problemMemoryLimit,
                        arenaId = arenaId,
                        arenaProblemId = p.id,
                    )
                    arenaNode.add(DefaultMutableTreeNode(NodeData.ProblemNode(ref)))
                }
                rootNode.add(arenaNode)
                treeModel.reload()
                tree.expandRow(0)
                statusLabel.text = "Loaded ${problems.size} problems for arena '$arenaId'."
            },
        )
    }

    private fun runSearch() {
        val query = searchField.text.trim()
        if (query.isEmpty()) return
        setTreeMessage("Searching '$query'...")
        statusLabel.text = "Searching AOJ problems..."
        runAsync(
            work = {
                val byId = runCatching { api.searchProblemsById(query) }.getOrDefault(emptyList())
                val byTitle = runCatching { api.searchProblemsByTitle(query) }.getOrDefault(emptyList())
                (byId + byTitle).distinctBy { it.id }
            },
            onSuccess = { results ->
                val filtered = applyStatusFilter(results)
                rootNode.removeAllChildren()
                if (filtered.isEmpty()) {
                    rootNode.add(DefaultMutableTreeNode(NodeData.Message("No problems found for '$query'.")))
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
                statusLabel.text = "Found ${filtered.size} problems."
            },
        )
    }

    private fun loadSelectedVolume() {
        val vol = volumeCombo.selectedIndex.coerceAtLeast(0)
        setTreeMessage("Loading Volume $vol...")
        statusLabel.text = "Fetching Volume $vol..."
        runAsync(
            work = { api.getVolumeProblems(vol) },
            onSuccess = { resp ->
                val filtered = applyStatusFilter(resp.problems)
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
                statusLabel.text = "Volume $vol: ${resp.numberOfSolved}/${resp.numberOfProblems} solved (${filtered.size} shown)."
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
                        topics to meta
                    },
                    onSuccess = { (topics, meta) ->
                        if (meta != null) {
                            courseProblemCache[courseId] = meta.problems.associateBy { it.id }
                        }
                        node.removeAllChildren()
                        for (topic in topics) {
                            val topicNode = DefaultMutableTreeNode(NodeData.TopicNode(courseId, topic))
                            topicNode.add(DefaultMutableTreeNode(NodeData.Message("Loading problems...")))
                            node.add(topicNode)
                        }
                        treeModel.nodeStructureChanged(node)
                        val solvedInfo = meta?.let { " (${it.numberOfSolved}/${it.numberOfProblems} AC)" }.orEmpty()
                        statusLabel.text = "Loaded ${topics.size} topics for $courseId$solvedInfo."
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, "Failed to load: ${it.message}")
                    },
                )
            }

            is NodeData.TopicNode -> {
                if (data.loaded) return
                data.loaded = true
                runAsync(
                    work = { api.getTopicProblems(data.courseId, data.topic.topicId) },
                    onSuccess = { problems ->
                        val metaMap = courseProblemCache[data.courseId].orEmpty()
                        node.removeAllChildren()
                        var added = 0
                        for (tp in problems) {
                            val meta = metaMap[tp.problemId]
                            val isSolved = meta?.isSolved ?: false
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
                            node.add(DefaultMutableTreeNode(NodeData.Message("No problems match current filter.")))
                        }
                        treeModel.nodeStructureChanged(node)
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, "Failed to load: ${it.message}")
                    },
                )
            }

            is NodeData.MiddleClNode -> {
                if (data.loaded) return
                data.loaded = true
                runAsync(
                    work = { api.getChallengeContests(data.largeClId, data.middleCl.id) },
                    onSuccess = { contests ->
                        node.removeAllChildren()
                        for (contest in contests) {
                            for (day in contest.days) {
                                val matching = applyStatusFilter(day.problems)
                                if (matching.isEmpty()) continue
                                val title = day.title.ifBlank { "${contest.abbr} Day ${day.day}" }
                                val groupNode = DefaultMutableTreeNode(
                                    NodeData.ContestGroupNode(title, day.numberOfSolved, day.numberOfProblems),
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
                            node.add(DefaultMutableTreeNode(NodeData.Message("No contests match current filter.")))
                        }
                        treeModel.nodeStructureChanged(node)
                    },
                    onError = {
                        data.loaded = false
                        setChildMessage(node, "Failed to load: ${it.message}")
                    },
                )
            }

            is NodeData.ArenaNode -> {
                if (data.loaded) return
                data.loaded = true
                runAsync(
                    work = { api.getArenaProblems(data.arena.id) },
                    onSuccess = { problems ->
                        node.removeAllChildren()
                        if (problems.isEmpty()) {
                            node.add(DefaultMutableTreeNode(NodeData.Message("No problems visible in this arena.")))
                        } else {
                            for (p in problems.sortedBy { it.serial }) {
                                val ref = AojProblemRef(
                                    problemId = p.problemId,
                                    title = p.name,
                                    categoryGroup = "arena_${data.arena.id}",
                                    timeLimitSec = p.problemTimeLimit,
                                    memoryLimitKb = p.problemMemoryLimit,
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
                        setChildMessage(node, "Failed to load arena problems: ${it.message}")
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
                    statusLabel.text = "Error: ${e.message ?: e.javaClass.simpleName}"
                    if (onError != null) {
                        onError(e)
                    } else {
                        setTreeMessage("Error: ${e.message ?: e.javaClass.simpleName}")
                    }
                }
            }
        }
    }
}
