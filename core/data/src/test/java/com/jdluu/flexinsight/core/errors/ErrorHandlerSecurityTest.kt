package com.jdluu.flexinsight.core.errors

import com.jdluu.flexinsight.TestApplication
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException

/**
 * Security regression tests ensuring [ErrorHandler] never leaks raw exception messages
 * or unhandled HTTP reason phrases into user-facing [ApiError.Unknown.errorMessage].
 *
 * Runs in `:core:data` under Robolectric because [ErrorHandler] logs via [AppLogger],
 * which calls `android.util.Log` in debug builds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class ErrorHandlerSecurityTest {

    @Test
    fun `handleError does not expose raw throwable message in ApiError Unknown`() {
        val rawException = RuntimeException("secret-sql-table / internal stack")

        val error = ErrorHandler.handleError(rawException)

        assertTrue(error is ApiError.Unknown)
        val unknown = error as ApiError.Unknown
        assertTrue(unknown.errorMessage.isNotBlank())
        assertFalse(unknown.errorMessage.contains("secret-sql-table"))
        assertFalse(unknown.errorMessage.contains("internal stack"))
        assertFalse(unknown.message.contains("secret-sql-table"))
        assertSame(rawException, unknown.errorCause)
        assertSame(rawException, unknown.cause)
    }

    @Test
    fun `handleError does not expose raw IllegalStateException message in ApiError Unknown`() {
        val rawException = IllegalStateException("secret-sql-table: constraint violation at row 42")

        val error = ErrorHandler.handleError(rawException)

        assertTrue(error is ApiError.Unknown)
        val unknown = error as ApiError.Unknown
        assertTrue(unknown.errorMessage.isNotBlank())
        assertFalse(unknown.errorMessage.contains("secret-sql-table"))
        assertFalse(unknown.errorMessage.contains("constraint violation"))
        assertSame(rawException, unknown.errorCause)
    }

    @Test
    fun `handleHttpException for unhandled status code 600 does not expose raw HTTP reason phrase`() {
        val rawResponse = Response.Builder()
            .code(600)
            .message("Custom Error / secret-gateway-node")
            .protocol(Protocol.HTTP_1_1)
            .request(Request.Builder().url("https://api.hevyapp.com/v1/workouts").build())
            .build()
        val retrofitResponse = retrofit2.Response.error<Any>(
            "".toResponseBody("application/json".toMediaType()),
            rawResponse
        )
        val httpException = HttpException(retrofitResponse)

        val error = ErrorHandler.handleHttpException(httpException)

        assertTrue(error is ApiError.Unknown)
        val unknown = error as ApiError.Unknown
        assertTrue(unknown.errorMessage.isNotBlank())
        assertFalse(unknown.errorMessage.contains("Custom Error"))
        assertFalse(unknown.errorMessage.contains("secret-gateway-node"))
        assertEquals(httpException, unknown.errorCause)
    }

    @Test
    fun `handleHttpException for 418 returns ClientError Other without exposing raw reason phrase`() {
        val rawResponse = Response.Builder()
            .code(418)
            .message("I'm a teapot / secret-gateway-node")
            .protocol(Protocol.HTTP_1_1)
            .request(Request.Builder().url("https://api.hevyapp.com/v1/workouts").build())
            .build()
        val retrofitResponse = retrofit2.Response.error<Any>(
            "".toResponseBody("application/json".toMediaType()),
            rawResponse
        )
        val httpException = HttpException(retrofitResponse)

        val error = ErrorHandler.handleHttpException(httpException)

        assertEquals(ApiError.ClientError.Other(418), error)
        assertFalse(error.message.contains("teapot"))
        assertFalse(error.message.contains("secret-gateway-node"))
    }
}
