package com.jdluu.flexinsight.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRoutineParserTest {

    private val resolver: (String) -> String? = { name ->
        when {
            name.equals("Bench Press", ignoreCase = true) -> "bench-id"
            name.equals("Squat", ignoreCase = true) -> "squat-id"
            else -> null
        }
    }

    @Test
    fun parse_matchesRecognizedExercises() {
        val plan = """
            1. Bench Press - 3 x 8
            2. Squat - 4 x 5
        """.trimIndent()

        val result = AiRoutineParser.parse(plan, "Push Day", resolver)

        assertEquals(listOf("Bench Press", "Squat"), result.matchedExercises)
        assertTrue(result.unmatchedExercises.isEmpty())
        assertEquals(2, result.draft!!.exercises.size)
        assertEquals("bench-id", result.draft!!.exercises[0].exerciseTemplateId)
    }

    @Test
    fun parse_collectsUnmatchedExerciseNames() {
        val plan = """
            Bench Press - 3 x 8
            Mystery Curl - 3 x 12
        """.trimIndent()

        val result = AiRoutineParser.parse(plan, "Arms", resolver)

        assertEquals(listOf("Bench Press"), result.matchedExercises)
        assertEquals(listOf("Mystery Curl"), result.unmatchedExercises)
        assertEquals(1, result.draft!!.exercises.size)
    }

    @Test
    fun parse_returnsNoDraftWhenNoLinesMatch() {
        val result = AiRoutineParser.parse("Rest day — stretch only", "Recovery", resolver)

        assertNull(result.draft)
        assertTrue(result.matchedExercises.isEmpty())
        assertTrue(result.unmatchedExercises.isEmpty())
    }

    @Test
    fun parse_returnsNoDraftWhenAllLinesUnmatched() {
        val plan = """
            Mystery Press - 3 x 8
            Unknown Row - 4 x 6
        """.trimIndent()

        val result = AiRoutineParser.parse(plan, "Custom", resolver)

        assertNull(result.draft)
        assertEquals(listOf("Mystery Press", "Unknown Row"), result.unmatchedExercises)
        assertTrue(result.matchedExercises.isEmpty())
    }

    @Test
    fun `toDraft clamps non-positive sets and reps so sets are never empty`() {
        val plan = AiWorkoutPlan(
            listOf(
                AiWorkoutPlan.PlannedExercise("Bench Press", sets = 0, reps = 0),
                AiWorkoutPlan.PlannedExercise("Squat", sets = -3, reps = -5)
            )
        )

        val result = AiRoutineParser.toDraft(plan, "Clamped Plan", resolver)

        val draft = result.draft!!
        assertEquals(2, draft.exercises.size)
        assertTrue(draft.exercises.all { it.sets.isNotEmpty() })
        assertTrue(draft.exercises.all { ex -> ex.sets.all { (it.reps ?: 0) >= 1 } })
    }
}
