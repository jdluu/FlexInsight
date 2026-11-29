package com.jdluu.flexinsight.ui.viewmodel

import app.cash.turbine.test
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

    private fun buildViewModel() = mainDispatcher.track(MainViewModel(userPreferences, syncStatus))

    @Test
    fun `theme and pending sync counts come from storage`() = runTest {
        userPreferences.setTheme("Dark")
        syncStatus.pendingNewWorkoutsFlow.value = 3
        syncStatus.pendingDeletedWorkoutsFlow.value = 1

        buildViewModel().uiState.test {
            assertEquals(MainUiState(theme = "Dark", pendingNewWorkouts = 3, pendingDeletedWorkouts = 1), awaitItem())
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
}
