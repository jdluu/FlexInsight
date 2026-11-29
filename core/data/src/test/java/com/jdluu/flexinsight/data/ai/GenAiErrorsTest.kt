package com.jdluu.flexinsight.data.ai

import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import com.jdluu.flexinsight.core.errors.ApiError.OnDeviceAi.Reason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
class GenAiErrorsTest {

    @Test
    fun `AICore error codes map to reasons the UI can explain`() {
        assertEquals(Reason.BUSY, GenAiErrors.reasonFor(ErrorCode.BUSY))
        assertEquals(Reason.QUOTA_EXCEEDED, GenAiErrors.reasonFor(ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED))
        assertEquals(Reason.BACKGROUND_BLOCKED, GenAiErrors.reasonFor(ErrorCode.BACKGROUND_USE_BLOCKED))
        assertEquals(Reason.REQUEST_TOO_LARGE, GenAiErrors.reasonFor(ErrorCode.REQUEST_TOO_LARGE))
        assertEquals(Reason.NOT_ENOUGH_STORAGE, GenAiErrors.reasonFor(ErrorCode.NOT_ENOUGH_DISK_SPACE))
        assertEquals(Reason.NEEDS_SYSTEM_UPDATE, GenAiErrors.reasonFor(ErrorCode.NEEDS_SYSTEM_UPDATE))
        assertEquals(Reason.UNSUPPORTED, GenAiErrors.reasonFor(ErrorCode.NOT_SUPPORTED))
        assertEquals(Reason.FAILED, GenAiErrors.reasonFor(ErrorCode.RESPONSE_GENERATION_ERROR))
    }

    @Test
    fun `the retry delay AICore suggests is kept`() {
        val error = GenAiErrors.toApiError(
            GenAiException("quota", null, ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED, Duration.ofSeconds(30))
        )
        assertEquals(30_000L, error.retryAfterMillis)
    }

    @Test
    fun `BUSY is retried with doubling backoff until it clears`() = runTest {
        var calls = 0
        val result = retryWhileBusy(attempts = 3, initialDelayMillis = 100) {
            calls++
            if (calls < 3) throw GenAiException(null, ErrorCode.BUSY) else "ok"
        }
        assertEquals("ok", result)
        assertEquals(3, calls)
        assertEquals(300L, currentTime)
    }

    @Test
    fun `other errors and a BUSY that never clears are rethrown`() = runTest {
        var calls = 0
        assertThrows(GenAiException::class.java) {
            kotlinx.coroutines.runBlocking {
                retryWhileBusy(attempts = 3, initialDelayMillis = 1) {
                    calls++
                    throw GenAiException(null, ErrorCode.REQUEST_TOO_LARGE)
                }
            }
        }
        assertEquals(1, calls)

        calls = 0
        val error = runCatching {
            retryWhileBusy(attempts = 2, initialDelayMillis = 1) {
                calls++
                throw GenAiException(null, ErrorCode.BUSY)
            }
        }.exceptionOrNull() as GenAiException
        assertEquals(ErrorCode.BUSY, error.errorCode)
        assertEquals(2, calls)
    }
}
