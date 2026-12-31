package com.github.kgwnbhr.aoj.workspace

import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.language.LanguageProfile
import com.github.kgwnbhr.aoj.language.LanguageProfiles
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

data class DetectedProblem(
    val problemId: String,
    val arenaId: String? = null,
    val arenaProblemId: String? = null,
)

data class ActiveSolutionFile(
    val path: Path,
    val virtualFile: VirtualFile,
    val content: String,
    val languageProfile: LanguageProfile,
    val detectedProblem: DetectedProblem?,
)

object ProblemWorkspacePlanner {
    private val safeSegmentRegex = Regex("[^A-Za-z0-9._-]")
    private val headerProblemRegex = Regex("""(?m)^(?://|#)\s*Problem:\s*([A-Za-z0-9_]+)""")
    private val headerArenaRegex = Regex("""(?m)^(?://|#)\s*Arena:\s*([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)""")
    private val aojIdPattern = Regex("""^(?:[A-Z]{2,5}\d?_\d+_[A-Z0-9]+|\d{4})$""")

    fun sanitizeSegment(raw: String, fallback: String = "problem"): String {
        val cleaned = safeSegmentRegex.replace(raw.trim(), "_")
            .replace("..", "_")
            .trim('.', '_', '-')
        return cleaned.ifBlank { fallback }
    }

    fun resolveSolutionPath(
        projectRoot: Path,
        workspaceDir: String,
        organizeByCategory: Boolean,
        problem: AojProblemRef,
        profile: LanguageProfile,
    ): Path {
        val base = projectRoot.resolve(workspaceDir.trim().ifBlank { "aoj" }).normalize()
        val dir = when {
            !problem.arenaId.isNullOrBlank() -> {
                val arenaDir = sanitizeSegment(problem.arenaId, "arena")
                val probSegment = buildString {
                    if (!problem.arenaProblemId.isNullOrBlank()) {
                        append(sanitizeSegment(problem.arenaProblemId, "A"))
                        if (problem.problemId.isNotBlank()) {
                            append("_")
                            append(sanitizeSegment(problem.problemId))
                        }
                    } else {
                        append(sanitizeSegment(problem.effectiveProblemId))
                    }
                }
                base.resolve("arena").resolve(arenaDir).resolve(probSegment)
            }
            organizeByCategory -> {
                val group = sanitizeSegment(problem.categoryGroup, "problems")
                val probDir = sanitizeSegment(problem.effectiveProblemId)
                base.resolve(group).resolve(probDir)
            }
            else -> {
                base.resolve(sanitizeSegment(problem.effectiveProblemId))
            }
        }
        return dir.resolve(profile.defaultFileName).normalize()
    }

    fun renderTemplate(template: String, problem: AojProblemRef, profile: LanguageProfile): String {
        var rendered = template
            .replace("{{PROBLEM_ID}}", problem.effectiveProblemId)
            .replace("{{PROBLEM_TITLE}}", problem.title)
            .replace("{{PROBLEM_URL}}", problem.webUrl)
            .replace("{{ARENA_ID}}", problem.arenaId.orEmpty())
            .replace("{{ARENA_PROBLEM_ID}}", problem.arenaProblemId.orEmpty())

        if (!problem.arenaId.isNullOrBlank() && !problem.arenaProblemId.isNullOrBlank() &&
            !rendered.contains("Arena:")
        ) {
            val commentPrefix = if (profile.fileExtension == "py") "#" else "//"
            rendered = "$commentPrefix Arena: ${problem.arenaId}/${problem.arenaProblemId}\n$rendered"
        }
        return rendered
    }

    fun detectProblem(sourceText: String, filePath: Path?): DetectedProblem? {
        val arenaMatch = headerArenaRegex.find(sourceText)
        val arenaId = arenaMatch?.groupValues?.getOrNull(1)
        val arenaProblemId = arenaMatch?.groupValues?.getOrNull(2)

        val headerMatch = headerProblemRegex.find(sourceText)
        if (headerMatch != null) {
            return DetectedProblem(
                problemId = headerMatch.groupValues[1],
                arenaId = arenaId,
                arenaProblemId = arenaProblemId,
            )
        }

        val parentName = filePath?.parent?.name
        if (parentName != null && aojIdPattern.matches(parentName)) {
            return DetectedProblem(problemId = parentName, arenaId = arenaId, arenaProblemId = arenaProblemId)
        }
        val fileStem = filePath?.name?.substringBeforeLast('.')
        if (fileStem != null && aojIdPattern.matches(fileStem)) {
            return DetectedProblem(problemId = fileStem, arenaId = arenaId, arenaProblemId = arenaProblemId)
        }
        return if (arenaId != null && arenaProblemId != null) {
            DetectedProblem(problemId = arenaProblemId, arenaId = arenaId, arenaProblemId = arenaProblemId)
        } else {
            null
        }
    }
}

