package com.jdluu.flexinsight.domain.ai

import com.jdluu.flexinsight.domain.ai.AiWorkoutPlan.PlannedExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWorkoutPlanTest {

    @Test
    fun `text plans are read line by line, with Hevy-style names`() {
        val plan = AiWorkoutPlan.parse(
            """
            Here is your plan:
            1. Squat (Barbell) - 3 x 5
            - Lat Pulldown (Cable): 4x10
            • Seated Cable Row - V Grip (Cable) 3 × 12
            Pull Up - 3 x to failure
            """.trimIndent()
        )
        assertEquals(
            listOf(
                PlannedExercise("Squat (Barbell)", 3, 5),
                PlannedExercise("Lat Pulldown (Cable)", 4, 10),
                PlannedExercise("Seated Cable Row - V Grip (Cable)", 3, 12)
            ),
            plan.exercises
        )
    }

    @Test
    fun `sets and reps are clamped and the plan is capped`() {
        val text = (1..9).joinToString("\n") { "Curl $it - 12 x 100" }
        val plan = AiWorkoutPlan.parse(text)
        assertEquals(AiWorkoutPlan.MAX_EXERCISES, plan.exercises.size)
        assertTrue(plan.exercises.all { it.sets == AiWorkoutPlan.MAX_SETS && it.reps == AiWorkoutPlan.MAX_REPS })
    }

    @Test
    fun `preview lines read name, sets and reps`() {
        assertEquals(
            listOf("Bench Press - 3 x 8"),
            AiWorkoutPlan(listOf(PlannedExercise("Bench Press", 3, 8))).asLines()
        )
    }

    @Test
    fun `parse skips huge digit strings exceeding Int MAX_VALUE without throwing NumberFormatException`() {
        val plan = AiWorkoutPlan.parse(
            """
            Squat - 99999999999999 x 10
            Bench Press - 3 x 99999999999999
            Barbell Row - 4 x 8
            """.trimIndent()
        )

        assertEquals(listOf(PlannedExercise("Barbell Row", 4, 8)), plan.exercises)
    }
}
