package com.jdluu.flexinsight.domain.calc

import com.jdluu.flexinsight.domain.model.Exercise
import com.jdluu.flexinsight.domain.model.MuscleGroup
import com.jdluu.flexinsight.fakes.TestDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastSessionDeltaCalculatorTest {

    private val now = 20_000_000_000L
    private val dayMs = 24L * 60L * 60L * 1000L

    private fun exercise(
        id: String,
        workoutId: String,
        name: String,
        templateId: String? = null
    ) = Exercise(
        id = id,
        workoutId = workoutId,
        exerciseTemplateId = templateId,
        name = name,
        notes = null,
        restDuration = null
    )

    @Test
    fun `returns null when workouts are empty or all soft deleted`() {
        assertNull(
            LastSessionDeltaCalculator.compute(
                workouts = emptyList(),
                exercises = emptyList(),
                sets = emptyList(),
                personalRecordSetIds = emptySet(),
                nowMillis = now
            )
        )

        val deletedOnly = listOf(TestDefaults.workout("w1", startTime = now - dayMs, isDeleted = true))
        assertNull(
            LastSessionDeltaCalculator.compute(
                workouts = deletedOnly,
                exercises = emptyList(),
                sets = emptyList(),
                personalRecordSetIds = emptySet(),
                nowMillis = now
            )
        )
    }

    @Test
    fun `picks latest non-deleted workout and defaults blank title`() {
        val workouts = listOf(
            TestDefaults.workout("w-old", name = "Old", startTime = now - 3 * dayMs),
            TestDefaults.workout("w-latest", name = "   ", startTime = now - dayMs),
            TestDefaults.workout("w-deleted", name = "Deleted", startTime = now, isDeleted = true)
        )

        val delta = LastSessionDeltaCalculator.compute(
            workouts = workouts,
            exercises = emptyList(),
            sets = emptyList(),
            personalRecordSetIds = emptySet(),
            nowMillis = now
        )

        assertEquals("w-latest", delta?.workoutId)
        assertEquals("Workout", delta?.workoutTitle)
    }

    @Test
    fun `counts PRs only from latest workout and deduplicates exercise names in order`() {
        val workouts = listOf(
            TestDefaults.workout("w1", name = "Day 1", startTime = now - 4 * dayMs),
            TestDefaults.workout("w2", name = "Push", startTime = now - dayMs)
        )
        val exercises = listOf(
            exercise("e1-old", "w1", "Squat"),
            exercise("e1", "w2", "Bench Press"),
            exercise("e2", "w2", "Overhead Press"),
            exercise("e3", "w2", "Tricep Pushdown")
        )
        val sets = listOf(
            TestDefaults.set("s-old", "e1-old", weight = 140.0, reps = 5),
            TestDefaults.set("s1", "e1", weight = 100.0, reps = 5),
            TestDefaults.set("s2", "e1", weight = 102.5, reps = 3),
            TestDefaults.set("s3", "e2", weight = 65.0, reps = 5),
            TestDefaults.set("s4", "e3", weight = 30.0, reps = 12)
        )

        val delta = LastSessionDeltaCalculator.compute(
            workouts = workouts,
            exercises = exercises,
            sets = sets,
            personalRecordSetIds = setOf("s-old", "s1", "s2", "s3"),
            nowMillis = now
        )!!

        assertEquals(3, delta.prCount)
        assertEquals(listOf("Bench Press", "Overhead Press"), delta.topPrNames)
    }

    @Test
    fun `compares best set volume against immediately preceding session containing each lift`() {
        val workouts = listOf(
            TestDefaults.workout("w1", name = "Full 1", startTime = now - 10 * dayMs),
            TestDefaults.workout("w2", name = "Squat Day", startTime = now - 5 * dayMs),
            TestDefaults.workout("w-del", name = "Deleted", startTime = now - 2 * dayMs, isDeleted = true),
            TestDefaults.workout("w3", name = "Upper", startTime = now - dayMs)
        )
        val exercises = listOf(
            exercise("e1-b", "w1", "Bench Press", templateId = "tpl-bench"),
            exercise("e1-r", "w1", "Barbell Row"),
            exercise("e1-s", "w1", "Back Squat"),
            exercise("e2-s", "w2", "Back Squat"),
            exercise("ed-b", "w-del", "Bench Press", templateId = "tpl-bench"),
            exercise("e3-b", "w3", "Barbell Bench Press", templateId = "tpl-bench"),
            exercise("e3-r", "w3", "barbell row"),
            exercise("e3-s", "w3", "Back Squat"),
            exercise("e3-c", "w3", "Bicep Curl")
        )
        val sets = listOf(
            TestDefaults.set("s1-b", "e1-b", weight = 100.0, reps = 5), // 500
            TestDefaults.set("s1-r", "e1-r", weight = 100.0, reps = 5), // 500
            TestDefaults.set("s1-s", "e1-s", weight = 100.0, reps = 10), // 1000
            TestDefaults.set("s2-s", "e2-s", weight = 101.0, reps = 10), // 1010
            TestDefaults.set("sd-b", "ed-b", weight = 999.0, reps = 10),
            TestDefaults.set("s3-b", "e3-b", weight = 102.0, reps = 5), // 510 (+2.0% vs 500)
            TestDefaults.set("s3-r", "e3-r", weight = 98.0, reps = 5), // 490 (-2.0% vs 500)
            TestDefaults.set("s3-s", "e3-s", weight = 101.5, reps = 10), // 1015 (+0.495% vs 1010)
            TestDefaults.set("s3-c", "e3-c", weight = 20.0, reps = 10) // 200 (no prior)
        )

        val delta = LastSessionDeltaCalculator.compute(
            workouts = workouts,
            exercises = exercises,
            sets = sets,
            personalRecordSetIds = emptySet(),
            nowMillis = now
        )!!

        assertEquals(1, delta.improvedCount)
        assertEquals(listOf("barbell row"), delta.stalledLifts)
    }

    @Test
    fun `identifies underTrainedMuscles in last 7 days excluding cardio and zero-rep sets`() {
        val workouts = listOf(
            TestDefaults.workout("w1", startTime = now - 7 * dayMs),
            TestDefaults.workout("w-old", startTime = now - 7 * dayMs - 1L),
            TestDefaults.workout("w2", startTime = now - dayMs)
        )
        val exercises = listOf(
            exercise("e-chest", "w1", "Incline Press"),
            exercise("e-arms-old", "w-old", "Curl"),
            exercise("e-legs-zero", "w2", "Squat"),
            exercise("e-core-plank", "w2", "Plank"),
            exercise("e-cardio", "w2", "Treadmill Run"),
            exercise("e-back", "w2", "Pull Up")
        )
        val sets = listOf(
            TestDefaults.set("s1", "e-chest", weight = 80.0, reps = 8),
            TestDefaults.set("s2", "e-arms-old", weight = 20.0, reps = 10),
            TestDefaults.set("s3", "e-legs-zero", weight = 0.0, reps = 0),
            TestDefaults.set("s4", "e-core-plank", reps = null),
            TestDefaults.set("s5", "e-cardio", reps = null),
            TestDefaults.set("s6", "e-back", weight = 0.0, reps = 10)
        )
        val muscleGroups = mapOf(
            "e-chest" to MuscleGroup.CHEST,
            "e-arms-old" to MuscleGroup.ARMS,
            "e-legs-zero" to MuscleGroup.LEGS,
            "e-core-plank" to MuscleGroup.CORE,
            "e-cardio" to MuscleGroup.CARDIO,
            "e-back" to MuscleGroup.BACK
        )

        val delta = LastSessionDeltaCalculator.compute(
            workouts = workouts,
            exercises = exercises,
            sets = sets,
            personalRecordSetIds = emptySet(),
            exerciseMuscleGroups = muscleGroups,
            nowMillis = now
        )!!

        assertEquals(
            listOf(MuscleGroup.SHOULDERS, MuscleGroup.ARMS, MuscleGroup.LEGS),
            delta.underTrainedMuscles
        )
        assertTrue(MuscleGroup.CARDIO !in delta.underTrainedMuscles)
    }

    @Test
    fun `deduplicates repeated exercise entries within latest workout`() {
        val workouts = listOf(
            TestDefaults.workout("w1", startTime = now - 3 * dayMs),
            TestDefaults.workout("w2", startTime = now - dayMs)
        )
        val exercises = listOf(
            exercise("e1", "w1", "Bench Press"),
            exercise("e2a", "w2", "Bench Press"),
            exercise("e2b", "w2", "Bench Press")
        )
        val sets = listOf(
            TestDefaults.set("s1", "e1", weight = 100.0, reps = 5), // 500
            TestDefaults.set("s2a", "e2a", weight = 105.0, reps = 5), // 525
            TestDefaults.set("s2b", "e2b", weight = 80.0, reps = 8) // 640
        )

        val delta = LastSessionDeltaCalculator.compute(
            workouts = workouts,
            exercises = exercises,
            sets = sets,
            personalRecordSetIds = emptySet(),
            nowMillis = now
        )!!

        assertEquals(1, delta.improvedCount)
        assertTrue(delta.stalledLifts.isEmpty())
    }
}
