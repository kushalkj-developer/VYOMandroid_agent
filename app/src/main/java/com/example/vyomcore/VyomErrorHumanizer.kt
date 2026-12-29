package com.example.vyomcore

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeoutException

/**
 * Maps technical HTTP / network / SDK failures to concise human Hinglish voice lines.
 * Spoken output never contains raw HTTP status codes; technical details stay on screen and in logs.
 */
object VyomErrorHumanizer {

    const val SPOKEN_QUOTA_429 = "api rate limit ended"
    const val DEVICE_OFFLINE_MESSAGE = "device is offline"
    const val SPOKEN_INVALID_KEY_401_403 = "API key galat lag rahi hai, Settings me check karo."
    const val SPOKEN_NETWORK_OR_TIMEOUT = "net nahi mil raha, connection check karo."
    const val SPOKEN_TECHNICAL_FALLBACK = "kuch technical dikkat aa gayi hai, screen par detail check karo."

    private val HTTP_CODE_REGEX = Regex("\\b(401|403|408|429|504)\\b")

    fun isRateLimitOrQuota(
        httpStatus: Int = 0,
        rawError: String = "",
        throwable: Throwable? = null,
    ): Boolean {
        val inferredStatus = when {
            httpStatus > 0 -> httpStatus
            else -> extractStatusCode(rawError, throwable)
        }
        if (inferredStatus == 429) return true
        val lowerMsg = buildLowerErrorString(rawError, throwable)
        return isQuotaMessage(lowerMsg, throwable)
    }

    fun toSpokenMessage(
        httpStatus: Int = 0,
        rawError: String = "",
        isTimeoutOrNetwork: Boolean = false,
        throwable: Throwable? = null,
    ): String {
        val inferredStatus = when {
            httpStatus > 0 -> httpStatus
            else -> extractStatusCode(rawError, throwable)
        }
        val lowerMsg = buildLowerErrorString(rawError, throwable)

        if (inferredStatus == 429 || isQuotaMessage(lowerMsg, throwable)) {
            return SPOKEN_QUOTA_429
        }
        if (inferredStatus == 401 || inferredStatus == 403 || isAuthMessage(lowerMsg)) {
            return SPOKEN_INVALID_KEY_401_403
        }
        if (
            isTimeoutOrNetwork ||
            inferredStatus == 408 ||
            inferredStatus == 504 ||
            isNetworkThrowable(throwable) ||
            isNetworkMessage(lowerMsg)
        ) {
            return SPOKEN_NETWORK_OR_TIMEOUT
        }
        return SPOKEN_TECHNICAL_FALLBACK
    }

    private fun buildLowerErrorString(rawError: String, throwable: Throwable?): String =
        buildString {
            append(rawError)
            var cur = throwable
            var depth = 0
            while (cur != null && depth < 5) {
                append(' ')
                append(cur::class.java.simpleName)
                append(' ')
                append(cur.message.orEmpty())
                cur = cur.cause
                depth++
            }
        }.lowercase(Locale.US)

    private fun extractStatusCode(rawError: String, throwable: Throwable?): Int {
        if (throwable != null) {
            val fromThrowable = findStatusCodeOnThrowable(throwable)
            if (fromThrowable > 0) return fromThrowable
        }
        val match = HTTP_CODE_REGEX.find(rawError) ?: return 0
        return match.groupValues[1].toIntOrNull() ?: 0
    }

    private fun findStatusCodeOnThrowable(throwable: Throwable): Int {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 5) {
            val match = HTTP_CODE_REGEX.find(cur.message.orEmpty())
            if (match != null) {
                return match.groupValues[1].toIntOrNull() ?: 0
            }
            cur = cur.cause
            depth++
        }
        return 0
    }

    private fun isQuotaMessage(lowerMsg: String, throwable: Throwable?): Boolean {
        if (hasThrowableSimpleName(throwable, "QuotaExceededException")) return true
        return "429" in lowerMsg ||
            "quota" in lowerMsg ||
            "rate limit" in lowerMsg ||
            "resource_exhausted" in lowerMsg ||
            "resource exhausted" in lowerMsg ||
            "too many requests" in lowerMsg
    }

    private fun isAuthMessage(lowerMsg: String): Boolean =
        "api key not valid" in lowerMsg ||
            "api_key_invalid" in lowerMsg ||
            "invalid api key" in lowerMsg ||
            "key was rejected" in lowerMsg ||
            "unauthorized" in lowerMsg ||
            "permission denied" in lowerMsg ||
            "lacks permission" in lowerMsg ||
            "strict api key mode" in lowerMsg

    private fun isNetworkThrowable(throwable: Throwable?): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 5) {
            if (
                cur is SocketTimeoutException ||
                cur is UnknownHostException ||
                cur is ConnectException ||
                cur is TimeoutException ||
                cur is IOException
            ) {
                return true
            }
            val simpleName = cur::class.java.simpleName
            if (
                simpleName == "RequestTimeoutException" ||
                simpleName == "TimeoutCancellationException"
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun hasThrowableSimpleName(throwable: Throwable?, targetSimpleName: String): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur::class.java.simpleName == targetSimpleName) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun isNetworkMessage(lowerMsg: String): Boolean =
        "timed out" in lowerMsg ||
            "timeout" in lowerMsg ||
            "network" in lowerMsg ||
            "unable to resolve host" in lowerMsg ||
            "unknownhostexception" in lowerMsg ||
            "failed to connect" in lowerMsg ||
            "connectexception" in lowerMsg ||
            "sockettimeoutexception" in lowerMsg ||
            "connection refused" in lowerMsg ||
            "connection reset" in lowerMsg ||
            "no address associated with hostname" in lowerMsg ||
            "offline" in lowerMsg
}
