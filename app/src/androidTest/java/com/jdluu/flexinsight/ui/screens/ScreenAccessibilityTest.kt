package com.jdluu.flexinsight.ui.screens

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.core.dispatchers.DefaultDispatcherProvider
import com.jdluu.flexinsight.domain.usecase.CalculateTrainingLoadUseCase
import com.jdluu.flexinsight.domain.usecase.DetectDeloadUseCase
import com.jdluu.flexinsight.domain.usecase.GetMuscleRecoveryUseCase
import com.jdluu.flexinsight.ui.FakeTestAiClient
import com.jdluu.flexinsight.ui.FakeTestHealthConnectDataSource
import com.jdluu.flexinsight.ui.FakeTestStatsQueryRepository
import com.jdluu.flexinsight.ui.FakeTestUserPreferencesRepository
import com.jdluu.flexinsight.ui.FakeTestWorkoutQueryRepository
import com.jdluu.flexinsight.ui.ScaledFlexTestTheme
import com.jdluu.flexinsight.ui.common.UiError
import com.jdluu.flexinsight.ui.components.EmptyStateIllustration
import com.jdluu.flexinsight.ui.components.ErrorBanner
import com.jdluu.flexinsight.ui.components.FlexBottomNavigation
import com.jdluu.flexinsight.ui.navigation.Route
import com.jdluu.flexinsight.ui.screens.dashboard.parts.DashboardHeader
import com.jdluu.flexinsight.ui.viewmodel.RecoveryViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ScreenAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun recoveryMoodCheckInCardVisibleAndReadableInDarkThemeAtLargeFontScale() {
        val statsRepo = FakeTestStatsQueryRepository()
        val healthSource = FakeTestHealthConnectDataSource()
        val viewModel = RecoveryViewModel(
            getMuscleRecoveryUseCase = GetMuscleRecoveryUseCase(statsRepo),
            workoutQueryRepository = FakeTestWorkoutQueryRepository(workoutCount = 4),
            calculateTrainingLoadUseCase = CalculateTrainingLoadUseCase(statsRepo, healthSource),
            detectDeloadUseCase = DetectDeloadUseCase(statsRepo, healthSource),
            healthConnectRepository = healthSource,
            userPreferences = FakeTestUserPreferencesRepository(),
            aiClient = FakeTestAiClient(),
            dispatcherProvider = DefaultDispatcherProvider()
        )

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                RecoveryScreen(viewModel = viewModel)
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Readiness Check-In"))

        composeRule.onNodeWithText("Readiness Check-In").assertIsDisplayed()
        composeRule.onNodeWithText("How do you feel today?").assertIsDisplayed()
        composeRule.onNodeWithText("7.5 / 10").assertIsDisplayed()
        composeRule.onNodeWithText("Drained").assertIsDisplayed()
        composeRule.onNodeWithText("Unstoppable").assertIsDisplayed()
    }

    @Test
    fun dashboardHeaderMeetsTouchTargetsInDarkThemeAtLargeFontScale() {
        var syncClicks = 0
        var rackClicks = 0
        var settingsClicks = 0

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                DashboardHeader(
                    userName = "Alex",
                    lastSyncAt = null,
                    isSyncing = false,
                    onSyncClick = { syncClicks++ },
                    onProfileClick = { settingsClicks++ },
                    onOpenPlateRack = { rackClicks++ }
                )
            }
        }

        composeRule.onNodeWithText("Today").assertIsDisplayed()
        composeRule.onNodeWithText("Alex", substring = true).assertIsDisplayed()

        val syncTarget = composeRule.onNodeWithText("Sync now")
        syncTarget.assertIsDisplayed()
        syncTarget.assertHeightIsAtLeast(48.dp)
        syncTarget.assertWidthIsAtLeast(48.dp)
        syncTarget.performClick()

        val rackTarget = composeRule.onNodeWithContentDescription("Plate calculator and rest timer")
        rackTarget.assertIsDisplayed()
        rackTarget.assertHeightIsAtLeast(48.dp)
        rackTarget.assertWidthIsAtLeast(48.dp)
        rackTarget.performClick()

        val settingsTarget = composeRule.onNodeWithContentDescription("Settings")
        settingsTarget.assertIsDisplayed()
        settingsTarget.assertHeightIsAtLeast(48.dp)
        settingsTarget.assertWidthIsAtLeast(48.dp)
        settingsTarget.performClick()

        assertEquals(1, syncClicks)
        assertEquals(1, rackClicks)
        assertEquals(1, settingsClicks)
    }

    @Test
    fun errorBannerMeetsTouchTargetsInDarkThemeAtLargeFontScale() {
        var retried = false
        var dismissed = false

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                ErrorBanner(
                    error = UiError.Network("Unable to reach Hevy servers"),
                    onRetry = { retried = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("Network Error").assertIsDisplayed()
        composeRule.onNodeWithText("Unable to reach Hevy servers").assertIsDisplayed()

        val retryButton = composeRule.onNodeWithText("Retry")
        retryButton.assertIsDisplayed()
        retryButton.assertHeightIsAtLeast(48.dp)
        retryButton.performClick()

        val closeButton = composeRule.onNodeWithContentDescription("Close")
        closeButton.assertIsDisplayed()
        closeButton.assertHeightIsAtLeast(48.dp)
        closeButton.assertWidthIsAtLeast(48.dp)
        closeButton.performClick()

        assertTrue(retried)
        assertTrue(dismissed)
    }

    @Test
    fun emptyStateIllustrationVisibleAndActionMeetsTouchTargetInDarkThemeAtLargeFontScale() {
        var actionClicks = 0

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                EmptyStateIllustration(
                    icon = Icons.Outlined.FitnessCenter,
                    title = "No Workouts Yet",
                    description = "Sync your Hevy account to analyze recent training sessions.",
                    action = {
                        Button(
                            onClick = { actionClicks++ },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Sync Now")
                        }
                    }
                )
            }
        }

        composeRule.onNodeWithText("No Workouts Yet").assertIsDisplayed()
        composeRule.onNodeWithText("Sync your Hevy account to analyze recent training sessions.")
            .assertIsDisplayed()

        val actionButton = composeRule.onNodeWithText("Sync Now")
        actionButton.assertIsDisplayed()
        actionButton.assertHeightIsAtLeast(48.dp)
        actionButton.performClick()

        assertEquals(1, actionClicks)
    }

    @Test
    fun flexBottomNavigationTabsMeetTouchTargetsInDarkThemeAtLargeFontScale() {
        val clickedTabs = mutableListOf<Route>()

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                FlexBottomNavigation(
                    currentTab = Route.Dashboard,
                    onNavigate = { clickedTabs += it }
                )
            }
        }

        listOf("Today", "History", "Planner", "Coach").forEach { label ->
            val tab = composeRule.onNodeWithText(label)
            tab.assertIsDisplayed()
            tab.assertHeightIsAtLeast(48.dp)
            tab.performClick()
        }

        assertEquals(
            listOf(Route.Dashboard, Route.History, Route.Planner, Route.AITrainer),
            clickedTabs
        )
    }
}
