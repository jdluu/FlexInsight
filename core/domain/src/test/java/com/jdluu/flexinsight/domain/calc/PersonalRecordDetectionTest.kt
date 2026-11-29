package com.jdluu.flexinsight.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalRecordDetectionTest {

    private fun set(
        id: String,
        workout: String,
        start: Long,
        weight: Double?,
        reps: Int? = 5,
        number: Int = 1,
        exercise: String = "bench"
    ) = LoggedSet(id, exercise, workout, start, number, weight, reps)

    @Test
    fun `the first workout of an exercise sets the baseline, later heavier workouts are records`() {
        val sets = listOf(
            set("a", "w1", start = 1, weight = 100.0),
            set("b", "w2", start = 2, weight = 95.0),
            set("c", "w3", start = 3, weight = 102.5),
            set("d", "w4", start = 4, weight = 102.5),
            set("e", "w5", start = 5, weight = 105.0)
        )
        assertEquals(setOf("c", "e"), PersonalRecordCalculator.recordSetIds(sets))
    }

    @Test
    fun `only the top set of a workout counts, the first one at that weight`() {
        val sets = listOf(
            set("base", "w1", start = 1, weight = 60.0),
            set("ramp1", "w2", start = 2, weight = 70.0, number = 1),
            set("top", "w2", start = 2, weight = 80.0, number = 2),
            set("again", "w2", start = 2, weight = 80.0, number = 3)
        )
        assertEquals(setOf("top"), PersonalRecordCalculator.recordSetIds(sets))
    }

    @Test
    fun `history order comes from workout start time, not input order`() {
        val sets = listOf(
            set("newer", "w2", start = 20, weight = 110.0),
            set("older", "w1", start = 10, weight = 100.0)
        )
        assertEquals(setOf("newer"), PersonalRecordCalculator.recordSetIds(sets))
    }

    @Test
    fun `exercises are tracked separately`() {
        val sets = listOf(
            set("b1", "w1", start = 1, weight = 100.0, exercise = "bench"),
            set("s1", "w1", start = 1, weight = 140.0, exercise = "squat"),
            set("b2", "w2", start = 2, weight = 105.0, exercise = "bench"),
            set("s2", "w2", start = 2, weight = 130.0, exercise = "squat")
        )
        assertEquals(setOf("b2"), PersonalRecordCalculator.recordSetIds(sets))
    }

    @Test
    fun `sets without weight or reps never count`() {
        val sets = listOf(
            set("base", "w1", start = 1, weight = 50.0),
            set("noReps", "w2", start = 2, weight = 200.0, reps = 0),
            set("noWeight", "w3", start = 3, weight = null),
            set("bodyweight", "w4", start = 4, weight = 0.0)
        )
        assertTrue(PersonalRecordCalculator.recordSetIds(sets).isEmpty())
    }
}
