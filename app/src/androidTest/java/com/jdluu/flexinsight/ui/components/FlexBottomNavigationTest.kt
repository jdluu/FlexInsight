package com.jdluu.flexinsight.ui.components

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jdluu.flexinsight.ui.navigation.Route
import com.jdluu.flexinsight.ui.theme.FlexInsightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FlexBottomNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysAllPrimaryDestinationsAndMarksCurrentRouteSelected() {
        composeRule.setContent {
            FlexInsightTheme {
                FlexBottomNavigation(
                    currentTab = Route.History,
                    onNavigate = {}
                )
            }
        }

        composeRule.onNodeWithText("Today").assertIsNotSelected()
        composeRule.onNodeWithText("History").assertIsSelected()
        composeRule.onNodeWithText("Planner").assertIsNotSelected()
        composeRule.onNodeWithText("Coach").assertIsNotSelected()
    }

    @Test
    fun clickingTabInvokesOnNavigateWithMatchingRoute() {
        val navigatedRoutes = mutableListOf<Route>()
        composeRule.setContent {
            FlexInsightTheme {
                FlexBottomNavigation(
                    currentTab = Route.Dashboard,
                    onNavigate = { navigatedRoutes += it }
                )
            }
        }

        composeRule.onNodeWithText("History").performClick()
        composeRule.onNodeWithText("Planner").performClick()
        composeRule.onNodeWithText("Coach").performClick()
        composeRule.onNodeWithText("Today").performClick()

        assertEquals(
            listOf(
                Route.History,
                Route.Planner,
                Route.AITrainer,
                Route.Dashboard
            ),
            navigatedRoutes
        )
    }
}
