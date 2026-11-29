package com.jdluu.flexinsight.ui.viewmodel

import app.cash.turbine.test
import com.jdluu.flexinsight.fakes.FakeApiKeyRepository
import com.jdluu.flexinsight.fakes.FakeSyncStatusRepository
import com.jdluu.flexinsight.fakes.FakeUserPreferencesRepository
import com.jdluu.flexinsight.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MainViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val userPreferences = FakeUserPreferencesRepository()
    private val syncStatus = FakeSyncStatusRepository()
    private val apiKeys = FakeApiKeyRepository()

    private fun buildViewModel() = mainDispatcher.track(MainViewModel(userPreferences, apiKeys, syncStatus))

    @Test
    fun `theme and pending sync counts come from storage`() = runTest {
        userPreferences.setTheme("Dark")
        syncStatus.pendingNewWorkoutsFlow.value = 3
        syncStatus.pendingDeletedWorkoutsFlow.value = 1

        buildViewModel().uiState.test {
            val state = awaitItem()
            assertEquals("Dark", state.theme)
            assertEquals(3, state.pendingNewWorkouts)
            assertEquals(1, state.pendingDeletedWorkouts)
        }
    }

    @Test
    fun `announcing a count clears only that count`() = runTest {
        syncStatus.pendingNewWorkoutsFlow.value = 2
        syncStatus.pendingDeletedWorkoutsFlow.value = 4
        val viewModel = buildViewModel()

        viewModel.uiState.test {
            assertEquals(2, awaitItem().pendingNewWorkouts)

            viewModel.onNewWorkoutsAnnounced()
            val afterNew = awaitItem()
            assertEquals(0, afterNew.pendingNewWorkouts)
            assertEquals(4, afterNew.pendingDeletedWorkouts)

            viewModel.onDeletedWorkoutsAnnounced()
            assertEquals(0, awaitItem().pendingDeletedWorkouts)
        }
    }

    @Test
    fun `setup is needed until it is finished and while a key is saved`() = runTest {
        val viewModel = buildViewModel()

        viewModel.uiState.test {
            assertEquals(true, awaitItem().needsOnboarding)

            apiKeys.saveApiKey("hevy-valid-key") // a key alone does not finish setup
            expectNoEvents()

            userPreferences.setOnboardingComplete(true)
            assertEquals(false, awaitItem().needsOnboarding)

            apiKeys.clearApiKey()
            assertEquals(true, awaitItem().needsOnboarding)
        }
    }
}
