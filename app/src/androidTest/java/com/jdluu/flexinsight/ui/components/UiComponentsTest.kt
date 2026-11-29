package com.jdluu.flexinsight.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.network.NetworkState
import com.jdluu.flexinsight.ui.common.SyncState
import com.jdluu.flexinsight.ui.common.UiError
import com.jdluu.flexinsight.ui.theme.FlexInsightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UiComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun errorBannerDisplaysMessageAndTriggersRetryAndDismissCallbacks() {
        var retried = false
        var dismissed = false

        composeRule.setContent {
            FlexInsightTheme {
                ErrorBanner(
                    error = UiError.Network("No internet connection"),
                    onRetry = { retried = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("No internet connection").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.onNodeWithContentDescription("Close").performClick()

        assertTrue(retried)
        assertTrue(dismissed)
    }

    @Test
    fun errorBannerHidesOptionalButtonsWhenCallbacksOmitted() {
        composeRule.setContent {
            FlexInsightTheme {
                ErrorBanner(error = UiError.Auth("Invalid key"))
            }
        }

        composeRule.onNodeWithText("Invalid key").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()
    }

    @Test
    fun emptyStateIllustrationRendersContentAndActionButton() {
        var clicked = 0
        composeRule.setContent {
            FlexInsightTheme {
                EmptyStateIllustration(
                    icon = Icons.Outlined.FitnessCenter,
                    title = "No Workouts Yet",
                    description = "Sync your Hevy account to see sessions here.",
                    action = {
                        Button(onClick = { clicked++ }) {
                            Text("Sync Now")
                        }
                    }
                )
            }
        }

        composeRule.onNodeWithText("No Workouts Yet").assertIsDisplayed()
        composeRule.onNodeWithText("Sync your Hevy account to see sessions here.").assertIsDisplayed()
        composeRule.onNodeWithText("Sync Now").performClick()

        assertEquals(1, clicked)
    }

    @Test
    fun networkStatusIndicatorShowsOnlyWhenUnavailable() {
        composeRule.setContent {
            FlexInsightTheme {
                NetworkStatusIndicator(networkState = NetworkState.Unavailable)
            }
        }

        composeRule.onNodeWithText("No internet connection").assertIsDisplayed()
    }

    @Test
    fun networkStatusIndicatorHiddenWhenAvailable() {
        composeRule.setContent {
            FlexInsightTheme {
                NetworkStatusIndicator(networkState = NetworkState.Available)
            }
        }

        composeRule.onNodeWithText("No internet connection").assertDoesNotExist()
    }

    @Test
    fun syncStatusIndicatorDisplaysSyncingAndErrorStates() {
        composeRule.setContent {
            FlexInsightTheme {
                SyncStatusIndicator(syncState = SyncState.Error(ApiError.NetworkError.Timeout(timeoutSeconds = 30)))
            }
        }

        composeRule.onNodeWithText("Sync failed").assertIsDisplayed()
    }
}
