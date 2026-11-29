package com.jdluu.flexinsight.data.repository

import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.api.FlexApiService
import com.jdluu.flexinsight.data.api.HevyPageSize
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.model.ExerciseTemplateResponse
import com.jdluu.flexinsight.data.model.PaginatedExerciseTemplatesResponse
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.Response

/** The dashboard and the sync both need templates at launch; Hevy should see one download. */
class ExerciseTemplateLoadTest {

    private lateinit var api: FlexApiService
    private lateinit var repository: ExerciseRepositoryImpl
    private val firstPageRequested = CompletableDeferred<Unit>()
    private val releaseFirstPage = CompletableDeferred<Unit>()

    @Before
    fun setUp() {
        api = mockk()
        coEvery { api.getExerciseTemplates(1, HevyPageSize.EXERCISE_TEMPLATES) } coAnswers {
            firstPageRequested.complete(Unit)
            releaseFirstPage.await()
            page(1, template("t1", "Bench Press (Barbell)", "chest"))
        }
        coEvery { api.getExerciseTemplates(2, HevyPageSize.EXERCISE_TEMPLATES) } returns
            page(2, template("t2", "Squat (Barbell)", "quadriceps"))

        repository = ExerciseRepositoryImpl(
            exerciseDao = mockk(relaxed = true),
            apiKeyManager = mockk<ApiKeyManager> { coEvery { getApiKey() } returns "test-key" },
            networkMonitor = mockk<NetworkMonitor> { every { hasNetworkConnection() } returns true },
            apiClient = mockk<FlexApiClient> { every { createApiService(any()) } returns api },
            cacheManager = CacheManager()
        )
    }

    @Test
    fun `concurrent name and muscle lookups share one download of every page`() = runTest {
        val names = async { repository.getExerciseTemplateNameMapping() }
        firstPageRequested.await()
        val muscles = async { repository.getExerciseTemplateMapping() }
        releaseFirstPage.complete(Unit)
        listOf(names, muscles).awaitAll()

        assertEquals(
            mapOf("t1" to "Bench Press (Barbell)", "t2" to "Squat (Barbell)"),
            (names.await() as Result.Success).data
        )
        assertEquals(setOf("t1", "t2"), (muscles.await() as Result.Success).data.keys)
        coVerify(exactly = 1) { api.getExerciseTemplates(1, any()) }
        coVerify(exactly = 1) { api.getExerciseTemplates(2, any()) }
    }

    @Test
    fun `later lookups are served from the cache`() = runTest {
        releaseFirstPage.complete(Unit)

        repository.getExerciseTemplateMapping()
        repository.getExerciseTemplateNameMapping()
        repository.getExerciseTemplateMapping()

        coVerify(exactly = 1) { api.getExerciseTemplates(1, any()) }
    }

    private fun page(number: Int, vararg templates: ExerciseTemplateResponse) =
        Response.success(PaginatedExerciseTemplatesResponse(number, pageCount = 2, templates.toList()))

    private fun template(id: String, title: String, muscle: String) =
        ExerciseTemplateResponse(id = id, title = title, muscleGroup = muscle)
}
