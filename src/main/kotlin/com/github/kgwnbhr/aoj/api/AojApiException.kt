package com.github.kgwnbhr.aoj.api

class AojApiException(
    message: String,
    val statusCode: Int? = null,
    val errorCode: String? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {
    val isAuthError: Boolean
        get() = statusCode == 401 ||
            statusCode == 403 ||
            errorCode == "INVALID_REFRESH_TOKEN_ERROR" ||
            errorCode == "USER_NOT_FOUND_ERROR"
}
