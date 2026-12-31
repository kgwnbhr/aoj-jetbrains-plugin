package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.api.AojApiClient
import com.github.kgwnbhr.aoj.api.AojApiService
import com.github.kgwnbhr.aoj.api.AojDisplayLanguage
import com.github.kgwnbhr.aoj.api.AojProblemRef
import com.github.kgwnbhr.aoj.settings.AojSettingsState
import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.treeStructure.Tree
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.Assume
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.tree.DefaultMutableTreeNode

/**
 * Generates real UI screenshots of AojMainPanel using a local mock AOJ server.
 * Run explicitly with: ./gradlew test --tests "*.ScreenshotGeneratorTest" -Daoj.captureScreenshots=true
 */
class ScreenshotGeneratorTest : BasePlatformTestCase() {
    private var server: HttpServer? = null
    private var originalClient: AojApiClient? = null

    override fun runInDispatchThread(): Boolean = false

    private fun isCaptureEnabled(): Boolean =
        System.getProperty("aoj.captureScreenshots") == "true"

    override fun setUp() {
        super.setUp()
        if (!isCaptureEnabled()) return
        originalClient = AojApiService.getInstance().client
        startMockServer()
    }

    override fun tearDown() {
        try {
            originalClient?.let { AojApiService.getInstance().client = it }
            server?.stop(0)
        } finally {
            super.tearDown()
        }
    }

