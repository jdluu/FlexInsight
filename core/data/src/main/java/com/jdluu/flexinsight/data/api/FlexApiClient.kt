package com.jdluu.flexinsight.data.api

import com.jdluu.flexinsight.data.BuildConfig
import com.jdluu.flexinsight.core.logger.AppLogger
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Factory for creating [FlexApiService] instances with API key auth and retry logic.
 */
@Singleton
class FlexApiClient @Inject constructor() {

    private val baseClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = MAX_REQUESTS
            maxRequestsPerHost = MAX_REQUESTS_PER_HOST
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Creates an OkHttpClient with API key interceptor and retry logic.
     */
    private fun createOkHttpClient(apiKey: String): OkHttpClient {
        val builder = baseClient.newBuilder()
            .addInterceptor(apiKeyInterceptor(apiKey))
            .addInterceptor(RetryInterceptor(maxRetries = 3, baseDelayMillis = 1000L))

        if (BuildConfig.DEBUG) {
            builder.addInterceptor(
                // BASIC: method, URL, status and timing only. Headers would print the API key
                // and bodies would print the user's whole training history to logcat.
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                    redactHeader("api-key")
                }
            )
        }

        return builder.build()
    }

    private fun apiKeyInterceptor(apiKey: String): Interceptor = Interceptor { chain ->
        val request = chain.request().newBuilder()
            .header("api-key", apiKey)
            .header("Content-Type", "application/json")
            .build()

        val response = chain.proceed(request)

        if (!response.isSuccessful) {
            AppLogger.e("API request failed: ${response.code}", tag = TAG)
            AppLogger.e("Request path: ${request.url.encodedPath}", tag = TAG)
            if (response.code == 401) {
                AppLogger.e("Invalid API key - check your API key in settings", tag = TAG)
            }
        }

        response
    }

    /**
     * Creates a Retrofit instance with the provided API key.
     */
    fun createApiService(apiKey: String): FlexApiService {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(createOkHttpClient(apiKey))
            .addConverterFactory(HevyJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(FlexApiService::class.java)
    }

    companion object {
        private const val BASE_URL = "https://api.hevyapp.com/"
        private const val TIMEOUT_SECONDS = 30L
        private const val CALL_TIMEOUT_SECONDS = 90L
        private const val MAX_REQUESTS = 16
        private const val MAX_REQUESTS_PER_HOST = 5
        private const val TAG = "FlexApiClient"
    }
}
