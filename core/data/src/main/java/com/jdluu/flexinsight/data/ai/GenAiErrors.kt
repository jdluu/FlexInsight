package com.jdluu.flexinsight.data.ai

import com.google.mlkit.genai.common.GenAiException
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.ApiError.OnDeviceAi.Reason
import kotlinx.coroutines.delay

/** Maps ML Kit GenAI failures to [ApiError.OnDeviceAi] so screens can say what went wrong. */
internal object GenAiErrors {

    fun reasonFor(errorCode: Int): Reason = when (errorCode) {
        GenAiException.ErrorCode.BUSY -> Reason.BUSY
        GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> Reason.QUOTA_EXCEEDED
        GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> Reason.BACKGROUND_BLOCKED
        GenAiException.ErrorCode.REQUEST_TOO_LARGE -> Reason.REQUEST_TOO_LARGE
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> Reason.NOT_ENOUGH_STORAGE
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE,
        GenAiException.ErrorCode.AICORE_INCOMPATIBLE -> Reason.NEEDS_SYSTEM_UPDATE
        GenAiException.ErrorCode.NOT_AVAILABLE,
        GenAiException.ErrorCode.NOT_SUPPORTED -> Reason.UNSUPPORTED
        else -> Reason.FAILED
    }

    fun toApiError(e: GenAiException): ApiError.OnDeviceAi = ApiError.OnDeviceAi(
        reason = reasonFor(e.errorCode),
        retryAfterMillis = e.retryDelay?.toMillis()?.takeIf { it > 0 },
        errorCause = e
    )
}

/**
 * Runs [block], retrying while AICore reports BUSY. AICore serves one request at a time across
 * apps, so a short wait usually clears it. Waits the delay AICore suggests, or doubles from
 * [initialDelayMillis].
 */
internal suspend fun <T> retryWhileBusy(
    attempts: Int = 3,
    initialDelayMillis: Long = 400,
    block: suspend () -> T
): T {
    var wait = initialDelayMillis
    repeat(attempts - 1) {
        try {
            return block()
        } catch (e: GenAiException) {
            if (e.errorCode != GenAiException.ErrorCode.BUSY) throw e
            delay(e.retryDelay?.toMillis()?.takeIf { it > 0 } ?: wait)
            wait *= 2
        }
    }
    return block()
}