    fun testCapturePluginScreenshots() {
        if (!isCaptureEnabled()) return
        val outDir = Path.of("docs/images")
        Files.createDirectories(outDir)

        val settings = AojSettingsState.getInstance()
        settings.displayLanguageCode = AojDisplayLanguage.JAPANESE.code

        val disposable = Disposer.newDisposable("aoj-screenshot")
        try {
            val api = AojApiService.getInstance().client
            api.login("demo_user", "demo_pass")

            // Create a working Python sample script so Test tab shows real local execution verdicts
            val tempDir = Files.createTempDirectory("aoj-demo-solution-").toRealPath()
            com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(
                disposable,
                tempDir.toString(),
                "/private/var",
                "/var",
            )
            val demoScript = tempDir.resolve("main.py")
            Files.writeString(
                demoScript,
                """
                # Problem: DEMO_1_B
                import sys
                x = int(sys.stdin.read().strip())
                print(x ** 3)
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8,
            )

            lateinit var mainPanel: AojMainPanel
            SwingUtilities.invokeAndWait {
                mainPanel = AojMainPanel(project, disposable)
                mainPanel.setSize(860, 620)
                layoutRecursively(mainPanel)
            }

            // Wait for courses to load
            pumpEdt(600)

            // Expand ITP1 -> ITP1_1 in Browse tab
            val tree = findComponent(mainPanel, Tree::class.java)!!
            SwingUtilities.invokeAndWait {
                tree.expandRow(0)
            }
            pumpEdt(500)
            SwingUtilities.invokeAndWait {
                if (tree.rowCount > 1) tree.expandRow(1)
            }
            pumpEdt(500)
            SwingUtilities.invokeAndWait {
                // Select second problem (ITP1_1_B)
                for (r in 0 until tree.rowCount) {
                    val node = tree.getPathForRow(r)?.lastPathComponent as? DefaultMutableTreeNode
                    val data = node?.userObject
                    if (data is ProblemBrowserPanel.NodeData.ProblemNode && data.ref.problemId == "ITP1_1_B") {
                        tree.setSelectionRow(r)
                        break
                    }
                }
                layoutRecursively(mainPanel)
            }
            pumpEdt(700)

            // 1. Capture Browse tab
            captureComponent(mainPanel, outDir.resolve("01-browse.png").toFile())

            val tabs = findComponent(mainPanel, JBTabbedPane::class.java)!!

            // 2. Capture Problem tab
            SwingUtilities.invokeAndWait {
                tabs.selectedIndex = 1
                layoutRecursively(mainPanel)
            }
            pumpEdt(500)
            captureComponent(mainPanel, outDir.resolve("02-problem.png").toFile())

            // 3. Capture Test tab with real local execution results
            val testPanel = findComponent(mainPanel, TestRunnerPanel::class.java)!!
            // Open our demo script in editor so TestRunnerPanel runs against it
            val vFile = com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(demoScript)!!
            SwingUtilities.invokeAndWait {
                com.intellij.openapi.application.WriteIntentReadAction.run {
                    com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFile(vFile, true)
                }
                tabs.selectedIndex = 2
                layoutRecursively(mainPanel)
            }
            pumpEdt(400)
            SwingUtilities.invokeAndWait {
                testPanel.triggerRunAll()
            }
            pumpEdt(1500)
            SwingUtilities.invokeAndWait {
                layoutRecursively(mainPanel)
            }
            captureComponent(mainPanel, outDir.resolve("03-test.png").toFile())

            // 4. Capture Submit tab with simulated submission verdict & history
            val submitPanel = findComponent(mainPanel, SubmissionPanel::class.java)!!
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeAndWait(
                {
                    tabs.selectedIndex = 3
                    layoutRecursively(mainPanel)
                    submitPanel.triggerSubmit()
                },
                com.intellij.openapi.application.ModalityState.nonModal(),
            )
            pumpEdt(2500)
            SwingUtilities.invokeAndWait {
                layoutRecursively(mainPanel)
            }
            captureComponent(mainPanel, outDir.resolve("04-submit.png").toFile())

            // 5. Capture Solutions tab (unlocked right after AC above!)
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeAndWait(
                {
                    tabs.selectedIndex = 4
                    layoutRecursively(mainPanel)
                },
                com.intellij.openapi.application.ModalityState.nonModal(),
            )
            pumpEdt(1200)
            SwingUtilities.invokeAndWait {
                layoutRecursively(mainPanel)
            }
            captureComponent(mainPanel, outDir.resolve("05-solutions.png").toFile())

            tempDir.toFile().deleteRecursively()
        } finally {
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeAndWait(
                { Disposer.dispose(disposable) },
                com.intellij.openapi.application.ModalityState.any(),
            )
        }
    }

    private fun startMockServer() {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.executor = Executors.newFixedThreadPool(4)

        srv.createContext("/api/session") { ex ->
            ex.responseHeaders.add("Set-Cookie", "JSESSIONID=demo-session; Path=/")
            respond(ex, 200, """{"id":"demo_user","name":"Demo User","defaultProgrammingLanguage":"Go"}""")
        }
        srv.createContext("/api/self") { ex ->
            respond(ex, 200, """{"id":"demo_user","name":"Demo User","defaultProgrammingLanguage":"Go"}""")
        }
        srv.createContext("/resources/divisions/courses") { ex ->
            when (ex.requestURI.path) {
                "/resources/divisions/courses" -> respond(
                    ex,
                    200,
                    """
                    {
                      "courses": [
                        {"courseId":"ITP1","serial":1,"nameEn":"Introduction to Programming I","nameJa":"プログラミング入門","problemCount":44},
                        {"courseId":"ALDS1","serial":2,"nameEn":"Algorithms and Data Structures I","nameJa":"アルゴリズムとデータ構造入門","problemCount":58},
                        {"courseId":"ITP2","serial":3,"nameEn":"Introduction to Programming II","nameJa":"プログラミング入門 II","problemCount":44},
                        {"courseId":"DSL","serial":4,"nameEn":"Data Sets and Queries","nameJa":"データセットとクエリ","problemCount":25},
                        {"courseId":"DPL","serial":5,"nameEn":"Combinatorial Optimization","nameJa":"動的計画法と組合せ最適化","problemCount":28},
                        {"courseId":"GRL","serial":6,"nameEn":"Graph Algorithms","nameJa":"グラフアルゴリズム","problemCount":20}
                      ]
                    }
                    """.trimIndent(),
                )
                "/resources/divisions/courses/ITP1" -> respond(
                    ex,
                    200,
                    """
                    {
                      "course": {
                        "courseId":"ITP1","serial":1,"nameEn":"Introduction to Programming I","nameJa":"プログラミング入門",
                        "topics":[
                          {"serial":1,"topicId":"ITP1_1","nameEn":"Getting Started","nameJa":"入門"},
                          {"serial":2,"topicId":"ITP1_2","nameEn":"Branch on Condition","nameJa":"分岐処理"},
                          {"serial":3,"topicId":"ITP1_3","nameEn":"Repetitive Processing","nameJa":"繰り返し処理"}
                        ]
                      }
                    }
                    """.trimIndent(),
                )
                "/resources/divisions/courses/ITP1/ITP1_1" -> respond(
                    ex,
                    200,
                    """
                    {
                      "topic": {
                        "topicId":"ITP1_1","serial":1,"nameEn":"Getting Started","nameJa":"入門",
                        "problems":[
                          {"problemId":"ITP1_1_A","nameEn":"Hello World","nameJa":"Hello World"},
                          {"problemId":"ITP1_1_B","nameEn":"X Cubic","nameJa":"x の 3 乗"},
                          {"problemId":"ITP1_1_C","nameEn":"Rectangle","nameJa":"長方形の面積と周の長さ"},
                          {"problemId":"ITP1_1_D","nameEn":"Watch","nameJa":"時計"}
                        ]
                      }
                    }
                    """.trimIndent(),
                )
                else -> respond(ex, 404, "{}")
            }
        }
        srv.createContext("/api/problems/courses/ITP1") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "progress": 50.0,
                  "numberOfProblems": 44,
                  "numberOfSolved": 22,
                  "problems": [
                    {"id":"ITP1_1_A","name":"Hello World","problemTimeLimit":1,"problemMemoryLimit":131072,"isSolved":true},
                    {"id":"ITP1_1_B","name":"X Cubic","problemTimeLimit":1,"problemMemoryLimit":131072,"isSolved":false},
                    {"id":"ITP1_1_C","name":"Rectangle","problemTimeLimit":1,"problemMemoryLimit":131072,"isSolved":true},
                    {"id":"ITP1_1_D","name":"Watch","problemTimeLimit":1,"problemMemoryLimit":131072,"isSolved":false}
                  ]
                }
                """.trimIndent(),
            )
        }
        // Synthetic demo statement text (does not redistribute copyrighted AOJ problem text)
        srv.createContext("/api/resources/descriptions/ja/ITP1_1_B") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "language": "ja",
                  "html": "<h1>Demo Statement Preview</h1><p>※スクリーンショット用のサンプル問題文プレビューです。実際の利用時は AOJ 公式 API から選択した問題の問題文をオンデマンドで取得・表示します。</p><h2>Input</h2><p>標準入力から整数 ${'$'}x${'$'} が 1 つ与えられます。</p><h2>Output</h2><p>計算結果 ${'$'}x^3${'$'} を 1 行で出力してください。</p><h2>Constraints</h2><ul><li>${'$'}1 \\leq x \\leq 100${'$'}</li></ul><h2>Sample Input 1</h2><pre>2\n</pre><h2>Sample Output 1</h2><pre>8\n</pre><h2>Sample Input 2</h2><pre>3\n</pre><h2>Sample Output 2</h2><pre>27\n</pre>"
                }
                """.trimIndent(),
            )
        }
        srv.createContext("/data/testcases/samples/ITP1_1_B") { ex ->
            respond(
                ex,
                200,
                """
                [
                  {"problemId":"ITP1_1_B","serial":1,"in":"2\n","out":"8\n"},
                  {"problemId":"ITP1_1_B","serial":2,"in":"3\n","out":"27\n"}
                ]
                """.trimIndent(),
            )
        }
        srv.createContext("/api/submissions") { ex ->
            respond(ex, 200, """{"token":"demo-token-1"}""")
        }
        srv.createContext("/api/submission_records/recent") { ex ->
            respond(
                ex,
                200,
                """
                [
                  {
                    "judgeId": 12000101,
                    "userId": "demo_user",
                    "problemId": "ITP1_1_B",
                    "submissionDate": 1798709400000,
                    "language": "Go",
                    "status": 4,
                    "cpuTime": 1,
                    "memory": 3240,
                    "accuracy": "4/4",
                    "token": "demo-token-1"
                  }
                ]
                """.trimIndent(),
            )
        }
        srv.createContext("/api/verdicts/12000101") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "judgeId": 12000101,
                  "compileError": "",
                  "runtimeError": "",
                  "caseVerdicts": [
                    {"serial": 1, "status": "AC", "label": "# 1", "cpuTime": 0, "memory": 3180, "caseName": null},
                    {"serial": 2, "status": "AC", "label": "# 2", "cpuTime": 0, "memory": 3200, "caseName": "test2"},
                    {"serial": 3, "status": "AC", "label": "# 3", "cpuTime": 1, "memory": 3240, "caseName": "test3"},
                    {"serial": 4, "status": "AC", "label": "# 4", "cpuTime": 0, "memory": 3212, "caseName": "test4"}
                  ]
                }
                """.trimIndent(),
            )
        }
        srv.createContext("/data/testcases/ITP1_1_B/header") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "problemId": "ITP1_1_B",
                  "headers": [
                    {"serial": 1, "name": "test1", "inputSize": 2, "outputSize": 2, "score": -1},
                    {"serial": 2, "name": "test2", "inputSize": 2, "outputSize": 3, "score": -1},
                    {"serial": 3, "name": "test3", "inputSize": 3, "outputSize": 5, "score": -1},
                    {"serial": 4, "name": "test4", "inputSize": 4, "outputSize": 7, "score": -1}
                  ]
                }
                """.trimIndent(),
            )
        }
        srv.createContext("/data/testcases/ITP1_1_B/1/in") { ex ->
            respond(ex, 200, "2\n")
        }
        srv.createContext("/data/testcases/ITP1_1_B/1/out") { ex ->
            respond(ex, 200, "8\n")
        }
        srv.createContext("/api/submission_records/users/demo_user/problems/ITP1_1_B") { ex ->
            respond(
                ex,
                200,
                """
                [
                  {"judgeId":12000101,"userId":"demo_user","problemId":"ITP1_1_B","submissionDate":1798709400000,"language":"Go","status":4,"cpuTime":1,"memory":3240,"accuracy":"4/4"},
                  {"judgeId":12000084,"userId":"demo_user","problemId":"ITP1_1_B","submissionDate":1798709100000,"language":"Go","status":1,"cpuTime":0,"memory":3180,"accuracy":"2/4"}
                ]
                """.trimIndent(),
            )
        }

        srv.createContext("/api/solutions/problems/ITP1_1_B/lang/Go/rating") { ex ->
            respond(
                ex,
                200,
                """
                [
                  {"judgeId": 12000101, "userId": "demo_author", "problemId": "ITP1_1_B", "language": "Go", "version": "1.22", "cpuTime": 0, "memory": 1120, "codeSize": 108, "policy": "public", "rating": 48.2},
                  {"judgeId": 12000102, "userId": "gopher_dev", "problemId": "ITP1_1_B", "language": "Go", "version": "1.22", "cpuTime": 0, "memory": 1148, "codeSize": 96, "policy": "public", "rating": 35.6}
                ]
                """.trimIndent(),
            )
        }
        srv.createContext("/api/reviews/12000101") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "judgeId": 12000101,
                  "userId": "demo_author",
                  "problemId": "ITP1_1_B",
                  "language": "Go",
                  "cpuTime": 0,
                  "memory": 1120,
                  "policy": "public",
                  "sourceCode": "package main\n\nimport \"fmt\"\n\nfunc main() {\n\tvar x int\n\tfmt.Scan(&x)\n\tfmt.Println(x * x * x)\n}\n",
                  "reviewed": 12
                }
                """.trimIndent(),
            )
        }

        srv.createContext("/analytic/solution_records/users/demo_user/languages/Go") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "key": {"userId":"demo_user","language":"Go"},
                  "solutionRecords": [
                    {"userId":"demo_user","problemId":"ITP1_1_A","language":"Go"},
                    {"userId":"demo_user","problemId":"ITP1_1_C","language":"Go"}
                  ]
                }
                """.trimIndent(),
            )
        }

        srv.start()
        server = srv
        val base = "http://127.0.0.1:${srv.address.port}"
        AojApiService.getInstance().client = AojApiClient(
            apiBaseUrl = "$base/api",
            resourceBaseUrl = "$base/resources",
            dataBaseUrl = "$base/data",
            analyticBaseUrl = "$base/analytic",
            minRequestIntervalMs = 0L,
            retryBaseDelayMs = 0L,
            sleepFn = {},
        )
    }

    private fun pumpEdt(millis: Long) {
        Thread.sleep(millis)
        SwingUtilities.invokeAndWait { /* flush EDT */ }
        Thread.sleep(100)
        SwingUtilities.invokeAndWait { /* flush EDT */ }
    }

    private fun layoutRecursively(c: Component) {
        c.doLayout()
        if (c is Container) {
            for (child in c.components) {
                layoutRecursively(child)
            }
        }
        c.validate()
    }

    private fun captureComponent(component: JComponent, outputFile: File) {
        SwingUtilities.invokeAndWait {
            layoutRecursively(component)
            val scale = 2.0
            val w = (component.width * scale).toInt()
            val h = (component.height * scale).toInt()
            val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g2 = image.createGraphics()
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g2.scale(scale, scale)
                g2.color = component.background ?: Color.WHITE
                g2.fillRect(0, 0, component.width, component.height)
                component.paint(g2)
            } finally {
                g2.dispose()
            }
            ImageIO.write(image, "png", outputFile)
        }
    }

    private fun <T : Component> findComponent(root: Component, clazz: Class<T>): T? {
        if (clazz.isInstance(root)) return clazz.cast(root)
        if (root is Container) {
            for (child in root.components) {
                val found = findComponent(child, clazz)
                if (found != null) return found
            }
        }
        return null
    }

    private fun respond(exchange: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json;charset=UTF-8")
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
