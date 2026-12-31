package com.github.kgwnbhr.aoj.api

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

/**
 * AOJ API client adhering to AOJ Terms of Use & AOJ Developers guidelines:
 * - Uses migrated Main API base URL (https://onlinejudge.u-aizu.ac.jp/api)
 * - Caps concurrent requests via Semaphore (default maxConcurrency = 2)
 * - Spaces requests with a minimum interval to avoid overloading AOJ servers
 * - Caches read-only catalog & description data in memory with TTL
 * - Retries transient failures for idempotent GET calls only (never retries POST submissions)
 */
class AojApiClient(
    private val apiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val resourceBaseUrl: String = DEFAULT_RESOURCE_BASE_URL,
    private val dataBaseUrl: String = DEFAULT_DATA_BASE_URL,
    private val analyticBaseUrl: String = DEFAULT_ANALYTIC_BASE_URL,
    maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val minRequestIntervalMs: Long = DEFAULT_MIN_REQUEST_INTERVAL_MS,
    private val maxGetRetries: Int = DEFAULT_MAX_GET_RETRIES,
    private val retryBaseDelayMs: Long = DEFAULT_RETRY_BASE_DELAY_MS,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val sleepFn: (Long) -> Unit = { Thread.sleep(it) },
    private val nowFn: () -> Long = { System.currentTimeMillis() },
) : AutoCloseable {
    private val gson = Gson()
    private val cookieManager = CookieManager().apply {
        setCookiePolicy(CookiePolicy.ACCEPT_ALL)
    }
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .cookieHandler(cookieManager)
        .connectTimeout(Duration.ofSeconds(15))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    private val concurrencySemaphore = Semaphore(maxConcurrency.coerceAtLeast(1), true)
    private val pacingLock = Any()
    private var lastRequestTimestampMs: Long = 0L

    private data class CacheEntry(val value: Any, val expiresAtMs: Long)
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val localAcceptedByUserAndLang = ConcurrentHashMap<String, MutableSet<String>>()

    @Volatile
    var currentUser: AojUser? = null
        private set

    fun clearCache() {
        cache.clear()
    }

    override fun close() {
        cache.clear()
        localAcceptedByUserAndLang.clear()
        cookieManager.cookieStore.removeAll()
        currentUser = null
        runCatching { httpClient.close() }
    }

    fun invalidateProblemCache() {
        cache.keys.removeIf { key ->
            key.startsWith("course_problems:") ||
                key.startsWith("challenge_contests:") ||
                key.startsWith("challenges") ||
                key.startsWith("arenas") ||
                key.startsWith("solved_lang:")
        }
    }

    fun recordLocalAccepted(userId: String, problemId: String, aojLanguage: String) {
        if (userId.isBlank() || problemId.isBlank() || aojLanguage.isBlank()) return
        val key = "${userId.lowercase()}|${normalizeLanguageFamily(aojLanguage)}"
        val set = localAcceptedByUserAndLang.computeIfAbsent(key) { ConcurrentHashMap.newKeySet() }
        set.add(problemId)
    }

    /**
     * Fetches the set of problem IDs solved by [userId] specifically in [aojLanguage]
     * via the AOJ Analytic API, merged with any locally observed AC submissions in this session.
     */
    fun getSolvedProblemIdsForLanguage(
        userId: String,
        aojLanguage: String,
        forceRefresh: Boolean = false,
    ): Set<String> {
        if (userId.isBlank() || aojLanguage.isBlank()) return emptySet()
        val cacheKey = "solved_lang:$userId:$aojLanguage"
        val remote = cached(cacheKey, forceRefresh) {
            try {
                val raw = sendRequest(
                    "GET",
                    "$analyticBaseUrl/solution_records/users/${encodePath(userId)}/languages/${encodePath(aojLanguage)}",
                    retryable = true,
                )
                val parsed = gson.fromJson(raw, AojSolutionRecordsResponse::class.java)
                parsed?.solutionRecords?.mapNotNull { it.problemId.takeIf(String::isNotBlank) }?.toSet() ?: emptySet()
            } catch (e: AojApiException) {
                if (e.statusCode == 404) emptySet() else throw e
            }
        }
        val localKey = "${userId.lowercase()}|${normalizeLanguageFamily(aojLanguage)}"
        val local = localAcceptedByUserAndLang[localKey].orEmpty()
        return if (local.isEmpty()) remote else remote + local
    }

    private fun normalizeLanguageFamily(aojLanguage: String): String {
        val lower = aojLanguage.trim().lowercase()
        return when {
            lower.startsWith("c++") -> "c++"
            lower.startsWith("python") -> "python"
            else -> lower
        }
    }

    // -------------------------------------------------------------------------
    // Authentication
    // -------------------------------------------------------------------------

    fun login(userId: String, password: String): AojUser {
        val body = gson.toJson(mapOf("id" to userId, "password" to password))
        val raw = sendRequest(
            method = "POST",
            url = "$apiBaseUrl/session",
            jsonBody = body,
            retryable = false,
        )
        val user = gson.fromJson(raw, AojUser::class.java)
            ?: throw AojApiException("Failed to parse login response.")
        currentUser = user
        invalidateProblemCache()
        return user
    }

    fun logout() {
        try {
            sendRequest(
                method = "DELETE",
                url = "$apiBaseUrl/session",
                retryable = false,
            )
        } finally {
            cookieManager.cookieStore.removeAll()
            currentUser = null
            invalidateProblemCache()
        }
    }

    fun getSelf(): AojUser? {
        return try {
            val raw = sendRequest(
                method = "GET",
                url = "$apiBaseUrl/self",
                retryable = false,
            )
            val user = gson.fromJson(raw, AojUser::class.java)
            currentUser = user
            user
        } catch (e: AojApiException) {
            if (e.isAuthError || e.statusCode == 400) {
                currentUser = null
                null
            } else {
                throw e
            }
        }
    }

    // -------------------------------------------------------------------------
    // Courses & Topics
    // -------------------------------------------------------------------------

    fun getCourses(forceRefresh: Boolean = false): List<AojCourse> =
        cached("courses", forceRefresh) {
            val raw = sendRequest("GET", "$resourceBaseUrl/divisions/courses", retryable = true)
            val parsed = gson.fromJson(raw, AojCoursesResponse::class.java)
            parsed.courses.sortedBy { it.serial }
        }

    fun getCourseTopics(courseId: String, forceRefresh: Boolean = false): List<AojCourseTopic> =
        cached("course_topics:$courseId", forceRefresh) {
            val encoded = encodePath(courseId)
            val raw = sendRequest("GET", "$resourceBaseUrl/divisions/courses/$encoded", retryable = true)
            val parsed = gson.fromJson(raw, AojCourseDetailResponse::class.java)
            parsed.course.topics.sortedBy { it.serial }
        }

    fun getTopicProblems(courseId: String, topicId: String, forceRefresh: Boolean = false): List<AojTopicProblem> =
        cached("topic_problems:$courseId:$topicId", forceRefresh) {
            val raw = sendRequest(
                "GET",
                "$resourceBaseUrl/divisions/courses/${encodePath(courseId)}/${encodePath(topicId)}",
                retryable = true,
            )
            val parsed = gson.fromJson(raw, AojTopicDetailResponse::class.java)
            parsed.topic.problems
        }

    fun getCourseProblems(courseShortName: String, forceRefresh: Boolean = false): AojProblemListResponse =
        cached("course_problems:$courseShortName", forceRefresh) {
            val raw = sendRequest(
                "GET",
                "$apiBaseUrl/problems/courses/${encodePath(courseShortName)}",
                retryable = true,
            )
            gson.fromJson(raw, AojProblemListResponse::class.java)
        }

    // -------------------------------------------------------------------------
    // Challenges & Contests
    // -------------------------------------------------------------------------

    fun getChallenges(forceRefresh: Boolean = false): List<AojChallengeLargeCl> =
        cached("challenges", forceRefresh) {
            val raw = sendRequest("GET", "$apiBaseUrl/challenges", retryable = true)
            gson.fromJson(raw, AojChallengesResponse::class.java).largeCls
        }

    fun getChallengeContests(
        largeCl: String,
        middleCl: String,
        forceRefresh: Boolean = false,
    ): List<AojChallengeContest> =
        cached("challenge_contests:$largeCl:$middleCl", forceRefresh) {
            val raw = sendRequest(
                "GET",
                "$apiBaseUrl/challenges/cl/${encodePath(largeCl)}/${encodePath(middleCl)}",
                retryable = true,
            )
            gson.fromJson(raw, AojChallengeContestsResponse::class.java).contests
        }

    // -------------------------------------------------------------------------
    // Problem Search & Volumes
    // -------------------------------------------------------------------------

    fun searchProblemsById(idKey: String): List<AojProblemSummary> {
        val trimmed = idKey.trim()
        if (trimmed.isEmpty()) return emptyList()
        val raw = sendRequest("GET", "$apiBaseUrl/problems/ids/${encodePath(trimmed)}", retryable = true)
        return gson.fromJson(raw, AojProblemListResponse::class.java).problems
    }

    fun searchProblemsByTitle(keyword: String): List<AojProblemSummary> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return emptyList()
        val raw = sendRequest("GET", "$apiBaseUrl/problems/titles/${encodePath(trimmed)}", retryable = true)
        return gson.fromJson(raw, AojProblemListResponse::class.java).problems
    }

    fun getVolumeProblems(volume: Int, forceRefresh: Boolean = false): AojProblemListResponse =
        cached("volume:$volume", forceRefresh) {
            val raw = sendRequest("GET", "$apiBaseUrl/problems/volumes/$volume", retryable = true)
            gson.fromJson(raw, AojProblemListResponse::class.java)
        }

    // -------------------------------------------------------------------------
    // Arenas (Contests)
    // -------------------------------------------------------------------------

    fun getArenas(page: Int = 0, size: Int = 30, forceRefresh: Boolean = false): List<AojArena> =
        cached("arenas:$page:$size", forceRefresh) {
            val raw = sendRequest("GET", "$apiBaseUrl/arenas?page=$page&size=$size", retryable = true)
            gson.fromJson(raw, AojArenasResponse::class.java).content
        }

    fun getArenaProblems(arenaId: String, forceRefresh: Boolean = false): List<AojArenaProblem> =
        cached("arena_problems:$arenaId", forceRefresh) {
            val raw = sendRequest("GET", "$apiBaseUrl/arenas/${encodePath(arenaId)}/problems", retryable = true)
            val listType = object : TypeToken<List<AojArenaProblem>>() {}.type
            gson.fromJson(raw, listType)
        }

    fun getArenaDescription(
        arenaId: String,
        arenaProblemId: String,
        language: AojDisplayLanguage,
        forceRefresh: Boolean = false,
    ): AojProblemDescription =
        cached("arena_desc:$arenaId:$arenaProblemId:${language.code}", forceRefresh) {
            try {
                val raw = sendRequest(
                    "GET",
                    "$apiBaseUrl/arenas/${encodePath(arenaId)}/descriptions/${language.code}/${encodePath(arenaProblemId)}",
                    retryable = true,
                )
                parseDescriptionPayload(arenaProblemId, language.code, raw)
            } catch (e: AojApiException) {
                val fb = language.fallback()
                val raw = sendRequest(
                    "GET",
                    "$apiBaseUrl/arenas/${encodePath(arenaId)}/descriptions/${fb.code}/${encodePath(arenaProblemId)}",
                    retryable = true,
                )
                parseDescriptionPayload(arenaProblemId, fb.code, raw)
            }
        }

    // -------------------------------------------------------------------------
    // Problem Descriptions & Sample Test Cases
    // -------------------------------------------------------------------------

    fun getProblemDescription(
        problemId: String,
        language: AojDisplayLanguage,
        forceRefresh: Boolean = false,
    ): AojProblemDescription =
        cached("desc:$problemId:${language.code}", forceRefresh) {
            fetchDescriptionForLanguage(problemId, language)
                ?: fetchDescriptionForLanguage(problemId, language.fallback())
                ?: throw AojApiException("Problem description not found for $problemId.")
        }

    private fun fetchDescriptionForLanguage(
        problemId: String,
        language: AojDisplayLanguage,
    ): AojProblemDescription? {
        // Primary: Main API JSON description
        try {
            val raw = sendRequest(
                "GET",
                "$apiBaseUrl/resources/descriptions/${language.code}/${encodePath(problemId)}",
                retryable = true,
            )
            val desc = parseDescriptionPayload(problemId, language.code, raw)
            if (desc.html.isNotBlank()) return desc
        } catch (_: AojApiException) {
            // Fallback to static Resource API HTML below
        }

        // Secondary: Static Resource API HTML
        return try {
            val html = sendRequest(
                "GET",
                "$resourceBaseUrl/descriptions/${language.code}/${encodePath(problemId)}.html",
                retryable = true,
            )
            if (html.isNotBlank()) AojProblemDescription(problemId, language.code, html) else null
        } catch (_: AojApiException) {
            null
        }
    }

    private fun parseDescriptionPayload(
        problemId: String,
        defaultLang: String,
        raw: String,
    ): AojProblemDescription {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val obj = JsonParser.parseString(trimmed).asJsonObject
            val html = obj.get("html")?.takeIf { !it.isJsonNull }?.asString ?: ""
            val lang = obj.get("language")?.takeIf { !it.isJsonNull }?.asString ?: defaultLang
            return AojProblemDescription(problemId = problemId, language = lang, html = html)
        }
        return AojProblemDescription(problemId = problemId, language = defaultLang, html = raw)
    }

    fun getSampleTestCases(
        problemId: String,
        fallbackHtml: String? = null,
        forceRefresh: Boolean = false,
    ): List<AojSampleCase> =
        cached("samples:$problemId", forceRefresh) {
            val fromApi = try {
                val raw = sendRequest("GET", "$dataBaseUrl/testcases/samples/${encodePath(problemId)}", retryable = true)
                val listType = object : TypeToken<List<AojSampleCase>>() {}.type
                gson.fromJson<List<AojSampleCase>>(raw, listType) ?: emptyList()
            } catch (_: AojApiException) {
                emptyList()
            }

            if (fromApi.isNotEmpty()) {
                fromApi.sortedBy { it.serial }
            } else {
                val html = fallbackHtml ?: runCatching {
                    getProblemDescription(problemId, AojDisplayLanguage.ENGLISH).html
                }.getOrDefault("")
                SampleHtmlParser.parse(problemId, html)
            }
        }

    // -------------------------------------------------------------------------
    // Submissions & Judge Verdicts
    // -------------------------------------------------------------------------

    fun submitSolution(problemId: String, language: String, sourceCode: String): AojSubmissionResponse {
        val payload = gson.toJson(
            mapOf(
                "problemId" to problemId,
                "language" to language,
                "sourceCode" to sourceCode,
            ),
        )
        // Never retry POST submissions to avoid duplicate submissions
        val raw = sendRequest("POST", "$apiBaseUrl/submissions", jsonBody = payload, retryable = false)
        return gson.fromJson(raw, AojSubmissionResponse::class.java)
            ?: throw AojApiException("Empty submission response.")
    }

    fun submitArenaSolution(
        arenaId: String,
        arenaProblemId: String,
        language: String,
        sourceCode: String,
    ): AojSubmissionResponse {
        val payload = gson.toJson(
            mapOf(
                "problemId" to arenaProblemId,
                "language" to language,
                "sourceCode" to sourceCode,
            ),
        )
        val raw = sendRequest(
            "POST",
            "$apiBaseUrl/arenas/${encodePath(arenaId)}/submissions",
            jsonBody = payload,
            retryable = false,
        )
        return if (raw.isBlank()) {
            AojSubmissionResponse(token = "")
        } else {
            gson.fromJson(raw, AojSubmissionResponse::class.java) ?: AojSubmissionResponse(token = "")
        }
    }

    fun getRecentSubmissions(size: Int = 20): List<AojSubmissionRecord> {
        val raw = sendRequest("GET", "$apiBaseUrl/submission_records/recent?size=$size", retryable = true)
        val listType = object : TypeToken<List<AojSubmissionRecord>>() {}.type
        return gson.fromJson(raw, listType) ?: emptyList()
    }

    fun getUserSubmissions(
        userId: String,
        problemId: String? = null,
        size: Int = 20,
    ): List<AojSubmissionRecord> {
        val url = if (!problemId.isNullOrBlank()) {
            "$apiBaseUrl/submission_records/users/${encodePath(userId)}/problems/${encodePath(problemId)}"
        } else {
            "$apiBaseUrl/submission_records/users/${encodePath(userId)}?size=$size"
        }
        val raw = sendRequest("GET", url, retryable = true)
        val listType = object : TypeToken<List<AojSubmissionRecord>>() {}.type
        return gson.fromJson(raw, listType) ?: emptyList()
    }

    fun getVerdict(judgeId: Long, forceRefresh: Boolean = false): AojVerdict {
        val cacheKey = "verdict:$judgeId"
        if (!forceRefresh) {
            val existing = cache[cacheKey]
            if (existing != null && existing.expiresAtMs > nowFn()) {
                return existing.value as AojVerdict
            }
        }
        val raw = sendRequest("GET", "$apiBaseUrl/verdicts/$judgeId", retryable = true)
        val verdict = gson.fromJson(raw, AojVerdict::class.java)
            ?: throw AojApiException("Empty verdict response for judgeId=$judgeId")
        val isFinal = verdict.submissionRecord?.judgeStatus?.isPending != true
        if (isFinal && cacheTtlMs > 0) {
            cache[cacheKey] = CacheEntry(verdict, nowFn() + cacheTtlMs)
        }
        return verdict
    }

    /**
     * Fetches public accepted solutions for [problemId] in [aojLanguage] from AOJ Main API.
     * Private solutions are always filtered out.
     */
    fun getPublicSolutions(
        problemId: String,
        aojLanguage: String,
        byRating: Boolean = true,
        size: Int = 50,
        forceRefresh: Boolean = false,
    ): List<AojSolutionSummary> {
        if (problemId.isBlank() || aojLanguage.isBlank()) return emptyList()
        val cappedSize = size.coerceIn(1, 100)
        val mode = if (byRating) "rating" else "default"
        return cached("solutions:$problemId:$aojLanguage:$mode:$cappedSize", forceRefresh) {
            val suffix = if (byRating) "/rating" else ""
            val url = "$apiBaseUrl/solutions/problems/${encodePath(problemId)}/lang/${encodePath(aojLanguage)}$suffix?page=0&size=$cappedSize"
            val raw = sendRequest("GET", url, retryable = true)
            val listType = object : TypeToken<List<AojSolutionSummary>>() {}.type
            val all = gson.fromJson<List<AojSolutionSummary>>(raw, listType) ?: emptyList()
            all.filter { it.isPublic }
        }
    }

    /**
     * Fetches a single public solution's source code via AOJ Review API on demand.
     */
    fun getSolutionReview(judgeId: Long, forceRefresh: Boolean = false): AojSolutionReview =
        cached("review:$judgeId", forceRefresh) {
            val raw = sendRequest("GET", "$apiBaseUrl/reviews/$judgeId", retryable = true)
            gson.fromJson(raw, AojSolutionReview::class.java)
                ?: throw AojApiException("Empty review response for judgeId=$judgeId")
        }

    /**
     * Fetches judge testcase metadata (serial, name, inputSize, outputSize) from AOJ Data API.
     */
    fun getTestCaseHeaders(problemId: String, forceRefresh: Boolean = false): List<AojTestCaseHeader> {
        if (problemId.isBlank()) return emptyList()
        return cached("tc_headers:$problemId", forceRefresh) {
            try {
                val raw = sendRequest(
                    "GET",
                    "$dataBaseUrl/testcases/${encodePath(problemId)}/header",
                    retryable = true,
                )
                val parsed = gson.fromJson(raw, AojTestCaseHeaderResponse::class.java)
                parsed?.headers?.sortedBy { it.serial } ?: emptyList()
            } catch (_: AojApiException) {
                emptyList()
            }
        }
    }

    /**
     * Fetches a single judge testcase's input & expected output on demand from AOJ Data API,
     * capping streamed bytes to [maxPreviewBytes] so large testcases cannot exhaust memory.
     */
    fun getJudgeTestCase(
        problemId: String,
        serial: Int,
        maxPreviewBytes: Int = DEFAULT_TESTCASE_PREVIEW_BYTES,
        forceRefresh: Boolean = false,
    ): AojJudgeTestCaseData {
        if (problemId.isBlank() || serial <= 0) {
            return AojJudgeTestCaseData(problemId, serial, input = null, output = null, unavailable = true)
        }
        val cap = maxPreviewBytes.coerceIn(1024, 512 * 1024)
        return cached("judge_tc:$problemId:$serial:$cap", forceRefresh) {
            val encodedId = encodePath(problemId)
            val (inStatus, inData) = sendBoundedGet("$dataBaseUrl/testcases/$encodedId/$serial/in", cap)
            val (outStatus, outData) = sendBoundedGet("$dataBaseUrl/testcases/$encodedId/$serial/out", cap)
            val (inText, inTrunc) = inData
            val (outText, outTrunc) = outData

            val inUnavailable = inStatus !in 200..299 || isUnavailableTestCaseBody(inText)
            val outUnavailable = outStatus !in 200..299 || isUnavailableTestCaseBody(outText)
            if (inUnavailable && outUnavailable) {
                AojJudgeTestCaseData(
                    problemId = problemId,
                    serial = serial,
                    input = null,
                    output = null,
                    unavailable = true,
                )
            } else {
                AojJudgeTestCaseData(
                    problemId = problemId,
                    serial = serial,
                    input = if (inUnavailable) null else inText,
                    output = if (outUnavailable) null else outText,
                    inputTruncated = !inUnavailable && inTrunc,
                    outputTruncated = !outUnavailable && outTrunc,
                    unavailable = false,
                )
            }
        }
    }

    private fun isUnavailableTestCaseBody(text: String): Boolean =
        UNAVAILABLE_TESTCASE_REGEX.matches(text.trim())

    /**
     * Polls submission status politely with progressive intervals and a strict upper attempt bound.
     */
    fun pollSubmissionResult(
        token: String,
        userId: String?,
        problemId: String,
        submittedAfterMs: Long = nowFn() - 5_000L,
        maxAttempts: Int = 20,
        pollIntervalsMs: List<Long> = listOf(1_500L, 1_500L, 2_000L, 2_500L, 3_000L),
        onUpdate: ((AojSubmissionRecord) -> Unit)? = null,
    ): AojPollResult {
        var latestRecord: AojSubmissionRecord? = null

        for (attempt in 0 until maxAttempts) {
            val delayMs = pollIntervalsMs[minOf(attempt, pollIntervalsMs.lastIndex)]
            if (delayMs > 0) {
                sleepFn(delayMs)
            }

            // 1. Check recent queue by token first
            val recent = runCatching { getRecentSubmissions(size = 30) }.getOrDefault(emptyList())
            val matchedByToken = if (token.isNotBlank()) {
                recent.firstOrNull { it.token == token }
            } else {
                null
            }

            // 2. Fallback to user's problem submission records once popped from the live queue
            val matched = matchedByToken ?: if (!userId.isNullOrBlank()) {
                val userSubs = runCatching {
                    getUserSubmissions(userId = userId, problemId = problemId, size = 10)
                }.getOrDefault(emptyList())
                userSubs.firstOrNull { it.token == token && token.isNotBlank() }
                    ?: userSubs.firstOrNull { it.submissionDate >= submittedAfterMs }
            } else {
                null
            }

            if (matched != null) {
                latestRecord = matched
                onUpdate?.invoke(matched)
                if (!matched.judgeStatus.isPending) {
                    val verdict = if (matched.judgeId > 0L) {
                        runCatching { getVerdict(matched.judgeId) }.getOrNull()
                    } else {
                        null
                    }
                    if (matched.judgeStatus == AojJudgeStatus.ACCEPTED) {
                        val acUser = userId ?: matched.userId
                        val acProblem = matched.problemId.ifBlank { problemId }
                        if (acUser.isNotBlank() && acProblem.isNotBlank() && matched.language.isNotBlank()) {
                            recordLocalAccepted(acUser, acProblem, matched.language)
                        }
                        invalidateProblemCache()
                    }
                    return AojPollResult(record = matched, verdict = verdict, timedOut = false)
                }
            }
        }

        return AojPollResult(record = latestRecord, verdict = null, timedOut = true)
    }

    // -------------------------------------------------------------------------
    // Internal HTTP Transport with Concurrency Limit, Pacing & Retry
    // -------------------------------------------------------------------------

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> cached(key: String, forceRefresh: Boolean, loader: () -> T): T {
        if (!forceRefresh) {
            val existing = cache[key]
            if (existing != null && existing.expiresAtMs > nowFn()) {
                return existing.value as T
            }
        }
        val loaded = loader()
        if (cacheTtlMs > 0) {
            cache[key] = CacheEntry(loaded, nowFn() + cacheTtlMs)
        }
        return loaded
    }

    private fun sendRequest(
        method: String,
        url: String,
        jsonBody: String? = null,
        retryable: Boolean,
    ): String {
        val maxAttempts = if (retryable) maxGetRetries + 1 else 1
        var lastError: Throwable? = null

        for (attempt in 0 until maxAttempts) {
            if (attempt > 0) {
                val backoffMs = retryBaseDelayMs * (1L shl (attempt - 1))
                if (backoffMs > 0) sleepFn(backoffMs)
            }

            try {
                val response = executeSingleRequest(method, url, jsonBody)
                val status = response.statusCode()
                val body = response.body() ?: ""

                if (status in 200..299) {
                    return body
                }

                val (errorCode, errorMessage) = extractErrorInfo(body, status)
                val shouldRetry = retryable && (status == 429 || status in 500..599) && attempt + 1 < maxAttempts
                if (shouldRetry) {
                    lastError = AojApiException(errorMessage, statusCode = status, errorCode = errorCode)
                    continue
                }
                throw AojApiException(errorMessage, statusCode = status, errorCode = errorCode)
            } catch (e: AojApiException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (!retryable || attempt + 1 >= maxAttempts) {
                    throw AojApiException("Network error while requesting $url: ${e.message}", cause = e)
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw AojApiException("Request interrupted: $url", cause = e)
            }
        }

        throw AojApiException("Request failed for $url: ${lastError?.message}", cause = lastError)
    }

    private fun executeSingleRequest(method: String, url: String, jsonBody: String?): HttpResponse<String> {
        concurrencySemaphore.acquire()
        try {
            paceRequest()
            val builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")

            when (method) {
                "GET" -> builder.GET()
                "DELETE" -> builder.DELETE()
                "POST" -> {
                    builder.header("Content-Type", "application/json;charset=UTF-8")
                    builder.POST(HttpRequest.BodyPublishers.ofString(jsonBody ?: "{}", StandardCharsets.UTF_8))
                }
                else -> error("Unsupported HTTP method: $method")
            }

            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
        } finally {
            concurrencySemaphore.release()
        }
    }

    private fun sendBoundedGet(url: String, maxBytes: Int): Pair<Int, Pair<String, Boolean>> {
        val maxAttempts = maxGetRetries + 1
        var lastError: Throwable? = null

        for (attempt in 0 until maxAttempts) {
            if (attempt > 0) {
                val backoffMs = retryBaseDelayMs * (1L shl (attempt - 1))
                if (backoffMs > 0) sleepFn(backoffMs)
            }
            try {
                val result = executeBoundedGet(url, maxBytes)
                val status = result.first
                if ((status == 429 || status in 500..599) && attempt + 1 < maxAttempts) {
                    lastError = AojApiException("AOJ HTTP $status", statusCode = status)
                    continue
                }
                return result
            } catch (e: IOException) {
                lastError = e
                if (attempt + 1 >= maxAttempts) {
                    throw AojApiException("Network error while requesting $url: ${e.message}", cause = e)
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw AojApiException("Request interrupted: $url", cause = e)
            }
        }
        throw AojApiException("Request failed for $url: ${lastError?.message}", cause = lastError)
    }

    private fun executeBoundedGet(url: String, maxBytes: Int): Pair<Int, Pair<String, Boolean>> {
        concurrencySemaphore.acquire()
        try {
            paceRequest()
            val request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/plain, */*;q=0.8")
                .GET()
                .build()

            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
            val status = response.statusCode()
            response.body().use { input ->
                val buf = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                var truncated = false
                while (true) {
                    val toRead = minOf(chunk.size, (maxBytes + 1) - total)
                    val n = input.read(chunk, 0, toRead)
                    if (n <= 0) break
                    if (total + n > maxBytes) {
                        val keep = maxBytes - total
                        if (keep > 0) buf.write(chunk, 0, keep)
                        truncated = true
                        break
                    }
                    buf.write(chunk, 0, n)
                    total += n
                }
                return status to (buf.toString(StandardCharsets.UTF_8) to truncated)
            }
        } finally {
            concurrencySemaphore.release()
        }
    }

    private fun paceRequest() {
        if (minRequestIntervalMs <= 0L) return
        val waitMs: Long
        synchronized(pacingLock) {
            val now = nowFn()
            val nextAllowed = lastRequestTimestampMs + minRequestIntervalMs
            waitMs = (nextAllowed - now).coerceAtLeast(0L)
            lastRequestTimestampMs = maxOf(now, nextAllowed)
        }
        if (waitMs > 0L) {
            sleepFn(waitMs)
        }
    }

    private fun extractErrorInfo(body: String, statusCode: Int): Pair<String?, String> {
        try {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) {
                val arr = JsonParser.parseString(trimmed).asJsonArray
                if (arr.size() > 0 && arr[0].isJsonObject) {
                    val obj = arr[0].asJsonObject
                    val code = obj.get("code")?.takeIf { !it.isJsonNull }?.asString
                    val msg = obj.get("message")?.takeIf { !it.isJsonNull }?.asString
                    if (!msg.isNullOrBlank()) {
                        return code to "AOJ API error ($statusCode / ${code ?: "ERROR"}): $msg"
                    }
                }
            } else if (trimmed.startsWith("{")) {
                val obj = JsonParser.parseString(trimmed).asJsonObject
                val code = obj.get("code")?.takeIf { !it.isJsonNull }?.asString
                    ?: obj.get("error")?.takeIf { !it.isJsonNull }?.asString
                val msg = obj.get("message")?.takeIf { !it.isJsonNull }?.asString
                if (!msg.isNullOrBlank()) {
                    return code to "AOJ API error ($statusCode / ${code ?: "ERROR"}): $msg"
                }
            }
        } catch (_: Exception) {
            // Fall through to generic error message
        }
        return null to "AOJ HTTP $statusCode"
    }

    private fun encodePath(segment: String): String =
        URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20")

    companion object {
        const val DEFAULT_API_BASE_URL = "https://onlinejudge.u-aizu.ac.jp/api"
        const val DEFAULT_RESOURCE_BASE_URL = "https://onlinejudge.u-aizu.ac.jp/resources"
        const val DEFAULT_DATA_BASE_URL = "https://judgedat.u-aizu.ac.jp"
        const val DEFAULT_ANALYTIC_BASE_URL = "https://analytic.u-aizu.ac.jp"
        const val USER_AGENT = "AOJ-Companion-JetBrains/0.1.0"
        const val DEFAULT_MAX_CONCURRENCY = 2
        const val DEFAULT_MIN_REQUEST_INTERVAL_MS = 150L
        const val DEFAULT_MAX_GET_RETRIES = 2
        const val DEFAULT_RETRY_BASE_DELAY_MS = 500L
        const val DEFAULT_CACHE_TTL_MS = 5 * 60 * 1000L
        const val DEFAULT_TESTCASE_PREVIEW_BYTES = 64 * 1024
        private val UNAVAILABLE_TESTCASE_REGEX =
            Regex("""^/\*\s*Test case #\d+ for problem .+ is not available\.\s*\*/$""")
    }
}
