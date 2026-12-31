package com.github.kgwnbhr.aoj.api

import com.google.gson.annotations.SerializedName

enum class AojDisplayLanguage(val code: String, val label: String) {
    JAPANESE("ja", "日本語"),
    ENGLISH("en", "English"),
    ;

    fun fallback(): AojDisplayLanguage = if (this == JAPANESE) ENGLISH else JAPANESE

    override fun toString(): String = label

    companion object {
        fun fromCode(code: String?): AojDisplayLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: JAPANESE
    }
}

enum class AojJudgeStatus(
    val code: Int,
    val shortName: String,
    val displayName: String,
    val isPending: Boolean = false,
) {
    COMPILE_ERROR(0, "CE", "Compile Error"),
    WRONG_ANSWER(1, "WA", "Wrong Answer"),
    TIME_LIMIT_EXCEEDED(2, "TLE", "Time Limit Exceeded"),
    MEMORY_LIMIT_EXCEEDED(3, "MLE", "Memory Limit Exceeded"),
    ACCEPTED(4, "AC", "Accepted"),
    WAITING_JUDGE(5, "WJ", "Waiting Judge", isPending = true),
    OUTPUT_LIMIT_EXCEEDED(6, "OLE", "Output Limit Exceeded"),
    RUNTIME_ERROR(7, "RE", "Runtime Error"),
    PRESENTATION_ERROR(8, "PE", "Presentation Error"),
    RUNNING(9, "RUN", "Running", isPending = true),
    UNKNOWN(-1, "?", "Unknown"),
    ;

    companion object {
        fun fromCode(code: Int?): AojJudgeStatus =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class AojCourse(
    val courseId: String = "",
    val serial: Int = 0,
    val nameEn: String = "",
    val nameJa: String = "",
    val descriptionEn: String = "",
    val descriptionJa: String = "",
    val problemCount: Int = 0,
) {
    fun localizedName(lang: AojDisplayLanguage): String =
        when (lang) {
            AojDisplayLanguage.JAPANESE -> nameJa.ifBlank { nameEn }
            AojDisplayLanguage.ENGLISH -> nameEn.ifBlank { nameJa }
        }
}

data class AojCoursesResponse(
    val courses: List<AojCourse> = emptyList(),
)

data class AojCourseTopic(
    val serial: Int = 0,
    val topicId: String = "",
    val nameEn: String = "",
    val nameJa: String = "",
    val descriptionEn: String = "",
    val descriptionJa: String = "",
) {
    fun localizedName(lang: AojDisplayLanguage): String =
        when (lang) {
            AojDisplayLanguage.JAPANESE -> nameJa.ifBlank { nameEn }
            AojDisplayLanguage.ENGLISH -> nameEn.ifBlank { nameJa }
        }
}

data class AojCourseDetail(
    val courseId: String = "",
    val serial: Int = 0,
    val nameEn: String = "",
    val nameJa: String = "",
    val topics: List<AojCourseTopic> = emptyList(),
)

data class AojCourseDetailResponse(
    val course: AojCourseDetail = AojCourseDetail(),
)

data class AojTopicProblem(
    val problemId: String = "",
    val nameEn: String = "",
    val nameJa: String = "",
) {
    fun localizedName(lang: AojDisplayLanguage): String =
        when (lang) {
            AojDisplayLanguage.JAPANESE -> nameJa.ifBlank { nameEn }
            AojDisplayLanguage.ENGLISH -> nameEn.ifBlank { nameJa }
        }
}

data class AojTopicDetail(
    val topicId: String = "",
    val serial: Int = 0,
    val nameEn: String = "",
    val nameJa: String = "",
    val problems: List<AojTopicProblem> = emptyList(),
)

data class AojTopicDetailResponse(
    val topic: AojTopicDetail = AojTopicDetail(),
)

data class AojProblemSummary(
    val id: String = "",
    val available: Int = 1,
    val name: String = "",
    val problemTimeLimit: Int = 1,
    val problemMemoryLimit: Int = 131072,
    val maxScore: Int = 0,
    val solvedUser: Int = 0,
    val submissions: Int = 0,
    val isSolved: Boolean = false,
    val bookmark: Boolean = false,
    val successRate: Double = 0.0,
    val score: Double = 0.0,
    val userScore: Int = 0,
)

data class AojProblemListResponse(
    val progress: Double = 0.0,
    val numberOfProblems: Int = 0,
    val numberOfSolved: Int = 0,
    val problems: List<AojProblemSummary> = emptyList(),
)

data class AojChallengeMiddleCl(
    val id: String = "",
    val numberOfProblems: Int = 0,
    val numberOfSolved: Int = 0,
    val progress: Double = 0.0,
)

data class AojChallengeLargeCl(
    val id: String = "",
    val title: String = "",
    val middleCls: List<AojChallengeMiddleCl> = emptyList(),
)

data class AojChallengesResponse(
    val largeCls: List<AojChallengeLargeCl> = emptyList(),
)

data class AojChallengeDay(
    val id: Int = 0,
    val day: Int = 0,
    val title: String = "",
    val progress: Double = 0.0,
    val numberOfProblems: Int = 0,
    val numberOfSolved: Int = 0,
    val problems: List<AojProblemSummary> = emptyList(),
)

data class AojChallengeContest(
    val abbr: String = "",
    val largeCl: String = "",
    val middleCl: String = "",
    val year: Int = 0,
    val progress: Double = 0.0,
    val numberOfProblems: Int = 0,
    val numberOfSolved: Int = 0,
    val days: List<AojChallengeDay> = emptyList(),
)

data class AojChallengeContestsResponse(
    val contests: List<AojChallengeContest> = emptyList(),
)

data class AojArena(
    val id: String = "",
    val title: String = "",
    val coordinator: String = "",
    val type: String = "",
    val judgeType: String = "",
    val policy: String = "",
    val startDate: Long = 0L,
    val endDate: Long = 0L,
    val serverTime: Long = 0L,
    val comment: String = "",
    val validState: String = "",
    val isEntered: Boolean = false,
)

data class AojArenasResponse(
    val content: List<AojArena> = emptyList(),
)

data class AojArenaProblem(
    val id: String = "",
    val serial: Int = 0,
    val source: String = "",
    val problemId: String = "",
    val arenaId: String = "",
    val available: Int = 1,
    val name: String = "",
    val problemTimeLimit: Int = 1,
    val problemMemoryLimit: Int = 131072,
)

data class AojProblemDescription(
    val problemId: String = "",
    val language: String = "ja",
    val html: String = "",
)

data class AojSampleCase(
    val problemId: String = "",
    val serial: Int = 1,
    @SerializedName("in")
    val input: String = "",
    @SerializedName("out")
    val output: String = "",
    val isCustom: Boolean = false,
)

data class AojUser(
    val id: String = "",
    val name: String = "",
    val defaultProgrammingLanguage: String? = null,
    val displayLanguage: String? = null,
)

data class AojSubmissionResponse(
    val token: String = "",
)

data class AojSolutionRecord(
    val userId: String = "",
    val problemId: String = "",
    val submissionDate: Long = 0L,
    val language: String = "",
    val codeSize: Int = 0,
    val cpuTime: Int = 0,
)

data class AojSolutionRecordsResponse(
    val solutionRecords: List<AojSolutionRecord> = emptyList(),
)

data class AojSubmissionRecord(
    val judgeId: Long = 0L,
    val judgeType: Int = 0,
    val userId: String = "",
    val problemId: String = "",
    val submissionDate: Long = 0L,
    val language: String = "",
    val status: Int = -1,
    val cpuTime: Int = 0,
    val memory: Int = 0,
    val codeSize: Int = 0,
    val accuracy: String? = null,
    val judgeDate: Long = 0L,
    val score: Double? = null,
    val problemTitle: String? = null,
    val token: String? = null,
) {
    val judgeStatus: AojJudgeStatus
        get() = AojJudgeStatus.fromCode(status)

    /** AOJ cpuTime is reported in centiseconds (1/100 s). */
    fun formattedCpuTime(): String = String.format("%.2f s", cpuTime / 100.0)

    fun formattedMemory(): String = "$memory KB"
}

data class AojCaseVerdict(
    val serial: Int = 0,
    val status: String = "",
    val label: String = "",
    val cpuTime: Int? = null,
    val memory: Int? = null,
    val caseName: String? = null,
    val inputSize: Int? = null,
    val outputSize: Int? = null,
) {
    val isExecuted: Boolean
        get() = status.isNotBlank()

    val isAccepted: Boolean
        get() = status.equals("AC", ignoreCase = true)

    val isFailed: Boolean
        get() = isExecuted && !isAccepted

    fun formattedCpuTime(): String =
        cpuTime?.let { String.format("%.2f s", it / 100.0) } ?: "-"

    fun formattedMemory(): String =
        memory?.let { "$it KB" } ?: "-"
}

data class AojTestCaseHeader(
    val serial: Int = 0,
    val name: String = "",
    val inputSize: Int = 0,
    val outputSize: Int = 0,
    val score: Int = -1,
)

data class AojTestCaseHeaderResponse(
    val problemId: String = "",
    val headers: List<AojTestCaseHeader> = emptyList(),
)

data class AojJudgeTestCaseData(
    val problemId: String,
    val serial: Int,
    val input: String?,
    val output: String?,
    val inputTruncated: Boolean = false,
    val outputTruncated: Boolean = false,
    val unavailable: Boolean = false,
)

data class AojSolutionSummary(
    val judgeId: Long = 0L,
    val userId: String = "",
    val problemId: String = "",
    val language: String = "",
    val version: String = "",
    val submissionDate: Long = 0L,
    val judgeDate: Long = 0L,
    val cpuTime: Int = 0,
    val memory: Int = 0,
    val codeSize: Int = 0,
    val policy: String = "",
    val rating: Double = -1.0,
    val review: Int = -1,
) {
    val isPublic: Boolean
        get() = policy.equals("public", ignoreCase = true)

    fun formattedCpuTime(): String = String.format("%.2f s", cpuTime / 100.0)

    fun formattedMemory(): String = "$memory KB"

    fun formattedCodeSize(): String = "$codeSize B"

    fun formattedRating(): String = if (rating >= 0.0) String.format("%.1f", rating) else "-"
}

data class AojSolutionReview(
    val judgeId: Long = 0L,
    val userId: String = "",
    val problemId: String = "",
    val language: String = "",
    val cpuTime: Int = 0,
    val memory: Int = 0,
    val submissionDate: Long = 0L,
    val policy: String = "",
    val sourceCode: String = "",
    val reviewed: Int = 0,
) {
    val isPublic: Boolean
        get() = policy.equals("public", ignoreCase = true)
}

data class AojVerdict(
    val judgeId: Long = 0L,
    val compileError: String? = null,
    val runtimeError: String? = null,
    val userOutput: String? = null,
    val caseVerdicts: List<AojCaseVerdict> = emptyList(),
    val submissionRecord: AojSubmissionRecord? = null,
)

data class AojPollResult(
    val record: AojSubmissionRecord?,
    val verdict: AojVerdict? = null,
    val timedOut: Boolean = false,
)

/** Unified problem selection context across Courses, Challenges, Arena, and Search. */
data class AojProblemRef(
    val problemId: String,
    val title: String,
    val categoryGroup: String = "problems",
    val timeLimitSec: Int = 1,
    val memoryLimitKb: Int = 131072,
    val isSolved: Boolean = false,
    val arenaId: String? = null,
    val arenaProblemId: String? = null,
) {
    val webUrl: String
        get() = if (!arenaId.isNullOrBlank() && !arenaProblemId.isNullOrBlank()) {
            "https://onlinejudge.u-aizu.ac.jp/services/room.html#$arenaId/problems/$arenaProblemId"
        } else {
            "https://onlinejudge.u-aizu.ac.jp/problems/$problemId"
        }

    val effectiveProblemId: String
        get() = problemId.ifBlank { "${arenaId.orEmpty()}_${arenaProblemId.orEmpty()}" }
}
