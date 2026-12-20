package com.jdluu.flexinsight.data.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.GenerateContentResponse
import com.google.mlkit.genai.prompt.GenerateTypedContentRequest
import com.google.mlkit.genai.prompt.GenerateTypedContentResponse
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TypedCandidate
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.core.dispatchers.TestDispatcherProvider
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
@OptIn(ExperimentalGenAiApi::class)
class GeminiNanoClientTest {

    private lateinit var model: GenerativeModel
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        model = mockk(relaxed = true)
        coEvery { model.checkStatus() } returns FeatureStatus.AVAILABLE
        coEvery { model.getTokenLimit() } returns 4000
        mockkObject(Generation)
        every { Generation.getClient() } returns model
    }

    @After
    fun tearDown() {
        unmockkObject(Generation)
    }

    private fun createClient(dispatcher: kotlinx.coroutines.CoroutineDispatcher): GeminiNanoClient =
        GeminiNanoClient(
            context = context,
            userPreferences = FakeUserPreferencesRepository(),
            dispatcherProvider = TestDispatcherProvider(dispatcher)
        )

    @Test
    fun `generatePlan uses typed request when Feature STRUCTURED_OUTPUT is available and caches features`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = createClient(dispatcher)
        coEvery { model.getAvailableFeatures() } returns listOf(
            Feature.SYSTEM_PROMPT,
            Feature.STRUCTURED_OUTPUT
        )
        val typedRequestSlot = slot<GenerateTypedContentRequest<GeneratedPlan>>()
        val candidate = mockk<TypedCandidate<GeneratedPlan>> {
            every { response } returns GeneratedPlan(
                listOf(GeneratedExercise(exerciseNumber = 1, sets = 3, reps = 8))
            )
            every { finishReason } returns null
        }
        val typedResponse = mockk<GenerateTypedContentResponse<GeneratedPlan>> {
            every { candidates } returns listOf(candidate)
        }
        coEvery { model.generateContent(capture(typedRequestSlot)) } returns typedResponse

        val result = client.generatePlan(AiPrompt(task = AiTask.PLAN, text = "1. Bench Press"))

        assertTrue(result is Result.Success)
        val plan = (result as Result.Success).data
        assertEquals(1, plan.exercises.size)
        assertEquals("1", plan.exercises.first().name)
        assertNotNull(typedRequestSlot.captured.generateContentRequest.systemInstruction)
        coVerify(exactly = 1) { model.getAvailableFeatures() }
    }

    @Test
    fun `generatePlan falls back to plain-text parsing when STRUCTURED_OUTPUT is unavailable`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = createClient(dispatcher)
        coEvery { model.getAvailableFeatures() } returns emptyList()
        val requestSlot = slot<GenerateContentRequest>()
        val candidate = mockk<Candidate> {
            every { text } returns "1. Bench Press - 3 x 8"
        }
        val response = mockk<GenerateContentResponse> {
            every { candidates } returns listOf(candidate)
        }
        coEvery { model.generateContent(capture(requestSlot)) } returns response

        val result = client.generatePlan(AiPrompt(task = AiTask.PLAN, text = "Make a plan"))

        assertTrue(result is Result.Success)
        assertEquals(1, (result as Result.Success).data.exercises.size)
        assertNull(requestSlot.captured.systemInstruction)
        coVerify(exactly = 1) { model.getAvailableFeatures() }
    }

    @Test
    fun `generatePlan falls back cleanly when getAvailableFeatures throws`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = createClient(dispatcher)
        coEvery { model.getAvailableFeatures() } throws IllegalStateException("AICore unavailable")
        val candidate = mockk<Candidate> {
            every { text } returns "1. Squat - 3 x 5"
        }
        val response = mockk<GenerateContentResponse> {
            every { candidates } returns listOf(candidate)
        }
        coEvery { model.generateContent(any<GenerateContentRequest>()) } returns response

        val result = client.generatePlan(AiPrompt(task = AiTask.PLAN, text = "Make a plan"))

        assertTrue(result is Result.Success)
        assertEquals("Squat", (result as Result.Success).data.exercises.first().name)
    }

    @Test
    fun `generate attaches PromptPrefix when context is present`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = createClient(dispatcher)
        coEvery { model.getAvailableFeatures() } returns listOf(Feature.SYSTEM_PROMPT)
        val requestSlot = slot<GenerateContentRequest>()
        val candidate = mockk<Candidate> {
            every { text } returns "Great progress!"
        }
        val response = mockk<GenerateContentResponse> {
            every { candidates } returns listOf(candidate)
        }
        coEvery { model.generateContent(capture(requestSlot)) } returns response

        val result = client.generate(
            AiPrompt(task = AiTask.CHAT, context = "Bench: 3x8 @ 80kg", text = "How am I doing?")
        )

        assertTrue(result is Result.Success)
        assertNotNull(requestSlot.captured.promptPrefix)
        assertNull(requestSlot.captured.systemInstruction)
    }
}
