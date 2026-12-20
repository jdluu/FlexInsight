package com.jdluu.flexinsight.ui.screens.dashboard

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.ui.ScaledFlexTestTheme
import com.jdluu.flexinsight.ui.screens.dashboard.parts.LastSessionDeltaCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LastSessionDeltaCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleDelta = LastSessionDelta(
        workoutId = "workout-42",
        workoutTitle = "Upper Body Strength",
        prCount = 2,
        topPrNames = listOf("Bench Press", "Barbell Row"),
        improvedCount = 3,
        stalledLifts = listOf("Overhead Press"),
        underTrainedMuscles = listOf(MuscleGroup.LEGS, MuscleGroup.CORE)
    )

    @Test
    fun lightThemeScaledDisplaysDeltaAndInvokesActions() {
        assertDeltaCardRenderedAndInteractive(darkTheme = false)
    }

    @Test
    fun darkThemeScaledDisplaysDeltaAndInvokesActions() {
        assertDeltaCardRenderedAndInteractive(darkTheme = true)
    }

    @Test
    fun displaysAllMusclesHitWhenNoUnderTrainedMuscles() {
        val balancedDelta = sampleDelta.copy(
            prCount = 1,
            topPrNames = listOf("Deadlift"),
            improvedCount = 1,
            stalledLifts = emptyList(),
            underTrainedMuscles = emptyList()
        )

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                LastSessionDeltaCard(
                    delta = balancedDelta,
                    onOpenWorkoutDetail = {},
                    onAskCoach = {}
                )
            }
        }

        composeRule.onNodeWithText("1 PR").assertIsDisplayed()
        composeRule.onNodeWithText("1 lift up").assertIsDisplayed()
        composeRule.onNodeWithText("All primary muscle groups trained in the last 7 days")
            .assertIsDisplayed()
    }

    private fun assertDeltaCardRenderedAndInteractive(darkTheme: Boolean) {
        var openedWorkoutId: String? = null
        var coachClicks = 0

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = darkTheme, fontScale = 1.3f) {
                LastSessionDeltaCard(
                    delta = sampleDelta,
                    onOpenWorkoutDetail = { openedWorkoutId = it },
                    onAskCoach = { coachClicks++ }
                )
            }
        }

        composeRule.onNodeWithText("Session Delta").assertIsDisplayed()
        composeRule.onNodeWithText("Upper Body Strength").assertIsDisplayed()
        composeRule.onNodeWithText("2 PRs").assertIsDisplayed()
        composeRule.onNodeWithText("3 lifts up").assertIsDisplayed()
        composeRule.onNodeWithText("1 lift down").assertIsDisplayed()
        composeRule.onNodeWithText("PRs: Bench Press, Barbell Row").assertIsDisplayed()
        composeRule.onNodeWithText("Down vs prior: Overhead Press").assertIsDisplayed()
        composeRule.onNodeWithText("0 working sets (7d)").assertIsDisplayed()
        composeRule.onNodeWithText("Legs").assertIsDisplayed()
        composeRule.onNodeWithText("Core").assertIsDisplayed()

        val inspectButton = composeRule.onNodeWithText("Inspect session")
        inspectButton.assertIsDisplayed()
        inspectButton.assertHeightIsAtLeast(48.dp)
        inspectButton.performClick()

        val coachButton = composeRule.onNodeWithText("Ask Coach")
        coachButton.assertIsDisplayed()
        coachButton.assertHeightIsAtLeast(48.dp)
        coachButton.performClick()

        assertEquals("workout-42", openedWorkoutId)
        assertEquals(1, coachClicks)
    }
}
