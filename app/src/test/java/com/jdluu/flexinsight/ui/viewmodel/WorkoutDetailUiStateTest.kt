package com.jdluu.flexinsight.ui.viewmodel

import com.jdluu.flexinsight.fakes.TestDefaults
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutDetailUiStateTest {

    @Test
    fun `total reps adds every logged rep and ignores sets without reps`() {
        val squat = TestDefaults.exercise("e1", "w1", "Squat")
        val plank = TestDefaults.exercise("e2", "w1", "Plank")
        val state = WorkoutDetailUiState(
            exercisesWithSets = listOf(
                ExerciseWithSets(squat, listOf(TestDefaults.set("s1", "e1", reps = 5), TestDefaults.set("s2", "e1", reps = 3))),
                ExerciseWithSets(plank, listOf(TestDefaults.set("s3", "e2", reps = null)))
            )
        )

        assertEquals(8, state.totalReps)
    }
}
