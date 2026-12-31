package com.github.kgwnbhr.aoj.workspace

import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.language.ExecutableEnvironment
import com.github.kgwnbhr.aoj.language.LanguageProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class ProblemWorkspacePlannerTest {
    @Test
    fun buildsCategorizedAndArenaPathsSafely() {
        val root = Path.of("/tmp/demo-project")
        val courseProb = AojProblemRef(problemId = "ITP1_1_B", title = "X Cubic", categoryGroup = "ITP1")
        val goPath = ProblemWorkspacePlanner.resolveSolutionPath(
            projectRoot = root,
            workspaceDir = "aoj",
            organizeByCategory = true,
            problem = courseProb,
            profile = LanguageProfiles.GO,
        )
        assertEquals(Path.of("/tmp/demo-project/aoj/ITP1/ITP1_1_B/main.go"), goPath)

        val arenaProb = AojProblemRef(
            problemId = "1479",
            title = "Climbing Logistics",
            arenaId = "ICPC_2026_virtual",
            arenaProblemId = "A",
        )
        val arenaPath = ProblemWorkspacePlanner.resolveSolutionPath(
            projectRoot = root,
            workspaceDir = "aoj",
            organizeByCategory = true,
            problem = arenaProb,
            profile = LanguageProfiles.GO,
        )
        assertEquals(Path.of("/tmp/demo-project/aoj/arena/ICPC_2026_virtual/A_1479/main.go"), arenaPath)
    }

    @Test
    fun sanitizesPathTraversalSegments() {
        val root = Path.of("/tmp/demo-project")
        val weird = AojProblemRef(problemId = "../evil/id", title = "Evil", categoryGroup = "../../bad")
        val resolved = ProblemWorkspacePlanner.resolveSolutionPath(root, "aoj", true, weird, LanguageProfiles.GO)
        assertTrue(resolved.startsWith(root.resolve("aoj")))
    }

    @Test
    fun rendersTemplateAndDetectsProblemAndArenaIds() {
        val arenaProb = AojProblemRef(
            problemId = "1479",
            title = "Climbing Logistics",
            arenaId = "ICPC_2026",
            arenaProblemId = "A",
        )
        val rendered = ProblemWorkspacePlanner.renderTemplate(
            LanguageProfiles.GO.defaultTemplate,
            arenaProb,
            LanguageProfiles.GO,
        )
        val detected = ProblemWorkspacePlanner.detectProblem(rendered, Path.of("/tmp/main.go"))
        assertEquals("1479", detected?.problemId)
        assertEquals("ICPC_2026", detected?.arenaId)
        assertEquals("A", detected?.arenaProblemId)
    }

    @Test
    fun tokenizesQuotedCommandsProperly() {
        val tokens = ExecutableEnvironment.tokenizeCommand("""go build -o "/tmp/my dir/out" main.go""")
        assertEquals(listOf("go", "build", "-o", "/tmp/my dir/out", "main.go"), tokens)
    }
}
