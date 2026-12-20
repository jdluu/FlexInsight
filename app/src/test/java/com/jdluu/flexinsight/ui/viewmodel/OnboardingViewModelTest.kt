package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiFeatureStatus
import com.jdluu.flexinsight.fakes.FakeAiClient
import com.jdluu.flexinsight.fakes.FakeApiKeyRepository
import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import com.jdluu.flexinsight.fakes.RecordingSyncCompleteListener
import com.jdluu.flexinsight.fakes.ScriptableHevySyncSource
import com.jdluu.flexinsight.fakes.ScriptableWorkoutRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import com.jdluu.flexinsight.fakes.healthConnectRepositoryStub
import com.jdluu.flexinsight.testing.MainDispatcherRule
import io.mockk.every
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OnboardingViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val preferences = FakeUserPreferencesRepository()
    private val apiKeys = FakeApiKeyRepository()
    private val syncSource = ScriptableHevySyncSource()
    private val syncListener = RecordingSyncCompleteListener()
    private val workouts = ScriptableWorkoutRepository()
    private val aiClient = FakeAiClient()
    private val healthConnect = healthConnectRepositoryStub(sdkAvailable = true).also {
        every { it.readPermissions } returns setOf("read-sleep", "read-heart-rate")
    }

    private fun buildViewModel() = mainDispatcher.track(
        OnboardingViewModel(
            userPreferences = preferences,
            apiKeyRepository = apiKeys,
            hevySyncSource = syncSource,
            syncCompleteListener = syncListener,
            workoutQueryRepository = workouts,
            healthConnect = healthConnect,
            aiClient = aiClient
        )
    )

    @Test
    fun `a short key cannot be saved and a valid one moves to the sync step`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onApiKeyChange("short")
        viewModel.saveApiKey()
        assertFalse(viewModel.uiState.value.apiKeyLooksValid)
        assertTrue(apiKeys.savedKeys.isEmpty())

        viewModel.onApiKeyChange("  hevy-valid-key  ")
        viewModel.saveApiKey()

        assertEquals(listOf("hevy-valid-key"), apiKeys.savedKeys)
        assertEquals(OnboardingStep.SYNC, viewModel.uiState.value.step)
        assertEquals(OnboardingStep.SYNC.ordinal, preferences.onboardingStep.value)
    }

    @Test
    fun `setup forces api key step when no key exists even if prefs say later step`() = runTest {
        preferences.setOnboardingStep(OnboardingStep.HEALTH.ordinal)
        assertEquals(OnboardingStep.API_KEY, buildViewModel().uiState.value.step)
    }

    @Test
    fun `setup resumes where it stopped, skipping the key step when a key exists`() = runTest {
        apiKeys.saveApiKey("hevy-valid-key")
        preferences.setOnboardingStep(OnboardingStep.HEALTH.ordinal)
        assertEquals(OnboardingStep.HEALTH, buildViewModel().uiState.value.step)

        preferences.setOnboardingStep(0)
        assertEquals(OnboardingStep.SYNC, buildViewModel().uiState.value.step)
    }

    @Test
    fun `the sync step reports how many workouts arrived`() = runTest {
        workouts.workouts = listOf(TestDefaults.workout("w1"), TestDefaults.workout("w2"))
        val viewModel = buildViewModel()

        viewModel.sync()

        assertEquals(OnboardingSyncResult.Synced(2), viewModel.uiState.value.syncResult)
        assertEquals(1, syncListener.calls)
        assertFalse(viewModel.uiState.value.isSyncing)
    }

    @Test
    fun `a failed sync says so and does not notify the sync listener`() = runTest {
        syncSource.syncResult = Result.Error(ApiError.NetworkError.NoConnection)
        val viewModel = buildViewModel()

        viewModel.sync()

        assertTrue(viewModel.uiState.value.syncResult is OnboardingSyncResult.Failed)
        assertEquals(0, syncListener.calls)
    }

    @Test
    fun `health connect turns on only when read access was granted`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onHealthPermissionsResult(setOf("read-sleep"))
        assertFalse(preferences.healthConnectEnabledFlow.value)
        assertEquals(OnboardingStep.AI, viewModel.uiState.value.step)

        viewModel.onHealthPermissionsResult(setOf("read-sleep", "read-heart-rate", "write-exercise"))
        assertTrue(preferences.healthConnectEnabledFlow.value)
    }

    @Test
    fun `finish without api key forces api key step instead of completing`() = runTest {
        val viewModel = buildViewModel()

        viewModel.finish()

        assertEquals(OnboardingStep.API_KEY, viewModel.uiState.value.step)
        assertFalse(viewModel.uiState.value.isComplete)
        assertFalse(preferences.onboardingCompleteFlow.value)
    }

    @Test
    fun `the ai check reports what the device says, and finishing completes setup`() = runTest {
        apiKeys.saveApiKey("hevy-valid-key")
        aiClient.featureStatus = AiFeatureStatus.Unavailable
        val viewModel = buildViewModel()

        viewModel.checkAiStatus()
        viewModel.finish()

        assertEquals(AiFeatureStatus.Unavailable, viewModel.uiState.value.aiStatus)
        assertTrue(viewModel.uiState.value.isComplete)
        assertTrue(preferences.onboardingCompleteFlow.value)
    }
}
