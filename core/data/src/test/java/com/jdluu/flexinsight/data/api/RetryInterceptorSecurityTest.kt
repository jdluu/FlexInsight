package com.jdluu.flexinsight.data.api

import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Security and rate-limit regression tests for [RetryInterceptor].
 */
class RetryInterceptorSecurityTest {

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun getRequest(): Request =
        Request.Builder().url("https://api.hevyapp.com/v1/workouts").get().build()

    private fun postRequest(): Request =
        Request.Builder()
            .url("https://api.hevyapp.com/v1/routines")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()

    private fun response(req: Request, code: Int, retryAfter: String? = null): Response {
        val builder = Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("status $code")
            .body("{}".toResponseBody("application/json".toMediaType()))
        if (retryAfter != null) {
            builder.header("Retry-After", retryAfter)
        }
        return builder.build()
    }

    private fun mockChain(req: Request): Interceptor.Chain {
        val call = mockk<Call> {
            every { isCanceled() } returns false
        }
        return mockk<Interceptor.Chain> {
            every { request() } returns req
            every { call() } returns call
        }
    }

    @Test
    fun `POST requests are not retried on 500 502 503 or 429`() {
        for (status in listOf(500, 502, 503, 429)) {
            val sleeps = mutableListOf<Long>()
            val interceptor = RetryInterceptor(
                maxRetries = 3,
                baseDelayMillis = 100L,
                sleeper = { sleeps.add(it) }
            )
            val req = postRequest()
            val chain = mockChain(req)
            every { chain.proceed(req) } returns response(req, status, retryAfter = "1")

            val result = interceptor.intercept(chain)

            assertEquals("Expected status $status returned without retry", status, result.code)
            assertTrue("Expected no retry sleeps for POST $status", sleeps.isEmpty())
            verify(exactly = 1) { chain.proceed(req) }
        }
    }

    @Test
    fun `POST requests are not retried on SocketTimeoutException`() {
        val sleeps = mutableListOf<Long>()
        val interceptor = RetryInterceptor(
            maxRetries = 3,
            baseDelayMillis = 100L,
            sleeper = { sleeps.add(it) }
        )
        val req = postRequest()
        val chain = mockChain(req)
        every { chain.proceed(req) } throws SocketTimeoutException("read timed out")

        try {
            interceptor.intercept(chain)
            fail("Expected SocketTimeoutException")
        } catch (_: SocketTimeoutException) {
            // Expected
        }

        assertTrue(sleeps.isEmpty())
        verify(exactly = 1) { chain.proceed(req) }
    }

    @Test
    fun `GET requests are still retried on 500 502 503 429 and SocketTimeoutException`() {
        for (status in listOf(500, 502, 503, 429)) {
            val sleeps = mutableListOf<Long>()
            val interceptor = RetryInterceptor(
                maxRetries = 2,
                baseDelayMillis = 100L,
                jitterRatio = 0.0,
                sleeper = { sleeps.add(it) }
            )
            val req = getRequest()
            val chain = mockChain(req)
            every { chain.proceed(req) } returnsMany listOf(
                response(req, status),
                response(req, 200)
            )

            val result = interceptor.intercept(chain)

            assertEquals(200, result.code)
            assertEquals(1, sleeps.size)
            assertTrue(sleeps.single() > 0L)
            verify(exactly = 2) { chain.proceed(req) }
        }

        val timeoutSleeps = mutableListOf<Long>()
        val timeoutInterceptor = RetryInterceptor(
            maxRetries = 2,
            baseDelayMillis = 100L,
            jitterRatio = 0.0,
            sleeper = { timeoutSleeps.add(it) }
        )
        val timeoutReq = getRequest()
        val timeoutChain = mockChain(timeoutReq)
        every { timeoutChain.proceed(timeoutReq) } throws SocketTimeoutException("timeout") andThen
            response(timeoutReq, 200)

        val timeoutResult = timeoutInterceptor.intercept(timeoutChain)

        assertEquals(200, timeoutResult.code)
        assertEquals(listOf(100L), timeoutSleeps)
        verify(exactly = 2) { timeoutChain.proceed(timeoutReq) }
    }

    @Test
    fun `parseRetryAfterMillis caps huge seconds without Long overflow`() {
        val interceptor = RetryInterceptor(maxDelayMillis = 30_000L)

        for (huge in listOf("999999999999999999", "9223372036854775807", "10000000000000000")) {
            assertEquals("Expected maxDelayMillis for $huge", 30_000L, interceptor.parseRetryAfterMillis(huge))
        }
    }

    @Test
    fun `huge Retry-After header sleeps for maxDelayMillis instead of 0ms`() {
        for (huge in listOf("999999999999999999", "9223372036854775807")) {
            val sleeps = mutableListOf<Long>()
            val interceptor = RetryInterceptor(
                maxRetries = 1,
                maxDelayMillis = 15_000L,
                sleeper = { sleeps.add(it) }
            )
            val req = getRequest()
            val chain = mockChain(req)
            every { chain.proceed(req) } returnsMany listOf(
                response(req, 429, retryAfter = huge),
                response(req, 200)
            )

            val result = interceptor.intercept(chain)

            assertEquals(200, result.code)
            assertEquals("Expected maxDelayMillis sleep for $huge", listOf(15_000L), sleeps)
        }
    }

    @Test
    fun `negative Retry-After falls back to positive exponential backoff instead of 0ms`() {
        val sleeps = mutableListOf<Long>()
        val interceptor = RetryInterceptor(
            maxRetries = 1,
            baseDelayMillis = 1_000L,
            jitterRatio = 0.0,
            sleeper = { sleeps.add(it) }
        )
        assertNull(interceptor.parseRetryAfterMillis("-5"))

        val req = getRequest()
        val chain = mockChain(req)
        every { chain.proceed(req) } returnsMany listOf(
            response(req, 429, retryAfter = "-5"),
            response(req, 200)
        )

        val result = interceptor.intercept(chain)

        assertEquals(200, result.code)
        assertEquals(1, sleeps.size)
        assertTrue("Expected positive backoff delay, got ${sleeps.single()}", sleeps.single() > 0L)
    }

    @Test
    fun `past HTTP-date Retry-After falls back to positive exponential backoff instead of 0ms`() {
        val nowMillis = 1_700_000_000_000L
        val pastMillis = nowMillis - 60_000L
        val pastHttpDate = DateTimeFormatter.RFC_1123_DATE_TIME
            .withZone(ZoneOffset.UTC)
            .format(Instant.ofEpochMilli(pastMillis))

        val sleeps = mutableListOf<Long>()
        val interceptor = RetryInterceptor(
            maxRetries = 1,
            baseDelayMillis = 1_000L,
            jitterRatio = 0.0,
            clockMillis = { nowMillis },
            sleeper = { sleeps.add(it) }
        )
        assertNull(interceptor.parseRetryAfterMillis(pastHttpDate))

        val req = getRequest()
        val chain = mockChain(req)
        every { chain.proceed(req) } returnsMany listOf(
            response(req, 503, retryAfter = pastHttpDate),
            response(req, 200)
        )

        val result = interceptor.intercept(chain)

        assertEquals(200, result.code)
        assertEquals(1, sleeps.size)
        assertTrue("Expected positive backoff delay, got ${sleeps.single()}", sleeps.single() > 0L)
    }
}
