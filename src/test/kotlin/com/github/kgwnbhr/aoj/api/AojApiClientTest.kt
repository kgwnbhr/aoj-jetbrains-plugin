package com.github.kgwnbhr.aoj.api

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class AojApiClientTest {
    private lateinit var server: HttpServer
    private lateinit var client: AojApiClient
    private val coursesHits = AtomicInteger(0)
    private val flakyHits = AtomicInteger(0)
    private val submitHits = AtomicInteger(0)
    private val recentPollHits = AtomicInteger(0)
    private var lastAuthCookie: String? = null

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newFixedThreadPool(4)

        server.createContext("/resources/divisions/courses") { ex ->
            coursesHits.incrementAndGet()
            respond(
                ex,
                200,
                """
                {
                  "courses": [
                    {"courseId": "ALDS1", "serial": 2, "nameEn": "Algorithms", "nameJa": "アルゴリズム", "problemCount": 58},
                    {"courseId": "ITP1", "serial": 1, "nameEn": "Intro", "nameJa": "入門", "problemCount": 44}
                  ]
                }
                """.trimIndent(),
            )
        }

        server.createContext("/api/problems/courses/ITP1") { ex ->
            lastAuthCookie = ex.requestHeaders.getFirst("Cookie")
            respond(
                ex,
                200,
                """
                {
                  "progress": 50.0,
                  "numberOfProblems": 2,
                  "numberOfSolved": 1,
                  "problems": [
                    {"id": "ITP1_1_A", "name": "Hello World", "problemTimeLimit": 1, "problemMemoryLimit": 131072, "isSolved": true},
                    {"id": "ITP1_1_B", "name": "X Cubic", "problemTimeLimit": 1, "problemMemoryLimit": 131072, "isSolved": false}
                  ]
                }
                """.trimIndent(),
            )
        }

        server.createContext("/api/session") { ex ->
            when (ex.requestMethod) {
                "POST" -> {
                    ex.responseHeaders.add("Set-Cookie", "JSESSIONID=test-session-123; Path=/")
                    respond(ex, 200, """{"id": "alice", "name": "Alice", "defaultProgrammingLanguage": "Go"}""")
                }
                "DELETE" -> respond(ex, 200, "{}")
                else -> respond(ex, 405, "{}")
            }
        }

        server.createContext("/api/self") { ex ->
            val cookie = ex.requestHeaders.getFirst("Cookie") ?: ""
            if (cookie.contains("JSESSIONID=test-session-123")) {
                respond(ex, 200, """{"id": "alice", "name": "Alice"}""")
            } else {
                respond(ex, 400, """[{"id":4001,"code":"INVALID_REFRESH_TOKEN_ERROR","message":"No session"}]""")
            }
        }

        server.createContext("/api/resources/descriptions/ja/ITP1_1_B") { ex ->
            respond(ex, 404, """[{"code":"NOT_FOUND","message":"Not found"}]""")
        }
        server.createContext("/resources/descriptions/ja/ITP1_1_B.html") { ex ->
            respond(ex, 404, "")
        }
        server.createContext("/api/resources/descriptions/en/ITP1_1_B") { ex ->
            respond(
                ex,
                200,
                """{"language":"en","html":"<h1>X Cubic</h1><h2>Sample Input 1</h2><pre>2\n</pre><h2>Sample Output 1</h2><pre>8\n</pre>"}""",
            )
        }

        server.createContext("/data/testcases/samples/ITP1_1_B") { ex ->
            respond(ex, 200, """[{"problemId":"ITP1_1_B","serial":1,"in":"2\n","out":"8\n"}]""")
        }
        server.createContext("/data/testcases/samples/LEGACY_1") { ex ->
            respond(ex, 200, "[]")
        }

        server.createContext("/api/problems/ids/FLAKY") { ex ->
            val hit = flakyHits.incrementAndGet()
            if (hit == 1) {
                respond(ex, 503, """{"code":"UNAVAILABLE","message":"Busy"}""")
            } else {
                respond(ex, 200, """{"problems":[{"id":"FLAKY","name":"Recovered"}]}""")
            }
        }

        server.createContext("/api/submissions") { ex ->
            val count = submitHits.incrementAndGet()
            val body = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            if (body.contains("FAIL_500")) {
                respond(ex, 500, """{"code":"SERVER_ERROR","message":"Internal error"}""")
            } else {
                respond(ex, 200, """{"token":"tok-$count"}""")
            }
        }

        server.createContext("/api/submission_records/recent") { ex ->
            val poll = recentPollHits.incrementAndGet()
            val status = if (poll == 1) 5 else 4 // First WJ, second AC
            respond(
                ex,
                200,
                """
                [
                  {
                    "judgeId": 99001,
                    "userId": "alice",
                    "problemId": "ITP1_1_B",
                    "submissionDate": 1798709436178,
                    "language": "Go",
                    "status": $status,
                    "cpuTime": 1,
                    "memory": 3200,
                    "accuracy": "2/2",
                    "token": "tok-1"
                  }
                ]
                """.trimIndent(),
            )
        }

        server.createContext("/api/verdicts/99001") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "judgeId": 99001,
                  "compileError": "",
                  "runtimeError": "",
                  "caseVerdicts": [
                    {"serial": 1, "status": "AC", "label": "# 1", "cpuTime": 0, "memory": 3100},
                    {"serial": 2, "status": "AC", "label": "# 2", "cpuTime": 1, "memory": 3200}
                  ]
                }
                """.trimIndent(),
            )
        }

        server.createContext("/api/verdicts/99002") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "judgeId": 99002,
                  "compileError": "",
                  "runtimeError": "",
                  "caseVerdicts": [
                    {"serial": 1, "status": "AC", "label": "# 1", "cpuTime": 0, "memory": 3100, "caseName": null},
                    {"serial": 2, "status": "WA", "label": "# 2", "cpuTime": 1, "memory": 3200, "caseName": "test2"},
                    {"serial": 3, "status": "", "label": "# 3", "cpuTime": null, "memory": null, "caseName": "test3"}
                  ]
                }
                """.trimIndent(),
            )
        }

        server.createContext("/data/testcases/ITP1_1_B/header") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "problemId": "ITP1_1_B",
                  "headers": [
                    {"serial": 1, "name": "test1", "inputSize": 2, "outputSize": 2, "score": -1},
                    {"serial": 2, "name": "test2", "inputSize": 2, "outputSize": 3, "score": -1}
                  ]
                }
                """.trimIndent(),
            )
        }
        server.createContext("/data/testcases/ITP1_1_B/2/in") { ex ->
            respond(ex, 200, "3\n")
        }
        server.createContext("/data/testcases/ITP1_1_B/2/out") { ex ->
            respond(ex, 200, "27\n")
        }
        server.createContext("/data/testcases/BIG_1/1/in") { ex ->
            respond(ex, 200, "A".repeat(4096))
        }
        server.createContext("/data/testcases/BIG_1/1/out") { ex ->
            respond(ex, 200, "OK\n")
        }
        server.createContext("/data/testcases/PRIVATE_1/1/in") { ex ->
            respond(ex, 200, "/* Test case #1 for problem PRIVATE_1 is not available. */")
        }
        server.createContext("/data/testcases/PRIVATE_1/1/out") { ex ->
            respond(ex, 200, "/* Test case #1 for problem PRIVATE_1 is not available. */")
        }

        server.createContext("/api/solutions/problems/ITP1_1_B/lang/Go/rating") { ex ->
            respond(
                ex,
                200,
                """
                [
                  {"judgeId": 7001, "userId": "hidden_user", "problemId": "ITP1_1_B", "language": "Go", "version": "1.22", "cpuTime": 0, "memory": 1200, "codeSize": 80, "policy": "private", "rating": 99.0},
                  {"judgeId": 7002, "userId": "alice", "problemId": "ITP1_1_B", "language": "Go", "version": "1.22", "cpuTime": 0, "memory": 1100, "codeSize": 95, "policy": "public", "rating": 42.5},
                  {"judgeId": 7003, "userId": "bob", "problemId": "ITP1_1_B", "language": "Go", "version": "1.21", "cpuTime": 1, "memory": 900, "codeSize": 72, "policy": "public", "rating": 18.0}
                ]
                """.trimIndent(),
            )
        }
        server.createContext("/api/reviews/7002") { ex ->
            respond(
                ex,
                200,
                """
                {
                  "judgeId": 7002,
                  "userId": "alice",
                  "problemId": "ITP1_1_B",
                  "language": "Go",
                  "cpuTime": 0,
                  "memory": 1100,
                  "policy": "public",
                  "sourceCode": "package main\nimport \"fmt\"\nfunc main() { var x int; fmt.Scan(&x); fmt.Println(x*x*x) }\n",
                  "reviewed": 5
                }
                """.trimIndent(),
            )
        }

        server.createContext("/analytic/solution_records/users/alice/languages/Go") { ex ->
            respond(
                ex,
                200,
                """{"key":{"userId":"alice","language":"Go"},"solutionRecords":[{"userId":"alice","problemId":"ITP1_1_A","language":"Go"}]}""",
            )
        }
        server.createContext("/analytic/solution_records/users/alice/languages/JAVA") { ex ->
            respond(
                ex,
                200,
                """{"key":{"userId":"alice","language":"JAVA"},"solutionRecords":[{"userId":"alice","problemId":"ITP1_1_A","language":"JAVA"},{"userId":"alice","problemId":"ITP1_1_B","language":"JAVA"}]}""",
            )
        }
        server.createContext("/analytic/solution_records/users/alice/languages/Rust") { ex ->
            respond(ex, 404, """{"error":"Not Found"}""")
        }

        server.start()
        val base = "http://127.0.0.1:${server.address.port}"
        client = AojApiClient(
            apiBaseUrl = "$base/api",
            resourceBaseUrl = "$base/resources",
            dataBaseUrl = "$base/data",
            analyticBaseUrl = "$base/analytic",
            maxConcurrency = 2,
            minRequestIntervalMs = 0L,
            maxGetRetries = 2,
            retryBaseDelayMs = 0L,
            cacheTtlMs = 60_000L,
            sleepFn = {},
        )
    }

    @After
    fun tearDown() {
        client.close()
        server.stop(0)
    }

    @Test
    fun coursesAreSortedBySerialAndCached() {
        val first = client.getCourses()
        val second = client.getCourses()

        assertEquals(listOf("ITP1", "ALDS1"), first.map { it.courseId })
        assertEquals(first, second)
        assertEquals(1, coursesHits.get())

        client.getCourses(forceRefresh = true)
        assertEquals(2, coursesHits.get())
    }

    @Test
    fun loginPersistsSessionCookieAndLogoutClearsIt() {
        assertNull(client.getSelf())

        val user = client.login("alice", "secret")
        assertEquals("alice", user.id)
        assertEquals("alice", client.getSelf()?.id)

        client.getCourseProblems("ITP1")
        assertTrue(lastAuthCookie?.contains("JSESSIONID=test-session-123") == true)

        client.logout()
        assertNull(client.currentUser)
        assertNull(client.getSelf())
    }

    @Test
    fun descriptionFallsBackToEnglishWhenJapaneseMissing() {
        val desc = client.getProblemDescription("ITP1_1_B", AojDisplayLanguage.JAPANESE)
        assertEquals("en", desc.language)
        assertTrue(desc.html.contains("X Cubic"))
    }

    @Test
    fun samplesUseApiFirstAndFallbackToHtmlWhenEmpty() {
        val apiSamples = client.getSampleTestCases("ITP1_1_B")
        assertEquals(1, apiSamples.size)
        assertEquals("2\n", apiSamples[0].input)

        val fallbackSamples = client.getSampleTestCases(
            problemId = "LEGACY_1",
            fallbackHtml = "<h2>Sample Input 1</h2><pre>10 20</pre><h2>Sample Output 1</h2><pre>30</pre>",
        )
        assertEquals(1, fallbackSamples.size)
        assertEquals("10 20\n", fallbackSamples[0].input)
        assertEquals("30\n", fallbackSamples[0].output)
    }

    @Test
    fun retriesTransient5xxOnGetButNeverRetriesPostSubmission() {
        val recovered = client.searchProblemsById("FLAKY")
        assertEquals(1, recovered.size)
        assertEquals("Recovered", recovered[0].name)
        assertEquals(2, flakyHits.get())

        var threw = false
        try {
            client.submitSolution("FAIL_500", "Go", "package main")
        } catch (e: AojApiException) {
            threw = true
            assertEquals(500, e.statusCode)
        }
        assertTrue(threw)
        assertEquals(1, submitHits.get())
    }

    @Test
    fun submitAndPollTracksPendingUntilAcceptedAndLoadsVerdict() {
        val submit = client.submitSolution("ITP1_1_B", "Go", "package main")
        assertEquals("tok-1", submit.token)

        val seenStatuses = mutableListOf<AojJudgeStatus>()
        val result = client.pollSubmissionResult(
            token = submit.token,
            userId = "alice",
            problemId = "ITP1_1_B",
            maxAttempts = 5,
            pollIntervalsMs = listOf(0L),
        ) { seenStatuses.add(it.judgeStatus) }

        assertFalse(result.timedOut)
        assertEquals(listOf(AojJudgeStatus.WAITING_JUDGE, AojJudgeStatus.ACCEPTED), seenStatuses)
        assertEquals(99001L, result.record?.judgeId)
        assertNotNull(result.verdict)
        assertEquals(2, result.verdict?.caseVerdicts?.size)
        // Newly accepted Go submission should be immediately reflected in per-language solved IDs
        val goSolvedAfterAc = client.getSolvedProblemIdsForLanguage("alice", "Go")
        assertTrue("ITP1_1_B" in goSolvedAfterAc)
    }

    @Test
    fun fetchesPerLanguageSolvedProblemIdsSeparately() {
        assertEquals(setOf("ITP1_1_A"), client.getSolvedProblemIdsForLanguage("alice", "Go"))
        assertEquals(setOf("ITP1_1_A", "ITP1_1_B"), client.getSolvedProblemIdsForLanguage("alice", "JAVA"))
        assertEquals(emptySet<String>(), client.getSolvedProblemIdsForLanguage("alice", "Rust"))
    }

    @Test
    fun parsesPartialVerdictAndFetchesJudgeTestCaseSafely() {
        val verdict = client.getVerdict(99002L)
        assertEquals(3, verdict.caseVerdicts.size)
        assertTrue(verdict.caseVerdicts[0].isAccepted)
        assertTrue(verdict.caseVerdicts[1].isFailed)
        assertFalse(verdict.caseVerdicts[2].isExecuted)
        assertEquals("-", verdict.caseVerdicts[2].formattedCpuTime())
        assertEquals("-", verdict.caseVerdicts[2].formattedMemory())

        val headers = client.getTestCaseHeaders("ITP1_1_B")
        assertEquals(listOf("test1", "test2"), headers.map { it.name })

        val tc = client.getJudgeTestCase("ITP1_1_B", 2)
        assertFalse(tc.unavailable)
        assertFalse(tc.inputTruncated)
        assertEquals("3\n", tc.input)
        assertEquals("27\n", tc.output)

        val big = client.getJudgeTestCase("BIG_1", 1, maxPreviewBytes = 1024)
        assertFalse(big.unavailable)
        assertTrue(big.inputTruncated)
        assertEquals(1024, big.input?.length)
        assertFalse(big.outputTruncated)

        val priv = client.getJudgeTestCase("PRIVATE_1", 1)
        assertTrue(priv.unavailable)
        assertNull(priv.input)
        assertNull(priv.output)
    }

    @Test
    fun fetchesOnlyPublicSolutionsAndLoadsReviewSourceCode() {
        val publicSols = client.getPublicSolutions("ITP1_1_B", "Go", byRating = true)
        assertEquals(listOf(7002L, 7003L), publicSols.map { it.judgeId })
        assertTrue(publicSols.all { it.isPublic })

        val bySize = com.github.kgwnbhr.aoj.ui.SolutionsPanel.sortSolutions(
            publicSols,
            com.github.kgwnbhr.aoj.ui.SolutionSortOrder.CODE_SIZE,
        )
        assertEquals(listOf(7003L, 7002L), bySize.map { it.judgeId })

        val byMem = com.github.kgwnbhr.aoj.ui.SolutionsPanel.sortSolutions(
            publicSols,
            com.github.kgwnbhr.aoj.ui.SolutionSortOrder.MEMORY,
        )
        assertEquals(listOf(7003L, 7002L), byMem.map { it.judgeId })

        val review = client.getSolutionReview(7002L)
        assertTrue(review.isPublic)
        assertTrue(review.sourceCode.contains("fmt.Println(x*x*x)"))
    }

    private fun respond(exchange: com.sun.net.httpserver.HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json;charset=UTF-8")
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
