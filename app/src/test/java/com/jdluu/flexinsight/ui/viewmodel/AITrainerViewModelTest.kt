package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import com.jdluu.flexinsight.domain.sync.SyncCompleteListener
import com.jdluu.flexinsight.domain.sync.SyncScheduler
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
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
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
        "System Context - Hevy Training Data (synced from Hevy API):\n- Total logged workouts: 7"

    private lateinit var aiClient: FakeAiClient
    private lateinit var contextProvider: FakeContextProvider
    private lateinit var hevySyncSource: HevySyncSource
    private lateinit var apiKeySource: FakeApiKeySource
    private lateinit var syncScheduler: SyncScheduler
    private lateinit var syncListener: SyncCompleteListener

    @Before
    fun setUp() {
        aiClient = FakeAiClient()
        contextProvider = FakeContextProvider(defaultSnapshot())
        apiKeySource = FakeApiKeySource(hasKey = false)
        hevySyncSource = mockk(relaxed = true)
        coEvery { hevySyncSource.syncAll() } returns Result.Error(ApiError.Unknown("offline"))
        syncScheduler = mockk()
        every { syncScheduler.syncNow() } returns Unit
        syncListener = mockk()
        coEvery { syncListener.onSyncComplete() } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    // region Initialization / readiness

    @Test
    fun `ready status prepares model and greets without syncing when api key missing`() = runTest {
        // Snapshot must mirror the no-key state so the greeting prompt takes the
        // "not connected" branch; the shared default fixture has a connected key.
        contextProvider.queued += defaultSnapshot().copy(hasWorkoutData = false, hasApiKey = false, workoutCount = 0)
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertTrue(state.isAiAvailable)
        assertFalse(state.isPreparingModel)
        assertFalse(state.isSyncingHevyData)
        assertEquals(1, state.messages.size)
        val greeting = state.messages.single()
        assertEquals("ai", greeting.sender)
        assertEquals("Hello!", greeting.text)

        val prompt = aiClient.prompts.single()
        assertEquals(AiTask.CHAT, prompt.task)
        assertEquals(systemContextText, prompt.context)
        assertTrue(prompt.text.contains("adding a Hevy API key"))

        coVerify(exactly = 0) { hevySyncSource.syncAll() }
    }

    @Test
    fun `ready status syncs hevy data before greeting when api key present`() = runTest {
        apiKeySource.hasKey = true
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertTrue(state.hasHevyData)
        assertEquals(7, state.hevyWorkoutCount)
        assertFalse(state.isSyncingHevyData)
        assertEquals(1, state.messages.size)

        val prompt = aiClient.prompts.single()
        assertTrue(prompt.text.contains("one specific thing from their recent training"))
    }

    @Test
    fun `prepare failure surfaces error bubble and disables availability`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Downloadable
        aiClient.preparation = listOf(
            AiPreparation.Downloading(0, 100),
            AiPreparation.Failed(ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.NOT_ENOUGH_STORAGE))
        )
        val viewModel = buildViewModel()

        val state = viewModel.uiState.value
        assertFalse(state.isAiAvailable)
        assertFalse(state.isPreparingModel)
        assertEquals("Gemini Nano needs more free storage to download.", state.aiStatusMessage)
        assertEquals("ai", state.messages.single().sender)
        assertEquals(state.aiStatusMessage, state.messages.single().text)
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
        assertEquals(
            "Downloading Gemini Nano 50%. This happens once and can take a few minutes.",
            state.aiStatusMessage
        )
        assertTrue(state.messages.isEmpty())

        aiClient.preparation = listOf(AiPreparation.Downloading(1024, 1024), AiPreparation.Ready)
        val ready = buildViewModel()
        assertTrue(ready.uiState.value.isAiAvailable)
        assertNull(ready.uiState.value.aiStatusMessage)
        assertEquals("Hello!", ready.uiState.value.messages.single().text)
    }

    @Test
    fun `unavailable status disables chat and blocks sending`() = runTest {
        aiClient.featureStatus = AiFeatureStatus.Unavailable
        val viewModel = buildViewModel()

        val initialState = viewModel.uiState.value
        assertFalse(initialState.isAiAvailable)
        assertFalse(initialState.isPreparingModel)
        assertTrue(
            initialState.aiStatusMessage!!.startsWith("On-device AI isn't available on this device.")
        )
        assertEquals(initialState.aiStatusMessage, initialState.messages.single().text)

        viewModel.sendMessage("hi")

        assertEquals(1, viewModel.uiState.value.messages.size)
        assertTrue(aiClient.streamPrompts.isEmpty())
    }

    // endregion

    // region sendMessage streaming

    @Test
    fun `sendMessage streams chunks into assistant reply with system context history`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamChunks = listOf("Bench ", "progress ", "looks great")
        contextProvider.usesLiveForQueries = true

        viewModel.sendMessage("How's my bench?")

        val state = viewModel.uiState.value
        assertEquals(3, state.messages.size)
        assertEquals("user", state.messages[1].sender)
        assertEquals("How's my bench?", state.messages[1].text)
        assertEquals("ai", state.messages[2].sender)
        assertEquals("Bench progress looks great", state.messages[2].text)
        assertFalse(state.isTyping)
        assertNull(state.error)
        assertTrue(state.usesLiveExerciseHistory)
        assertEquals("How's my bench?", contextProvider.queries.last())

        val sent = aiClient.streamPrompts.single()
        assertEquals("How's my bench?", sent.text)
        assertEquals(AiTask.CHAT, sent.task)
        assertEquals(systemContextText, sent.context)
        // Earlier messages only: the question itself is the prompt, not a repeated turn.
        assertEquals(listOf(AiTurn(AiTurn.Role.MODEL, "Hello!")), sent.history)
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
    fun `stream failure sets error state without adding reply`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamChunks = emptyList()
        aiClient.streamFailure = ApiError.OnDeviceAi(ApiError.OnDeviceAi.Reason.BUSY)

        viewModel.sendMessage("hello?")

        val state = viewModel.uiState.value
        assertEquals("On-device AI is busy with another request. Try again in a moment.", state.error)
        assertFalse(state.isTyping)
        assertEquals(2, state.messages.size) // greeting + user message only
    }

    @Test
    fun `stream exception surfaces fallback assistant message`() = runTest {
        val viewModel = buildViewModel()
        aiClient.streamError = IllegalStateException("boom")

        viewModel.sendMessage("hello?")

        val state = viewModel.uiState.value
        assertEquals(3, state.messages.size)
        assertEquals("I'm having trouble thinking right now. Please try again.", state.messages[2].text)
        assertFalse(state.isTyping)
    }

    @Test
    fun `blank messages are ignored`() = runTest {
        val viewModel = buildViewModel()

        viewModel.sendMessage("   ")

        assertEquals(1, viewModel.uiState.value.messages.size)
        assertTrue(aiClient.streamPrompts.isEmpty())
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

        verify(exactly = 1) { syncScheduler.syncNow() }
        coVerify(exactly = 1) { syncListener.onSyncComplete() }
        assertNull(contextProvider.queries.last()) // manual refresh rebuilds context without a query
    }

    @Test
    fun `refreshHevySync skips when api key missing`() = runTest {
        val viewModel = buildViewModel()

        viewModel.refreshHevySync()

        verify(exactly = 0) { syncScheduler.syncNow() }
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

    private fun buildViewModel(): AITrainerViewModel = mainDispatcher.track(
        AITrainerViewModel(
            aiClient = aiClient,
            buildAiContextUseCase = BuildAiContextUseCase(contextProvider),
            hevySyncSource = hevySyncSource,
            apiKeyManager = apiKeySource,
            syncScheduler = syncScheduler,
            syncCompleteListener = syncListener,
            workoutQueryRepository = workoutRepository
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
