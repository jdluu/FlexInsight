package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.fakes.FakeSyncStatusRepository
import com.jdluu.flexinsight.domain.ai.AiPrompt
import com.jdluu.flexinsight.domain.ai.FlexAIClient
import com.jdluu.flexinsight.ui.screens.aitrainer.parts.ChatMessage
import com.jdluu.flexinsight.ui.common.UiText
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.fakes.TestDefaults
import com.jdluu.flexinsight.fakes.ScriptableWorkoutRepository
import app.cash.turbine.test
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiContextProvider
import com.jdluu.flexinsight.domain.ai.AiContextSnapshot
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.domain.ai.AiPreparation
import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.domain.ai.AiTurn
import com.jdluu.flexinsight.domain.usecase.BuildAiContextUseCase
import com.jdluu.flexinsight.fakes.FakeAiClient
import com.jdluu.flexinsight.TestApplication
import com.jdluu.flexinsight.testing.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = TestApplication::class)
class AITrainerViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val systemContextText =
        "- Total logged workouts: 7"

    private lateinit var aiClient: FakeAiClient
    private lateinit var contextProvider: FakeContextProvider
    private lateinit var hevySyncSource: HevySyncSource
    private lateinit var apiKeySource: FakeApiKeySource
    private lateinit var syncListener: SyncCompleteListener

    @Before
    fun setUp() {
        aiClient = FakeAiClient()
        contextProvider = FakeContextProvider(defaultSnapshot())
        apiKeySource = FakeApiKeySource(hasKey = false)
        hevySyncSource = mockk(relaxed = true)
        coEvery { hevySyncSource.syncAll() } returns Result.Error(ApiError.Unknown("offline"))
        syncListener = mockk()
        coEvery { syncListener.onSyncComplete() } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    // region Initialization / readiness

    @Test
    fun `ready model greets without syncing when the api key is missing`() = runTest {
        contextProvider.queued += defaultSnapshot().copy(hasWorkoutData = false, hasApiKey = false, workoutCount = 0)
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertTrue(state.isAiAvailable)
        assertFalse(state.isPreparingModel)
        assertFalse(state.isSyncingHevyData)
        assertNull(state.notice)
        assertEquals(listOf(ChatMessage(ChatMessage.SENDER_AI, "Hello!", state.messages.single().id)), state.messages)

        val prompt = aiClient.prompts.single()
        assertEquals(AiTask.CHAT, prompt.task)
        assertEquals(systemContextText, prompt.context)
        assertTrue(prompt.text.contains("adding a Hevy API key"))

        coVerify(exactly = 0) { hevySyncSource.syncAll() }
    }

    @Test
    fun `ready model syncs hevy before greeting when an api key is present`() = runTest {
        apiKeySource.hasKey = true
        aiClient.modelName = "nano-v3"
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertTrue(state.hasHevyData)
        assertEquals(7, state.hevyWorkoutCount)
        assertFalse(state.isSyncingHevyData)
        assertEquals("nano-v3", state.modelName)
        assertEquals(1, state.messages.size)
        coVerify(exactly = 1) { hevySyncSource.syncAll() }
        assertTrue(aiClient.prompts.single().text.contains("name their latest session"))
    }

    @Test
    fun `a recent sync is reused, so the greeting does not wait on Hevy`() = runTest {
        apiKeySource.hasKey = true
        syncStatus.lastSyncAtFlow.value = System.currentTimeMillis() - 60_000

        val viewModel = buildViewModel()

        coVerify(exactly = 0) { hevySyncSource.syncAll() }
        assertEquals(1, viewModel.uiState.value.messages.size)
    }

    @Test
    fun `failed preparation explains why and adds no chat message`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Downloadable
        aiClient.preparation = listOf(
            AiPreparation.Downloading(0, 100),
            AiPreparation.Failed(ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.NOT_ENOUGH_STORAGE))
        )
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertFalse(state.isAiAvailable)
        assertFalse(state.isPreparingModel)
        assertNull(state.downloadProgress)
        assertEquals(UiText.Resource(R.string.coach_error_storage), state.notice)
        assertTrue(state.messages.isEmpty())
        assertTrue(aiClient.prompts.isEmpty())
    }

    @Test
    fun `download progress is shown until the model is ready, then the coach greets`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Downloadable
        aiClient.preparation = listOf(AiPreparation.Downloading(512, 1024))
        val downloading = buildViewModel()

        val state = downloading.uiState.value
        assertFalse(state.isAiAvailable)
        assertTrue(state.isPreparingModel)
        assertEquals(0.5f, state.downloadProgress)
        assertEquals(UiText.Resource(R.string.coach_downloading_percent, listOf(50)), state.notice)
        assertTrue(state.messages.isEmpty())

        aiClient.preparation = listOf(AiPreparation.Downloading(1024, 1024), AiPreparation.Ready)
        val ready = buildViewModel()
        assertTrue(ready.uiState.value.isAiAvailable)
        assertNull(ready.uiState.value.notice)
        assertNull(ready.uiState.value.downloadProgress)
        assertEquals("Hello!", ready.uiState.value.messages.single().text)
    }

    @Test
    fun `download of unknown size shows a notice without a percentage`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Downloadable
        aiClient.preparation = listOf(AiPreparation.Downloading(10, null))
        val state = buildViewModel().uiState.value

        assertNull(state.downloadProgress)
        assertEquals(UiText.Resource(R.string.coach_downloading), state.notice)
    }

    @Test
    fun `unsupported phone disables chat and blocks sending`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Unavailable
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertFalse(state.isAiAvailable)
        assertFalse(state.isPreparingModel)
        assertEquals(UiText.Resource(R.string.coach_unavailable), state.notice)
        assertTrue(state.messages.isEmpty())
        assertEquals(0, aiClient.prepareCalls)

        viewModel.sendMessage("hi")

        assertTrue(viewModel.uiState.value.messages.isEmpty())
        assertTrue(aiClient.streamPrompts.isEmpty())
    }

    @Test
    fun `a failed greeting shows an error instead of a canned message`() = runTest {
        aiClient.generateResponseResult = Result.Error(ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.QUOTA_EXCEEDED))
        val state = buildViewModel().uiState.value

        assertTrue(state.messages.isEmpty())
        assertEquals(UiText.Resource(R.string.coach_error_quota), state.error)
        assertFalse(state.isTyping)
    }

    @Test
    fun `the greeting opens the chat even when a question was sent while it was written`() = runTest {
        val greeting = CompletableDeferred<Result<String>>()
        val gatedClient = object : FlexAIClient by aiClient {
            override suspend fun generate(prompt: AiPrompt): Result<String> = greeting.await()
        }
        val viewModel = buildViewModel(client = gatedClient)
        aiClient.streamChunks = listOf("Five.")

        viewModel.sendMessage("How many sessions this week?")
        greeting.complete(Result.Success("Hi Athlete."))

        assertEquals(
            listOf("Hi Athlete.", "How many sessions this week?", "Five."),
            viewModel.uiState.value.messages.map { it.text }
        )
    }

    // endregion

    // region sendMessage streaming

    @Test
    fun `sendMessage streams chunks into the reply with training data as context`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamChunks = listOf("Bench ", "progress ", "looks great")
        contextProvider.usesLiveForQueries = true

        viewModel.sendMessage("How's my bench?")

        val state = viewModel.uiState.value
        assertEquals(listOf("Hello!", "How's my bench?", "Bench progress looks great"), state.messages.map { it.text })
        assertTrue(state.messages[1].isUser)
        assertFalse(state.isTyping)
        assertNull(state.error)
        assertTrue(state.usesLiveExerciseHistory)
        assertEquals("How's my bench?", contextProvider.queries.last())

        val sent = aiClient.streamPrompts.single()
        assertEquals(AiTask.CHAT, sent.task)
        assertEquals(systemContextText, sent.context)
        // Earlier messages only: the question itself is the prompt, not a repeated turn.
        assertEquals(listOf(AiTurn(AiTurn.Role.MODEL, "Hello!")), sent.history)
    }

    @Test
    fun `live history for the question goes with the question, not the cached context`() = runTest {
        val viewModel = buildViewModel()
        contextProvider.queued += defaultSnapshot().copy(questionContext = "Bench Press: 2026-11-20 best set 100 kg x 5")

        viewModel.sendMessage("How's my bench?")

        val sent = aiClient.streamPrompts.single()
        assertEquals(systemContextText, sent.context)
        assertEquals("How's my bench?\n\nBench Press: 2026-11-20 best set 100 kg x 5", sent.text)
    }

    @Test
    fun `follow-up questions carry the conversation so far as turns`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamChunks = listOf("Legs are at 34%.")
        viewModel.sendMessage("How's my recovery?")
        aiClient.streamChunks = listOf("Skip legs today.")
        viewModel.sendMessage("Should I train them today?")

        assertEquals(
            listOf(
                AiTurn(AiTurn.Role.MODEL, "Hello!"),
                AiTurn(AiTurn.Role.USER, "How's my recovery?"),
                AiTurn(AiTurn.Role.MODEL, "Legs are at 34%.")
            ),
            aiClient.streamPrompts.last().history
        )
    }

    @Test
    fun `stream failure sets error state without adding a reply`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamChunks = emptyList()
        aiClient.streamFailure = ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.BUSY)

        viewModel.sendMessage("hello?")

        val state = viewModel.uiState.value
        assertEquals(UiText.Resource(R.string.coach_error_busy), state.error)
        assertFalse(state.isTyping)
        assertEquals(2, state.messages.size) // greeting + user message only
    }

    @Test
    fun `unexpected stream exception shows the generic error`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamError = IllegalStateException("boom")

        viewModel.sendMessage("hello?")

        val state = viewModel.uiState.value
        assertEquals(2, state.messages.size)
        assertEquals(UiText.Resource(R.string.coach_error_failed), state.error)
        assertFalse(state.isTyping)
    }

    @Test
    fun `sending again clears the previous error`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamError = IllegalStateException("boom")
        viewModel.sendMessage("hello?")
        aiClient.streamError = null

        viewModel.sendMessage("again")

        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun `blank messages are ignored`() = runTest {
        val viewModel = buildViewModel()

        viewModel.sendMessage("   ")

        assertEquals(1, viewModel.uiState.value.messages.size)
        assertTrue(aiClient.streamPrompts.isEmpty())
    }

    @Test
    fun `concurrent sendMessage is ignored while isTyping is true`() = runTest {
        val streamGate = CompletableDeferred<Unit>()
        val gatedClient = object : FlexAIClient by aiClient {
            override fun generateStream(prompt: AiPrompt) = kotlinx.coroutines.flow.flow {
                aiClient.streamPrompts += prompt
                streamGate.await()
                emit("First reply")
            }
        }
        val viewModel = buildViewModel(client = gatedClient)

        viewModel.sendMessage("First question")
        assertTrue(viewModel.uiState.value.isTyping)

        viewModel.sendMessage("Concurrent second question")
        streamGate.complete(Unit)

        val messages = viewModel.uiState.value.messages
        assertFalse(messages.any { it.text == "Concurrent second question" })
        assertEquals(1, aiClient.streamPrompts.size)
    }

    @Test
    fun `oversized sendMessage is bounded or rejected`() = runTest {
        val viewModel = buildViewModel()
        val oversized = "x".repeat(5_000)

        viewModel.sendMessage(oversized)

        val userMessages = viewModel.uiState.value.messages.filter { it.isUser }
        assertTrue(userMessages.all { it.text.length <= 2_000 })
        assertTrue(aiClient.streamPrompts.none { it.text.contains("x".repeat(2_001)) })
    }

    @Test
    fun `retained in-memory chat history is bounded`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamChunks = listOf("ok")

        repeat(120) { index ->
            viewModel.sendMessage("Question $index")
        }

        assertTrue(
            "Expected bounded message history <= 100, got ${viewModel.uiState.value.messages.size}",
            viewModel.uiState.value.messages.size <= 100
        )
    }

    // endregion

    // region refreshHevySync (Turbine state emissions)

    @Test
    fun `refreshHevySync emits syncing then settled state and notifies listener`() = runTest {
        val viewModel = buildViewModel()
        apiKeySource.hasKey = true
        contextProvider.queued += defaultSnapshot().copy(workoutCount = 9)

        val gate = CompletableDeferred<Unit>()
        coEvery { hevySyncSource.syncAll() } coAnswers { gate.await(); Result.Success(Unit) }

        viewModel.refreshHevySync()

        viewModel.uiState.test {
            val syncing = awaitItem()
            assertTrue(syncing.isSyncingHevyData)

            gate.complete(Unit)
            val settled = awaitItem()
            assertFalse(settled.isSyncingHevyData)
            assertEquals(9, settled.hevyWorkoutCount)
            assertTrue(settled.hasHevyData)
        }

        coVerify(exactly = 1) { hevySyncSource.syncAll() }
        coVerify(exactly = 1) { syncListener.onSyncComplete() }
        assertNull(contextProvider.queries.last()) // manual refresh rebuilds context without a query
    }

    @Test
    fun `refreshHevySync skips when api key missing`() = runTest {
        val viewModel = buildViewModel()

        viewModel.refreshHevySync()

        coVerify(exactly = 0) { hevySyncSource.syncAll() }
    }

    // endregion

    // region Fixtures

    private fun defaultSnapshot() = AiContextSnapshot(
        text = systemContextText,
        hasWorkoutData = true,
        hasApiKey = true,
        workoutCount = 7,
        usesLiveExerciseHistory = false
    )

    private val workoutRepository = ScriptableWorkoutRepository()
    private val syncStatus = FakeSyncStatusRepository()

    private fun buildViewModel(client: FlexAIClient = aiClient): AITrainerViewModel = mainDispatcher.track(
        AITrainerViewModel(
            aiClient = client,
            buildAiContextUseCase = BuildAiContextUseCase(contextProvider),
            hevySyncSource = hevySyncSource,
            apiKeyManager = apiKeySource,
            syncCompleteListener = syncListener,
            workoutQueryRepository = workoutRepository,
            syncStatusRepository = syncStatus
        )
    )

    @Test
    fun `header shows synced workout count even when the phone cannot run the model`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Unavailable
        workoutRepository.workouts = List(3) { TestDefaults.workout("w$it", startTime = it.toLong()) }
        val viewModel = buildViewModel()
        testScheduler.advanceUntilIdle()

        assertEquals(3, viewModel.uiState.value.hevyWorkoutCount)
        assertTrue(viewModel.uiState.value.hasHevyData)
    }

    private class FakeApiKeySource(var hasKey: Boolean) : ApiKeyStatusSource {
        override suspend fun hasApiKey(): Boolean = hasKey
    }

    /** Returns queued snapshots in order, then repeats [base]; flags live history for real queries. */
    private class FakeContextProvider(
        private val base: AiContextSnapshot
    ) : AiContextProvider {
        val queries = mutableListOf<String?>()
        val queued = ArrayDeque<AiContextSnapshot>()
        var usesLiveForQueries = false

        override suspend fun buildContext(userQuery: String?): AiContextSnapshot {
            queries += userQuery
            val next = queued.removeFirstOrNull() ?: base
            return next.copy(usesLiveExerciseHistory = userQuery != null && usesLiveForQueries)
        }
    }

    // endregion
}