@Service(Service.Level.PROJECT)
class ProblemWorkspaceService(private val project: Project) {
    fun projectRoot(): Path {
        val basePath = project.basePath
            ?: throw IllegalStateException("Project base path is unavailable.")
        return Path.of(basePath)
    }

    fun resolveSolutionPath(
        problem: AojProblemRef,
        profile: LanguageProfile = AojSettingsState.getInstance().defaultLanguageProfile(),
    ): Path {
        val settings = AojSettingsState.getInstance()
        return ProblemWorkspacePlanner.resolveSolutionPath(
            projectRoot = projectRoot(),
            workspaceDir = settings.workspaceDir,
            organizeByCategory = settings.organizeByCategory,
            problem = problem,
            profile = profile,
        )
    }

    fun createOrOpenSolution(
        problem: AojProblemRef,
        profile: LanguageProfile = AojSettingsState.getInstance().defaultLanguageProfile(),
    ): VirtualFile {
        val settings = AojSettingsState.getInstance()
        val root = projectRoot()

        if (profile.id == LanguageProfiles.GO.id && settings.autoCreateGoMod) {
            val goMod = root.resolve("go.mod")
            if (!goMod.exists()) {
                val moduleName = ProblemWorkspacePlanner.sanitizeSegment(project.name.lowercase(), "aoj-solutions")
                Files.writeString(
                    goMod,
                    "module $moduleName\n\ngo 1.22\n",
                    StandardCharsets.UTF_8,
                )
                LocalFileSystem.getInstance().refreshAndFindFileByNioFile(goMod)
            }
        }

        val targetPath = resolveSolutionPath(problem, profile)
        if (!targetPath.exists()) {
            Files.createDirectories(targetPath.parent)
            val template = settings.effectiveTemplate(profile)
            val content = ProblemWorkspacePlanner.renderTemplate(template, problem, profile)
            Files.writeString(targetPath, content, StandardCharsets.UTF_8)
        }

        val virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(targetPath)
            ?: throw IllegalStateException("Failed to locate created file in VFS: $targetPath")

        ApplicationManager.getApplication().invokeLater({
            if (!project.isDisposed) {
                WriteIntentReadAction.run {
                    OpenFileDescriptor(project, virtualFile).navigate(true)
                }
            }
        }, ModalityState.nonModal())
        return virtualFile
    }

    fun getActiveSolutionFile(fallbackProblem: AojProblemRef? = null): ActiveSolutionFile? {
        val settings = AojSettingsState.getInstance()
        var result: ActiveSolutionFile? = null

        val task = Runnable {
            if (project.isDisposed) return@Runnable
            WriteIntentReadAction.run {
                val docManager = FileDocumentManager.getInstance()
                runCatching { docManager.saveAllDocuments() }

                val selectedFile = FileEditorManager.getInstance(project).selectedFiles.firstOrNull()
                val candidateFile = selectedFile ?: fallbackProblem?.let { prob ->
                    val expected = resolveSolutionPath(prob, settings.defaultLanguageProfile())
                    if (expected.isRegularFile()) {
                        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(expected)
                    } else {
                        null
                    }
                }

                if (candidateFile != null && candidateFile.isInLocalFileSystem) {
                    val path = Path.of(candidateFile.path)
                    val doc = docManager.getDocument(candidateFile)
                    val content = doc?.text ?: Files.readString(path, StandardCharsets.UTF_8)
                    val profile = LanguageProfiles.findByExtension(path.extension)
                        ?: settings.defaultLanguageProfile()
                    val detected = ProblemWorkspacePlanner.detectProblem(content, path)
                    result = ActiveSolutionFile(
                        path = path,
                        virtualFile = candidateFile,
                        content = content,
                        languageProfile = profile,
                        detectedProblem = detected,
                    )
                }
            }
        }

        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) {
            task.run()
        } else {
            app.invokeAndWait(task, ModalityState.nonModal())
        }

        return result
    }

    companion object {
        fun getInstance(project: Project): ProblemWorkspaceService =
            project.getService(ProblemWorkspaceService::class.java)
    }
}
