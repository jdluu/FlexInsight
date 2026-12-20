package com.jdluu.flexinsight.ui.screens.dashboard

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.domain.model.LastSessionDelta
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.domain.model.SingleWorkoutStats
import com.jdluu.flexinsight.domain.model.Workout
import com.jdluu.flexinsight.ui.ScaledFlexTestTheme
import com.jdluu.flexinsight.ui.screens.dashboard.parts.LastSessionAnalysisCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LastSessionDeltaCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleWorkout = Workout(
        id = "workout-42",
        name = "Upper Body Strength",
        startTime = 1_766_070_000_000L,
        endTime = 1_766_073_600_000L,
        notes = null,
        routineId = null
    )

    private val sampleStats = SingleWorkoutStats(
        durationMinutes = 60L,
        totalSets = 20,
        totalVolume = 10_000.0
    )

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
    fun hidesUnderTrainedLineWhenAllPrimaryMusclesTrained() {
        val balancedDelta = sampleDelta.copy(
            prCount = 1,
            topPrNames = listOf("Deadlift"),
            improvedCount = 1,
            stalledLifts = emptyList(),
            underTrainedMuscles = emptyList()
        )

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                LastSessionAnalysisCard(
                    workout = sampleWorkout,
                    stats = sampleStats,
                    delta = balancedDelta,
                    onClick = {},
                    onAskCoach = {}
                )
            }
        }

        composeRule.onNodeWithText("1 PR").assertIsDisplayed()
        composeRule.onNodeWithText("1 lift up").assertIsDisplayed()
        composeRule.onNodeWithText("0 working sets (7d):", substring = true).assertDoesNotExist()
    }

    private fun assertDeltaCardRenderedAndInteractive(darkTheme: Boolean) {
        var inspectClicks = 0
        var coachClicks = 0

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = darkTheme, fontScale = 1.3f) {
                LastSessionAnalysisCard(
                    workout = sampleWorkout,
                    stats = sampleStats,
                    delta = sampleDelta,
                    onClick = { inspectClicks++ },
                    onAskCoach = { coachClicks++ }
                )
            }
        }

        composeRule.onNodeWithText("Last Session").assertIsDisplayed()
        composeRule.onNodeWithText("Upper Body Strength").assertIsDisplayed()
        composeRule.onNodeWithText("2 PRs").assertIsDisplayed()
        composeRule.onNodeWithText("3 lifts up").assertIsDisplayed()
        composeRule.onNodeWithText("1 lift down").assertIsDisplayed()
        composeRule.onNodeWithText("PRs: Bench Press, Barbell Row").assertIsDisplayed()
        composeRule.onNodeWithText("Down vs prior: Overhead Press").assertIsDisplayed()
        composeRule.onNodeWithText("0 working sets (7d): Legs, Core").assertIsDisplayed()

        val inspectButton = composeRule.onNodeWithText("Inspect session")
        inspectButton.assertIsDisplayed()
        inspectButton.assertHeightIsAtLeast(48.dp)
        inspectButton.performClick()

        val coachButton = composeRule.onNodeWithText("Ask Coach")
        coachButton.assertIsDisplayed()
        coachButton.assertHeightIsAtLeast(48.dp)
        coachButton.performClick()

        assertEquals(1, inspectClicks)
        assertEquals(1, coachClicks)
    }
}
